// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/Hashes.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** The protocol's digests and HMAC. Several parts are equivalent to their bytes concatenated. */
internal object Hashes {

    fun sha256(vararg parts: ByteArray): ByteArray = digest("SHA-256", parts)

    fun sha512(vararg parts: ByteArray): ByteArray = digest("SHA-512", parts)

    fun hmacSha256(key: ByteArray, vararg parts: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }

    private fun digest(algorithm: String, parts: Array<out ByteArray>): ByteArray =
        MessageDigest.getInstance(algorithm).run {
            parts.forEach(::update)
            digest()
        }
}

/** Unsigned byte-by-byte order: fixes the same key order on both phones. */
internal fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
    require(a.size == b.size) { "Keys of different sizes" }
    for (i in a.indices) {
        val difference = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
        if (difference != 0) return difference
    }
    return 0
}
