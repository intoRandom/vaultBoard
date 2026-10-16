// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/AeadCipher.kt

package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import java.security.SecureRandom

/**
 * AES-GCM AEAD over per-message keys derived from the symmetric ratchet.
 * Nonce is random (96 bits) per message, not counter-based: each message is
 * self-contained, requiring no synchronized state between sender/receiver
 * (see CP4 planning — random nonce chosen deliberately over a counter to
 * avoid reuse-on-desync risk).
 */
object AeadCipher {

    private const val NONCE_SIZE_BYTES = 12
    private const val MAC_SIZE_BITS = 128

    data class Encrypted(
        val nonce: ByteArray,
        val ciphertext: ByteArray
    )

    fun encrypt(messageKey: ByteArray, plaintext: ByteArray): Encrypted {
        val nonce = ByteArray(NONCE_SIZE_BYTES)
        SecureRandom().nextBytes(nonce)

        val cipher = GCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(true, AEADParameters(KeyParameter(messageKey), MAC_SIZE_BITS, nonce))

        val output = ByteArray(cipher.getOutputSize(plaintext.size))
        val length = cipher.processBytes(plaintext, 0, plaintext.size, output, 0)
        cipher.doFinal(output, length)

        return Encrypted(nonce, output)
    }

    /**
     * Throws if authentication fails (corrupted ciphertext or wrong key) —
     * there is no partial/unauthenticated result returned.
     */
    fun decrypt(messageKey: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = GCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(false, AEADParameters(KeyParameter(messageKey), MAC_SIZE_BITS, nonce))

        val output = ByteArray(cipher.getOutputSize(ciphertext.size))
        val length = cipher.processBytes(ciphertext, 0, ciphertext.size, output, 0)
        cipher.doFinal(output, length)

        return output
    }
}