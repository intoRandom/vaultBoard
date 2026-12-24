package com.vaultboard.coresession.lifecycle

import com.vaultboard.coresession.lifecycle.LockException.Reason
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockExceptionStateTest {

    private var now = 1_000L
    private val state = LockExceptionState { now }

    private fun pick() = state.begin(Reason.PICKER, durationMs = 60_000, allowedPackage = "picker")

    @Test
    fun withoutOne_nothingIsAllowed() {
        assertFalse(state.isActive)
        assertFalse(state.isExpired)
    }

    @Test
    fun resultOnTime_isAccepted() {
        val ticket = pick()
        now += 59_999
        assertTrue(state.isActive)
        assertTrue(state.accepts(ticket))
    }

    @Test
    fun atTheLimit_expires() {
        val ticket = pick()
        now += 60_000
        assertFalse(state.isActive)
        assertTrue(state.isExpired)
        assertFalse(state.accepts(ticket))
    }

    @Test
    fun afterEnding_lateResultIsRejected() {
        val ticket = pick()
        state.end()
        assertFalse(state.accepts(ticket))
        assertFalse(state.isExpired)
    }

    @Test
    fun secondOne_hasItsOwnTimeAndRejectsTheFirst() {
        val first = pick()
        now += 50_000
        val second = pick()
        now += 50_000
        assertTrue(state.accepts(second))
        assertFalse(state.accepts(first))
    }
}
