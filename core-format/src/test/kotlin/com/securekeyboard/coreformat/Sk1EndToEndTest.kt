// core-format/src/test/kotlin/com/securekeyboard/coreformat/Sk1EndToEndTest.kt

package com.securekeyboard.coreformat

import com.securekeyboard.corecrypto.AeadCipher
import com.securekeyboard.corecrypto.RatchetInit
import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.corecrypto.SymmetricRatchet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Full CP5 integration: A builds a wire-format SK1 string, B parses it and
 * matches the routing tag against its local contact table before
 * decrypting. Closes CP5 criteria (doc section 9): correct build/parse,
 * and one contact's tag never matches another contact's table.
 */
class Sk1EndToEndTest {
    private data class Contact(
        val name: String,
        val sendChain: SymmetricRatchet,
        val receiveChain: SymmetricRatchet,
    )

    private fun setupContact(
        pubkeyLocal: ByteArray,
        pubkeyRemote: ByteArray,
        sharedSecret: ByteArray,
    ): Contact {
        val chains = RatchetInit.deriveInitialChains(sharedSecret, pubkeyLocal, pubkeyRemote)
        return Contact(
            name = "contact",
            sendChain = SymmetricRatchet(chains.sendChainKey),
            receiveChain = SymmetricRatchet(chains.receiveChainKey),
        )
    }

    @Test
    fun `A builds an SK1 message, B parses it and matches it to the right contact`() {
        val sharedSecret = Random.nextBytes(32)
        val pubkeyA = byteArrayOf(0x01, 0x02)
        val pubkeyB = byteArrayOf(0x0A, 0x0B)

        val contactBAsSeenByA = setupContact(pubkeyA, pubkeyB, sharedSecret)
        val contactAAsSeenByB = setupContact(pubkeyB, pubkeyA, sharedSecret)

        // A sends a message
        val messageKey = contactBAsSeenByA.sendChain.advance()
        val routingTag = RoutingTag.derive(messageKey)
        val header = Sk1Header(version = Sk1Header.CURRENT_VERSION, ratchetMode = 1, counter = 0L)
        val plaintext = "hola desde A"
        val encrypted = AeadCipher.encrypt(messageKey, plaintext.toByteArray())

        // header carries nonce alongside payload for this test (nonce is not secret)
        val payloadWithNonce = encrypted.nonce + encrypted.ciphertext
        val rawText = Sk1Message.build(routingTag, header, payloadWithNonce)

        // B receives raw text, parses it
        val parsed = Sk1Message.parse(rawText)
        requireNotNull(parsed)

        // B tries to match against its one known contact
        val expectedMessageKey = contactAAsSeenByB.receiveChain.advance()
        val expectedTag = RoutingTag.derive(expectedMessageKey)

        assertEquals(expectedTag.toList(), parsed.routingTag.toList())

        val nonce = parsed.payload.copyOfRange(0, 12)
        val ciphertext = parsed.payload.copyOfRange(12, parsed.payload.size)
        val decrypted = AeadCipher.decrypt(expectedMessageKey, nonce, ciphertext)

        assertEquals(plaintext, String(decrypted))
    }

    @Test
    fun `a message's routing tag never matches an unrelated contact's table`() {
        val sharedSecretAB = Random.nextBytes(32)
        val sharedSecretAC = Random.nextBytes(32)

        val pubkeyA = byteArrayOf(0x01)
        val pubkeyB = byteArrayOf(0x0B)
        val pubkeyC = byteArrayOf(0x0C)

        val contactBAsSeenByA = setupContact(pubkeyA, pubkeyB, sharedSecretAB)
        val contactCAsSeenByB = setupContact(pubkeyC, pubkeyA, sharedSecretAC) // unrelated pair, B's perspective is irrelevant here

        // A sends to B
        val messageKey = contactBAsSeenByA.sendChain.advance()
        val routingTag = RoutingTag.derive(messageKey)
        val header = Sk1Header(version = 1, ratchetMode = 1, counter = 0L)
        val rawText = Sk1Message.build(routingTag, header, "irrelevant".toByteArray())

        val parsed = Sk1Message.parse(rawText)
        requireNotNull(parsed)

        // C's local contact table entry (unrelated shared secret) must not match
        val csExpectedTag = RoutingTag.derive(contactCAsSeenByB.receiveChain.advance())

        assertEquals(false, parsed.routingTag.toList() == csExpectedTag.toList())
    }

    @Test
    fun `non-SK1 text arriving alongside real messages is ignored, not matched`() {
        assertNull(Sk1Message.parse("just a regular chat message"))
    }
}
