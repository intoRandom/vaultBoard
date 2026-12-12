// core-storage/src/main/kotlin/com/securekeyboard/corestorage/AuthenticatedStorageAccess.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.WrappedKeyMaterial
import javax.crypto.Cipher

/**
 * Stateless glue between PassphraseEnvelopeCipher (passphrase layer) and DbKeyProvider (Keystore
 * layer). Produces the raw DB_KEY for a single, transient use. Retention/invalidation of the result
 * is the caller's responsibility (core-session SessionVault), not this function's.
 */
class AuthenticatedStorageAccess(
        private val dbKeyProvider: DbKeyProvider = DbKeyProvider(),
        private val envelopeCipher: PassphraseEnvelopeCipher = PassphraseEnvelopeCipher()
) {

    /**
     * @param authenticatedCipher decrypt cipher already unlocked via BiometricUnlock, matching the
     * IV stored in [innerWrapped].
     * @param passphraseEnvelope the persisted passphrase-layer envelope. Pass "" as [passphrase]
     * for Low level — same code path, no special casing.
     */
    fun unlockDbKey(
            authenticatedCipher: Cipher,
            passphraseEnvelope: PassphraseEnvelope,
            passphrase: String
    ): ByteArray {
        val innerWrapped: WrappedKeyMaterial = envelopeCipher.unwrap(passphraseEnvelope, passphrase)
        return dbKeyProvider.unwrap(authenticatedCipher, innerWrapped)
    }
}
