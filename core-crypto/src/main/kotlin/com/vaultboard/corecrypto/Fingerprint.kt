// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/Fingerprint.kt

package com.vaultboard.corecrypto

/**
 * Derives a display/lookup fingerprint from a contact's public key — SHA-256, truncated, hex
 * encoded. Distinct from [MessageLocator] (per-message tags); this
 * is a static, human/DB-facing identifier for the contact itself.
 */
object Fingerprint {

    private const val TRUNCATED_LENGTH_BYTES = 16

    private const val SHORT_LENGTH_BYTES = 8

    /** Referencia corta a una identidad dentro de un QR; no sirve para verificarla. */
    fun shortBytes(publicKey: ByteArray): ByteArray =
        Hashes.sha256(publicKey).copyOf(SHORT_LENGTH_BYTES)

    fun of(publicKey: ByteArray): String {
        val digest = Hashes.sha256(publicKey)
        val truncated = digest.copyOfRange(0, TRUNCATED_LENGTH_BYTES)
        return truncated.joinToString(separator = "") { "%02x".format(it) }
    }
}
