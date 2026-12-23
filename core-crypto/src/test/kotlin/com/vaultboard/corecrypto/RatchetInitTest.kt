// core-crypto/src/test/kotlin/com/vaultboard/corecrypto/RatchetInitTest.kt

package com.vaultboard.corecrypto

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class RatchetInitTest {

    private val secret = Random.nextBytes(32)
    private val a = Random.nextBytes(32)
    private val b = Random.nextBytes(32)
    private val salt = Random.nextBytes(32)

    @Test
    fun `A and B derive matching cross keys`() {
        val seenByA = RatchetInit.deriveSession(secret, a, b, salt)
        val seenByB = RatchetInit.deriveSession(secret, b, a, salt)

        assertArrayEquals(seenByA.sendChainKey, seenByB.receiveChainKey)
        assertArrayEquals(seenByA.receiveChainKey, seenByB.sendChainKey)
        assertArrayEquals(seenByA.sendTagKey, seenByB.receiveTagKey)
        assertArrayEquals(seenByA.receiveTagKey, seenByB.sendTagKey)
    }

    @Test
    fun `every derived key is distinct`() {
        val s = RatchetInit.deriveSession(secret, a, b, salt)
        val keys = listOf(s.sendChainKey, s.receiveChainKey, s.sendTagKey, s.receiveTagKey).map { it.toList() }
        assertEquals(4, keys.distinct().size)
    }

    @Test
    fun `adding the same contact again never repeats keys`() {
        val first = RatchetInit.deriveSession(secret, a, b, salt)
        val second = RatchetInit.deriveSession(secret, a, b, Random.nextBytes(32))
        assertFalse(first.sendChainKey.contentEquals(second.sendChainKey))
        assertFalse(first.sendTagKey.contentEquals(second.sendTagKey))
    }
}
