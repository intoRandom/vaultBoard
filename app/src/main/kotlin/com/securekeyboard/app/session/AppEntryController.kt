// app/src/main/kotlin/com/securekeyboard/app/session/AppEntryController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corestorage.AuthenticatedStorageAccess
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher

/**
 * Runs on every app/IME entry, before main/crypto access. Decides between wizard (no level_app yet)
 * and normal login (level_app exists): resolve passphrase envelope first (doc: passphrase before
 * biometrics), then a single biometric gate to finish deriving DB_KEY.
 */
sealed class AppEntryDecision {
    object NeedsWizard : AppEntryDecision()
    data class NeedsPassphrase(val level: SecurityLevel) : AppEntryDecision()
    data class ReadyForBiometricGate(val level: SecurityLevel) : AppEntryDecision()
}

class AppEntryController(
        private val context: Context,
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
     * Step 1 (Medium/High) or the LOW no-op equivalent: unwrap the persisted envelope with the
     * given passphrase ("" for Low, real for Medium/High) to recover the inner WrappedKeyMaterial —
     * this gives us the IV needed to build the decrypt Cipher for the biometric gate.
     */
    suspend fun resolvePassphrase(passphrase: String) =
            envelopeCipher.unwrap(
                    levelStore.readDbEnvelope() ?: error("No DB envelope persisted"),
                    passphrase
            )

    /** Step 2: build the decrypt Cipher for BiometricGateActivity using the IV just recovered. */
    fun buildDecryptCipher(iv: ByteArray) = dbKeyProvider.createDecryptCipher(iv)
}
