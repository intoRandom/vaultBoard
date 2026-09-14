// core-keystore/src/main/kotlin/com/securekeyboard/corekeystore/IdentityKeystoreWrapper.kt

package com.securekeyboard.corekeystore

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps (encrypts) and unwraps (decrypts) X25519 private key material using
 * an AES key that never leaves Android Keystore.
 *
 * Cipher creation is split from the actual encrypt/decrypt call because
 * BiometricPrompt needs an *initialized but not-yet-used* Cipher wrapped in
 * a CryptoObject; the prompt itself performs the authentication, and only
 * then is the cipher safe to call doFinal() on. This is why the API below
 * exposes createEncryptCipher()/createDecryptCipher() (for the UI layer to
 * hand to BiometricPrompt) plus finishWrap()/finishUnwrap() (called after
 * a successful biometric result).
 */
class IdentityKeystoreWrapper(
    private val keyAlias: String = DEFAULT_ALIAS,
    private val requireUserAuthentication: Boolean = true
) {

    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply {
        load(null)
    }

    fun ensureWrappingKeyExists() {
        if (keyStore.containsAlias(keyAlias)) return

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val specBuilder = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)

        if (requireUserAuthentication) {
            specBuilder
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(
                    0,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
                )
        }

        keyGenerator.init(specBuilder.build())
        keyGenerator.generateKey()
    }

    /**
     * Same as ensureWrappingKeyExists() but destroys any pre-existing alias first. Only the wizard
     * should call this — it's the sole place a wrapping key is meant to be created from scratch.
     * Fixes the stale-alias-after-reinstall problem: app data/DB is wiped on reinstall but the
     * Keystore alias can survive, causing later wrap/unwrap to fail against a key with no matching
     * envelope. Since the wizard only runs when level_app is absent, any alias found here is
     * necessarily leftover from a previous install.
     */
    fun ensureFreshWrappingKey() {
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
        ensureWrappingKeyExists()
    }

    /** Creates an encrypt Cipher, ready to be wrapped in a BiometricPrompt.CryptoObject. */
    fun createEncryptCipher(): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getWrappingKey())
        return cipher
    }

    /** Creates a decrypt Cipher for a known IV, ready for BiometricPrompt.CryptoObject. */
    fun createDecryptCipher(iv: ByteArray): Cipher {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getWrappingKey(), gcmSpec)
        return cipher
    }

    /** Call only with a Cipher that BiometricPrompt has already authenticated. */
    fun finishWrap(authenticatedCipher: Cipher, plainPrivateKey: ByteArray): WrappedKeyMaterial {
        val ciphertext = authenticatedCipher.doFinal(plainPrivateKey)
        return WrappedKeyMaterial(ciphertext = ciphertext, iv = authenticatedCipher.iv)
    }

    /** Call only with a Cipher that BiometricPrompt has already authenticated. */
    fun finishUnwrap(authenticatedCipher: Cipher, ciphertext: ByteArray): ByteArray {
        return authenticatedCipher.doFinal(ciphertext)
    }

    /**
     * Convenience path with NO authentication gate — used only by automated
     * instrumented tests to assert the negative case (operation must fail
     * without auth). Not used by production UI code.
     */
    fun wrap(plainPrivateKey: ByteArray): WrappedKeyMaterial {
        val cipher = createEncryptCipher()
        return finishWrap(cipher, plainPrivateKey)
    }

    fun destroyWrappingKey() {
        if (keyStore.containsAlias(keyAlias)) {
            keyStore.deleteEntry(keyAlias)
        }
    }

    private fun getWrappingKey(): SecretKey {
        return keyStore.getKey(keyAlias, null) as? SecretKey
            ?: throw IllegalStateException(
                "Wrapping key '$keyAlias' not found. Call ensureWrappingKeyExists() first."
            )
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        const val DEFAULT_ALIAS = "secure_keyboard_identity_wrapping_key"
    }
}

data class WrappedKeyMaterial(
    val ciphertext: ByteArray,
    val iv: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WrappedKeyMaterial) return false
        return ciphertext.contentEquals(other.ciphertext) && iv.contentEquals(other.iv)
    }

    override fun hashCode(): Int {
        var result = ciphertext.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        return result
    }
}