// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/SymmetricRatchetTest.kt

package com.securekeyboard.corecrypto

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import kotlin.random.Random

class SymmetricRatchetTest {

    @Test
    fun `each advance produces a distinct message key`() {
        val ratchet = SymmetricRatchet(Random.nextBytes(32))

        val messageKeys = (1..10).map { ratchet.advance() }

        val distinctCount = messageKeys.map { it.toList() }.distinct().size
        assertEquals(10, distinctCount)
    }

    @Test
    fun `two ratchets seeded with the same chain key produce identical sequences`() {
        val seed = Random.nextBytes(32)
        val ratchetA = SymmetricRatchet(seed)
        val ratchetB = SymmetricRatchet(seed.copyOf())

        repeat(5) {
            val keyA = ratchetA.advance()
            val keyB = ratchetB.advance()
            assertEquals(keyA.toList(), keyB.toList())
        }
    }

    @Test
    fun `message key is never equal to the chain key seed`() {
        val seed = Random.nextBytes(32)
        val ratchet = SymmetricRatchet(seed)

        val messageKey = ratchet.advance()

        assertFalse(messageKey.contentEquals(seed))
    }
}