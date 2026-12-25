// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/Fingerprint.kt

package com.vaultboard.corecrypto

/**
 * Derives a display/lookup fingerprint from a contact's public key — SHA-256, truncated, hex
 * encoded. Distinct from [MessageLocator] (per-message tags); this
 * is a static, human/DB-facing identifier for the contact itself.
 */
object Fingerprint {

    private const val TRUNCATED_LENGTH_BYTES = 16

    fun of(publicKey: ByteArray): String {
        val digest = Hashes.sha256(publicKey)
        val truncated = digest.copyOfRange(0, TRUNCATED_LENGTH_BYTES)
        return truncated.joinToString(separator = "") { "%02x".format(it) }
    }
}
