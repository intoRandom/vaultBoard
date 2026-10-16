// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/RatchetInitTest.kt

package com.securekeyboard.corecrypto

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import kotlin.random.Random

class RatchetInitTest {

    @Test
    fun `A and B derive matching cross chains from the same shared secret`() {
        val sharedSecret = Random.nextBytes(32)
        val pubkeyA = byteArrayOf(0x01, 0x02, 0x03)
        val pubkeyB = byteArrayOf(0x0A, 0x0B, 0x0C)

        val chainsAsSeenByA = RatchetInit.deriveInitialChains(sharedSecret, pubkeyA, pubkeyB)
        val chainsAsSeenByB = RatchetInit.deriveInitialChains(sharedSecret, pubkeyB, pubkeyA)

        // A's send chain must equal B's receive chain, and vice versa.
        assertArrayEquals(chainsAsSeenByA.sendChainKey, chainsAsSeenByB.receiveChainKey)
        assertArrayEquals(chainsAsSeenByA.receiveChainKey, chainsAsSeenByB.sendChainKey)
    }

    @Test
    fun `send and receive chains are never identical to each other`() {
        val sharedSecret = Random.nextBytes(32)
        val pubkeyA = byteArrayOf(0x01)
        val pubkeyB = byteArrayOf(0x02)

        val chains = RatchetInit.deriveInitialChains(sharedSecret, pubkeyA, pubkeyB)

        assertFalse(chains.sendChainKey.contentEquals(chains.receiveChainKey))
    }
}