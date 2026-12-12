// core-messaging/src/test/kotlin/com/securekeyboard/coremessaging/MessageEngineTest.kt

package com.securekeyboard.coremessaging

import com.securekeyboard.corecrypto.AeadCipher
import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.corecrypto.SymmetricRatchet
import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.RatchetMode
import com.securekeyboard.coredomain.model.RatchetState
import com.securekeyboard.coreformat.Sk1Header
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.coremessaging.content.MessageContent
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MessageEngineTest {

    private val engine = MessageEngine()

    private val chainAtoB = ByteArray(32) { 1 }
    private val chainBtoA = ByteArray(32) { 2 }

    // Vista de Alice: su contacto "bob" y el estado de sus cadenas.
    private val bobAsSeenByAlice = contact(id = 10, name = "bob", keyByte = 0xB)
    private val aliceState = RatchetState(contactId = 10, chainKeySend = chainAtoB, chainKeyReceive = chainBtoA)

    // Vista de Bob: cadenas espejadas.
    private val aliceAsSeenByBob = contact(id = 20, name = "alice", keyByte = 0xA)
    private val bobState = RatchetState(contactId = 20, chainKeySend = chainBtoA, chainKeyReceive = chainAtoB)

    private fun contact(id: Long, name: String, keyByte: Int) =
        Contact(id = id, name = name, publicKey = ByteArray(32) { keyByte.toByte() }, fingerprint = "fp-$id")

    @Test
    fun `texto sin SK1 retorna NoMessage`() {
        val match = engine.identify("hola, esto no está cifrado", listOf(aliceAsSeenByBob)) { bobState }
        assertEquals(IncomingMatch.NoMessage, match)
    }

    @Test
    fun `cifrar, identificar y descifrar ida y vuelta`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("hola bob"))

        val match = engine.identify(sent.wireText, listOf(aliceAsSeenByBob)) { bobState }
        assertInstanceOf(IncomingMatch.Matched::class.java, match)
        match as IncomingMatch.Matched
        assertEquals(aliceAsSeenByBob, match.contact)

        val received = engine.decrypt(match.contact, bobState, match.message)
        assertEquals(MessageContent.Text("hola bob"), received.content)
    }

    @Test
    fun `cada paso avanza la cadena correspondiente y su contador`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("x"))
        assertEquals(1, sent.nextState.counterSend)
        assertEquals(0, sent.nextState.counterReceive)
        assertFalse(sent.nextState.chainKeySend.contentEquals(aliceState.chainKeySend))
        assertArrayEquals(aliceState.chainKeyReceive, sent.nextState.chainKeyReceive)

        val message = Sk1Message.parse(sent.wireText)!!
        assertEquals(0, message.header.counter)

        val received = engine.decrypt(aliceAsSeenByBob, bobState, message)
        assertEquals(1, received.nextState.counterReceive)
        // Tras el paso, ambas puntas quedan sincronizadas.
        assertArrayEquals(sent.nextState.chainKeySend, received.nextState.chainKeyReceive)
    }

    @Test
    fun `segundo mensaje solo matchea con el estado ya avanzado`() {
        val first = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("1"))
        val second = engine.encrypt(bobAsSeenByAlice, first.nextState, MessageContent.Text("2"))

        val stale = engine.identify(second.wireText, listOf(aliceAsSeenByBob)) { bobState }
        assertInstanceOf(IncomingMatch.UnknownSender::class.java, stale)

        val bobAfterFirst = engine.decrypt(
            aliceAsSeenByBob, bobState, Sk1Message.parse(first.wireText)!!
        ).nextState
        val fresh = engine.identify(second.wireText, listOf(aliceAsSeenByBob)) { bobAfterFirst }
        assertInstanceOf(IncomingMatch.Matched::class.java, fresh)
    }

    @Test
    fun `tag valido de remitente desconocido retorna UnknownSender`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("x"))
        val otherState = RatchetState(contactId = 20, chainKeySend = chainBtoA, chainKeyReceive = ByteArray(32) { 9 })

        val match = engine.identify(sent.wireText, listOf(aliceAsSeenByBob)) { otherState }
        assertInstanceOf(IncomingMatch.UnknownSender::class.java, match)
    }

    @Test
    fun `contacto sin estado de ratchet nunca matchea`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("x"))
        val match = engine.identify(sent.wireText, listOf(aliceAsSeenByBob)) { null }
        assertInstanceOf(IncomingMatch.UnknownSender::class.java, match)
    }

    @Test
    fun `se toma la primera linea no vacia del texto`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("x"))
        val match = engine.identify("\n\n${sent.wireText}\ntexto pegado de más", listOf(aliceAsSeenByBob)) { bobState }
        assertInstanceOf(IncomingMatch.Matched::class.java, match)
    }

    @Test
    fun `payload manipulado falla la autenticacion`() {
        val sent = engine.encrypt(bobAsSeenByAlice, aliceState, MessageContent.Text("x"))
        val original = Sk1Message.parse(sent.wireText)!!
        val tampered = original.payload.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val message = Sk1Message.parse(Sk1Message.build(original.routingTag, original.header, tampered))!!

        assertThrows<Exception> { engine.decrypt(aliceAsSeenByBob, bobState, message) }
    }

    /**
     * Compatibilidad: un mensaje armado exactamente como lo hacía el CryptoPanelController anterior
     * al refactor debe seguir descifrándose igual (sin cambios en el formato SK1 ni en el plaintext).
     */
    @Test
    fun `descifra mensajes con el formato previo al refactor`() {
        val ratchet = SymmetricRatchet(chainAtoB)
        val tag = RoutingTag.derive(ratchet.currentChainKey())
        val messageKey = ratchet.advance()
        val encrypted = AeadCipher.encrypt(messageKey, "legacy".toByteArray(Charsets.UTF_8))
        val header = Sk1Header(
            version = Sk1Header.CURRENT_VERSION,
            ratchetMode = RatchetMode.SYMMETRIC.code.toByte(),
            counter = 0L
        )
        val wire = Sk1Message.build(tag, header, encrypted.nonce + encrypted.ciphertext)

        val match = engine.identify(wire, listOf(aliceAsSeenByBob)) { bobState }
        assertTrue(match is IncomingMatch.Matched)
        val received = engine.decrypt(aliceAsSeenByBob, bobState, (match as IncomingMatch.Matched).message)
        assertEquals(MessageContent.Text("legacy"), received.content)
        assertArrayEquals(ratchet.currentChainKey(), received.nextState.chainKeyReceive)
    }
}
