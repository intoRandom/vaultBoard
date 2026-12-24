package com.vaultboard.coresession.lifecycle

import org.junit.Assert.assertEquals
import org.junit.Test

class LeaveActionTest {

    @Test
    fun leavingTheApp_locks() {
        assertEquals(LeaveAction.LOCK, LeaveAction.resolve(changingConfiguration = false, lockException = false))
    }

    @Test
    fun rotation_keepsTheSession() {
        assertEquals(LeaveAction.KEEP, LeaveAction.resolve(changingConfiguration = true, lockException = false))
    }

    @Test
    fun lockException_waitsForTheReturn() {
        assertEquals(LeaveAction.WAIT_FOR_RETURN, LeaveAction.resolve(changingConfiguration = false, lockException = true))
    }
}
