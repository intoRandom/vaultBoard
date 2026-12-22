package com.vaultboard.feature.cryptopanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PendingInsertionTest {

    private var time = 1_000L
    private val pending = PendingInsertion { time }

    @Test
    fun onlyOriginAppCanReceiveIt() {
        pending.put("cipher", "chat.app")
        assertNull(pending.forHost("other.app"))
        assertNull(pending.forAutoInsertion("other.app"))
        assertEquals("cipher", pending.forHost("chat.app")?.text)
    }

    @Test
    fun autoInsertionExpires_butManualRemains() {
        pending.put("cipher", "chat.app")
        time += PendingInsertion.AUTO_WINDOW_MS
        assertNotNull(pending.forAutoInsertion("chat.app"))
        time += 1
        assertNull(pending.forAutoInsertion("chat.app"))
        assertNotNull(pending.forHost("chat.app"))
    }

    @Test
    fun clear_removesInsertedText() {
        pending.put("cipher", "chat.app")
        pending.clear(pending.forHost("chat.app")!!)
        assertNull(pending.forHost("chat.app"))
    }

    @Test
    fun newMessageReplacesOld_andSurvivesLateClear() {
        pending.put("first", "chat.app")
        val first = pending.forHost("chat.app")!!
        time += 1
        pending.put("second", "chat.app")
        pending.clear(first)
        assertEquals("second", pending.forHost("chat.app")?.text)
    }
}
