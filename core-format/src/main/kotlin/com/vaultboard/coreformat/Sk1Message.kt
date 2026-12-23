// core-format/src/main/kotlin/com/vaultboard/coreformat/Sk1Message.kt

package com.vaultboard.coreformat

/**
 * Full SK1 wire format: "SK1:<routingTag>:<header>:<payload>", each segment
 * Base64 (URL-safe, unpadded) encoded. Any text that doesn't match this
 * shape returns null from parse() — malformed or unrelated text is ignored
 * silently, per doc section 3, not treated as an error.
 */
data class Sk1Message(
    val routingTag: ByteArray,
    val header: Sk1Header,
    val payload: ByteArray
) {
    companion object {
        private const val PREFIX = "SK1"
        private const val EXPECTED_SEGMENT_COUNT = 4 // prefix + tag + header + payload

        fun build(routingTag: ByteArray, header: Sk1Header, payload: ByteArray): String {
            val encodedTag = Base64Codec.encode(routingTag)
            val encodedHeader = Base64Codec.encode(header.encode())
            val encodedPayload = Base64Codec.encode(payload)
            return "$PREFIX:$encodedTag:$encodedHeader:$encodedPayload"
        }

        private val PATTERN = Regex("(?<![A-Za-z0-9_-])$PREFIX(?::[A-Za-z0-9_-]+){3}")

        /**
         * Todos los mensajes que contiene [text], en orden. Las apps de chat pueden copiar un mensaje
         * con fecha, nombre o texto alrededor, o varios a la vez.
         */
        fun findAll(text: String): List<Sk1Message> =
            PATTERN.findAll(text).mapNotNull { parse(it.value) }.toList()

        fun parse(rawText: String): Sk1Message? {
            val segments = rawText.split(":")
            if (segments.size != EXPECTED_SEGMENT_COUNT) return null
            if (segments[0] != PREFIX) return null

            return try {
                val routingTag = Base64Codec.decode(segments[1])
                val header = Sk1Header.decode(Base64Codec.decode(segments[2]))
                val payload = Base64Codec.decode(segments[3])
                Sk1Message(routingTag, header, payload)
            } catch (e: IllegalArgumentException) {
                // Invalid Base64 in any segment
                null
            } catch (e: Sk1FormatException) {
                // Header decoded but has wrong size/shape
                null
            }
        }
    }

    // Structural equality on ByteArray fields requires manual override.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Sk1Message) return false
        return routingTag.contentEquals(other.routingTag) &&
            header == other.header &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = routingTag.contentHashCode()
        result = 31 * result + header.hashCode()
        result = 31 * result + payload.contentHashCode()
        return result
    }
}