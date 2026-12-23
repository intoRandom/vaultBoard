// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/AeadCipher.kt

package com.vaultboard.corecrypto

import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/**
 * AES-GCM AEAD over per-message keys derived from the symmetric ratchet.
 * Nonce is random (96 bits) per message, not counter-based: each message is
 * self-contained, requiring no synchronized state between sender/receiver
 * (see CP4 planning — random nonce chosen deliberately over a counter to
 * avoid reuse-on-desync risk).
 */
object AeadCipher {

    const val NONCE_SIZE_BYTES = 12
    private const val MAC_SIZE_BITS = 128
    private val NO_DATA = ByteArray(0)

    data class Encrypted(
        val nonce: ByteArray,
        val ciphertext: ByteArray
    )

    fun newNonce(): ByteArray = ByteArray(NONCE_SIZE_BYTES).also { SecureRandom().nextBytes(it) }

    /**
     * [associatedData] viaja en claro pero queda autenticado: alterarlo hace fallar el descifrado.
     * [nonce] solo se pasa cuando esos datos dependen de él; siempre debe venir de [newNonce].
     */
    fun encrypt(
        messageKey: ByteArray,
        plaintext: ByteArray,
        associatedData: ByteArray = NO_DATA,
        nonce: ByteArray = newNonce()
    ): Encrypted {

        val cipher = GCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(true, AEADParameters(KeyParameter(messageKey), MAC_SIZE_BITS, nonce, associatedData))

        val output = ByteArray(cipher.getOutputSize(plaintext.size))
        val length = cipher.processBytes(plaintext, 0, plaintext.size, output, 0)
        cipher.doFinal(output, length)

        return Encrypted(nonce, output)
    }

    /**
     * Throws if authentication fails (corrupted ciphertext or wrong key) —
     * there is no partial/unauthenticated result returned.
     */
    fun decrypt(
        messageKey: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        associatedData: ByteArray = NO_DATA
    ): ByteArray {
        val cipher = GCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(false, AEADParameters(KeyParameter(messageKey), MAC_SIZE_BITS, nonce, associatedData))

        val output = ByteArray(cipher.getOutputSize(ciphertext.size))
        val length = cipher.processBytes(ciphertext, 0, ciphertext.size, output, 0)
        try {
            cipher.doFinal(output, length)
        } catch (e: InvalidCipherTextException) {
            // El mismo tipo que lanza javax.crypto: los callers no dependen de BouncyCastle.
            throw AEADBadTagException("Autenticación AEAD fallida")
        }

        return output
    }
}
