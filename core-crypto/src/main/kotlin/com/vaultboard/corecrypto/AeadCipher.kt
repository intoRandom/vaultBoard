// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/AeadCipher.kt

package com.vaultboard.corecrypto

import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Único AES-256-GCM con claves en memoria: mensajes, archivos ([FileCipher]) y claves protegidas con
 * passphrase. Lo que cifra Android Keystore va aparte, porque su clave nunca sale del sistema.
 *
 * El nonce es aleatorio y no un contador: cada mensaje se basta solo, sin estado que sincronizar.
 */
object AeadCipher {

    const val KEY_SIZE_BYTES = 32
    const val NONCE_SIZE_BYTES = 12
    const val TAG_SIZE_BYTES = 16
    private val NO_DATA = ByteArray(0)

    class Encrypted(val nonce: ByteArray, val ciphertext: ByteArray)

    fun newNonce(): ByteArray = secureRandomBytes(NONCE_SIZE_BYTES)

    /**
     * [associatedData] viaja en claro pero queda autenticado: alterarlo hace fallar el descifrado.
     * [nonce] solo se pasa cuando esos datos dependen de él; siempre debe venir de [newNonce].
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

    /** Lanza AEADBadTagException si la clave no es la correcta o algo fue alterado. */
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

    /** Varias operaciones seguidas con la misma clave, reutilizando los buffers del caller. */
    internal class Session(private val mode: Int, key: ByteArray) {

        private val keySpec = SecretKeySpec(key, "AES")
        private val cipher = Cipher.getInstance("AES/GCM/NoPadding")

        /** Procesa los primeros [size] bytes de [input] y devuelve cuántos escribió en [output]. */
        fun process(
            nonce: ByteArray, input: ByteArray, size: Int, output: ByteArray, associatedData: ByteArray = NO_DATA
        ): Int {
            if (mode == Cipher.DECRYPT_MODE && size < TAG_SIZE_BYTES) throw AEADBadTagException("Cifrado incompleto")
            cipher.init(mode, keySpec, GCMParameterSpec(TAG_SIZE_BYTES * 8, nonce))
            if (associatedData.isNotEmpty()) cipher.updateAAD(associatedData)
            return cipher.doFinal(input, 0, size, output, 0)
        }
    }
}
