// core-format/src/test/kotlin/com/vaultboard/coreformat/Sk1MessageTest.kt

package com.vaultboard.coreformat

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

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

    @Test
    fun `finds messages surrounded by chat text`() {
        val header = Sk1Header(version = Sk1Header.CURRENT_VERSION, ratchetMode = 0, counter = 1L)
        val one = Sk1Message.build(ByteArray(8) { 1 }, header, ByteArray(40) { 1 })
        val two = Sk1Message.build(ByteArray(8) { 2 }, header, ByteArray(40) { 2 })

        val found = Sk1Message.findAll("[22/12, 10:00] Ana: $one\n[22/12, 10:01] Ana: \"$two\" (editado)")

        assertEquals(listOf(Sk1Message.parse(one), Sk1Message.parse(two)), found)
        assertEquals(emptyList<Sk1Message>(), Sk1Message.findAll("hola SK1: nada aquí 10:00:00"))
    }
}
