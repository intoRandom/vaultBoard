// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/FileContent.kt

package com.vaultboard.feature.vault

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

internal enum class FileKind { IMAGE, PDF, OTHER }

/** Decide por los primeros bytes: el nombre y el tipo los declara quien lo envía. */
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

/** El texto, o null si [bytes] no es UTF-8 legible. */
internal fun textOf(bytes: ByteArray): String? = try {
    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
        .takeUnless { text -> text.any { it < ' ' && it !in "\n\r\t\u000C" } }
} catch (e: CharacterCodingException) {
    null
}

/**
 * Nombre que se puede mostrar y usar al exportar. Lo elige quien envía el archivo: sin rutas ni
 * caracteres invisibles, que pueden disfrazar la extensión ("fotoexe.jpg" con el orden invertido).
 */
internal fun safeFileName(name: String): String =
    name.map { if (it in "/\\:*?\"<>|") '_' else it }
        .filterNot { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }
        .joinToString("").trim().trimStart('.').ifEmpty { "file" }
