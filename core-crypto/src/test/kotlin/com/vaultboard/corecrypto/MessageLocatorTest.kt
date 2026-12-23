// core-crypto/src/test/kotlin/com/vaultboard/corecrypto/MessageLocatorTest.kt

package com.vaultboard.corecrypto

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class MessageLocatorTest {

    private val key = Random.nextBytes(32)
    private val nonce = Random.nextBytes(12)

    @Test
    fun `locates any position without walking the chain`() {
        for (position in listOf(0L, 1L, 57L, 1_000_000L)) {
            val masked = MessageLocator.mask(key, nonce, position)
            assertEquals(position, MessageLocator.locate(key, MessageLocator.tag(key, position), nonce, masked))
        }
    }

    @Test
    fun `another key never locates the message`() {
        val masked = MessageLocator.mask(key, nonce, 3)
        assertNull(MessageLocator.locate(Random.nextBytes(32), MessageLocator.tag(key, 3), nonce, masked))
    }

    @Test
    fun `tag rotates and position is hidden`() {
        assertFalse(MessageLocator.tag(key, 1).contentEquals(MessageLocator.tag(key, 2)))
        assertNotEquals(MessageLocator.mask(key, nonce, 1), MessageLocator.mask(key, Random.nextBytes(12), 1))
    }
}
