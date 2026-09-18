// app/src/main/kotlin/com/securekeyboard/app/panel/CryptoPanelController.kt

package com.securekeyboard.app.panel

import android.content.Context
import com.securekeyboard.app.session.SessionVault
import com.securekeyboard.corecrypto.AeadCipher
import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.corecrypto.SymmetricRatchet
import com.securekeyboard.coreformat.Sk1Header
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.corestorage.SecureDatabase
import com.securekeyboard.corestorage.entities.ContactEntity

private const val NONCE_SIZE_BYTES = 12

/**
 * Orquesta las acciones críticas del panel. Sigue el mismo patrón que MainDataController/
 * EntryController: abre SecureDatabase dentro de cada withDbKey, nunca mantiene DAOs ni la DB
 * como estado propio — necesario para High, donde el dbKey no sobrevive más allá de la operación.
 */
class CryptoPanelController(
        private val context: Context,
        private val vault: SessionVault,
        private val clipboard: ClipboardAccess,
        private val textInserter: TextInserter
) {

	/**
     * Punto de entrada tras el auth: lee clipboard, matchea contra contactos y, si hay match,
     * descifra en la misma sesión de DB (doc: todo el batch en una sola apertura).
     */
    suspend fun inspectClipboard(freshDbKeyForHigh: ByteArray? = null): CryptoPanelState {
        return vault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                val clipboardText = clipboard.read() ?: ""
                val contacts = database.contactDao().getAll()
                val ratchetStates = database.ratchetStateDao().getAll()
                val ratchetByContact = ratchetStates.associateBy { it.contactId }

                val matched = ClipboardInspector.inspect(
                        clipboardText = clipboardText,
                        contacts = contacts,
                        ratchetStateOf = { contactId -> ratchetByContact[contactId]?.chainKeyReceive }
                )

                if (matched !is CryptoPanelState.Reply) return@withDbKey matched

                val firstLine = clipboardText.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
                val message = Sk1Message.parse(firstLine) ?: return@withDbKey matched

                val ratchetState = ratchetByContact[matched.contact.id]
                        ?: return@withDbKey matched

                val (messageKey, _, nextChainKeyReceive) =
                        deriveMessageKeyAndTag(matched.contact, ratchetState.chainKeyReceive)

                val nonce = message.payload.copyOfRange(0, NONCE_SIZE_BYTES)
                val ciphertext = message.payload.copyOfRange(NONCE_SIZE_BYTES, message.payload.size)
                val plaintextBytes = AeadCipher.decrypt(messageKey, nonce, ciphertext)

                database.ratchetStateDao().update(
                        ratchetState.copy(
                                chainKeyReceive = nextChainKeyReceive,
                                counterReceive = ratchetState.counterReceive + 1
                        )
                )

                matched.copy(plaintext = String(plaintextBytes, Charsets.UTF_8))
            } finally {
                database.close()
            }
        }
    }

    /** Estado A: cifra texto nuevo y lo inserta en el input activo. */
    suspend fun onEncryptAndSend(
            contactId: Long,
            plaintext: String,
            freshDbKeyForHigh: ByteArray? = null
    ) {
        vault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                val contact =
                        database.contactDao().getById(contactId)
                                ?: error("Contacto no encontrado: $contactId")
                val ratchetState =
                        database.ratchetStateDao().getByContactId(contactId)
                                ?: error("Sin estado de ratchet para contacto: $contactId")

                val (messageKey, tag, nextChainKeySend) =
                        deriveMessageKeyAndTag(contact, ratchetState.chainKeySend)

                val encrypted = AeadCipher.encrypt(messageKey, plaintext.toByteArray(Charsets.UTF_8))
                val payload = encrypted.nonce + encrypted.ciphertext
                val header = Sk1Header(
                        version = Sk1Header.CURRENT_VERSION,
                        ratchetMode = contact.ratchetMode.toByte(),
                        counter = ratchetState.counterSend
                )
                val message = Sk1Message.build(tag, header, payload)

                database.ratchetStateDao().update(
                        ratchetState.copy(
                                chainKeySend = nextChainKeySend,
                                counterSend = ratchetState.counterSend + 1
                        )
                )

                textInserter.commitText(message)
            } finally {
                database.close()
            }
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

    private fun deriveMessageKeyAndTag(
            contact: ContactEntity,
            chainKey: ByteArray
    ): Triple<ByteArray, ByteArray, ByteArray> {
        return when (contact.ratchetMode) {
            ContactEntity.RATCHET_MODE_SYMMETRIC -> {
                val ratchet = SymmetricRatchet(chainKey)
                val tag = RoutingTag.derive(ratchet.currentChainKey())
                val messageKey = ratchet.advance()
                Triple(messageKey, tag, ratchet.currentChainKey())
            }
            else -> throw UnsupportedOperationException(
                    "ratchetMode=${contact.ratchetMode} no implementado (future feature, sección 4.2)"
            )
        }
    }
}