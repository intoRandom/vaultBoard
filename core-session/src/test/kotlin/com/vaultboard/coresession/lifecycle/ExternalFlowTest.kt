package com.vaultboard.coresession.lifecycle

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalFlowTest {

    @After
    fun reset() = ExternalFlow.finish()

    @Test
    fun limit_countsFromLaunch_andExpires() {
        ExternalFlow.launch(now = 1_000) {}
        assertEquals(ExternalFlow.MAX_MS, ExternalFlow.remainingMs(now = 1_000))
        assertEquals(1L, ExternalFlow.remainingMs(now = 1_000 + ExternalFlow.MAX_MS - 1))
        assertEquals(0L, ExternalFlow.remainingMs(now = 1_000 + ExternalFlow.MAX_MS * 5))
    }

    @Test
    fun returningOrFailingToOpen_endsTheFlow() {
        ExternalFlow.launch(now = 0) {}
        ExternalFlow.finish()
        assertNull(ExternalFlow.remainingMs(now = 0))

        runCatching { ExternalFlow.launch(now = 0) { error("sin app") } }
        assertNull(ExternalFlow.remainingMs(now = 0))
    }
}
