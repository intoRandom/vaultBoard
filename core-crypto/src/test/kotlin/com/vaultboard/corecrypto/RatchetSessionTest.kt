// core-crypto/src/test/kotlin/com/vaultboard/corecrypto/RatchetSessionTest.kt

package com.vaultboard.corecrypto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * End-to-end simulation of A and B exchanging N messages using only the
 * symmetric ratchet (no DH ratchet — single continuous turn, per CP4 scope).
 * Not tied to CP3's real ECDH output at runtime; the shared secret is mocked
 * here to isolate this checkpoint.
 */
class RatchetSessionTest {

    @Test
    fun `A encrypts N messages, B decrypts all of them in order with distinct message keys`() {
        val sharedSecret = Random.nextBytes(32)
        val pubkeyA = byteArrayOf(0x01, 0x02)
        val pubkeyB = byteArrayOf(0x0A, 0x0B)

        val salt = Random.nextBytes(32)
        val chainsA = RatchetInit.deriveSession(sharedSecret, pubkeyA, pubkeyB, salt)
        val chainsB = RatchetInit.deriveSession(sharedSecret, pubkeyB, pubkeyA, salt)

        val ratchetASend = SymmetricRatchet(chainsA.sendChainKey)
        val ratchetBReceive = SymmetricRatchet(chainsB.receiveChainKey)

        val plaintexts = listOf(
            "hola",
            "como estas",
            "todo bien por aca",
            "nos vemos"
        )

        val usedMessageKeys = mutableListOf<List<Byte>>()

        for (plaintext in plaintexts) {
            val messageKeyForSend = ratchetASend.advance()
            val messageKeyForReceive = ratchetBReceive.advance()

            // Sanity check: both sides must be in lockstep on this chain.
            assertEquals(messageKeyForSend.toList(), messageKeyForReceive.toList())
            usedMessageKeys.add(messageKeyForSend.toList())

            val encrypted = AeadCipher.encrypt(messageKeyForSend, plaintext.toByteArray())
            val decrypted = AeadCipher.decrypt(messageKeyForReceive, encrypted.nonce, encrypted.ciphertext)

            assertEquals(plaintext, String(decrypted))
        }

        // No message key was reused across the session.
        assertTrue(usedMessageKeys.distinct().size == plaintexts.size)
    }
}