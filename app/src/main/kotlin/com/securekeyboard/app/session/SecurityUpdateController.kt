// app/src/main/kotlin/com/securekeyboard/app/session/SecurityUpdateController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corestorage.DbKeyProvider
import com.securekeyboard.corestorage.IdentityKeyProvider
import com.securekeyboard.corestorage.PassphraseEnvelopeCipher
import com.securekeyboard.corestorage.SecureDatabase
import com.securekeyboard.corestorage.entities.AppSettingsEntity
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
            val database = SecureDatabase.open(context, rawDbKey)
            try {
                val identity = database.identityDao().get() ?: error("No identity found")

                // Re-wrap DB_KEY's envelope: inner WrappedKeyMaterial is unchanged (same raw
                // DB_KEY), only its passphrase layer changes.
                val newDbEnvelope = envelopeCipher.wrap(currentInnerWrapped, newPassphrase)

                // Re-wrap identity key: decrypt with its own inner Keystore layer first (no auth
                // gate, doc 4.1), then re-wrap the passphrase layer with the new passphrase.
                val identityInnerWrapped =
                        com.securekeyboard.corekeystore.WrappedKeyMaterial(
                                ciphertext = identity.innerCiphertext,
                                iv = identity.innerIv
                        )
                val newIdentityEnvelope = envelopeCipher.wrap(identityInnerWrapped, newPassphrase)

                database.identityDao()
                        .insert(
                                identity.copy(
                                        envelopeCiphertext = newIdentityEnvelope.ciphertext,
                                        envelopeIv = newIdentityEnvelope.iv,
                                        envelopeSalt = newIdentityEnvelope.salt
                                )
                        )

                database.appSettingsDao()
                        .insert(AppSettingsEntity(securityLevel = newLevel.ordinal))

                levelStore.writeDbEnvelope(newDbEnvelope)
                levelStore.writeAppLevel(newLevel)
            } finally {
                database.close()
            }
        } finally {
            rawDbKey.fill(0)
        }

        sessionVault.invalidate()
    }
}
