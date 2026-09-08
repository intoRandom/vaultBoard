// core-keystore/src/main/kotlin/com/securekeyboard/corekeystore/AuthenticatedKeyAgreement.kt
package com.securekeyboard.corekeystore

import com.securekeyboard.corecrypto.KeyAgreement
import javax.crypto.Cipher

/**
 * Derives an ECDH shared secret from the wrapped (Keystore-encrypted) private
 * key — but only via a Cipher that BiometricPrompt has already authenticated.
 *
 * There is no path in this class that accepts a raw private key or an
 * unauthenticated Cipher. Callers cannot bypass biometrics/passphrase gating
 * to reach this function, by construction (see section 5 threat model).
 *
 * The unwrapped private key exists only for the duration of this call and is
 * zeroed immediately after use — it is never returned, logged, or cached.
 */
object AuthenticatedKeyAgreement {

    fun deriveSharedSecret(
        authenticatedDecryptCipher: Cipher,
        wrappedPrivateKey: WrappedKeyMaterial,
        remotePublicKey: ByteArray
    ): ByteArray {
        val identityWrapper = IdentityKeystoreWrapper()
        val privateKey = identityWrapper.finishUnwrap(
            authenticatedDecryptCipher,
            wrappedPrivateKey.ciphertext
        )

        return try {
            KeyAgreement.deriveSharedSecret(privateKey, remotePublicKey)
        } finally {
            privateKey.fill(0)
        }
    }
}