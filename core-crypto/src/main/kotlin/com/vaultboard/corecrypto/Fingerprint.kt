// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/Fingerprint.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Derives a display/lookup fingerprint from a contact's public key — SHA-256, truncated, hex
 * encoded. Distinct from RoutingTag (which derives from a chain key for per-message routing); this
 * is a static, human/DB-facing identifier for the contact itself.
 */
object Fingerprint {

    private const val TRUNCATED_LENGTH_BYTES = 16

    private const val SHORT_LENGTH_BYTES = 8

    /** Referencia corta a una identidad dentro de un QR; no sirve para verificarla. */
    fun shortBytes(publicKey: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(publicKey).copyOf(SHORT_LENGTH_BYTES)

    fun of(publicKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
        val truncated = digest.copyOfRange(0, TRUNCATED_LENGTH_BYTES)
        return truncated.joinToString(separator = "") { "%02x".format(it) }
    }
}
