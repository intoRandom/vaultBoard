package com.vaultboard.corecrypto

import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SafetyNumberTest {

    private val ana = Random.nextBytes(32)
    private val luis = Random.nextBytes(32)

    @Test
    fun `both phones show the same code`() {
        assertEquals(SafetyNumber.of(ana, luis), SafetyNumber.of(luis, ana))
    }

    @Test
    fun `a replaced key gives each phone a different code`() {
        val attacker = Random.nextBytes(32)
        assertNotEquals(SafetyNumber.of(ana, attacker), SafetyNumber.of(luis, attacker))
        assertNotEquals(SafetyNumber.of(ana, luis), SafetyNumber.of(ana, attacker))
    }

    @Test
    fun `always twelve groups of five digits`() {
        repeat(200) {
            val code = SafetyNumber.of(Random.nextBytes(32), Random.nextBytes(32))
            assertEquals(12, code.size)
            assertTrue(code.all { group -> group.length == 5 && group.all(Char::isDigit) })
        }
    }

    /** Value computed separately. If it changes, two versions of the app would stop matching. */
    @Test
    fun `known keys give the known code`() {
        val low = ByteArray(32) { it.toByte() }
        val high = ByteArray(32) { (200 + it).toByte() } // negative bytes in Kotlin: unsigned order
        assertEquals("66619 31934 71219 37900 17424 11342 93375 82810 73942 62922 52681 97564", SafetyNumber.of(high, low).joinToString(" "))
    }
}
