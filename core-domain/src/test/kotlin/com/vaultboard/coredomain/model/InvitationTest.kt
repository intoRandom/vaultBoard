// core-domain/src/test/kotlin/com/vaultboard/coredomain/model/InvitationTest.kt

package com.vaultboard.coredomain.model

import com.vaultboard.coredomain.model.InvitationPeriod.Status
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class InvitationTest {

    private val minute = 60_000L
    private val period = InvitationPeriod(createdAt = 100 * minute, expiresAt = 160 * minute)

    @Test
    fun `valid from its creation until it expires`() {
        assertEquals(Status.VALID, period.statusAt(100 * minute))
        assertEquals(Status.VALID, period.statusAt(160 * minute - 1))
        assertEquals(Status.EXPIRED, period.statusAt(160 * minute))
    }

    @Test
    fun `small clock differences are accepted, large ones are not`() {
        assertEquals(Status.VALID, period.statusAt(95 * minute))
        assertEquals(Status.CLOCK_MISMATCH, period.statusAt(95 * minute - 1))
        val tolerance = InvitationPeriod.CLOCK_TOLERANCE
        assertEquals(Status.VALID, period.statusAt(165 * minute - 1, tolerance))
        assertEquals(Status.EXPIRED, period.statusAt(165 * minute, tolerance))
    }
}
