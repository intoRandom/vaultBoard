// app/src/test/kotlin/com/securekeyboard/app/panel/ClipboardInspectorTest.kt

package com.securekeyboard.app.panel

import com.securekeyboard.corecrypto.RoutingTag
import com.securekeyboard.coreformat.Sk1Header
import com.securekeyboard.coreformat.Sk1Message
import com.securekeyboard.corestorage.entities.ContactEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardInspectorTest {

    private fun contact(id: Long, ratchetMode: Int, publicKey: ByteArray) =
            ContactEntity(
                    id = id,
                    name = "contact-$id",
                    publicKey = publicKey,
                    fingerprint = "fp-$id",
                    ratchetMode = ratchetMode
            )

    @Test
    fun `clipboard sin texto SK1 retorna Init NO_MESSAGE`() {
        val result =
                ClipboardInspector.inspect(
                        clipboardText = "hola esto no es un mensaje cifrado",
                        contacts = emptyList(),
                        ratchetStateOf = { null }
                )

        assertEquals(CryptoPanelState.Init(CryptoPanelState.WarningType.NO_MESSAGE), result)
    }

    @Test
    fun `tag SK1 valido sin match en contactos retorna Init UNKNOWN_SENDER`() {
        val chainKey = ByteArray(32) { 1 }
        val tag = RoutingTag.derive(chainKey) // no pertenece a ningún contacto local
        val header =
                Sk1Header(
                        version = Sk1Header.CURRENT_VERSION,
                        ratchetMode = ContactEntity.RATCHET_MODE_SYMMETRIC.toByte(),
                        counter = 0L
                )
        val clipboardText = Sk1Message.build(tag, header, payload = ByteArray(16))

        val contacts =
                listOf(
                        contact(
                                id = 1,
                                ratchetMode = ContactEntity.RATCHET_MODE_SYMMETRIC,
                                publicKey = ByteArray(32) { 9 }
                        )
                )

        val result =
                ClipboardInspector.inspect(
                        clipboardText = clipboardText,
                        contacts = contacts,
                        ratchetStateOf = { ByteArray(32) { 2 } } // chain key distinta, no matchea
                )

        assertEquals(CryptoPanelState.Init(CryptoPanelState.WarningType.UNKNOWN_SENDER), result)
    }

    @Test
    fun `tag SK1 valido con match via chain key retorna Reply`() {
        val chainKeyReceive = ByteArray(32) { 5 }
        val tag = RoutingTag.derive(chainKeyReceive)
        val header =
                Sk1Header(
                        version = Sk1Header.CURRENT_VERSION,
                        ratchetMode = ContactEntity.RATCHET_MODE_SYMMETRIC.toByte(),
                        counter = 3L
                )
        val clipboardText = Sk1Message.build(tag, header, payload = ByteArray(16))

        val expectedContact =
                contact(
                        id = 42,
                        ratchetMode = ContactEntity.RATCHET_MODE_SYMMETRIC,
                        publicKey = ByteArray(32) { 9 }
                )
        val contacts = listOf(expectedContact)

        val result =
                ClipboardInspector.inspect(
                        clipboardText = clipboardText,
                        contacts = contacts,
                        ratchetStateOf = { contactId ->
                            if (contactId == 42L) chainKeyReceive else null
                        }
                )

        assertTrue(result is CryptoPanelState.Reply)
        assertEquals(expectedContact, (result as CryptoPanelState.Reply).contact)
    }

    @Test
    fun `contacto sin ratchet matchea via publicKey`() {
        val publicKey = ByteArray(32) { 7 }
        val tag = RoutingTag.derive(publicKey)
        val reservedMode = 1 // != RATCHET_MODE_SYMMETRIC
        val header =
                Sk1Header(
                        version = Sk1Header.CURRENT_VERSION,
                        ratchetMode = reservedMode.toByte(),
                        counter = 0L
                )
        val clipboardText = Sk1Message.build(tag, header, payload = ByteArray(16))

        val expectedContact = contact(id = 7, ratchetMode = reservedMode, publicKey = publicKey)

        val result =
                ClipboardInspector.inspect(
                        clipboardText = clipboardText,
                        contacts = listOf(expectedContact),
                        ratchetStateOf = { null } // no debería consultarse en este modo
                )

        assertTrue(result is CryptoPanelState.Reply)
        assertEquals(expectedContact, (result as CryptoPanelState.Reply).contact)
    }
}
