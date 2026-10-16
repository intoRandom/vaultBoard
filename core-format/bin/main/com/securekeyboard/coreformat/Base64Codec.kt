// core-format/src/main/kotlin/com/securekeyboard/coreformat/Base64Codec.kt

package com.securekeyboard.coreformat

import java.util.Base64

/**
 * URL-safe, unpadded Base64 — plain ASCII output (safe UTF-8 subset), no
 * collision with the ':' delimiter used in the SK1 wire format. Standard
 * JVM implementation, no new dependency.
 */
object Base64Codec {
    fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun decode(text: String): ByteArray = Base64.getUrlDecoder().decode(text)
}
