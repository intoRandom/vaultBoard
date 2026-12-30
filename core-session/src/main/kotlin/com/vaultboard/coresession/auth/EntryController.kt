// core-session/src/main/kotlin/com/vaultboard/coresession/auth/EntryController.kt

package com.vaultboard.coresession.auth

import android.content.Context
import android.os.SystemClock
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corekeystore.WrappedKeyMaterial
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.coresession.vault.LockedException
import com.vaultboard.coresession.vault.SessionVault
import com.vaultboard.corestorage.DbKeyProvider
import com.vaultboard.corestorage.PassphraseEnvelope
import com.vaultboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.Cipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Single entry-flow sequencer, shared by Main App and IME (doc: identical behavior on first
 * access). Never holds or touches raw secrets itself — each step's secret is produced by the
 * component responsible for it (DbKeyProvider, SessionVault) and handed off immediately.
 */
sealed class AppEntryDecision {
    object NeedsWizard : AppEntryDecision()
    data class NeedsPassphrase(val level: SecurityLevel) : AppEntryDecision()
    data class ReadyForBiometricGate(val level: SecurityLevel) : AppEntryDecision()
}

class EntryController(
        private val context: Context,
        private val sessionVault: SessionVault,
        private val dataAccess: SecureDataAccess,
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context),
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    private val securityUpdate = SecurityUpdate(levelStore, OwnKeyProtection())

    suspend fun evaluateEntry(): AppEntryDecision {
        val level = levelStore.readAppLevel() ?: return AppEntryDecision.NeedsWizard
        return if (level == SecurityLevel.LOW) {
            AppEntryDecision.ReadyForBiometricGate(level)
        } else {
            AppEntryDecision.NeedsPassphrase(level)
        }
    }

    /**
     * Step 1 (Medium/High) or the Low no-op ("" passphrase): recover the inner WrappedKeyMaterial.
     * The only place where a passphrase is checked, so attempts are limited here.
     */
    suspend fun resolveInnerWrapped(passphrase: String): WrappedKeyMaterial {
        val stored: PassphraseEnvelope =
                levelStore.readDbEnvelope() ?: error("No DB envelope persisted")
        if (passphrase.isNotEmpty()) {
            levelStore.beginPassphraseAttempt(SystemClock.elapsedRealtime())
            return envelopeCipher.unwrap(stored, passphrase).also { levelStore.clearPassphraseAttempts() }
        }
        if (stored.emptyPassphraseKey != null) return envelopeCipher.unwrap(stored, passphrase)
        // Low created with an earlier version: derived one last time and saved if it worked.
        val completed = envelopeCipher.precomputeEmptyPassphraseKey(stored)
        return envelopeCipher.unwrap(completed, passphrase).also { levelStore.writeDbEnvelope(completed) }
    }

    /** Consecutive incorrect passphrases and milliseconds until another one can be tried. */
    internal suspend fun passphraseAttempts(): Pair<Int, Long> =
            levelStore.readPassphraseAttempts().let { it.failed to it.waitMs(SystemClock.elapsedRealtime()) }

    /** Step 2: build the decrypt Cipher for BiometricGateActivity using the IV just recovered. */
    suspend fun buildDecryptCipher(iv: ByteArray): Cipher =
            withContext(Dispatchers.Default) { dbKeyProvider.createDecryptCipher(iv) }

    /** Step 3: called after BiometricGateChannel resolves. Hands off to SessionVault immediately. */
    /** For Low/Medium, adopts and caches the key in SessionVault (as before), returns null — the
     * caller should use SecureDataAccess.transaction(null) afterwards. For High, SessionVault never caches anything;
     * this returns the raw key directly so the caller can use it once (e.g. syncLevelWithDb) and
     * is responsible for zeroizing it when done.
     * [startedAt]: AuthBlockResult.Ready.lockCount. If it was locked since then, throws [LockedException]. */
    suspend fun completeUnlock(
            level: SecurityLevel, authenticatedCipher: Cipher, innerWrapped: WrappedKeyMaterial, startedAt: Int
    ): ByteArray? {
        val rawDbKey = withContext(Dispatchers.Default) { dbKeyProvider.unwrap(authenticatedCipher, innerWrapped) }
        if (startedAt != sessionVault.lockCount) {
            rawDbKey.fill(0)
            throw LockedException()
        }
        sessionVault.setLevel(level)
        if (level == SecurityLevel.HIGH) return rawDbKey
        sessionVault.adoptUnlockedDbKey(rawDbKey, startedAt)
        return null
    }

    /**
     * Self-heals level_app against level_db (doc 4.3) and loads MainAppData in the same DB
     * session (doc: general info loads as part of the auth flow itself, not a separate step that
     * would need its own key derivation afterwards — especially critical for High, where no key
     * survives past a single operation).
     */
    suspend fun syncLevelAndLoadMainData(
            mainDataController: MainDataController,
            freshKeyForHigh: ByteArray? = null
    ) {
        val finished = dataAccess.transaction(freshKeyForHigh) {
            // Before comparing levels: after an interrupted change, the one in the DB is the previous one.
            val finished = securityUpdate.finishPending(this)
            val dbLevel = settings.getSecurityLevel()
            if (dbLevel != null && levelStore.readAppLevel() != dbLevel) {
                levelStore.writeAppLevel(dbLevel)
            }
            invitations.deleteExpired(now = System.currentTimeMillis())
            mainDataController.refresh(this)
            finished
        }
        if (finished) levelStore.clearPendingIdentity()
    }
}