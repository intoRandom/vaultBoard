// core-format/src/test/kotlin/com/securekeyboard/coreformat/Sk1MessageTest.kt

package com.securekeyboard.coreformat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.random.Random

class Sk1MessageTest {

    @Test
    fun `build then parse round trip preserves all fields`() {
        val routingTag = Random.nextBytes(8)
        val header = Sk1Header(version = 1, ratchetMode = 1, counter = 7L)
        val payload = "mensaje cifrado de prueba".toByteArray()

        val rawText = Sk1Message.build(routingTag, header, payload)
        val parsed = Sk1Message.parse(rawText)

        assertEquals(Sk1Message(routingTag, header, payload), parsed)
    }

    @Test
    fun `arbitrary non-SK1 text returns null`() {
        assertNull(Sk1Message.parse("hola, como estas?"))
        assertNull(Sk1Message.parse(""))
    }

    @Test
    fun `truncated or malformed SK1-like text returns null instead of throwing`() {
        assertNull(Sk1Message.parse("SK1:onlyonesegment"))
        assertNull(Sk1Message.parse("SK1:not-base64-!!:not-base64-!!:not-base64-!!"))
        assertNull(Sk1Message.parse("SK1::::"))
    }
}