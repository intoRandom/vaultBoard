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
    fun `always eight groups of five digits`() {
        repeat(200) {
            val code = SafetyNumber.of(Random.nextBytes(32), Random.nextBytes(32))
            assertEquals(8, code.size)
            assertTrue(code.all { group -> group.length == 5 && group.all(Char::isDigit) })
        }
    }

    /** Valor calculado aparte. Si cambia, dos versiones de la app dejarían de coincidir. */
    @Test
    fun `known keys give the known code`() {
        val low = ByteArray(32) { it.toByte() }
        val high = ByteArray(32) { (200 + it).toByte() } // bytes negativos en Kotlin: orden sin signo
        assertEquals("35533 70934 00345 48682 47604 46214 35390 36227", SafetyNumber.of(high, low).joinToString(" "))
    }
}
