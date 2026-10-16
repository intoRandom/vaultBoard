// core-format/src/test/kotlin/com/securekeyboard/coreformat/Base64CodecTest.kt

package com.securekeyboard.coreformat

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class Base64CodecTest {

    @Test
    fun `round trip encode then decode preserves original bytes`() {
        val original = Random.nextBytes(32)

        val decoded = Base64Codec.decode(Base64Codec.encode(original))

        assertArrayEquals(original, decoded)
    }

    @Test
    fun `encoded output contains no colon and is plain ASCII`() {
        val bytes = Random.nextBytes(64)

        val encoded = Base64Codec.encode(bytes)

        assertFalse(encoded.contains(":"))
        assertTrue(encoded.all { it.code in 0..127 })
    }
}