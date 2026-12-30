package com.vaultboard.feature.contacts.handshake

import com.vaultboard.corecrypto.IdentityGenerator
import com.vaultboard.corecrypto.KeyEncapsulation
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSessions
import com.vaultboard.coredomain.model.InvitationPeriod
import com.vaultboard.coredomain.model.InvitationSummary
import com.vaultboard.coredomain.model.InvitationValidity
import com.vaultboard.coredomain.model.PendingInvitation
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.model.saveReceived
import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.InvitationRepository
import com.vaultboard.coredomain.repository.RatchetStateRepository
import com.vaultboard.coredomain.repository.SettingsRepository
import com.vaultboard.coredomain.repository.VaultRepository
import com.vaultboard.coreformat.QrDecodeException
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.coremessaging.MessageEngine
import com.vaultboard.coremessaging.content.MessageContent
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ana invites and Luis answers, each with their own data. The codes travel as bytes, just like in a QR. */
class QrHandshakeTest {

    private var clock = 1_798_000_000_000L
    private val minute = 60_000L

    private inner class Phone {
        private val keys = IdentityGenerator.generateIdentity()
        val db = FakeDb(StoredIdentity(keys.publicKey, ByteArray(0), ByteArray(0), ByteArray(0)))
        private val handshake = QrHandshake(
            object : IdentityKeyAccess {
                override suspend fun <T> withPrivateKey(
                    stored: StoredIdentity, passphrase: String, block: (ByteArray) -> T
                ): T = block(keys.privateKey.copyOf())
            },
            now = { clock }
        )

        suspend fun invite(mode: RatchetMode, validity: InvitationValidity = InvitationValidity.DEFAULT): ByteArray =
            QrPayload.encode(handshake.invite(db, mode, validity))

        suspend fun inspect(code: ByteArray) = handshake.inspect(db, QrPayload.decode(code))
        suspend fun scan(code: ByteArray, name: String = "X") =
            handshake.complete(db, name, QrPayload.decode(code), "")

        suspend fun reply(code: ByteArray): ByteArray =
            QrPayload.encode((scan(code) as HandshakeResult.Completed).response!!)

        /** The newest one. */
        fun session(): RatchetState = db.sessions.values.last()

        fun renewing() = db.sessions.size > 1

        suspend fun canWrite() = with(db) { engine.canSend(people.values.single(), sessionsOf().sending) }

        suspend fun write(text: String): String = with(db) {
            val sent = engine.encrypt(people.values.single(), sessionsOf().sending, MessageContent.Text(text))
            ratchetStates.save(sent.nextState)
            sent.wireText
        }

        /** null if it cannot be read. */
        suspend fun read(wire: String): String? = with(db) {
            val matches = engine.identifyAll(wire, contacts.getAll(), sessionsOf = ratchetStates.getAll()::get)
            val opened = engine.decryptFirst(matches) ?: return null
            ratchetStates.saveReceived(opened.decrypted.nextState)
            (opened.decrypted.content as MessageContent.Text).value
        }

        private suspend fun sessionsOf() = db.ratchetStates.getByContactId(db.people.keys.single())!!
    }

    private val engine = MessageEngine()
    private val ana = Phone()
    private val luis = Phone()
    private val modes = listOf(RatchetMode.SYMMETRIC, RatchetMode.POST_QUANTUM)

    private fun rejected(result: HandshakeResult) = (result as HandshakeResult.Rejected).reason
    private fun rejected(code: ScannedCode) = (code as ScannedCode.Rejected).reason

    private fun assertSameSession(a: RatchetState, b: RatchetState) {
        assertArrayEquals(a.chainKeySend, b.chainKeyReceive)
        assertArrayEquals(a.chainKeyReceive, b.chainKeySend)
        assertArrayEquals(a.tagKeySend, b.tagKeyReceive)
        assertArrayEquals(a.tagKeyReceive, b.tagKeySend)
    }

    private fun ByteArray.changed(index: Int) = copyOf().also { it[index] = (it[index] + 1).toByte() }

    private fun forEachMode(block: suspend (RatchetMode, Phone, Phone) -> Unit) =
        modes.forEach { mode -> runBlocking<Unit> { block(mode, Phone(), Phone()) } }

    @Test
    fun wholeExchange_givesBothTheSameSession_andConsumesTheInvitation() = forEachMode { mode, ana, luis ->
        val reply = luis.reply(ana.invite(mode))
        assertTrue(ana.inspect(reply) is ScannedCode.Usable)
        assertTrue(ana.scan(reply) is HandshakeResult.Completed)

        assertSameSession(ana.session(), luis.session())
        assertEquals(mode, ana.db.people.values.single().ratchetMode)
        assertEquals(mode, luis.db.people.values.single().ratchetMode)
        assertTrue(ana.db.pending.isEmpty())
    }

    /** F1: an old response does not bring back an earlier session, not even after deleting the contact. */
    @Test
    fun usedReply_isRejected_andKeepsTheCurrentSession() = forEachMode { mode, ana, luis ->
        val oldReply = luis.reply(ana.invite(mode))
        ana.scan(oldReply)
        ana.scan(luis.reply(ana.invite(mode)))
        val current = ana.session()

        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.inspect(oldReply)))
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(oldReply)))
        assertArrayEquals(current.chainKeySend, ana.session().chainKeySend)
        ana.db.people.clear()
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(oldReply)))
    }

    @Test
    fun oneInvitation_servesOnlyTheFirstPerson() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        val replies = listOf(luis.reply(invitation), Phone().reply(invitation))
        assertTrue(ana.scan(replies[0], "Luis") is HandshakeResult.Completed)
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(replies[1], "Marta")))
        assertEquals(1, ana.db.people.size)
    }

    @Test
    fun severalInvitations_areIndependent() = forEachMode { mode, ana, luis ->
        val marta = Phone()
        val toLuis = ana.invite(mode)
        val toMarta = ana.invite(mode)
        ana.scan(marta.reply(toMarta), "Marta")
        assertEquals(1, ana.db.pending.size)
        ana.scan(luis.reply(toLuis), "Luis")
        assertEquals(setOf("Luis", "Marta"), ana.db.people.values.map { it.name }.toSet())
    }

    @Test
    fun cancelledInvitation_cannotBeAnswered() = forEachMode { mode, ana, luis ->
        val reply = luis.reply(ana.invite(mode))
        ana.db.pending.clear()
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(reply)))
        assertTrue(ana.db.people.isEmpty())
    }

    @Test
    fun replyToSomeoneElse_isRejected() = forEachMode { mode, ana, luis ->
        val reply = luis.reply(ana.invite(mode))
        val other = Phone().also { it.invite(mode) }
        assertEquals(CodeRejection.NOT_PENDING, rejected(other.scan(reply)))
    }

    @Test
    fun eachInvitation_expiresAfterItsOwnDuration() = forEachMode { mode, ana, luis ->
        val start = clock
        val invitation = ana.invite(mode, InvitationValidity.MINUTES_15)
        val reply = luis.reply(invitation)
        val longReply = Phone().reply(ana.invite(mode, InvitationValidity.DAYS_7))

        clock = start + 15 * minute
        assertEquals(CodeRejection.EXPIRED, rejected(ana.scan(reply)))
        // The responder allows a 5-minute difference between the clocks.
        assertTrue(Phone().inspect(invitation) is ScannedCode.Usable)
        clock = start + 20 * minute
        assertEquals(CodeRejection.EXPIRED, rejected(Phone().inspect(invitation)))
        assertEquals(CodeRejection.EXPIRED, rejected(Phone().scan(invitation)))

        ana.invite(mode) // creating another one deletes the expired one, not the 7-day one
        assertEquals(2, ana.db.pending.size)
        clock = start + InvitationValidity.DAYS_7.millis - 1
        assertTrue(ana.scan(longReply) is HandshakeResult.Completed)
        clock = start
    }

    @Test
    fun invitationFromTheFuture_asksToCheckTheClock() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        clock -= 6 * minute
        assertEquals(CodeRejection.CLOCK_MISMATCH, rejected(luis.inspect(invitation)))
        clock += 6 * minute
    }

    /**
     * F6, F10, F12 and F26: each part of the invitation is changed. If Luis can still answer, Ana cannot find
     * which invitation it corresponds to. Hers is still valid.
     */
    @Test
    fun alteredInvitation_neverCompletes() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        // key, ephemeral key, date, duration and ML-KEM key
        val positions = listOf(10, 40, 70, 74) + if (mode == RatchetMode.POST_QUANTUM) listOf(80, 1000) else emptyList()
        for (position in positions) {
            val result = Phone().scan(invitation.changed(position))
            if (result is HandshakeResult.Completed) {
                assertEquals("$mode $position", CodeRejection.NOT_PENDING, rejected(ana.scan(QrPayload.encode(result.response!!))))
            }
        }
        assertTrue(ana.scan(luis.reply(invitation)) is HandshakeResult.Completed)
    }

    /** The attacker also fixes the reference to the invitation, which is public. */
    @Test
    fun alteredInvitation_withItsReferenceFixed_failsTheSeal() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        val original = QrPayload.decode(luis.reply(invitation)) as QrPayload.Response
        val victim = Phone()
        val reply = QrPayload.decode(victim.reply(invitation.changed(74))) as QrPayload.Response
        val fixed = QrPayload.Response(
            reply.publicKey, original.invitationId, reply.ephemeralKey, reply.kemCiphertext, reply.seal
        )
        assertEquals(CodeRejection.ALTERED, rejected(ana.scan(QrPayload.encode(fixed))))
        assertEquals(1, ana.db.pending.size)
    }

    /** The responder cannot notice it: their session stays unconfirmed, and the inviter rejects the response. */
    @Test
    fun swappedKemKey_leavesTheResponderUnconfirmed() = runBlocking<Unit> {
        val invitation = QrPayload.decode(ana.invite(RatchetMode.POST_QUANTUM)) as QrPayload.Init
        val swapped = with(invitation) {
            QrPayload.Init(
                publicKey, ephemeralKey, createdAt, validitySeconds, KeyEncapsulation.generateKeyPair().publicKey
            )
        }
        val reply = luis.reply(QrPayload.encode(swapped))
        assertTrue(luis.session().unconfirmed)
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(reply)))
        assertTrue(ana.db.sessions.isEmpty())
    }

    @Test
    fun onlyTheResponder_startsUnconfirmed() = forEachMode { mode, ana, luis ->
        ana.scan(luis.reply(ana.invite(mode)))
        assertTrue(luis.session().unconfirmed)
        assertFalse(ana.session().unconfirmed)
    }

    @Test
    fun downgradeToStandard_isRejected() = runBlocking<Unit> {
        val invitation = QrPayload.decode(ana.invite(RatchetMode.POST_QUANTUM)) as QrPayload.Init
        val downgraded = with(invitation) { QrPayload.Init(publicKey, ephemeralKey, createdAt, validitySeconds) }
        val reply = QrPayload.decode(luis.reply(QrPayload.encode(downgraded))) as QrPayload.Response
        assertEquals(CodeRejection.NOT_PENDING, rejected(ana.scan(QrPayload.encode(reply))))
        val fixed = QrPayload.Response(
            reply.publicKey, ana.db.pending.values.single().code, reply.ephemeralKey, null, reply.seal
        )
        assertEquals(CodeRejection.ALTERED, rejected(ana.inspect(QrPayload.encode(fixed))))
        assertTrue(ana.db.people.isEmpty())
    }

    @Test
    fun alteredReply_isRejected_withoutUsingUpTheInvitation() = forEachMode { mode, ana, luis ->
        val reply = luis.reply(ana.invite(mode))
        // key, ephemeral key, ML-KEM ciphertext and seal
        for (position in listOf(10, 60, reply.size - 20, reply.size - 1)) {
            assertEquals("$mode $position", CodeRejection.ALTERED, rejected(ana.scan(reply.changed(position))))
        }
        assertTrue(ana.db.people.isEmpty())
        assertTrue(ana.db.sessions.isEmpty())
        assertTrue(ana.scan(reply) is HandshakeResult.Completed)
        assertSameSession(ana.session(), luis.session())
    }

    @Test
    fun weakKeys_areRejected() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        assertEquals(CodeRejection.ALTERED, rejected(luis.scan(invitation.copyOf().also { it.fill(0, 35, 67) })))
        assertTrue(luis.db.people.isEmpty())
        val reply = luis.reply(invitation)
        assertEquals(CodeRejection.ALTERED, rejected(ana.scan(reply.copyOf().also { it.fill(0, 51, 83) })))
    }

    @Test
    fun sameInvitationAgain_givesTheSameReply_withoutTouchingTheSession() = forEachMode { mode, ana, luis ->
        val invitation = ana.invite(mode)
        val first = luis.reply(invitation)
        val session = luis.session()
        assertArrayEquals(first, luis.reply(invitation))
        assertArrayEquals(session.chainKeySend, luis.session().chainKeySend)
        assertEquals(1, luis.db.people.size)
    }

    @Test
    fun renewing_keepsTheContactVerified_withNewKeys() = forEachMode { mode, ana, luis ->
        ana.scan(luis.reply(ana.invite(mode)))
        val id = ana.db.people.keys.single()
        ana.db.contacts.setVerified(id, true)
        val before = ana.session()

        val reply = luis.reply(ana.invite(mode))
        assertEquals("X", (ana.inspect(reply) as ScannedCode.Usable).existingName)
        ana.scan(reply, "Luis")
        val contact = ana.db.people.values.single()
        assertEquals("Luis", contact.name)
        assertTrue(contact.verified)
        assertFalse(before.chainKeySend.contentEquals(ana.session().chainKeySend))
        assertSameSession(ana.session(), luis.session())
    }

    /** Ana and Luis are already writing to each other. */
    private suspend fun connect(mode: RatchetMode, ana: Phone, luis: Phone) {
        ana.scan(luis.reply(ana.invite(mode)))
        assertEquals("1", luis.read(ana.write("1")))
        assertEquals("2", ana.read(luis.write("2")))
        assertFalse(ana.renewing() || luis.renewing())
    }

    /** F1: anyone who has Ana's public key can make an invitation in her name. */
    @Test
    fun forgedInvitation_doesNotCutTheConversation() = forEachMode { mode, ana, luis ->
        connect(mode, ana, luis)
        val real = QrPayload.decode(ana.invite(mode)) as QrPayload.Init
        repeat(3) {
            val forged = QrPayload.Init(
                real.publicKey, IdentityGenerator.generateIdentity().publicKey, real.createdAt, real.validitySeconds,
                real.kemPublicKey?.let { KeyEncapsulation.generateKeyPair().publicKey }
            )
            assertTrue((luis.scan(QrPayload.encode(forged)) as HandshakeResult.Completed).renewing)
            assertEquals(2, luis.db.sessions.size)
            assertEquals("a Luis", luis.read(ana.write("a Luis")))
            assertEquals("a Ana", ana.read(luis.write("a Ana")))
        }
    }

    @Test
    fun replyNeverScanned_keepsTheConversation() = forEachMode { mode, ana, luis ->
        connect(mode, ana, luis)
        luis.reply(ana.invite(mode))
        assertTrue(luis.canWrite())
        assertEquals("a Ana", ana.read(luis.write("a Ana")))
        assertEquals("a Luis", luis.read(ana.write("a Luis")))
    }

    @Test
    fun renewal_neverLosesMessages_andEndsWithOneSession() = forEachMode { mode, ana, luis ->
        connect(mode, ana, luis)
        val inFlight = ana.write("en camino")
        val reply = luis.reply(ana.invite(mode))
        ana.scan(reply)
        assertTrue(ana.renewing() && luis.renewing())

        // Crossed: Luis still writes with the previous one and Ana already with the new one.
        val fromLuis = luis.write("con la anterior")
        val fromAna = ana.write("con la nueva")
        assertEquals("con la anterior", ana.read(fromLuis))
        assertEquals("en camino", luis.read(inFlight))
        assertTrue(ana.renewing() && luis.renewing())

        assertEquals("con la nueva", luis.read(fromAna))
        assertFalse(luis.renewing())
        assertEquals("ya con la nueva", ana.read(luis.write("ya con la nueva")))
        assertFalse(ana.renewing())
        assertSameSession(ana.session(), luis.session())
    }

    /** With nothing confirmed to keep, the last response replaces the previous one. */
    @Test
    fun answeringAgain_beforeTheFirstMessage_usesTheLastAnswer() = forEachMode { mode, ana, luis ->
        luis.reply(ana.invite(mode))
        ana.scan(luis.reply(ana.invite(mode)))
        assertFalse(luis.renewing())
        assertEquals(mode == RatchetMode.SYMMETRIC, luis.canWrite())
        assertEquals("1", luis.read(ana.write("1")))
        assertEquals("2", ana.read(luis.write("2")))
    }

    @Test
    fun anotherType_isAnAdditionalContact_withItsOwnName() = runBlocking<Unit> {
        ana.scan(luis.reply(ana.invite(RatchetMode.SYMMETRIC)), "Luis")
        val invitation = ana.invite(RatchetMode.POST_QUANTUM)
        assertNotNull((luis.inspect(invitation) as ScannedCode.Usable).otherContact)
        assertTrue(luis.scan(invitation, "x") is HandshakeResult.NameTaken)
        val reply = QrPayload.encode((luis.scan(invitation, "Ana PQ") as HandshakeResult.Completed).response!!)
        assertTrue(ana.scan(reply, "luis") is HandshakeResult.NameTaken)
        assertEquals(1, ana.db.pending.size) // correcting the name does not use up the invitation
        ana.scan(reply, "Luis PQ")
        assertEquals(2, ana.db.people.size)
    }

    @Test
    fun ownCode_isRejected() = forEachMode { mode, ana, _ ->
        assertEquals(CodeRejection.OWN_CODE, rejected(ana.inspect(ana.invite(mode))))
    }

    @Test
    fun modeByteAlone_cannotBeChanged() = runBlocking<Unit> {
        val invitation = ana.invite(RatchetMode.POST_QUANTUM).also { it[2] = 0 }
        assertNull(try { QrPayload.decode(invitation) } catch (e: QrDecodeException) { null })
    }
}

/** In-memory DB. It copies what is saved and what is read, like the real one: the code zeroizes its keys. */
private class FakeDb(own: StoredIdentity) : SecureTransaction {
    val people = linkedMapOf<Long, Contact>()
    val sessions = sortedMapOf<Long, RatchetState>()
    val pending = linkedMapOf<Long, PendingInvitation>()
    private var nextId = 1L

    override val vault: VaultRepository get() = error("not used")

    override val identity = object : IdentityRepository {
        override suspend fun get() = own
        override suspend fun save(identity: StoredIdentity) = error("not used")
    }

    override val settings = object : SettingsRepository {
        override suspend fun getSecurityLevel() = SecurityLevel.LOW
        override suspend fun setSecurityLevel(level: SecurityLevel) = error("not used")
    }

    override val contacts = object : ContactRepository {
        private fun change(id: Long, name: String? = null, verified: Boolean? = null) {
            val old = people.getValue(id)
            people[id] = Contact(id, name ?: old.name, old.publicKey, old.fingerprint, old.ratchetMode, verified ?: old.verified)
        }
        override suspend fun insert(contact: Contact): Long {
            val id = nextId++
            people[id] = with(contact) { Contact(id, name, publicKey, fingerprint, ratchetMode, verified) }
            return id
        }
        override suspend fun update(contact: Contact) = error("not used")
        override suspend fun rename(contactId: Long, name: String) = change(contactId, name = name)
        override suspend fun setVerified(contactId: Long, verified: Boolean) = change(contactId, verified = verified)
        override suspend fun deleteById(contactId: Long) = error("not used")
        override suspend fun getById(contactId: Long) = people[contactId]
        override suspend fun getAll() = people.values.toList()
        override suspend fun getAllSummaries() = people.values.map { it.summary() }
    }

    override val ratchetStates = object : RatchetStateRepository {
        override suspend fun save(state: RatchetState) {
            val id = if (state.id == 0L) nextId++ else state.id
            sessions[id] = with(state) {
                RatchetState(
                    contactId, chainKeySend, chainKeyReceive, tagKeySend, tagKeyReceive, counterSend, counterReceive,
                    skippedKeys, answered, id
                )
            }
        }
        override suspend fun getByContactId(contactId: Long) = getAll()[contactId]
        override suspend fun getAll() =
            sessions.values.groupBy { it.contactId }.mapValues { (_, all) -> ContactSessions(all.sortedBy { it.id }) }
        override suspend fun delete(sessionId: Long) { sessions.remove(sessionId) }
    }

    override val invitations = object : InvitationRepository {
        private fun PendingInvitation.copied(id: Long) = PendingInvitation(
            id, code.copyOf(), ratchetMode, InvitationPeriod(period.createdAt, period.expiresAt), payload.copyOf(),
            ephemeralPrivateKey.copyOf(), kemPrivateKey?.copyOf()
        )
        override suspend fun insert(invitation: PendingInvitation): Long =
            nextId++.also { pending[it] = invitation.copied(it) }
        override suspend fun getById(id: Long) = pending[id]?.copied(id)
        override suspend fun getByCode(code: ByteArray) =
            pending.values.firstOrNull { it.code.contentEquals(code) }?.let { it.copied(it.id) }
        override suspend fun getAllSummaries() = pending.values.map { InvitationSummary(it.id, it.ratchetMode, it.period) }
        override suspend fun deleteById(id: Long) { pending.remove(id) }
        override suspend fun deleteExpired(now: Long) { pending.values.removeAll { it.period.expiresAt <= now } }
    }
}
