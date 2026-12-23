package com.vaultboard.coreformat

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class VltbFileTest {

    private fun file(envelope: String = "SK1:a:b:c"): ByteArray =
        ByteArrayOutputStream().also { VltbFile.writeHeader(it, envelope) }.toByteArray()

    private fun read(bytes: ByteArray) = VltbFile.readHeader(ByteArrayInputStream(bytes))

    @Test
    fun `reads the envelope and stops where the body starts`() {
        val input = ByteArrayInputStream(file() + byteArrayOf(42))
        assertEquals(VltbFile.Header.Valid("SK1:a:b:c"), VltbFile.readHeader(input))
        assertEquals(42, input.read())
    }

    @Test
    fun `other or cut files are not vltb`() {
        assertEquals(VltbFile.Header.NotVltb, read(ByteArray(0)))
        assertEquals(VltbFile.Header.NotVltb, read("%PDF-1.7 something".toByteArray()))
        for (size in 0 until file().size) assertEquals(VltbFile.Header.NotVltb, read(file().copyOf(size)), "size=$size")
    }

    @Test
    fun `a newer version is reported as such`() {
        assertEquals(VltbFile.Header.UnsupportedVersion, read(file().also { it[4] = 2 }))
    }

    @Test
    fun `an abusive envelope length is rejected`() {
        val abusive = file().also { it[5] = 0xFF.toByte(); it[6] = 0xFF.toByte() } + ByteArray(70_000)
        assertEquals(VltbFile.Header.NotVltb, read(abusive))
        assertEquals(VltbFile.Header.NotVltb, read(file().also { it[5] = 0; it[6] = 0 }))
    }
}
