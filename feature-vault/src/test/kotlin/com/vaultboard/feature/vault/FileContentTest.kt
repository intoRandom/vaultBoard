package com.vaultboard.feature.vault

import java.io.File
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

    @Test
    fun longNames_alwaysShowTheirExtension() {
        assertEquals("informe año.pdf", shownFileName("informe año.pdf"))
        val shown = shownFileName("foto.jpg" + " ".repeat(180) + "instalar.apk")
        assertEquals(40, shown.length)
        assertTrue(shown.startsWith("foto.jpg") && shown.endsWith("instalar.apk"))
    }

    @Test
    fun textPages_areLimited_andLoseNothing() {
        val texts = listOf(
            "", "una línea", "\n".repeat(1_000_000), "x".repeat(25_001), "a" + "😀".repeat(12_000),
            (1..5_000).joinToString("\n") { "línea $it" }, "y".repeat(9_999) + "\n" + "z".repeat(50)
        )
        for (text in texts) {
            val pages = textPages(text)
            assertEquals(text, pages.joinToString(""))
            assertTrue(pages.all { page -> page.length <= 10_000 && page.count { it == '\n' } <= 200 })
            assertTrue(pages.none { it.lastOrNull()?.isHighSurrogate() == true })
        }
        assertEquals(listOf(""), textPages(""))
        assertTrue(textPages(texts[5]).dropLast(1).all { it.endsWith("\n") })
    }

    @Test
    fun waitingFiles_areNeverReplaced_andOpenInOrder() {
        val queue = FileQueue()
        val files = (1..FileQueue.MAX_FILES).map { File("f$it") }
        files.forEach { assertTrue(queue.add(it)) }
        assertFalse(queue.add(File("otro")))
        assertFalse(File("otro") in queue)
        for (file in files) {
            assertEquals(file, queue.next.value)
            assertTrue(file in queue)
            queue.remove(file)
        }
        assertNull(queue.next.value)
        assertTrue(queue.add(File("otro")))
    }
}
