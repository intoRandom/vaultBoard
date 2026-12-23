// core-domain/src/test/kotlin/com/vaultboard/coredomain/model/AnsweredInvitationTest.kt

package com.vaultboard.coredomain.model

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class AnsweredInvitationTest {

    private val answered = AnsweredInvitation(byteArrayOf(1, 2), byteArrayOf(3, 4))

    @Test
    fun `only the same invitation repeats its reply`() {
        assertArrayEquals(byteArrayOf(3, 4), answered.responseNonceFor(byteArrayOf(1, 2)))
        assertNull(answered.responseNonceFor(byteArrayOf(9, 9)))
    }

    @Test
    fun `it survives ratchet steps`() {
        val key = ByteArray(32)
        val state = RatchetState(1, key, key, key, key, answered = answered)
        assertSame(answered, state.copy(counterSend = 1).answered)
    }
}
