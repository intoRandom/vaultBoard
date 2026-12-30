// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/FileContent.kt

package com.vaultboard.feature.vault

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal enum class FileKind { IMAGE, PDF, OTHER }

/** Decides by the first bytes: the name and the type are declared by the sender. */
internal fun fileKindOf(head: ByteArray): FileKind {
    fun has(offset: Int, text: String) = head.size >= offset + text.length &&
        text.indices.all { head[offset + it] == text[it].code.toByte() }
    return when {
        has(0, "%PDF-") -> FileKind.PDF
        has(0, "\u00FF\u00D8\u00FF") -> FileKind.IMAGE // JPEG
        has(0, "\u0089PNG\r\n") -> FileKind.IMAGE
        has(0, "GIF8") -> FileKind.IMAGE
        has(0, "RIFF") && has(8, "WEBP") -> FileKind.IMAGE
        has(4, "ftyp") && listOf("heic", "heix", "mif1", "avif").any { has(8, it) } -> FileKind.IMAGE
        else -> FileKind.OTHER
    }
}

/** The text, or null if [bytes] is not readable UTF-8. */
internal fun textOf(bytes: ByteArray): String? = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        .takeUnless { text -> text.any { it < ' ' && it !in "\n\r\t\u000C" } }
} catch (e: CharacterCodingException) {
    null
}

/**
 * Name that can be shown and used when exporting. It is chosen by the file's sender: no paths and no
 * invisible characters, which can disguise the extension ("photoexe.jpg" with reversed order).
 */
internal fun safeFileName(name: String): String =
    name.map { if (it in "/\\:*?\"<>|") '_' else it }
        .filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
        .joinToString("").trim().trimStart('.').ifEmpty { "file" }

private const val MAX_SHOWN_NAME_CHARS = 40
private const val SHOWN_NAME_END_CHARS = 15

/** Name for display. If long, it is cut in the middle: the end, with the extension, is always visible. */
internal fun shownFileName(name: String): String =
    if (name.length <= MAX_SHOWN_NAME_CHARS) name
    else name.take(MAX_SHOWN_NAME_CHARS - SHOWN_NAME_END_CHARS - 1) + "…" + name.takeLast(SHOWN_NAME_END_CHARS)

private const val PAGE_CHARS = 10_000
private const val PAGE_LINES = 200

/**
 * Splits [text] into pages, at the end of a line if possible: showing a text with a huge number of lines
 * at once would freeze the app and the keyboard. The pages together are the full text.
 */
internal fun textPages(text: String): List<String> = buildList {
    var start = 0
    do {
        val limit = minOf(start + PAGE_CHARS, text.length)
        var end = start
        var lines = 0
        var next = start
        while (next < limit && lines < PAGE_LINES) {
            if (text[next++] == '\n') {
                lines++
                end = next
            }
        }
        if (next == text.length) end = next
        else if (end == start) end = if (text[next - 1].isHighSurrogate()) next - 1 else next
        add(text.substring(start, end))
        start = end
    } while (start < text.length)
}
