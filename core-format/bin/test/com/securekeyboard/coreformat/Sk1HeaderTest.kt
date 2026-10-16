// core-format/src/test/kotlin/com/securekeyboard/coreformat/Sk1HeaderTest.kt

package com.securekeyboard.coreformat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class Sk1HeaderTest {

    @Test
    fun `round trip encode then decode preserves all fields`() {
        val header = Sk1Header(version = Sk1Header.CURRENT_VERSION, ratchetMode = 1, counter = 42L)

        val decoded = Sk1Header.decode(header.encode())

        assertEquals(header, decoded)
    }

    @Test
    fun `handles counter at zero and at max value`() {
        val headerZero = Sk1Header(version = 1, ratchetMode = 1, counter = 0L)
        val headerMax = Sk1Header(version = 1, ratchetMode = 1, counter = Long.MAX_VALUE)

        assertEquals(headerZero, Sk1Header.decode(headerZero.encode()))
        assertEquals(headerMax, Sk1Header.decode(headerMax.encode()))
    }

    @Test
    fun `rejects payload of wrong size`() {
        assertThrows(Sk1FormatException::class.java) {
            Sk1Header.decode(byteArrayOf(1, 2, 3))
        }
    }
}