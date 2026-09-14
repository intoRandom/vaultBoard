// app/src/main/kotlin/com/securekeyboard/app/session/EntryController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corekeystore.WrappedKeyMaterial
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.corestorage.PassphraseEnvelope
import com.securekeyboard.corestorage.SecureDatabase
import javax.crypto.Cipher

/**
 * Single entry-flow sequencer, shared by Main App and IME (doc: identical behavior on first
 * access). Never holds or touches raw secrets itself — each step's secret is produced by the
 * component responsible for it (DbKeyProvider, SessionVault) and handed off immediately.
 *
 * Replaces the former AppEntryController/AppUnlockController split, which duplicated
 * evaluateEntry/resolvePassphrase/buildDecryptCipher across both classes.
 */
sealed class AppEntryDecision {
    object NeedsWizard : AppEntryDecision()
    data class NeedsPassphrase(val level: SecurityLevel) : AppEntryDecision()
    data class ReadyForBiometricGate(val level: SecurityLevel) : AppEntryDecision()
}

class EntryController(
        private val context: Context,
        private val sessionVault: SessionVault,
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context),
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    suspend fun evaluateEntry(): AppEntryDecision {
        val level = levelStore.readAppLevel() ?: return AppEntryDecision.NeedsWizard
        return if (level == SecurityLevel.LOW) {
            AppEntryDecision.ReadyForBiometricGate(level)
        } else {
            AppEntryDecision.NeedsPassphrase(level)
        }
    }

    /** Step 1 (Medium/High) or the Low no-op ("" passphrase): recover the inner WrappedKeyMaterial. */
    suspend fun resolveInnerWrapped(passphrase: String): WrappedKeyMaterial {
        val envelope: PassphraseEnvelope =
                levelStore.readDbEnvelope() ?: error("No DB envelope persisted")
        return envelopeCipher.unwrap(envelope, passphrase)
    }

    /** Step 2: build the decrypt Cipher for BiometricGateActivity using the IV just recovered. */
    fun buildDecryptCipher(iv: ByteArray): Cipher = dbKeyProvider.createDecryptCipher(iv)

    /** Step 3: called after BiometricGateChannel resolves. Hands off to SessionVault immediately. */
    /** For Low/Medium, adopts and caches the key in SessionVault (as before), returns null — the
     * caller should use withDbKey(null) afterwards. For High, SessionVault never caches anything;
     * this returns the raw key directly so the caller can use it once (e.g. syncLevelWithDb) and
     * is responsible for zeroizing it when done. */
    fun completeUnlock(level: SecurityLevel, authenticatedCipher: Cipher, innerWrapped: WrappedKeyMaterial): ByteArray? {
        val rawDbKey = dbKeyProvider.unwrap(authenticatedCipher, innerWrapped)
        sessionVault.setLevel(level)
        return if (level == SecurityLevel.HIGH) {
            rawDbKey
        } else {
            sessionVault.adoptUnlockedDbKey(rawDbKey)
            null
        }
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
        sessionVault.withDbKey(freshKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                val dbLevel = database.appSettingsDao().get()?.securityLevel
                    ?.let { SecurityLevel.entries.getOrNull(it) }
                if (dbLevel != null) {
                    val appLevel = levelStore.readAppLevel()
                    if (appLevel != dbLevel) {
                        levelStore.writeAppLevel(dbLevel)
                    }
                }

                mainDataController.setData(
                        contacts = database.contactDao().getAllSummaries(),
                        pendingHandshake = database.pendingHandshakeDao().get()
                )
            } finally {
                database.close()
            }
        }
    }
}