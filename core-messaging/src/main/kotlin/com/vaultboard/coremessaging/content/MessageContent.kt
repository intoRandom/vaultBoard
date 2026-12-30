// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/content/MessageContent.kt

package com.vaultboard.coremessaging.content

import com.vaultboard.coreformat.Sk1Header
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * What travels inside the encrypted payload. Each type has its own Sk1Header.version, which is
 * authenticated: one cannot pass for another.
 */
sealed interface MessageContent {
    data class Text(val value: String) : MessageContent

    /** Envelope of a `.vltb` (docs/design.md §14): the file's data and the key of its body. */
    class File(val key: ByteArray, val name: String, val mimeType: String) : MessageContent
}

/** Serializes [MessageContent] to/from the bytes encrypted with AEAD. */
interface MessageContentCodec {
    fun encode(content: MessageContent): ByteArray
    fun decode(bytes: ByteArray): MessageContent

    companion object {
        fun versionOf(content: MessageContent): Byte = when (content) {
            is MessageContent.Text -> Sk1Header.CURRENT_VERSION
            is MessageContent.File -> Sk1Header.FILE_VERSION
        }

        fun forVersion(version: Byte): MessageContentCodec? = when (version) {
            Sk1Header.CURRENT_VERSION -> TextContentCodecV1
            Sk1Header.FILE_VERSION -> FileContentCodec
            else -> null
        }
    }
}

/** Format v1 (the current one): the plaintext is unframed UTF-8 text. */
object TextContentCodecV1 : MessageContentCodec {
    override fun encode(content: MessageContent): ByteArray =
        (content as MessageContent.Text).value.toByteArray(Charsets.UTF_8)

    override fun decode(bytes: ByteArray): MessageContent =
        MessageContent.Text(String(bytes, Charsets.UTF_8))
}

/** compression (1 byte, 0 = none) | key (32) | name | MIME type; texts, with their length. */
object FileContentCodec : MessageContentCodec {
    private const val KEY_SIZE_BYTES = 32
    private const val NO_COMPRESSION = 0
    private const val MAX_NAME_CHARS = 200
    private const val MAX_MIME_CHARS = 100

    override fun encode(content: MessageContent): ByteArray {
        content as MessageContent.File
        require(content.key.size == KEY_SIZE_BYTES)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeByte(NO_COMPRESSION)
            write(content.key)
            // Trimmed from the left to keep the extension.
            writeUTF(content.name.takeLast(MAX_NAME_CHARS))
            writeUTF(content.mimeType.take(MAX_MIME_CHARS))
        }
        return bytes.toByteArray()
    }

    /**
     * Throws [IOException] if it cannot be interpreted. The limits also apply here: the sender may be
     * using a modified app.
     */
    override fun decode(bytes: ByteArray): MessageContent {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val compression = input.readUnsignedByte()
        if (compression != NO_COMPRESSION) throw IOException("Unknown compression: $compression")
        val key = ByteArray(KEY_SIZE_BYTES).also(input::readFully)
        return MessageContent.File(
            key, name = input.readUTF().takeLast(MAX_NAME_CHARS), mimeType = input.readUTF().take(MAX_MIME_CHARS)
        )
    }
}
