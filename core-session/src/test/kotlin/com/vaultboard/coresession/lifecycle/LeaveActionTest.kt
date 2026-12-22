package com.vaultboard.coresession.lifecycle

import org.junit.Assert.assertEquals
import org.junit.Test

class LeaveActionTest {

    @Test
    fun leavingTheApp_locks() {
        assertEquals(LeaveAction.LOCK, LeaveAction.resolve(false, externalFlow = false, biometrics = false))
    }

    @Test
    fun rotationAndExpectedFlows_keepTheSession() {
        assertEquals(LeaveAction.KEEP, LeaveAction.resolve(true, externalFlow = false, biometrics = false))
        assertEquals(LeaveAction.KEEP, LeaveAction.resolve(false, externalFlow = true, biometrics = false))
    }

    @Test
    fun biometrics_waitsBeforeLocking() {
        assertEquals(LeaveAction.WAIT_FOR_BIOMETRICS, LeaveAction.resolve(false, externalFlow = false, biometrics = true))
    }
}
