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
 * Cifrado, descifrado e identificación de mensajes SK1. Sin estado y sin E/S: recibe contactos y
 * estados ya cargados y devuelve el estado de ratchet siguiente, que el caller persiste en la misma
 * operación de DB.
 */
class MessageEngine(
    strategies: List<RatchetStrategy> = listOf(
        SymmetricRatchetStrategy(RatchetMode.SYMMETRIC),
        SymmetricRatchetStrategy(RatchetMode.POST_QUANTUM)
    )
) {
    private val strategyByMode: Map<RatchetMode, RatchetStrategy> = strategies.associateBy { it.mode }

    /**
     * Busca mensajes SK1 en cualquier parte de [text] y dice de quién son, primero los que se pueden leer.
     * Solo reconoce los de [version]: textos o sobres de archivo.
     */
    fun identifyAll(
        text: String,
        contacts: List<Contact>,
        version: Byte = Sk1Header.CURRENT_VERSION,
        sessionsOf: (contactId: Long) -> ContactSessions?
    ): List<IncomingMatch> = Sk1Message.findAll(text)
        .filter { it.payload.size > AeadCipher.NONCE_SIZE_BYTES }
        .map { identify(it, contacts, version, sessionsOf) }
        .sortedByDescending { it is IncomingMatch.Readable } // conserva el orden dentro de cada grupo

    /** El primero de [identifyAll]. */
    fun identify(
        text: String,
        contacts: List<Contact>,
        version: Byte = Sk1Header.CURRENT_VERSION,
        sessionsOf: (contactId: Long) -> ContactSessions?
    ): IncomingMatch = identifyAll(text, contacts, version, sessionsOf).firstOrNull() ?: IncomingMatch.NoMessage

    /**
     * Descifra el primero de [matches] que no esté alterado; null si no hay ninguno. Quien controla el chat
     * puede alterar un mensaje sin que deje de reconocerse, y no debe impedir leer los demás.
     */
    fun decryptFirst(matches: List<IncomingMatch>): Opened? {
        for (match in matches.filterIsInstance<IncomingMatch.Readable>()) {
            try {
                return Opened(match.contact, decrypt(match))
            } catch (e: AEADBadTagException) {
                // Sigue con el siguiente.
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

    /** Lanza si la autenticación AEAD falla (contenido o cabecera alterados), sin resultado parcial. */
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

    /** false mientras se espera el primer mensaje de [contact] (definitions.md §8). */
    fun canSend(contact: Contact, state: RatchetState): Boolean =
        !(contact.ratchetMode.responderWaitsForFirstMessage && state.unconfirmed)

    /** Cifra [content] para [contact] y devuelve el texto SK1 listo para insertar. Lanza si no se cumple [canSend]. */
    fun encrypt(contact: Contact, state: RatchetState, content: MessageContent): Encrypted {
        check(canSend(contact, state)) { "Falta el primer mensaje del contacto ${contact.id}" }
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
            ?: throw UnsupportedOperationException("ratchetMode=${contact.ratchetMode} sin estrategia registrada")
}

sealed interface IncomingMatch {
    /** El texto no contiene un mensaje SK1 válido. */
    data object NoMessage : IncomingMatch

    /** Hecho con una versión incompatible del formato. */
    data object UnsupportedVersion : IncomingMatch

    /** Mensaje SK1 válido, pero de ninguna conversación actual. */
    data object UnknownSender : IncomingMatch

    /** Lo cifró este dispositivo para [contact]. No se puede releer: su clave no se guarda. */
    data class Own(val contact: Contact) : IncomingMatch

    data class AlreadyRead(val contact: Contact) : IncomingMatch

    data class OutOfSync(val contact: Contact) : IncomingMatch

    /** [state]: la sesión con la que se cifró. */
    data class Readable(
        val contact: Contact, val message: Sk1Message, val position: Long, val state: RatchetState
    ) : IncomingMatch
}

class Opened(val contact: Contact, val decrypted: Decrypted)

class Decrypted(val content: MessageContent, val nextState: RatchetState)

class Encrypted(val wireText: String, val nextState: RatchetState)
