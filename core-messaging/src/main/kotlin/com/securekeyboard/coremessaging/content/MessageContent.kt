// core-messaging/src/main/kotlin/com/securekeyboard/coremessaging/content/MessageContent.kt

package com.securekeyboard.coremessaging.content

/**
 * Lo que viaja dentro del payload cifrado. Hoy solo texto.
 *
 * Soporte de archivos (futuro): agregar un subtipo aquí y un MessageContentCodec que lo
 * serialice. El formato SK1 externo no cambia — el tipo de contenido va dentro del plaintext
 * cifrado, señalizado con una nueva Sk1Header.version para no romper a clientes v1.
 */
sealed interface MessageContent {
    data class Text(val value: String) : MessageContent
}

/** Serializa [MessageContent] a/desde los bytes que se cifran con AEAD. */
interface MessageContentCodec {
    fun encode(content: MessageContent): ByteArray
    fun decode(bytes: ByteArray): MessageContent
}

/** Formato v1 (el actual): el plaintext es texto UTF-8 sin marco. */
object TextContentCodecV1 : MessageContentCodec {
    override fun encode(content: MessageContent): ByteArray = when (content) {
        is MessageContent.Text -> content.value.toByteArray(Charsets.UTF_8)
    }

    override fun decode(bytes: ByteArray): MessageContent =
        MessageContent.Text(String(bytes, Charsets.UTF_8))
}
