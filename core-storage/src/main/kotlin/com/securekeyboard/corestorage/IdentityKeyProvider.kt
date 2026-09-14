// core-storage/src/main/kotlin/com/securekeyboard/corestorage/IdentityKeyProvider.kt

package com.securekeyboard.corestorage

import com.securekeyboard.corekeystore.IdentityKeystoreWrapper
import com.securekeyboard.corekeystore.WrappedKeyMaterial

/**
 * Wraps the identity private key via Keystore only — no user-authentication gate on this wrapping
 * key (doc: identity is protected by passphrase, not biometrics; the DB itself was the biometric
 * gate to get here). Mirrors DbKeyProvider's shape for consistency, but with a different alias and
 * requireUserAuthentication = false.
 */
class IdentityKeyProvider(
        private val wrapper: IdentityKeystoreWrapper =
                IdentityKeystoreWrapper(
                        IDENTITY_WRAPPING_KEY_ALIAS,
                        requireUserAuthentication = false
                )
) {

    fun ensureWrappingKeyExists() {
        wrapper.ensureWrappingKeyExists()
    }

    fun ensureFreshWrappingKey() {
        wrapper.ensureFreshWrappingKey()
    }

    fun wrap(plainPrivateKey: ByteArray): WrappedKeyMaterial {
        val cipher = wrapper.createEncryptCipher()
        return wrapper.finishWrap(cipher, plainPrivateKey)
    }

    fun unwrap(wrapped: WrappedKeyMaterial): ByteArray {
        val cipher = wrapper.createDecryptCipher(wrapped.iv)
        return wrapper.finishUnwrap(cipher, wrapped.ciphertext)
    }

    companion object {
        const val IDENTITY_WRAPPING_KEY_ALIAS = "secure_keyboard_identity_wrapping_key"
    }
}
