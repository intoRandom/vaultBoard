package com.vaultboard.corestorage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SqlCipherRawKeyTest {

    @Test
    fun encode_producesSqlCipherRawKeyLiteral() {
        val key = ByteArray(32) { (it * 8 + 7).toByte() }
        val expected = "x'" + key.joinToString("") { "%02x".format(it) } + "'"

        assertEquals(expected, String(SqlCipherRawKey.encode(key), Charsets.US_ASCII))
    }

    @Test
    fun encode_rejectsWrongSize() {
        assertThrows(IllegalArgumentException::class.java) { SqlCipherRawKey.encode(ByteArray(16)) }
    }
}
