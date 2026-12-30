// core-messaging/src/test/kotlin/com/vaultboard/coremessaging/MessageEngineTest.kt

package com.vaultboard.coremessaging

import com.vaultboard.corecrypto.RatchetInit
import com.vaultboard.coredomain.model.AnsweredInvitation
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSessions
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coreformat.Sk1Header
import com.vaultboard.coreformat.Sk1Message
import com.vaultboard.coremessaging.content.FileContentCodec
import com.vaultboard.coremessaging.content.MessageContent
import com.vaultboard.coremessaging.ratchet.SymmetricRatchetStrategy
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import javax.crypto.AEADBadTagException
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MessageEngineTest {

    private val engine = MessageEngine()

    /** One side of the conversation, with its contact and its persisted state. */
    private inner class Side(val contact: Contact, var state: RatchetState) {
        fun send(text: String): String {
            val encrypted = engine.encrypt(contact, state, MessageContent.Text(text))
            state = encrypted.nextState
            return encrypted.wireText
        }

        fun identify(text: String): IncomingMatch = engine.identify(text, listOf(contact)) { state.alone() }

        fun read(text: String): String {
            val decrypted = engine.decrypt(identify(text) as IncomingMatch.Readable)
            state = decrypted.nextState
            return (decrypted.content as MessageContent.Text).value
        }
    }

    private fun RatchetState.alone() = ContactSessions(listOf(this))

    private fun conversation(mode: RatchetMode = RatchetMode.SYMMETRIC): Pair<Side, Side> {
        val secret = Random.nextBytes(32)
        val salt = Random.nextBytes(32)
        val aliceKey = Random.nextBytes(32)
        val bobKey = Random.nextBytes(32)
        fun side(id: Long, name: String, local: ByteArray, remote: ByteArray): Side {
            val keys = RatchetInit.deriveSession(secret, local, remote, salt)
            return Side(
                Contact(id = id, name = name, publicKey = remote, fingerprint = "fp-$id", ratchetMode = mode),
                RatchetState(id, keys.sendChainKey, keys.receiveChainKey, keys.sendTagKey, keys.receiveTagKey)
            )
        }
        return side(10, "bob", aliceKey, bobKey) to side(20, "alice", bobKey, aliceKey)
    }

    @Test
    fun `round trip in both directions`() {
        val (alice, bob) = conversation()
        assertEquals("hola bob", bob.read(alice.send("hola bob")))
        assertEquals("hola alice", alice.read(bob.send("hola alice")))
        assertEquals("ñ 😀", bob.read(alice.send("ñ 😀")))
    }

    @Test
    fun `own message is recognized with its recipient, at any age`() {
        val (alice, _) = conversation()
        val first = alice.send("1")
        repeat(300) { alice.send("x") }
        assertEquals(IncomingMatch.Own(alice.contact), alice.identify(first))
    }

    @Test
    fun `lost or unsent messages do not break the conversation`() {
        val (alice, bob) = conversation()
        repeat(200) { alice.send("perdido") }
        assertEquals("llega", bob.read(alice.send("llega")))
        assertEquals("sigue", bob.read(alice.send("sigue")))
    }

    @Test
    fun `messages can arrive in any order, each one readable once`() {
        val (alice, bob) = conversation()
        val sent = (0 until 60).map { "m$it" to alice.send("m$it") }
        for ((text, wire) in sent.shuffled(Random(7))) assertEquals(text, bob.read(wire))
        for ((_, wire) in sent) assertEquals(IncomingMatch.AlreadyRead(bob.contact), bob.identify(wire))
        assertTrue(bob.state.skippedKeys.isEmpty())
    }

    @Test
    fun `stored keys are limited, dropping the oldest`() {
        val (alice, bob) = conversation()
        val old = (0 until 150).map { alice.send("m$it") }
        bob.read(alice.send("último"))

        assertEquals(SymmetricRatchetStrategy.MAX_STORED_KEYS, bob.state.skippedKeys.size)
        assertEquals(IncomingMatch.AlreadyRead(bob.contact), bob.identify(old.first()))
        assertEquals("m149", bob.read(old.last()))
    }

    @Test
    fun `gap limit is reported as out of sync, never as unknown`() {
        val (alice, bob) = conversation()
        repeat(SymmetricRatchetStrategy.MAX_SKIP.toInt()) { alice.send("x") }
        val atLimit = alice.send("en el límite")
        val beyond = alice.send("pasado el límite")

        assertEquals(IncomingMatch.OutOfSync(bob.contact), bob.identify(beyond))
        assertEquals("en el límite", bob.read(atLimit))
        assertEquals("pasado el límite", bob.read(beyond))
    }

    @Test
    fun `other conversations and contacts without state are unknown`() {
        val (alice, bob) = conversation()
        val (_, stranger) = conversation()
        val wire = alice.send("x")
        assertEquals(IncomingMatch.UnknownSender, stranger.identify(wire))
        assertEquals(IncomingMatch.UnknownSender, engine.identify(wire, listOf(bob.contact)) { null })
    }

    @Test
    fun `message is found inside copied chat text`() {
        val (alice, bob) = conversation()
        assertEquals(IncomingMatch.NoMessage, bob.identify("hola, esto no está cifrado"))
        assertEquals("hola", bob.read("[22/12, 10:00] Alice: ${alice.send("hola")}\ntexto de más"))
    }

    @Test
    fun `with several messages, the first readable one wins`() {
        val (alice, bob) = conversation()
        val read = alice.send("leído")
        bob.read(read)
        val reply = bob.send("respuesta")
        val fresh = alice.send("nuevo")
        assertEquals("nuevo", bob.read("$read\n$reply\n$fresh"))
    }

    @Test
    fun `any altered part is rejected and state does not advance`() {
        val (alice, bob) = conversation()
        val original = Sk1Message.parse(alice.send("x"))!!
        val before = bob.state

        val payload = original.payload.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val badPayload = Sk1Message.build(original.routingTag, original.header, payload)
        assertThrows<AEADBadTagException> { bob.read(badPayload) }

        val badMode = Sk1Message.build(original.routingTag, original.header.copy(ratchetMode = 7), original.payload)
        assertThrows<AEADBadTagException> { bob.read(badMode) }

        val badCounter = original.header.copy(counter = original.header.counter + 1)
        assertEquals(
            IncomingMatch.UnknownSender,
            bob.identify(Sk1Message.build(original.routingTag, badCounter, original.payload))
        )
        assertTrue(before === bob.state)
    }

    @Test
    fun `an altered message does not prevent reading a genuine one next to it`() {
        val (alice, bob) = conversation()
        val original = Sk1Message.parse(alice.send("alterado"))!!
        val payload = original.payload.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        val altered = Sk1Message.build(original.routingTag, original.header, payload)
        val genuine = alice.send("auténtico")
        fun open(text: String) = engine.decryptFirst(engine.identifyAll(text, listOf(bob.contact)) { bob.state.alone() })

        assertTrue(engine.identify(altered, listOf(bob.contact)) { bob.state.alone() } is IncomingMatch.Readable)
        assertEquals(null, open(altered))
        val opened = open("$altered\n$genuine")!!
        assertEquals(MessageContent.Text("auténtico"), opened.decrypted.content)
        assertEquals(bob.contact, opened.contact)
    }

    @Test
    fun `names and types from a modified app are cut on receipt`() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeByte(0)
            write(ByteArray(32))
            writeUTF("a".repeat(6_000) + ".pdf")
            writeUTF("b".repeat(1_000))
        }
        val file = FileContentCodec.decode(bytes.toByteArray()) as MessageContent.File
        assertEquals("a".repeat(196) + ".pdf", file.name)
        assertEquals(100, file.mimeType.length)
    }

    @Test
    fun `position is not visible on the wire`() {
        val (alice, _) = conversation()
        val counters = (0 until 20).map { Sk1Message.parse(alice.send("x"))!!.header.counter }
        assertFalse(counters.zipWithNext().any { (a, b) -> b == a + 1 })
    }

    @Test
    fun `other format versions are reported as such`() {
        val (alice, bob) = conversation()
        val original = Sk1Message.parse(alice.send("x"))!!
        val v1 = original.header.copy(version = (Sk1Header.CURRENT_VERSION - 1).toByte())
        val wire = Sk1Message.build(original.routingTag, v1, original.payload)
        assertEquals(IncomingMatch.UnsupportedVersion, bob.identify(wire))
    }

    @Test
    fun `the same person with both encryption types - each message goes to its contact`() {
        val (alice, bob) = conversation()
        val (alicePq, bobPq) = conversation(RatchetMode.POST_QUANTUM)
        val standard = Contact(1, "alice", bob.contact.publicKey, "fp")
        val postQuantum = Contact(2, "alice pq", bob.contact.publicKey, "fp", RatchetMode.POST_QUANTUM)
        fun ownerOf(text: String) = engine.identify(text, listOf(standard, postQuantum)) {
            if (it == 1L) bob.state.alone() else bobPq.state.alone()
        }
        assertEquals("alice", (ownerOf(alice.send("a")) as IncomingMatch.Readable).contact.name)
        val pqMessage = alicePq.send("b")
        assertEquals("alice pq", (ownerOf(pqMessage) as IncomingMatch.Readable).contact.name)
        assertEquals("b", bobPq.read(pqMessage))
    }

    @Test
    fun `a file envelope travels like a message, with either encryption type`() {
        for (mode in RatchetMode.entries) {
            val (alice, bob) = conversation(mode)
            val key = Random.nextBytes(32)
            val longName = "a".repeat(300) + ".pdf"
            val sent = engine.encrypt(alice.contact, alice.state, MessageContent.File(key, longName, "application/pdf"))
            alice.state = sent.nextState
            val text = alice.send("después")

            val match = engine.identify(sent.wireText, listOf(bob.contact), Sk1Header.FILE_VERSION) { bob.state.alone() }
            val received = engine.decrypt(match as IncomingMatch.Readable)
            val file = received.content as MessageContent.File
            assertTrue(key.contentEquals(file.key))
            assertEquals(200, file.name.length)
            assertTrue(file.name.endsWith(".pdf"))
            assertEquals("application/pdf", file.mimeType)

            bob.state = received.nextState
            assertEquals("después", bob.read(text))
        }
    }

    @Test
    fun `files and texts are not mistaken for each other`() {
        val (alice, bob) = conversation()
        val envelope = engine.encrypt(
            alice.contact, alice.state, MessageContent.File(Random.nextBytes(32), "a.txt", "text/plain")
        ).wireText
        assertEquals(IncomingMatch.UnsupportedVersion, bob.identify(envelope))
        assertEquals(
            IncomingMatch.UnsupportedVersion,
            engine.identify(alice.send("hola"), listOf(bob.contact), Sk1Header.FILE_VERSION) { bob.state.alone() }
        )
    }

    /** The same side, as if its session had been born from answering an invitation. */
    private fun Side.asResponder() = Side(
        contact,
        with(state) {
            RatchetState(
                contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive,
                answered = AnsweredInvitation(byteArrayOf(1), byteArrayOf(2))
            )
        }
    )

    @Test
    fun `a post-quantum responder cannot send until the first message arrives`() {
        val (alice, bob) = conversation(RatchetMode.POST_QUANTUM).let { it.first to it.second.asResponder() }
        val file = MessageContent.File(Random.nextBytes(32), "a.txt", "text/plain")
        assertFalse(engine.canSend(bob.contact, bob.state))
        assertThrows<IllegalStateException> { bob.send("hola") }
        assertThrows<IllegalStateException> { engine.encrypt(bob.contact, bob.state, file) }

        assertTrue(engine.canSend(alice.contact, alice.state))
        alice.send("perdido")
        assertEquals("hola bob", bob.read(alice.send("hola bob")))
        assertEquals("hola alice", alice.read(bob.send("hola alice")))
    }

    @Test
    fun `a file envelope as first message also lets the responder send`() {
        val (alice, bob) = conversation(RatchetMode.POST_QUANTUM).let { it.first to it.second.asResponder() }
        val envelope = engine.encrypt(
            alice.contact, alice.state, MessageContent.File(Random.nextBytes(32), "a.txt", "text/plain")
        ).wireText
        val match = engine.identify(envelope, listOf(bob.contact), Sk1Header.FILE_VERSION) { bob.state.alone() }
        bob.state = engine.decrypt(match as IncomingMatch.Readable).nextState
        assertTrue(engine.canSend(bob.contact, bob.state))
    }

    @Test
    fun `a standard responder can send at once`() {
        val (alice, bob) = conversation().let { it.first to it.second.asResponder() }
        assertEquals("hola", alice.read(bob.send("hola")))
    }
}
