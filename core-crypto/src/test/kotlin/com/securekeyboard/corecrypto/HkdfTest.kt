// core-crypto/src/test/kotlin/com/securekeyboard/corecrypto/HkdfTest.kt

package com.securekeyboard.corecrypto

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test

class HkdfTest {

    @Test
    fun `matches RFC 5869 test case 1`() {
        val ikm = "0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b0b".hexToBytes()
        val salt = "000102030405060708090a0b0c".hexToBytes()
        val info = "f0f1f2f3f4f5f6f7f8f9".hexToBytes()
        val expectedOkm =
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865".hexToBytes()

        val okm = Hkdf.derive(ikm, salt, info, outputLengthBytes = 42)

        assertArrayEquals(expectedOkm, okm)
    }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}