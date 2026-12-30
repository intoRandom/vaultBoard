// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/AeadCipher.kt

package com.vaultboard.corecrypto

import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The only AES-256-GCM with in-memory keys: messages, files ([FileCipher]) and keys protected with a
 * passphrase. What Android Keystore encrypts is separate, because its key never leaves the system.
 *
 * The nonce is random, not a counter: each message is self-sufficient, with no state to synchronize.
 */
object AeadCipher {

    const val KEY_SIZE_BYTES = 32
    const val NONCE_SIZE_BYTES = 12
    const val TAG_SIZE_BYTES = 16
    private val NO_DATA = ByteArray(0)

    class Encrypted(val nonce: ByteArray, val ciphertext: ByteArray)

    fun newNonce(): ByteArray = secureRandomBytes(NONCE_SIZE_BYTES)

    /**
     * [associatedData] travels in the clear but is authenticated: altering it makes decryption fail.
     * [nonce] is only passed when that data depends on it; it must always come from [newNonce].
     */
    fun encrypt(
        key: ByteArray,
        plaintext: ByteArray,
        associatedData: ByteArray = NO_DATA,
        nonce: ByteArray = newNonce()
    ): Encrypted {
        val output = ByteArray(plaintext.size + TAG_SIZE_BYTES)
        Session(Cipher.ENCRYPT_MODE, key).process(nonce, plaintext, plaintext.size, output, associatedData)
        return Encrypted(nonce, output)
    }

    /** Throws AEADBadTagException if the key is wrong or something was altered. */
    fun decrypt(
        key: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        associatedData: ByteArray = NO_DATA
    ): ByteArray {
        val output = ByteArray((ciphertext.size - TAG_SIZE_BYTES).coerceAtLeast(0))
        Session(Cipher.DECRYPT_MODE, key).process(nonce, ciphertext, ciphertext.size, output, associatedData)
        return output
    }

    /** Several consecutive operations with the same key, reusing the caller's buffers. */
    internal class Session(private val mode: Int, key: ByteArray) {

        private val keySpec = SecretKeySpec(key, "AES")
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        /** Processes the first [size] bytes of [input] and returns how many it wrote to [output]. */
        fun process(
            nonce: ByteArray, input: ByteArray, size: Int, output: ByteArray, associatedData: ByteArray = NO_DATA
        ): Int {
            if (mode == Cipher.DECRYPT_MODE && size < TAG_SIZE_BYTES) throw AEADBadTagException("Incomplete ciphertext")
            cipher.init(mode, keySpec, GCMParameterSpec(TAG_SIZE_BYTES * 8, nonce))
            if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
            return cipher.doFinal(input, 0, size, output, 0)
        }
    }
}
