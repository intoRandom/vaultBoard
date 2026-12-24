package com.vaultboard.coresession.ui

import com.vaultboard.coredomain.model.SecurityLevel
import org.junit.Assert.assertEquals
import org.junit.Test

class AsksCurrentPassphraseTest {

    private fun levelsAsking(mode: AuthBlockMode, usesPrivateKey: Boolean = false) =
        SecurityLevel.entries.filter { asksCurrentPassphrase(mode, it, usesPrivateKey) }

    @Test
    fun entering_asksExceptInLow() {
        val expected = listOf(SecurityLevel.MEDIUM, SecurityLevel.HIGH)
        assertEquals(expected, levelsAsking(AuthBlockMode.LOGIN))
        assertEquals(expected, levelsAsking(AuthBlockMode.CHANGE_SECURITY))
    }

    @Test
    fun criticalAction_asksOnlyInHigh() {
        assertEquals(listOf(SecurityLevel.HIGH), levelsAsking(AuthBlockMode.CRITICAL_ACTION))
    }

    @Test
    fun criticalActionWithPrivateKey_alsoAsksInMedium() {
        assertEquals(
            listOf(SecurityLevel.MEDIUM, SecurityLevel.HIGH),
            levelsAsking(AuthBlockMode.CRITICAL_ACTION, usesPrivateKey = true)
        )
    }

    @Test
    fun setup_hasNoCurrentPassphrase() {
        assertEquals(emptyList<SecurityLevel>(), levelsAsking(AuthBlockMode.SETUP_NEW))
    }
}
