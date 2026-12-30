// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SafetyNumber.kt

package com.vaultboard.corecrypto

/**
 * Code that two contacts compare out loud to detect a substituted QR (docs/design.md §4).
 * Depends on both X25519 identities and is the same on both phones. It is not secret. Everything else
 * the codes carry, including the ML-KEM part, is protected by the response seal ([QrKeyExchange]).
 *
 * 60 digits: with fewer, an attacker could search for two fake keys that give the same code.
 *
 * Changing the calculation makes two different versions of the app show different codes: its label
 * must be changed too.
 */
object SafetyNumber {

    const val GROUPS = 12
    private const val BYTES_PER_GROUP = 5
    private const val GROUP_MODULUS = 100_000L
    private val DOMAIN = "vaultBoard safety number v2".toByteArray(Charsets.US_ASCII)

    /** [GROUPS] groups of 5 digits. The order of the keys does not matter. */
    fun of(publicKeyA: ByteArray, publicKeyB: ByteArray): List<String> {
        val (first, second) = listOf(publicKeyA, publicKeyB).sortedWith(::compareUnsigned)
        val digest = Hashes.sha512(DOMAIN, first, second)
        return List(GROUPS) { group ->
            val value = (0 until BYTES_PER_GROUP).fold(0L) { acc, i ->
                (acc shl 8) or (digest[group * BYTES_PER_GROUP + i].toLong() and 0xFF)
            }
            (value % GROUP_MODULUS).toString().padStart(5, '0')
        }
    }
}
