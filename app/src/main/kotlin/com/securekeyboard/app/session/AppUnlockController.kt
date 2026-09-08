// app/src/main/kotlin/com/securekeyboard/app/session/AppUnlockController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corekeystore.WrappedKeyMaterial
import com.securekeyboard.corestorage.AuthenticatedStorageAccess
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.corestorage.PassphraseEnvelope
import com.securekeyboard.corestorage.SecureDatabase
import javax.crypto.Cipher

/**
 * Sequences the entry flow only — never holds or touches raw secrets itself. Each step's actual
 * secret (DB_KEY, identity private key) is produced and consumed by the component responsible for
 * it (DbKeyProvider, SessionVault, WizardController); this class just decides what happens next.
 */
class AppUnlockController(
        private val context: Context,
        private val sessionVault: SessionVault,
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context),
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher(),
        private val storageAccess: AuthenticatedStorageAccess = AuthenticatedStorageAccess()
) {

    suspend fun evaluateEntry(): AppEntryDecision {
        val level = levelStore.readAppLevel() ?: return AppEntryDecision.NeedsWizard
        return if (level == SecurityLevel.LOW) {
            AppEntryDecision.ReadyForBiometricGate(level)
        } else {
            AppEntryDecision.NeedsPassphrase(level)
        }
    }

    /**
     * Step: recover the inner WrappedKeyMaterial (and its IV) using the passphrase ("" for Low).
     */
    suspend fun resolveInnerWrapped(passphrase: String): WrappedKeyMaterial {
        val envelope: PassphraseEnvelope =
                levelStore.readDbEnvelope() ?: error("No DB envelope persisted")
        return envelopeCipher.unwrap(envelope, passphrase)
    }

    fun buildDecryptCipher(iv: ByteArray): Cipher = dbKeyProvider.createDecryptCipher(iv)

    /**
     * Called after BiometricGateChannel resolves. Hands the derivation straight to SessionVault —
     * SessionVault (not this controller) owns whether the resulting bytes get cached or zeroized.
     */
    fun completeUnlock(authenticatedCipher: Cipher, innerWrapped: WrappedKeyMaterial) {
        val rawDbKey = dbKeyProvider.unwrap(authenticatedCipher, innerWrapped)
        sessionVault.adoptUnlockedDbKey(rawDbKey)
    }

    /**
     * After completeUnlock, DB is briefly opened to read level_db and self-heal a mismatch against
     * level_app (doc: silent resync). Uses SessionVault.withDbKey so it never holds the raw key
     * itself.
     */
    suspend fun syncLevelAndLoadInitialData(
            appLevel: SecurityLevel,
            freshKeyForHigh: ByteArray? = null
    ) {
        sessionVault.withDbKey(freshKeyForHigh) { dbKey ->
            // Open SecureDatabase.open(context, dbKey), read level_db (pending: where level_db is
            // stored — likely IdentityEntity or a dedicated settings row), compare to appLevel,
            // levelStore.writeAppLevel(dbLevel) if mismatched, load contacts, close database.
        }
    }

	/**
     * After completeUnlock, briefly opens the DB to read level_db and self-heal a mismatch against
     * level_app. Does NOT load contacts — that's each consumer's own responsibility (IME loads one
     * contact by tag; Main loads a lightweight name/ratchetMode list when that screen exists).
     */
    suspend fun syncLevelWithDb(freshKeyForHigh: ByteArray? = null) {
        sessionVault.withDbKey(freshKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                val dbLevel = database.appSettingsDao().get()?.securityLevel
                    ?.let { SecurityLevel.entries.getOrNull(it) } ?: return@withDbKey

                val appLevel = levelStore.readAppLevel()
                if (appLevel != dbLevel) {
                    levelStore.writeAppLevel(dbLevel)
                }
            } finally {
                database.close()
            }
        }
    }
}
