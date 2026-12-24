// core-crypto/src/test/kotlin/com/vaultboard/corecrypto/HashesTest.kt

package com.vaultboard.corecrypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

class HashesTest {

    /** El ratchet de los contactos existentes se calculó con BouncyCastle. */
    @Test
    fun `hmac matches BouncyCastle`() {
        val key = Random.nextBytes(32)
        val data = Random.nextBytes(20)
        val expected = HMac(SHA256Digest()).run {
            init(KeyParameter(key))
            update(0x01)
            update(data, 0, data.size)
            ByteArray(macSize).also { doFinal(it, 0) }
        }
        assertArrayEquals(expected, Hashes.hmacSha256(key, byteArrayOf(0x01), data))
    }

    @Test
    fun `parts are hashed as consecutive bytes`() {
        assertArrayEquals(Hashes.sha256(byteArrayOf(1, 2, 3)), Hashes.sha256(byteArrayOf(1), byteArrayOf(2, 3)))
        assertArrayEquals(Hashes.sha512(byteArrayOf(1, 2, 3)), Hashes.sha512(byteArrayOf(1), byteArrayOf(2, 3)))
    }

    @Test
    fun `comparison is unsigned`() {
        assertTrue(compareUnsigned(byteArrayOf(-1), byteArrayOf(1)) > 0)
        assertEquals(0, compareUnsigned(byteArrayOf(5), byteArrayOf(5)))
    }
}
