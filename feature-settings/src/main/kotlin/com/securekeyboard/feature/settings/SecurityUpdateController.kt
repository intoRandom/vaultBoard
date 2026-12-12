// feature-settings/src/main/kotlin/com/securekeyboard/feature/settings/SecurityUpdateController.kt

package com.securekeyboard.feature.settings

import com.securekeyboard.coresession.auth.SecurityLevelStore
import com.securekeyboard.coresession.data.SecureDataAccess
import com.securekeyboard.coresession.vault.SessionVault

import com.securekeyboard.coredomain.model.SecurityLevel

import android.content.Context
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.IdentityKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import javax.crypto.Cipher

/**
 * Unified flow for changing security level and/or passphrase — the same operation either way (doc:
 * "cambiar passphrase" is just a level-change where the new level equals the current one). Re-wraps
 * both DB_KEY's and the identity key's PassphraseEnvelope with the new passphrase, updates
 * level_app/level_db, and always ends by invalidating the session so the new scheme is exercised
 * fresh on next login — never mutates the live session in place.
 */
class SecurityUpdateController(
        private val context: Context,
        private val sessionVault: SessionVault,
        private val dataAccess: SecureDataAccess,
        private val levelStore: SecurityLevelStore = SecurityLevelStore(context),
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val identityKeyProvider: IdentityKeyProvider = IdentityKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    /**
     * Step 1 (Medium/High current level only): recover the current DB_KEY WrappedKeyMaterial, same
     * shape as EntryController.resolveInnerWrapped — needed to build the decrypt Cipher for the
     * biometric gate that authorizes this whole operation.
     */
    suspend fun resolveCurrentInnerWrapped(currentPassphrase: String) =
            envelopeCipher.unwrap(
                    levelStore.readDbEnvelope() ?: error("No DB envelope persisted"),
                    currentPassphrase
            )

    fun buildDecryptCipher(iv: ByteArray): Cipher = dbKeyProvider.createDecryptCipher(iv)

    /**
     * Step 2: called after the biometric gate resolves. Unwraps DB_KEY with the authenticated
     * cipher (transient, in-memory only — never adopted into SessionVault, this operation doesn't
     * keep the session alive), opens the DB, re-wraps both DB_KEY and identity key envelopes with
     * the new passphrase, persists the new level, and invalidates the current session.
     */
    suspend fun applyNewSecurity(
            authenticatedCipher: Cipher,
            currentInnerWrapped: com.securekeyboard.corekeystore.WrappedKeyMaterial,
            newLevel: SecurityLevel,
            newPassphrase: String
    ) {
        val rawDbKey = dbKeyProvider.unwrap(authenticatedCipher, currentInnerWrapped)

        try {
            dataAccess.withRawKey(rawDbKey) {
                val storedIdentity = identity.get() ?: error("No identity found")

                // Re-wrap DB_KEY's envelope: inner WrappedKeyMaterial is unchanged (same raw
                // DB_KEY), only its passphrase layer changes.
                val newDbEnvelope = envelopeCipher.wrap(currentInnerWrapped, newPassphrase)

                // Re-wrap identity key: decrypt with its own inner Keystore layer first (no auth
                // gate, doc 4.1), then re-wrap the passphrase layer with the new passphrase.
                val identityInnerWrapped =
                        com.securekeyboard.corekeystore.WrappedKeyMaterial(
                                ciphertext = storedIdentity.innerCiphertext,
                                iv = storedIdentity.innerIv
                        )
                val newIdentityEnvelope = envelopeCipher.wrap(identityInnerWrapped, newPassphrase)

                identity.save(
                        storedIdentity.withEnvelope(
                                ciphertext = newIdentityEnvelope.ciphertext,
                                iv = newIdentityEnvelope.iv,
                                salt = newIdentityEnvelope.salt
                        )
                )

                settings.setSecurityLevel(newLevel)

                levelStore.writeDbEnvelope(newDbEnvelope)
                levelStore.writeAppLevel(newLevel)
            }
        } finally {
            rawDbKey.fill(0)
        }

        sessionVault.invalidate()
    }
}
