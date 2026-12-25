// core-messaging/src/main/kotlin/com/vaultboard/coremessaging/content/MessageContent.kt

package com.vaultboard.coremessaging.content

import com.vaultboard.coreformat.Sk1Header
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Lo que viaja dentro del payload cifrado. Cada tipo tiene su Sk1Header.version, que va autenticada:
 * uno no puede hacerse pasar por otro.
 */
sealed interface MessageContent {
    data class Text(val value: String) : MessageContent

    /** Sobre de un `.vltb` (definitions.md §14): los datos del archivo y la clave de su cuerpo. */
    class File(val key: ByteArray, val name: String, val mimeType: String) : MessageContent
}

/** Serializa [MessageContent] a/desde los bytes que se cifran con AEAD. */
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

/** Formato v1 (el actual): el plaintext es texto UTF-8 sin marco. */
object TextContentCodecV1 : MessageContentCodec {
    override fun encode(content: MessageContent): ByteArray =
        (content as MessageContent.Text).value.toByteArray(Charsets.UTF_8)

    override fun decode(bytes: ByteArray): MessageContent =
        MessageContent.Text(String(bytes, Charsets.UTF_8))
}

/** compresión (1 byte, 0 = ninguna) | clave (32) | nombre | tipo MIME; los textos, con su longitud. */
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
            // Se recorta por la izquierda para conservar la extensión.
            writeUTF(content.name.takeLast(MAX_NAME_CHARS))
            writeUTF(content.mimeType.take(MAX_MIME_CHARS))
        }
        return bytes.toByteArray()
    }

    /**
     * Lanza [IOException] si no se puede interpretar. Los límites se aplican también aquí: quien envía
     * puede usar una app modificada.
     */
    override fun decode(bytes: ByteArray): MessageContent {
        val input = DataInputStream(ByteArrayInputStream(bytes))
        val compression = input.readUnsignedByte()
        if (compression != NO_COMPRESSION) throw IOException("Compresión desconocida: $compression")
        val key = ByteArray(KEY_SIZE_BYTES).also(input::readFully)
        return MessageContent.File(
            key, name = input.readUTF().takeLast(MAX_NAME_CHARS), mimeType = input.readUTF().take(MAX_MIME_CHARS)
        )
    }
}
