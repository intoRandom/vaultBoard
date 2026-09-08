// app/src/main/kotlin/com/securekeyboard/app/panel/ClipboardInspector.kt

package com.securekeyboard.app.panel

import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.corestorage.entities.ContactEntity

object ClipboardInspector {

    /**
     * Pure matching logic given already-loaded data (no DAO access here — caller fetches contacts +
     * their ratchet state beforehand).
     *
     * ratchetStateOf: contactId -> chainKeyReceive, only needed for contacts in
     * RATCHET_MODE_SYMMETRIC (or future full-ratchet mode).
     */
    fun inspect(
            clipboardText: String,
            contacts: List<ContactEntity>,
            ratchetStateOf: (contactId: Long) -> ByteArray?
    ): CryptoPanelState {
        val firstLine = clipboardText.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        val message =
                Sk1Message.parse(firstLine)
                    ?: return CryptoPanelState.Init(CryptoPanelState.WarningType.NO_MESSAGE)

        val matchedContact =
                contacts.firstOrNull { contact ->
                    val expectedTag =
                            expectedTagFor(contact, ratchetStateOf) ?: return@firstOrNull false
                    expectedTag.contentEquals(message.routingTag)
                }
                        ?: return CryptoPanelState.Init(CryptoPanelState.WarningType.UNKNOWN_SENDER)

        // Decryption itself (ratchet advance + AEAD) happens in CryptoPanelController,
        // which has access to the full RatchetStateEntity, not just the receive key.
        return CryptoPanelState.Reply(matchedContact, plaintext = "")
    }

    private fun expectedTagFor(
            contact: ContactEntity,
            ratchetStateOf: (contactId: Long) -> ByteArray?
    ): ByteArray? {
        return when (contact.ratchetMode) {
            ContactEntity.RATCHET_MODE_SYMMETRIC ->
                    ratchetStateOf(contact.id)?.let { chainKeyReceive ->
                        RoutingTag.derive(chainKeyReceive)
                    }
            else -> RoutingTag.derive(contact.publicKey) // "sin ratchet" (reserved mode)
        }
    }
}
