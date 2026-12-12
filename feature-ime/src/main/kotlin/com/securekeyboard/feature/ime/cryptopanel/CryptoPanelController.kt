// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/cryptopanel/CryptoPanelController.kt

package com.securekeyboard.feature.ime.cryptopanel

import com.securekeyboard.coresession.data.SecureDataAccess
import com.securekeyboard.feature.ime.clipboard.ClipboardAccess
import com.securekeyboard.feature.ime.input.TextInserter

import com.securekeyboard.coremessaging.IncomingMatch
import com.securekeyboard.coremessaging.MessageEngine
import com.securekeyboard.coremessaging.content.MessageContent

/**
 * Orquesta las acciones del panel: clipboard → datos cifrados → MessageEngine → input del host.
 * No contiene lógica criptográfica (vive en core-messaging) ni acceso directo a la DB (todo pasa
 * por SecureDataAccess dentro de una única operación autenticada — requisito de High).
 */
class CryptoPanelController(
        private val dataAccess: SecureDataAccess,
        private val clipboard: ClipboardAccess,
        private val textInserter: TextInserter,
        private val engine: MessageEngine = MessageEngine()
) {

    /**
     * Punto de entrada tras el auth: lee clipboard, identifica al remitente y, si lo hay,
     * descifra y persiste el avance del ratchet en la misma sesión de DB (definitions.md §5.4).
     */
    suspend fun inspectClipboard(freshDbKeyForHigh: ByteArray? = null): CryptoPanelState =
            dataAccess.transaction(freshDbKeyForHigh) {
                val clipboardText = clipboard.read() ?: ""
                val stateByContact = ratchetStates.getAll().associateBy { it.contactId }

                when (val match = engine.identify(clipboardText, contacts.getAll(), stateByContact::get)) {
                    is IncomingMatch.NoMessage ->
                            CryptoPanelState.Init(CryptoPanelState.WarningType.NO_MESSAGE)
                    is IncomingMatch.UnknownSender ->
                            CryptoPanelState.Init(CryptoPanelState.WarningType.UNKNOWN_SENDER)
                    is IncomingMatch.Matched -> {
                        val state = stateByContact.getValue(match.contact.id)
                        val decrypted = engine.decrypt(match.contact, state, match.message)
                        ratchetStates.save(decrypted.nextState)
                        CryptoPanelState.Reply(match.contact, decrypted.content.asText())
                    }
                }
            }

    /** Estado A: cifra texto nuevo y lo inserta en el input activo. */
    suspend fun onEncryptAndSend(
            contactId: Long,
            plaintext: String,
            freshDbKeyForHigh: ByteArray? = null
    ) {
        dataAccess.transaction(freshDbKeyForHigh) {
            val contact = contacts.getById(contactId) ?: error("Contacto no encontrado: $contactId")
            val state = ratchetStates.getByContactId(contactId)
                    ?: error("Sin estado de ratchet para contacto: $contactId")

            val encrypted = engine.encrypt(contact, state, MessageContent.Text(plaintext))
            ratchetStates.save(encrypted.nextState)
            textInserter.commitText(encrypted.wireText)
        }
    }

    /** Estado B -> Responder: limpia clipboard, UI pasa a Estado A preseteado. */
    fun onReply() {
        clipboard.clear()
    }

    /** Estado B -> Salir. */
    fun onExit() {
        clipboard.clear()
    }

    private fun MessageContent.asText(): String = when (this) {
        is MessageContent.Text -> value
    }
}
