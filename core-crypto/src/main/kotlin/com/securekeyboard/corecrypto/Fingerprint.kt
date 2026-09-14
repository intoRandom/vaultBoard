// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/Fingerprint.kt

package com.securekeyboard.corecrypto

import java.security.MessageDigest

/**
 * Derives a display/lookup fingerprint from a contact's public key — SHA-256, truncated, hex
 * encoded. Distinct from RoutingTag (which derives from a chain key for per-message routing); this
 * is a static, human/DB-facing identifier for the contact itself.
 */
object Fingerprint {

    private const val TRUNCATED_LENGTH_BYTES = 16

    fun of(publicKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
        val truncated = digest.copyOfRange(0, TRUNCATED_LENGTH_BYTES)
        return truncated.joinToString(separator = "") { "%02x".format(it) }
    }
}
