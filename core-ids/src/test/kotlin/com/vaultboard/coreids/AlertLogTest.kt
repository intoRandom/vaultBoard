package com.vaultboard.coreids

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertLogTest {

    private val root = Risk(RiskType.ROOT)
    private val service = Risk(RiskType.ACCESSIBILITY, "com.a/.S", "A (com.a)")
    private val otherService = Risk(RiskType.ACCESSIBILITY, "com.b/.S", "B (com.b)")

    private fun record(log: List<Alert>, vararg risks: Risk, now: Long, muted: Set<RiskType> = emptySet()) =
        AlertLog.record(log, risks.toSet(), now, muted)

    @Test
    fun newRisks_warn_unlessTheirTypeStartsMuted() {
        val log = record(emptyList(), root, Risk(RiskType.EMULATOR), now = 1, muted = setOf(RiskType.EMULATOR))
        assertFalse(log.first { it.risk == root }.muted)
        assertTrue(log.first { it.risk.type == RiskType.EMULATOR }.muted)
    }

    @Test
    fun muting_affectsOnlyThatService() {
        val log = AlertLog.setMuted(record(emptyList(), service, otherService, now = 1), service, true)
        assertTrue(log.first { it.risk == service }.muted)
        assertFalse(log.first { it.risk == otherService }.muted)
    }

    @Test
    fun anImpostorWithTheSameName_warnsAgain() {
        fun signedBy(signer: String) = Risk(RiskType.ACCESSIBILITY, serviceIdentity("com.a/.S", listOf(signer)), "A (com.a)")
        val muted = AlertLog.setMuted(record(emptyList(), signedBy("aa"), now = 1), signedBy("aa"), true)
        assertFalse(record(muted, signedBy("bb"), now = 2).first { it.risk == signedBy("bb") }.muted)
        assertTrue(record(muted, signedBy("aa"), now = 2).single().muted)
    }

    @Test
    fun aRiskThatComesBack_keepsItsSwitchAndFirstDate() {
        val muted = AlertLog.setMuted(record(emptyList(), root, now = 1), root, true)
        val gone = record(muted, now = 2)
        assertEquals(1L, gone.single().lastSeen)
        val back = record(gone, root, now = 3).single()
        assertTrue(back.muted)
        assertEquals(1L, back.firstSeen)
        assertEquals(3L, back.lastSeen)
    }

    @Test
    fun history_isBounded_butKeepsWhatIsPresent() {
        val old = (1..80).fold(emptyList<Alert>()) { log, i ->
            record(log, Risk(RiskType.ACCESSIBILITY, "s$i"), now = i.toLong())
        }
        val log = record(old, root, now = 100)
        assertEquals(50, log.size)
        assertEquals(root, log.first().risk)
    }

    @Test
    fun entries_surviveStorage_andBrokenOnesAreDropped() {
        val alert = Alert(service, firstSeen = 1, lastSeen = 2, muted = true)
        val restored = AlertLog.decode(AlertLog.encode(alert))
        assertEquals(alert, restored)
        assertEquals("A (com.a)", restored?.risk?.label)
        assertNull(AlertLog.decode("garbage"))
        assertNull(AlertLog.decode(AlertLog.encode(alert).replace("ACCESSIBILITY", "UNKNOWN")))
    }
}
