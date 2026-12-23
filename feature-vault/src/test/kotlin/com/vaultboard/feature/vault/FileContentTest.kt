package com.vaultboard.feature.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileContentTest {

    private fun bytes(text: String) = text.toByteArray(Charsets.ISO_8859_1)

    @Test
    fun kind_comesFromTheContent() {
        assertEquals(FileKind.PDF, fileKindOf(bytes("%PDF-1.7")))
        assertEquals(FileKind.IMAGE, fileKindOf(bytes("\u00FF\u00D8\u00FF\u00E0")))
        assertEquals(FileKind.IMAGE, fileKindOf(bytes("\u0089PNG\r\n\u001A\n")))
        assertEquals(FileKind.IMAGE, fileKindOf(bytes("RIFF1234WEBPVP8 ")))
        assertEquals(FileKind.IMAGE, fileKindOf(bytes("\u0000\u0000\u0000\u0018ftypheic")))
        assertEquals(FileKind.OTHER, fileKindOf(bytes("\u0000\u0000\u0000\u0018ftypisom"))) // MP4
        assertEquals(FileKind.OTHER, fileKindOf(bytes("RIFF1234WAVE")))
        assertEquals(FileKind.OTHER, fileKindOf(ByteArray(0)))
    }

    @Test
    fun text_onlyIfReadable() {
        assertEquals("año\n\tfin", textOf("año\n\tfin".toByteArray()))
        assertEquals("", textOf(ByteArray(0)))
        assertNull(textOf(byteArrayOf(0x50, 0x4B, 3, 4))) // ZIP
        assertNull(textOf(byteArrayOf(0xC3.toByte(), 0x28)))
    }

    @Test
    fun fileNames_cannotHidePathsOrTheirExtension() {
        assertEquals("informe año.pdf", safeFileName("informe año.pdf"))
        assertEquals("_.._x.txt", safeFileName("../../x.txt".let { "/../x.txt" }))
        assertEquals("fotogpj.exe", safeFileName("foto\u202Egpj.exe"))
        assertEquals("file", safeFileName("\u0000 .. "))
    }

    @Test
    fun incoming_onlyFromOtherApps() {
        val own = "com.vaultboard.app"
        assertTrue(isForeignContent("content", "com.whatsapp.provider.media", own))
        assertFalse(isForeignContent("content", "$own.fileprovider", own))
        assertFalse(isForeignContent("content", "0@$own.fileprovider", own))
        assertFalse(isForeignContent("file", "", own))
        assertFalse(isForeignContent("content", null, own))
    }
}
