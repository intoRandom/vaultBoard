// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/RoutingTagTest.kt

package com.securekeyboard.corecrypto

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import kotlin.random.Random

class RoutingTagTest {
    @Test
    fun `same chain key always derives the same tag`() {
        val chainKey = Random.nextBytes(32)

        val tag1 = RoutingTag.derive(chainKey)
        val tag2 = RoutingTag.derive(chainKey.copyOf())

        assertArrayEquals(tag1, tag2)
    }

    @Test
    fun `different chain keys derive different tags`() {
        val chainKeyA = Random.nextBytes(32)
        val chainKeyB = Random.nextBytes(32)

        val tagA = RoutingTag.derive(chainKeyA)
        val tagB = RoutingTag.derive(chainKeyB)

        assertFalse(tagA.contentEquals(tagB))
    }
}
