// core-crypto/src/test/kotlin/com/vaultboard/corecrypto/AeadCipherTest.kt

package com.vaultboard.corecrypto

import javax.crypto.AEADBadTagException
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import kotlin.random.Random

class AeadCipherTest {

    @Test
    fun `round trip encrypt then decrypt returns original plaintext`() {
        val key = Random.nextBytes(32)
        val plaintext = "hola mundo".toByteArray()

        val encrypted = AeadCipher.encrypt(key, plaintext)
        val decrypted = AeadCipher.decrypt(key, encrypted.nonce, encrypted.ciphertext)

        assertArrayEquals(plaintext, decrypted)
    }

    @Test
    fun `two encryptions of the same plaintext use different nonces and ciphertexts`() {
        val key = Random.nextBytes(32)
        val plaintext = "mensaje repetido".toByteArray()

        val first = AeadCipher.encrypt(key, plaintext)
        val second = AeadCipher.encrypt(key, plaintext)

        assertNotEquals(first.nonce.toList(), second.nonce.toList())
        assertNotEquals(first.ciphertext.toList(), second.ciphertext.toList())
    }

    @Test
    fun `tampered ciphertext fails authentication instead of returning garbage`() {
        val key = Random.nextBytes(32)
        val plaintext = "dato sensible".toByteArray()
        val encrypted = AeadCipher.encrypt(key, plaintext)

        encrypted.ciphertext[0] = encrypted.ciphertext[0].inc()

        assertThrows(AEADBadTagException::class.java) {
            AeadCipher.decrypt(key, encrypted.nonce, encrypted.ciphertext)
        }
    }

    @Test
    fun `wrong key fails authentication`() {
        val correctKey = Random.nextBytes(32)
        val wrongKey = Random.nextBytes(32)
        val plaintext = "clave incorrecta".toByteArray()
        val encrypted = AeadCipher.encrypt(correctKey, plaintext)

        assertThrows(AEADBadTagException::class.java) {
            AeadCipher.decrypt(wrongKey, encrypted.nonce, encrypted.ciphertext)
        }
    }

    /** What was encrypted before using javax.crypto must still be readable, and the other way around. */
    @Test
    fun `output is byte identical to BouncyCastle`() {
        listOf(0, 1, 16, 1000).forEach { size ->
            listOf(ByteArray(0), Random.nextBytes(40)).forEach { associatedData ->
                val key = Random.nextBytes(32)
                val plaintext = Random.nextBytes(size)
                val nonce = AeadCipher.newNonce()
                val expected = bouncyCastleEncrypt(key, nonce, plaintext, associatedData)

                assertArrayEquals(expected, AeadCipher.encrypt(key, plaintext, associatedData, nonce).ciphertext)
                assertArrayEquals(plaintext, AeadCipher.decrypt(key, nonce, expected, associatedData))
            }
        }
    }

    @Test
    fun `altered associated data fails authentication`() {
        val key = Random.nextBytes(32)
        val encrypted = AeadCipher.encrypt(key, byteArrayOf(1), associatedData = byteArrayOf(1))
        assertThrows(AEADBadTagException::class.java) {
            AeadCipher.decrypt(key, encrypted.nonce, encrypted.ciphertext, associatedData = byteArrayOf(2))
        }
    }

    @Test
    fun `ciphertext shorter than the tag fails authentication`() {
        assertThrows(AEADBadTagException::class.java) {
            AeadCipher.decrypt(Random.nextBytes(32), AeadCipher.newNonce(), ByteArray(5))
        }
    }

    private fun bouncyCastleEncrypt(
        key: ByteArray, nonce: ByteArray, plaintext: ByteArray, associatedData: ByteArray
    ): ByteArray {
        val cipher = GCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(true, AEADParameters(KeyParameter(key), 128, nonce, associatedData))
        val output = ByteArray(cipher.getOutputSize(plaintext.size))
        cipher.doFinal(output, cipher.processBytes(plaintext, 0, plaintext.size, output, 0))
        return output
    }
}
