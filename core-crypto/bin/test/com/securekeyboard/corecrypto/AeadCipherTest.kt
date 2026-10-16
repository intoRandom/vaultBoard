// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/AeadCipherTest.kt

package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.InvalidCipherTextException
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

        assertThrows(InvalidCipherTextException::class.java) {
            AeadCipher.decrypt(key, encrypted.nonce, encrypted.ciphertext)
        }
    }

    @Test
    fun `wrong key fails authentication`() {
        val correctKey = Random.nextBytes(32)
        val wrongKey = Random.nextBytes(32)
        val plaintext = "clave incorrecta".toByteArray()
        val encrypted = AeadCipher.encrypt(correctKey, plaintext)

        assertThrows(InvalidCipherTextException::class.java) {
            AeadCipher.decrypt(wrongKey, encrypted.nonce, encrypted.ciphertext)
        }
    }
}