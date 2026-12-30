// core-format/src/main/kotlin/com/vaultboard/coreformat/VltbFile.kt

package com.vaultboard.coreformat

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Principio de un archivo `.vltb` (definitions.md §14):
 *
 *   "VLTB" | versión (1 byte) | longitud del sobre (2 bytes) | sobre | cuerpo cifrado
 *
 * El sobre es un mensaje SK1 ([Sk1Header.FILE_VERSION]) con la clave del cuerpo. Este módulo no
 * interpreta ninguno de los dos.
 */
object VltbFile {

    const val EXTENSION = "vltb"

    /** Los chats no conocen la extensión: viaja como un archivo cualquiera. */
    const val MIME_TYPE = "application/octet-stream"
    const val CURRENT_VERSION = 1

    /** Tamaño máximo del original. */
    const val MAX_CONTENT_BYTES = 100L * 1024 * 1024

    /** Para mostrarlo: 100 MiB se verían como "105 MB". */
    const val MAX_CONTENT_LABEL = "${MAX_CONTENT_BYTES / (1024 * 1024)} MB"

    /** Tamaño máximo del `.vltb`: el original más lo que añaden el cifrado y la cabecera. */
    const val MAX_FILE_BYTES = MAX_CONTENT_BYTES + 1024 * 1024
    private val MAGIC = "VLTB".toByteArray(Charsets.US_ASCII)

    /** Muy por encima de un sobre real; evita reservar memoria por un archivo malicioso. */
    private const val MAX_ENVELOPE_BYTES = 8 * 1024

    sealed interface Header {
        data class Valid(val envelope: String) : Header
        data object NotVltb : Header
        data object UnsupportedVersion : Header
    }

    /** Escribe el principio; a continuación va el cuerpo. */
    fun writeHeader(output: OutputStream, envelope: String) {
        val bytes = envelope.toByteArray(Charsets.US_ASCII)
        require(bytes.size in 1..MAX_ENVELOPE_BYTES) { "Sobre de ${bytes.size} bytes" }
        DataOutputStream(output).apply {
            write(MAGIC)
            writeByte(CURRENT_VERSION)
            writeShort(bytes.size)
            write(bytes)
            flush()
        }
    }

    fun hasMagic(start: ByteArray): Boolean = start.size >= MAGIC.size && MAGIC.indices.all { start[it] == MAGIC[it] }

    /** Si es válido, deja [input] al comienzo del cuerpo. */
    fun readHeader(input: InputStream): Header {
        val data = DataInputStream(input)
        return try {
            val magic = ByteArray(MAGIC.size).also(data::readFully)
            if (!hasMagic(magic)) return Header.NotVltb
            if (data.readUnsignedByte() != CURRENT_VERSION) return Header.UnsupportedVersion
            val size = data.readUnsignedShort()
            if (size !in 1..MAX_ENVELOPE_BYTES) return Header.NotVltb
            Header.Valid(String(ByteArray(size).also(data::readFully), Charsets.US_ASCII))
        } catch (e: EOFException) {
            Header.NotVltb
        }
    }
}
