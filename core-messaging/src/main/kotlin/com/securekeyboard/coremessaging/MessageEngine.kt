// core-messaging/src/main/kotlin/com/securekeyboard/coremessaging/MessageEngine.kt

package com.securekeyboard.coremessaging

import com.securekeyboard.corecrypto.AeadCipher
import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.RatchetMode
import com.securekeyboard.coredomain.model.RatchetState
import com.securekeyboard.coreformat.Sk1Header
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.coremessaging.content.MessageContent
import com.securekeyboard.coremessaging.content.MessageContentCodec
import com.securekeyboard.coremessaging.content.TextContentCodecV1
import com.securekeyboard.coremessaging.ratchet.RatchetStrategy
import com.securekeyboard.coremessaging.ratchet.SymmetricRatchetStrategy

/**
 * Cifrado, descifrado e identificación de remitente de mensajes SK1. Sin estado y sin E/S:
 * recibe contactos y estados ya cargados y devuelve el estado de ratchet siguiente, que el
 * caller persiste en la misma operación de DB.
 */
class MessageEngine(
    strategies: List<RatchetStrategy> = listOf(SymmetricRatchetStrategy),
    private val codec: MessageContentCodec = TextContentCodecV1
) {
    private val strategyByMode: Map<RatchetMode, RatchetStrategy> = strategies.associateBy { it.mode }

    /**
     * Busca un mensaje SK1 en [text] (primera línea no vacía, definitions.md §3 "contaminación de
     * input") y lo asocia a un contacto por routing tag. Contactos cuyo modo no tiene estrategia
     * registrada nunca matchean.
     */
    fun identify(
        text: String,
        contacts: List<Contact>,
        stateOf: (contactId: Long) -> RatchetState?
    ): IncomingMatch {
        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        val message = Sk1Message.parse(firstLine) ?: return IncomingMatch.NoMessage

        val contact = contacts.firstOrNull { contact ->
            val strategy = strategyByMode[contact.ratchetMode] ?: return@firstOrNull false
            strategy.expectedIncomingTag(contact, stateOf(contact.id))
                ?.contentEquals(message.routingTag) == true
        } ?: return IncomingMatch.UnknownSender(message)

        return IncomingMatch.Matched(contact, message)
    }

    /** Descifra [message] de [contact]. Lanza si la autenticación AEAD falla — sin resultado parcial. */
    fun decrypt(contact: Contact, state: RatchetState, message: Sk1Message): Decrypted {
        val step = strategyFor(contact).receiveStep(contact, state)
        val payload = message.payload
        require(payload.size > NONCE_SIZE_BYTES) { "Payload SK1 demasiado corto" }
        val nonce = payload.copyOfRange(0, NONCE_SIZE_BYTES)
        val ciphertext = payload.copyOfRange(NONCE_SIZE_BYTES, payload.size)
        val plaintext = AeadCipher.decrypt(step.messageKey, nonce, ciphertext)
        try {
            return Decrypted(codec.decode(plaintext), step.nextState)
        } finally {
            plaintext.fill(0)
            step.messageKey.fill(0)
        }
    }

    /** Cifra [content] para [contact] y devuelve el texto SK1 listo para insertar. */
    fun encrypt(contact: Contact, state: RatchetState, content: MessageContent): Encrypted {
        val step = strategyFor(contact).sendStep(contact, state)
        val plaintext = codec.encode(content)
        try {
            val encrypted = AeadCipher.encrypt(step.messageKey, plaintext)
            val header = Sk1Header(
                version = Sk1Header.CURRENT_VERSION,
                ratchetMode = contact.ratchetMode.code.toByte(),
                counter = state.counterSend
            )
            val wireText = Sk1Message.build(step.routingTag, header, encrypted.nonce + encrypted.ciphertext)
            return Encrypted(wireText, step.nextState)
        } finally {
            plaintext.fill(0)
            step.messageKey.fill(0)
        }
    }

    private fun strategyFor(contact: Contact): RatchetStrategy =
        strategyByMode[contact.ratchetMode]
            ?: throw UnsupportedOperationException("ratchetMode=${contact.ratchetMode} sin estrategia registrada")

    private companion object {
        const val NONCE_SIZE_BYTES = 12
    }
}

sealed interface IncomingMatch {
    /** El texto no contiene un mensaje SK1 válido. */
    data object NoMessage : IncomingMatch

    /** Mensaje SK1 válido pero ningún contacto local lo reconoce. */
    data class UnknownSender(val message: Sk1Message) : IncomingMatch

    data class Matched(val contact: Contact, val message: Sk1Message) : IncomingMatch
}

class Decrypted(val content: MessageContent, val nextState: RatchetState)

class Encrypted(val wireText: String, val nextState: RatchetState)
