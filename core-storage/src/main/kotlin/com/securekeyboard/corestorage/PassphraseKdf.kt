// core-storage/src/main/kotlin/com/securekeyboard/corestorage/PassphraseKdf.kt

package com.securekeyboard.corestorage

import java.security.SecureRandom
import javax.crypto.spec.SecretKeySpec

/**
 * Shared Argon2id derivation used by every passphrase-envelope layer (DbEnvelope,
 * IdentityEnvelope). Extracted so both layers stay identical in cost/parameters — a mismatch here
 * would create a weaker link between the two supposedly-equal-strength envelopes.
 */
internal object PassphraseKdf {

    fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val generator = org.bouncycastle.crypto.generators.Argon2BytesGenerator()
        val params =
                org.bouncycastle.crypto.params.Argon2Parameters.Builder(
                                org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_id
                        )
                        .withSalt(salt)
                        .withIterations(ARGON2_ITERATIONS)
                        .withMemoryAsKB(ARGON2_MEMORY_KB)
                        .withParallelism(ARGON2_PARALLELISM)
                        .build()
        generator.init(params)
        val keyBytes = ByteArray(KDF_KEY_BITS / 8)
        generator.generateBytes(passphrase.toByteArray(Charsets.UTF_8), keyBytes)
        return SecretKeySpec(keyBytes, "AES")
    }

    fun newSalt(): ByteArray = ByteArray(SALT_SIZE_BYTES).also { SecureRandom().nextBytes(it) }

    const val SALT_SIZE_BYTES = 16
    private const val KDF_KEY_BITS = 256
    private const val ARGON2_ITERATIONS = 3
    private const val ARGON2_MEMORY_KB = 65_536 // 64 MB
    private const val ARGON2_PARALLELISM = 4
}
