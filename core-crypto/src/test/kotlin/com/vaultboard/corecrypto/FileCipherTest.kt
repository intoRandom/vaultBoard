package com.vaultboard.corecrypto

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import javax.crypto.AEADBadTagException
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class FileCipherTest {

    private val key = FileCipher.newKey()
    private val chunk = FileCipher.CHUNK_SIZE_BYTES
    private val sealedChunk = chunk + FileCipher.TAG_SIZE_BYTES

    private fun encrypt(plain: ByteArray, maxBytes: Long = Long.MAX_VALUE): ByteArray =
        ByteArrayOutputStream().also { FileCipher.encrypt(key, ByteArrayInputStream(plain), it, maxBytes) }.toByteArray()

    private fun decrypt(encrypted: ByteArray, key: ByteArray = this.key): ByteArray =
        ByteArrayOutputStream().also { FileCipher.decrypt(key, ByteArrayInputStream(encrypted), it) }.toByteArray()

    @Test
    fun `round trip around the chunk limits`() {
        for (size in listOf(0, 1, chunk - 1, chunk, chunk + 1, chunk * 2, chunk * 2 + 5)) {
            val plain = Random.nextBytes(size)
            assertArrayEquals(plain, decrypt(encrypt(plain)), "size=$size")
            assertEquals(size.toLong(), FileCipher.plainSize(encrypt(plain).size.toLong()))
        }
    }

    @Test
    fun `a stream that returns few bytes at a time gives the same result`() {
        val plain = Random.nextBytes(chunk + 100)
        val slow = object : InputStream() {
            private val source = ByteArrayInputStream(plain)
            override fun read(): Int = source.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = source.read(b, off, minOf(len, 1000))
        }
        val output = ByteArrayOutputStream()
        assertEquals(plain.size.toLong(), FileCipher.encrypt(key, slow, output, Long.MAX_VALUE))
        assertArrayEquals(encrypt(plain), output.toByteArray())
    }

    @Test
    fun `altered, cut, reordered or extended files are rejected`() {
        val encrypted = encrypt(Random.nextBytes(chunk * 3))
        val chunks = encrypted.toList().chunked(sealedChunk).map { it.toByteArray() }
        val broken = mapOf(
            "altered" to encrypted.copyOf().also { it[sealedChunk + 7] = (it[sealedChunk + 7] + 1).toByte() },
            "cut at a chunk limit" to chunks[0] + chunks[1],
            "cut inside a chunk" to encrypted.copyOf(encrypted.size - 1),
            "reordered" to chunks[1] + chunks[0] + chunks[2],
            "extended" to encrypted + chunks[2],
            "empty" to ByteArray(0)
        )
        for ((case, bytes) in broken) assertThrows<AEADBadTagException>(case) { decrypt(bytes) }
        assertThrows<AEADBadTagException> { decrypt(encrypted, FileCipher.newKey()) }
    }

    @Test
    fun `the size limit is exact`() {
        assertEquals(chunk + 10 + 2 * FileCipher.TAG_SIZE_BYTES, encrypt(ByteArray(chunk + 10), maxBytes = chunk + 10L).size)
        assertThrows<FileTooLargeException> { encrypt(ByteArray(chunk + 11), maxBytes = chunk + 10L) }
        assertThrows<FileTooLargeException> { encrypt(ByteArray(11), maxBytes = 10) }
    }
}
