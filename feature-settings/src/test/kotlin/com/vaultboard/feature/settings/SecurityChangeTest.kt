package com.vaultboard.feature.settings

import com.vaultboard.coredomain.model.SecurityLevel.HIGH
import com.vaultboard.coredomain.model.SecurityLevel.LOW
import com.vaultboard.coredomain.model.SecurityLevel.MEDIUM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityChangeTest {

    @Test
    fun betweenLevelsWithPassphrase_newOneIsOptional() {
        val keep = SecurityChange(MEDIUM, HIGH, newPassphraseChecked = false)
        assertTrue(keep.offersNewPassphrase)
        assertFalse(keep.asksNewPassphrase)
        assertTrue(keep.hasChanges)
        assertEquals("old", keep.resultingPassphrase("old", null))

        val renew = keep.copy(newPassphraseChecked = true)
        assertTrue(renew.asksNewPassphrase)
        assertEquals("new", renew.resultingPassphrase("old", "new"))
    }

    @Test
    fun sameLevel_needsNewPassphraseToHaveChanges() {
        assertFalse(SecurityChange(HIGH, HIGH, newPassphraseChecked = false).hasChanges)
        assertTrue(SecurityChange(HIGH, HIGH, newPassphraseChecked = true).hasChanges)
        assertFalse(SecurityChange(LOW, LOW, newPassphraseChecked = true).hasChanges)
    }

    @Test
    fun toLow_neverAsksAndLeavesEmptyPassphrase() {
        val change = SecurityChange(MEDIUM, LOW, newPassphraseChecked = true)
        assertFalse(change.offersNewPassphrase)
        assertFalse(change.asksNewPassphrase)
        assertEquals("", change.resultingPassphrase("old", null))
    }

    @Test
    fun fromLow_alwaysAsksNewPassphrase() {
        val change = SecurityChange(LOW, HIGH, newPassphraseChecked = false)
        assertFalse(change.offersNewPassphrase)
        assertTrue(change.asksNewPassphrase)
        assertEquals("new", change.resultingPassphrase("", "new"))
    }
}
