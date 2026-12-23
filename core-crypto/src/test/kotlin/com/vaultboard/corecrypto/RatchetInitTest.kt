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

    private val kemSecret = Random.nextBytes(32)
    private val kemKey = Random.nextBytes(1184)
    private val kemCiphertext = Random.nextBytes(1088)

    private fun postQuantum(
        local: ByteArray = a, remote: ByteArray = b, x25519: ByteArray = secret, kem: ByteArray = kemSecret,
        key: ByteArray = kemKey, ciphertext: ByteArray = kemCiphertext
    ) = RatchetInit.derivePostQuantumSession(x25519, kem, key, ciphertext, local, remote, salt)

    @Test
    fun `post-quantum - A and B derive matching cross keys`() {
        val seenByA = postQuantum(a, b)
        val seenByB = postQuantum(b, a)
        assertArrayEquals(seenByA.sendChainKey, seenByB.receiveChainKey)
        assertArrayEquals(seenByA.receiveTagKey, seenByB.sendTagKey)
    }

    @Test
    fun `post-quantum - every ingredient changes the keys`() {
        val variants = listOf(
            postQuantum(), postQuantum(x25519 = Random.nextBytes(32)), postQuantum(kem = Random.nextBytes(32)),
            postQuantum(key = Random.nextBytes(1184)), postQuantum(ciphertext = Random.nextBytes(1088)),
            RatchetInit.deriveSession(secret, a, b, salt)
        )
        assertEquals(variants.size, variants.map { it.sendChainKey.toList() }.distinct().size)
    }

    /** Calculados aparte. Si cambian, dos versiones de la app dejarían de entenderse. */
    @Test
    fun `known inputs give the known keys`() {
        fun run(start: Int) = ByteArray(32) { (start + it).toByte() }
        fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
        assertEquals(
            "6c6cca0b915ef9106b3c02d25bf586236eb24883d71a301513b8ade0c054fc3d",
            RatchetInit.deriveSession(run(50), run(0), run(200), run(90)).sendChainKey.hex()
        )
        assertEquals(
            "723a7a2fef38ffbc0ffb5470a05f84415c1fa71df39fbd8a74b7bc74f1b7f81d",
            RatchetInit.derivePostQuantumSession(
                run(50), run(120), ByteArray(1184) { 7 }, ByteArray(1088) { 9 }, run(0), run(200), run(90)
            ).sendChainKey.hex()
        )
    }
}
