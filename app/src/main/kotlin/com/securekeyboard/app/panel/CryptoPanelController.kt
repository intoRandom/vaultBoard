// app/src/main/kotlin/com/securekeyboard/app/panel/CryptoPanelController.kt

package com.securekeyboard.app.panel

import com.securekeyboard.app.session.SecurityLevel
import com.securekeyboard.app.session.SessionVault
import com.securekeyboard.corecrypto.AeadCipher
import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.corecrypto.SymmetricRatchet
import com.securekeyboard.coreformat.Sk1Header
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.corestorage.AuthenticatedStorageAccess
import com.securekeyboard.corestorage.PassphraseEnvelope
import com.securekeyboard.corestorage.dao.ContactDao
import com.securekeyboard.corestorage.dao.RatchetStateDao
import com.securekeyboard.corestorage.entities.ContactEntity
import javax.crypto.Cipher

private const val NONCE_SIZE_BYTES = 12

/**
 * Orchestrates the panel's critical actions. Never touches Android APIs directly — DAOs, clipboard,
 * and text insertion are all injected, so this stays testable in JVM.
 *
 * DB access always goes through SessionVault.withDbKey (doc: single retention policy). For High,
 * the caller must supply an authenticatedCipher + passphraseEnvelope + passphrase so this class can
 * derive a fresh, single-use DB_KEY (via AuthenticatedStorageAccess) and hand it to withDbKey,
 * which zeroizes it right after the block. For Low/Medium, those three params are unused — the
 * cached key in SessionVault is reused — but kept in the signature so callers don't need to branch
 * by level.
 */
class CryptoPanelController(
    private val vault: SessionVault,
    private val level: SecurityLevel,
    private val contactDao: ContactDao,
    private val ratchetStateDao: RatchetStateDao,
    private val clipboard: ClipboardAccess,
    private val textInserter: TextInserter,
    private val storageAccess: AuthenticatedStorageAccess = AuthenticatedStorageAccess(),
) {
    /** Estado A: cifrar texto nuevo y enviarlo al input activo. */
    suspend fun onEncryptAndSend(
        contactId: Long,
        plaintext: String,
        authenticatedCipher: Cipher,
        passphraseEnvelope: PassphraseEnvelope,
        passphrase: String,
    ) {
        val freshKey = freshKeyForHighOrNull(authenticatedCipher, passphraseEnvelope, passphrase)

        vault.withDbKey(freshKey) {
            val contact =
                    contactDao.getById(contactId)
                            ?: throw IllegalStateException("Contacto no encontrado: $contactId")
            val ratchetState =
                    ratchetStateDao.getByContactId(contactId)
                            ?: throw IllegalStateException(
                                    "Sin estado de ratchet para contacto: $contactId",
                            )

            val (messageKey, tag, nextChainKeySend) =
                    deriveMessageKeyAndTag(contact, ratchetState.chainKeySend)

            val encrypted = AeadCipher.encrypt(messageKey, plaintext.toByteArray(Charsets.UTF_8))
            val payload = encrypted.nonce + encrypted.ciphertext

            val header =
                    Sk1Header(
                            version = Sk1Header.CURRENT_VERSION,
                            ratchetMode = contact.ratchetMode.toByte(),
                            counter = ratchetState.counterSend,
                    )
            val message = Sk1Message.build(tag, header, payload)

            ratchetStateDao.update(
                    ratchetState.copy(
                            chainKeySend = nextChainKeySend,
                            counterSend = ratchetState.counterSend + 1,
                    ),
            )

            textInserter.commitText(message)
        }
    }

    /**
     * Estado B -> Responder: limpia clipboard y pasa a Estado A preseteado (UI decide el resto).
     */
    fun onReply() {
        clipboard.clear()
    }

    /** Estado B -> Salir. */
    fun onExit() {
        clipboard.clear()
    }

    /** Descifra el mensaje detectado por ClipboardInspector para Estado B. */
    suspend fun decryptForReply(
        contact: ContactEntity,
        message: Sk1Message,
        authenticatedCipher: Cipher,
        passphraseEnvelope: PassphraseEnvelope,
        passphrase: String,
    ): String {
        val freshKey = freshKeyForHighOrNull(authenticatedCipher, passphraseEnvelope, passphrase)

        return vault.withDbKey(freshKey) {
            val ratchetState =
                    ratchetStateDao.getByContactId(contact.id)
                            ?: throw IllegalStateException(
                                    "Sin estado de ratchet para contacto: ${contact.id}",
                            )

            val (messageKey, _, nextChainKeyReceive) =
                    deriveMessageKeyAndTag(contact, ratchetState.chainKeyReceive)

            val nonce = message.payload.copyOfRange(0, NONCE_SIZE_BYTES)
            val ciphertext = message.payload.copyOfRange(NONCE_SIZE_BYTES, message.payload.size)
            val plaintext = AeadCipher.decrypt(messageKey, nonce, ciphertext)

            ratchetStateDao.update(
                    ratchetState.copy(
                            chainKeyReceive = nextChainKeyReceive,
                            counterReceive = ratchetState.counterReceive + 1,
                    ),
            )

            String(plaintext, Charsets.UTF_8)
        }
    }

    private fun freshKeyForHighOrNull(
        authenticatedCipher: Cipher,
        passphraseEnvelope: PassphraseEnvelope,
        passphrase: String,
    ): ByteArray? {
        if (level != SecurityLevel.HIGH) return null
        return storageAccess.unlockDbKey(authenticatedCipher, passphraseEnvelope, passphrase)
    }

    private fun deriveMessageKeyAndTag(
        contact: ContactEntity,
        chainKey: ByteArray,
    ): Triple<ByteArray, ByteArray, ByteArray> {
        return when (contact.ratchetMode) {
            ContactEntity.RATCHET_MODE_SYMMETRIC -> {
                val ratchet = SymmetricRatchet(chainKey)
                val tag = RoutingTag.derive(ratchet.currentChainKey())
                val messageKey = ratchet.advance()
                Triple(messageKey, tag, ratchet.currentChainKey())
            }
            else -> {
                throw UnsupportedOperationException(
                        "ratchetMode=${contact.ratchetMode} no implementado (future feature, sección 4.2)",
                )
            }
        }
    }
}
