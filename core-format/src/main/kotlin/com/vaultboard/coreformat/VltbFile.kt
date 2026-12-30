// core-format/src/main/kotlin/com/vaultboard/coreformat/VltbFile.kt

package com.vaultboard.coreformat

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

/**
 * Beginning of a `.vltb` file (docs/design.md §14):
 *
 *   "VLTB" | version (1 byte) | envelope length (2 bytes) | envelope | encrypted body
 *
 * The envelope is an SK1 message ([Sk1Header.FILE_VERSION]) with the key of the body. This module does
 * not interpret either of them.
 */
object VltbFile {

    const val EXTENSION = "vltb"

    /** Chats don't know the extension: it travels as any other file. */
    const val MIME_TYPE = "application/octet-stream"
    const val CURRENT_VERSION = 1

    /** Maximum size of the original. */
    const val MAX_CONTENT_BYTES = 100L * 1024 * 1024

    /** For display: 100 MiB would be shown as "105 MB". */
    const val MAX_CONTENT_LABEL = "${MAX_CONTENT_BYTES / (1024 * 1024)} MB"

    /** Maximum size of the `.vltb`: the original plus what encryption and the header add. */
    const val MAX_FILE_BYTES = MAX_CONTENT_BYTES + 1024 * 1024
    private val MAGIC = "VLTB".toByteArray(Charsets.US_ASCII)

    /** Far above a real envelope; avoids allocating memory because of a malicious file. */
    private const val MAX_ENVELOPE_BYTES = 8 * 1024

    sealed interface Header {
        data class Valid(val envelope: String) : Header
        data object NotVltb : Header
        data object UnsupportedVersion : Header
    }

    /** Writes the beginning; the body goes next. */
    fun writeHeader(output: OutputStream, envelope: String) {
        val bytes = envelope.toByteArray(Charsets.US_ASCII)
        require(bytes.size in 1..MAX_ENVELOPE_BYTES) { "Envelope of ${bytes.size} bytes" }
        DataOutputStream(output).apply {
            write(MAGIC)
            writeByte(CURRENT_VERSION)
            writeShort(bytes.size)
            write(bytes)
            flush()
        }
    }

    fun hasMagic(start: ByteArray): Boolean = start.size >= MAGIC.size && MAGIC.indices.all { start[it] == MAGIC[it] }

    /** If valid, leaves [input] at the start of the body. */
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
