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
 * Orchestrates the panel's actions: clipboard → encrypted data → MessageEngine.
 * It contains no cryptographic logic (that lives in core-messaging) and no direct DB access (everything
 * goes through SecureDataAccess within a single authenticated operation — a High requirement).
 */
class CryptoPanelController(
        private val dataAccess: SecureDataAccess,
        private val clipboard: ClipboardAccess,
        private val engine: MessageEngine = MessageEngine()
) {

    /**
     * Entry point after authentication: reads the clipboard, identifies the sender and, if there is one,
     * decrypts and persists the ratchet's progress in the same DB session (definitions.md §7.3).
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

    /** State A: encrypts new text and returns the text to insert in the source app. */
    suspend fun encrypt(
            contactId: Long,
            plaintext: String,
            freshDbKeyForHigh: ByteArray? = null
    ): String = encrypt(contactId, MessageContent.Text(plaintext), freshDbKeyForHigh)

    /** Envelope with a file's key and data; uses a single ratchet step. */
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
            val contact = contacts.getById(contactId) ?: error("Contact not found: $contactId")
            val state = ratchetStates.getByContactId(contactId)?.sending
                    ?: error("No ratchet state for contact: $contactId")

            val encrypted = engine.encrypt(contact, state, content)
            ratchetStates.save(encrypted.nextState)
            encrypted.wireText
        }

    /** State B: saves the message being read in the vault. */
    suspend fun saveToVault(contact: Contact, plaintext: String, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            vault.saveText(contact, plaintext, System.currentTimeMillis())
        }
    }

    /** State B -> Reply: clears the clipboard, the UI moves to a preset State A. */
    fun onReply() {
        clipboard.clear()
    }

    /** State B -> Exit. */
    fun onExit() {
        clipboard.clear()
    }

    private fun MessageContent.asText(): String = when (this) {
        is MessageContent.Text -> value
        // Impossible: the clipboard is only identified as text (Sk1Header.version).
        is MessageContent.File -> error("A file is not read from the clipboard")
    }
}
