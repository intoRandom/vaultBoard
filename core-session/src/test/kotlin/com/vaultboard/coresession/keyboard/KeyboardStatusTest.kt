package com.vaultboard.coresession.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardStatusTest {

    private val own = "com.vaultboard.app"
    private val other = "com.other.keyboard"

    @Test
    fun resolve_requiresEnabledAndSelected() {
        assertEquals(KeyboardStatus.DISABLED, KeyboardStatus.resolve(own, listOf(other), other))
        assertEquals(KeyboardStatus.NOT_SELECTED, KeyboardStatus.resolve(own, listOf(other, own), other))
        assertEquals(KeyboardStatus.NOT_SELECTED, KeyboardStatus.resolve(own, listOf(own), null))
        assertEquals(KeyboardStatus.ACTIVE, KeyboardStatus.resolve(own, listOf(other, own), own))
    }
}
