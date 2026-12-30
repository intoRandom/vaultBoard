// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/MessageEngine.kt

package com.vaultboard.coremessaging

import com.vaultboard.corecrypto.AeadCipher
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSessions
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coreformat.Sk1Header
import com.vaultboard.coreformat.Sk1Message
import com.vaultboard.coremessaging.content.MessageContent
import com.vaultboard.coremessaging.content.MessageContentCodec
import com.vaultboard.coremessaging.ratchet.Located
import com.vaultboard.coremessaging.ratchet.RatchetStrategy
import com.vaultboard.coremessaging.ratchet.SymmetricRatchetStrategy
import javax.crypto.AEADBadTagException

/**
 * Encryption, decryption and identification of SK1 messages. No state and no I/O: it receives contacts
 * and states already loaded and returns the next ratchet state, which the caller persists in the same
 * DB operation.
 */
class MessageEngine(
    strategies: List<RatchetStrategy> = listOf(
        SymmetricRatchetStrategy(RatchetMode.SYMMETRIC),
        SymmetricRatchetStrategy(RatchetMode.POST_QUANTUM)
    )
) {
    private val strategyByMode: Map<RatchetMode, RatchetStrategy> = strategies.associateBy { it.mode }

    /**
     * Finds SK1 messages anywhere in [text] and tells whose they are, readable ones first.
     * Only recognizes those of [version]: texts or file envelopes.
     */
    fun identifyAll(
        text: String,
        contacts: List<Contact>,
        version: Byte = Sk1Header.CURRENT_VERSION,
        sessionsOf: (contactId: Long) -> ContactSessions?
    ): List<IncomingMatch> = Sk1Message.findAll(text)
        .filter { it.payload.size > AeadCipher.NONCE_SIZE_BYTES }
        .map { identify(it, contacts, version, sessionsOf) }
        .sortedByDescending { it is IncomingMatch.Readable } // keeps the order within each group

    /** The first of [identifyAll]. */
    fun identify(
        text: String,
        contacts: List<Contact>,
        version: Byte = Sk1Header.CURRENT_VERSION,
        sessionsOf: (contactId: Long) -> ContactSessions?
    ): IncomingMatch = identifyAll(text, contacts, version, sessionsOf).firstOrNull() ?: IncomingMatch.NoMessage

    /**
     * Decrypts the first of [matches] that is not altered; null if there is none. Whoever controls the chat
     * can alter a message while it is still recognized, and that must not prevent reading the others.
     */
    fun decryptFirst(matches: List<IncomingMatch>): Opened? {
        for (match in matches.filterIsInstance<IncomingMatch.Readable>()) {
            try {
                return Opened(match.contact, decrypt(match))
            } catch (e: AEADBadTagException) {
                // Continues with the next one.
            }
        }
        return null
    }

    private fun identify(
        message: Sk1Message,
        contacts: List<Contact>,
        version: Byte,
        sessionsOf: (contactId: Long) -> ContactSessions?
    ): IncomingMatch {
        if (message.header.version != version) return IncomingMatch.UnsupportedVersion

        for (contact in contacts) {
            val strategy = strategyByMode[contact.ratchetMode] ?: continue
            for (state in sessionsOf(contact.id)?.all.orEmpty()) {
                val located = strategy.locate(state, message.routingTag, message.nonce(), message.header.counter)
                    ?: continue
                return when (located) {
                    is Located.Readable -> IncomingMatch.Readable(contact, message, located.position, state)
                    is Located.Own -> IncomingMatch.Own(contact)
                    is Located.AlreadyRead -> IncomingMatch.AlreadyRead(contact)
                    is Located.OutOfSync -> IncomingMatch.OutOfSync(contact)
                }
            }
        }
        return IncomingMatch.UnknownSender
    }

    /** Throws if AEAD authentication fails (altered content or header), with no partial result. */
    fun decrypt(match: IncomingMatch.Readable): Decrypted {
        val step = strategyFor(match.contact).receiveStep(match.state, match.position)
        val message = match.message
        val codec = requireNotNull(MessageContentCodec.forVersion(message.header.version))
        val ciphertext = message.payload.copyOfRange(AeadCipher.NONCE_SIZE_BYTES, message.payload.size)
        try {
            val plaintext = AeadCipher.decrypt(
                step.messageKey, message.nonce(), ciphertext, associatedData(message.routingTag, message.header)
            )
            try {
                return Decrypted(codec.decode(plaintext), step.nextState)
            } finally {
                plaintext.fill(0)
            }
        } finally {
            step.messageKey.fill(0)
        }
    }

    /** false while waiting for the first message from [contact] (definitions.md §8). */
    fun canSend(contact: Contact, state: RatchetState): Boolean =
        !(contact.ratchetMode.responderWaitsForFirstMessage && state.unconfirmed)

    /** Encrypts [content] for [contact] and returns the SK1 text ready to insert. Throws if [canSend] is not met. */
    fun encrypt(contact: Contact, state: RatchetState, content: MessageContent): Encrypted {
        check(canSend(contact, state)) { "The first message from contact ${contact.id} is missing" }
        val nonce = AeadCipher.newNonce()
        val version = MessageContentCodec.versionOf(content)
        val step = strategyFor(contact).sendStep(state, nonce)
        val plaintext = requireNotNull(MessageContentCodec.forVersion(version)).encode(content)
        try {
            val header = Sk1Header(
                version = version,
                ratchetMode = contact.ratchetMode.code.toByte(),
                counter = step.maskedCounter
            )
            val encrypted = AeadCipher.encrypt(step.messageKey, plaintext, associatedData(step.tag, header), nonce)
            val wireText = Sk1Message.build(step.tag, header, nonce + encrypted.ciphertext)
            return Encrypted(wireText, step.nextState)
        } finally {
            plaintext.fill(0)
            step.messageKey.fill(0)
        }
    }

    private fun associatedData(tag: ByteArray, header: Sk1Header): ByteArray = tag + header.encode()

    private fun Sk1Message.nonce(): ByteArray = payload.copyOf(AeadCipher.NONCE_SIZE_BYTES)

    private fun strategyFor(contact: Contact): RatchetStrategy =
        strategyByMode[contact.ratchetMode]
            ?: throw UnsupportedOperationException("ratchetMode=${contact.ratchetMode} has no registered strategy")
}

sealed interface IncomingMatch {
    /** The text does not contain a valid SK1 message. */
    data object NoMessage : IncomingMatch

    /** Made with an incompatible version of the format. */
    data object UnsupportedVersion : IncomingMatch

    /** Valid SK1 message, but from no current conversation. */
    data object UnknownSender : IncomingMatch

    /** Encrypted by this device for [contact]. It cannot be read again: its key is not kept. */
    data class Own(val contact: Contact) : IncomingMatch

    data class AlreadyRead(val contact: Contact) : IncomingMatch

    data class OutOfSync(val contact: Contact) : IncomingMatch

    /** [state]: the session it was encrypted with. */
    data class Readable(
        val contact: Contact, val message: Sk1Message, val position: Long, val state: RatchetState
    ) : IncomingMatch
}

class Opened(val contact: Contact, val decrypted: Decrypted)

class Decrypted(val content: MessageContent, val nextState: RatchetState)

class Encrypted(val wireText: String, val nextState: RatchetState)
