// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/KeyEncapsulation.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest
import java.security.SecureRandom
import org.bouncycastle.pqc.crypto.mlkem.MLKEMExtractor
import org.bouncycastle.pqc.crypto.mlkem.MLKEMGenerator
import org.bouncycastle.pqc.crypto.mlkem.MLKEMParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPrivateKeyParameters
import org.bouncycastle.pqc.crypto.mlkem.MLKEMPublicKeyParameters

/**
 * ML-KEM-768 (FIPS 203), la mitad post-cuántica del acuerdo de claves (definitions.md §9). Nunca se usa
 * sola: su secreto se combina con el de X25519 en [RatchetInit.derivePostQuantumSession].
 */
object KeyEncapsulation {

    const val PUBLIC_KEY_SIZE = 1184
    const val CIPHERTEXT_SIZE = 1088
    const val KEY_HASH_SIZE = 32
    private const val SEED_SIZE = 64
    private val PARAMETERS = MLKEMParameters.ml_kem_768

    /** [privateKey] es la semilla de FIPS 203 (64 bytes), de la que se obtiene la clave completa. */
    class KeyPair(val privateKey: ByteArray, val publicKey: ByteArray)

    class Encapsulated(val secret: ByteArray, val ciphertext: ByteArray)

    /**
     * Siempre aleatoria. Derivarla de la identidad X25519 ahorraría guardarla, pero quien rompiera X25519
     * obtendría también esta clave y el esquema híbrido no serviría de nada.
     */
    fun generateKeyPair(): KeyPair {
        val seed = ByteArray(SEED_SIZE).also { SecureRandom().nextBytes(it) }
        return KeyPair(seed, publicKeyOf(seed))
    }

    internal fun publicKeyOf(seed: ByteArray): ByteArray = privateKey(seed).publicKeyParameters.encoded

    /** Secreto nuevo para el dueño de [publicKey]. Lanza IllegalArgumentException si la clave no es válida. */
    fun encapsulate(publicKey: ByteArray): Encapsulated {
        require(publicKey.size == PUBLIC_KEY_SIZE) { "Clave ML-KEM de ${publicKey.size} bytes" }
        val result = MLKEMGenerator(SecureRandom())
            .generateEncapsulated(MLKEMPublicKeyParameters(PARAMETERS, publicKey))
        return Encapsulated(result.secret, result.encapsulation)
    }

    /** Un [ciphertext] alterado no falla: da un secreto distinto y la sesión no coincidirá. */
    fun decapsulate(privateKey: ByteArray, ciphertext: ByteArray): ByteArray {
        require(ciphertext.size == CIPHERTEXT_SIZE) { "Cifrado ML-KEM de ${ciphertext.size} bytes" }
        return MLKEMExtractor(privateKey(privateKey)).extractSecret(ciphertext)
    }

    /** Resumen de una clave pública, para compararla sin transportarla entera. */
    fun keyHash(publicKey: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(publicKey)

    private fun privateKey(seed: ByteArray): MLKEMPrivateKeyParameters {
        require(seed.size == SEED_SIZE) { "Semilla ML-KEM de ${seed.size} bytes" }
        return MLKEMPrivateKeyParameters(PARAMETERS, seed)
    }
}
