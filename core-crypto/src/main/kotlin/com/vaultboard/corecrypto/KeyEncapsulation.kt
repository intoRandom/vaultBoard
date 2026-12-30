// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/KeyEncapsulation.kt

package com.vaultboard.corecrypto

import java.security.SecureRandom
import org.bouncycastle.pqc.crypto.mlkem.MLKEMExtractor
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters

/**
 * ML-KEM-768 (FIPS 203), the post-quantum half of the key agreement (definitions.md §9). Never used
 * alone: its secret is combined with the X25519 one in [QrKeyExchange].
 */
object KeyEncapsulation {

    const val PUBLIC_KEY_SIZE = 1184
    const val CIPHERTEXT_SIZE = 1088
    private const val SEED_SIZE = 64
    private val PARAMETERS = MLKEMParameters.ml_kem_768

    /** [privateKey] is the FIPS 203 seed (64 bytes), from which the full key is obtained. */
    class KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)

    class Encapsulated(val secret: ByteArray, val ciphertext: ByteArray)

    /**
     * Always random and single-use. If it were derived from the X25519 identity, whoever broke X25519
     * would also get this key and the hybrid scheme would be useless.
     */
    fun generateKeyPair(): KeyPair {
        val seed = secureRandomBytes(SEED_SIZE)
        return KeyPair(seed, publicKeyOf(seed))
    }

    internal fun publicKeyOf(seed: ByteArray): ByteArray = privateKey(seed).publicKeyParameters.encoded

    /** New secret for the owner of [publicKey]. Throws IllegalArgumentException if the key is not valid. */
    fun encapsulate(publicKey: ByteArray): Encapsulated {
        require(publicKey.size == PUBLIC_KEY_SIZE) { "ML-KEM key of ${publicKey.size} bytes" }
        val result = MLKEMGenerator(SecureRandom())
            .generateEncapsulated(MLKEMPublicKeyParameters(PARAMETERS, publicKey))
        return Encapsulated(result.secret, result.encapsulation)
    }

    /** An altered [ciphertext] does not fail: it yields a different secret and the session will not match. */
    fun decapsulate(privateKey: ByteArray, ciphertext: ByteArray): ByteArray {
        require(ciphertext.size == CIPHERTEXT_SIZE) { "ML-KEM ciphertext of ${ciphertext.size} bytes" }
        return MLKEMExtractor(privateKey(privateKey)).extractSecret(ciphertext)
    }

    private fun privateKey(seed: ByteArray): MLKEMPrivateKeyParameters {
        require(seed.size == SEED_SIZE) { "ML-KEM seed of ${seed.size} bytes" }
        return MLKEMPrivateKeyParameters(PARAMETERS, seed)
    }
}
