// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelController.kt

package com.vaultboard.feature.cryptopanel

import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.saveReceived
import com.vaultboard.coremessaging.IncomingMatch
import com.vaultboard.coremessaging.MessageEngine
import com.vaultboard.coremessaging.content.MessageContent
import com.vaultboard.coresession.data.SecureDataAccess
import com.vaultboard.feature.cryptopanel.CryptoPanelState.Notice

/**
 * Orquesta las acciones del panel: clipboard → datos cifrados → MessageEngine.
 * No contiene lógica criptográfica (vive en core-messaging) ni acceso directo a la DB (todo pasa
 * por SecureDataAccess dentro de una única operación autenticada — requisito de High).
 */
class CryptoPanelController(
        private val dataAccess: SecureDataAccess,
        private val clipboard: ClipboardAccess,
        private val engine: MessageEngine = MessageEngine()
) {

    /**
     * Punto de entrada tras el auth: lee clipboard, identifica al remitente y, si lo hay,
     * descifra y persiste el avance del ratchet en la misma sesión de DB (definitions.md §7.3).
     */
    suspend fun inspectClipboard(freshDbKeyForHigh: ByteArray? = null): CryptoPanelState {
            val clipboardText = clipboard.read() ?: ""
            return dataAccess.transaction(freshDbKeyForHigh) {
                val sessions = ratchetStates.getAll()

                val people = contacts.getAll()
                val matches = engine.identifyAll(clipboardText, people, sessionsOf = sessions::get)

                engine.decryptFirst(matches)?.let { opened ->
                    ratchetStates.saveReceived(opened.decrypted.nextState)
                    return@transaction CryptoPanelState.Reply(opened.contact, opened.decrypted.content.asText())
                }
                val notice = when (val match = matches.firstOrNull() ?: IncomingMatch.NoMessage) {
                    is IncomingMatch.NoMessage -> null
                    is IncomingMatch.Readable -> Notice.Altered(match.contact.name)
                    is IncomingMatch.Own -> Notice.Own(match.contact.name)
                    is IncomingMatch.AlreadyRead -> Notice.AlreadyRead(match.contact.name)
                    is IncomingMatch.OutOfSync -> Notice.OutOfSync(match.contact.name)
                    is IncomingMatch.UnsupportedVersion -> Notice.UnsupportedVersion
                    is IncomingMatch.UnknownSender -> Notice.UnknownSender
                }
                val waiting = people.filter { person ->
                    sessions[person.id]?.let { !engine.canSend(person, it.sending) } ?: false
                }
                CryptoPanelState.Init(notice, waiting.map { it.id }.toSet())
            }
    }

    /** Estado A: cifra texto nuevo y devuelve el texto a insertar en la app de origen. */
    suspend fun encrypt(
            contactId: Long,
            plaintext: String,
            freshDbKeyForHigh: ByteArray? = null
    ): String = encrypt(contactId, MessageContent.Text(plaintext), freshDbKeyForHigh)

    /** Sobre con la clave y los datos de un archivo; gasta un solo paso del ratchet. */
    suspend fun encryptEnvelope(
            contactId: Long,
            key: ByteArray,
            attachment: Attachment,
            freshDbKeyForHigh: ByteArray? = null
    ): String = encrypt(
            contactId, MessageContent.File(key, attachment.name, attachment.mimeType), freshDbKeyForHigh
    )

    private suspend fun encrypt(contactId: Long, content: MessageContent, freshDbKeyForHigh: ByteArray?): String =
        dataAccess.transaction(freshDbKeyForHigh) {
            val contact = contacts.getById(contactId) ?: error("Contacto no encontrado: $contactId")
            val state = ratchetStates.getByContactId(contactId)?.sending
                    ?: error("Sin estado de ratchet para contacto: $contactId")

            val encrypted = engine.encrypt(contact, state, content)
            ratchetStates.save(encrypted.nextState)
            encrypted.wireText
        }

    /** Estado B: guarda en el vault el mensaje que se está leyendo. */
    suspend fun saveToVault(contact: Contact, plaintext: String, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            vault.saveText(contact, plaintext, System.currentTimeMillis())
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
        // Imposible: el clipboard solo se identifica como texto (Sk1Header.version).
        is MessageContent.File -> error("Un archivo no se lee desde el clipboard")
    }
}
