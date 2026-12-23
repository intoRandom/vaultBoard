package com.vaultboard.feature.ime.service

import com.vaultboard.feature.cryptopanel.PendingInsertion
import org.junit.Assert.assertEquals
import org.junit.Test

class StripKeysTest {

    private val own = "com.vaultboard.app"
    private val host = "org.example.chat"

    private fun resolve(editorPackage: String?, pendingFor: String? = null) =
        StripKeys.resolve(editorPackage, own, pendingFor?.let { PendingInsertion.Pending("cifrado", it, readyAt = 0) })

    @Test
    fun ownScreens_showNothing() {
        assertEquals(StripKeys(panel = false, pasteEncrypted = false), resolve(own, pendingFor = own))
        assertEquals(StripKeys(panel = false, pasteEncrypted = false), resolve(null, pendingFor = host))
    }

    @Test
    fun pasteEncrypted_onlyInTheAppTheMessageIsFor() {
        assertEquals(StripKeys(panel = true, pasteEncrypted = false), resolve(host))
        assertEquals(StripKeys(panel = true, pasteEncrypted = true), resolve(host, pendingFor = host))
        assertEquals(StripKeys(panel = true, pasteEncrypted = false), resolve(host, pendingFor = "org.example.mail"))
    }

    @Test
    fun pickingAFileForVaultBoard_isNotAHost() {
        val pending = PendingInsertion.Pending("cifrado", host, readyAt = 0)
        assertEquals(
            StripKeys(panel = false, pasteEncrypted = false),
            StripKeys.resolve(host, own, pending, externalFlow = true)
        )
    }
}
