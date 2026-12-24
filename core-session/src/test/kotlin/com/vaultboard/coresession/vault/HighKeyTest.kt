// core-session/src/test/kotlin/com/vaultboard/coresession/vault/HighKeyTest.kt

package com.vaultboard.coresession.vault

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HighKeyTest {

    @Test
    fun `clear zeroizes the key`() {
        val raw = byteArrayOf(1, 2, 3)
        val key = HighKey().apply { replace(raw) }
        key.clear()
        assertNull(key.value)
        assertArrayEquals(ByteArray(3), raw)
    }

    @Test
    fun `replace zeroizes only the previous key`() {
        val first = byteArrayOf(1, 2, 3)
        val second = byteArrayOf(4, 5, 6)
        val key = HighKey().apply { replace(first) }
        key.replace(second)
        assertArrayEquals(ByteArray(3), first)
        assertSame(second, key.value)
        assertArrayEquals(byteArrayOf(4, 5, 6), second)
    }

    @Test
    fun `replacing a key with itself keeps it`() {
        val raw = byteArrayOf(1, 2, 3)
        val key = HighKey().apply { replace(raw) }
        key.replace(raw)
        assertArrayEquals(byteArrayOf(1, 2, 3), key.value)
    }
}
