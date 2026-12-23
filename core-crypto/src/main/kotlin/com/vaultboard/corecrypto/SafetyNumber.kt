// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SafetyNumber.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Código que dos contactos comparan de viva voz para detectar un QR sustituido (definitions.md §4).
 * Depende de las dos claves públicas y sale igual en ambos teléfonos. No es secreto.
 *
 * Cambiar el cálculo hace que dos versiones distintas de la app muestren códigos distintos: exige
 * cambiar también su etiqueta.
 */
object SafetyNumber {

    const val GROUPS = 8
    private const val BYTES_PER_GROUP = 5
    private const val GROUP_MODULUS = 100_000L
    private val DOMAIN = "vaultBoard safety number v1".toByteArray(Charsets.US_ASCII)
    private val DOMAIN_POST_QUANTUM = "vaultBoard safety number pq v1".toByteArray(Charsets.US_ASCII)

    /** [GROUPS] grupos de 5 dígitos. El orden de las claves no importa. */
    fun of(publicKeyA: ByteArray, publicKeyB: ByteArray): List<String> = compute(DOMAIN, publicKeyA, publicKeyB)

    /**
     * Contactos post-cuánticos: cubre también la clave ML-KEM de cada uno. Sin ella, alguien podría
     * sustituir solo esa clave y la protección post-cuántica se perdería sin que se notara.
     */
    fun ofPostQuantum(a: Identity, b: Identity): List<String> =
        compute(DOMAIN_POST_QUANTUM, a.publicKey + a.kemKeyHash, b.publicKey + b.kemKeyHash)

    /** [kemKeyHash]: [KeyEncapsulation.keyHash] de la clave ML-KEM. */
    class Identity(val publicKey: ByteArray, val kemKeyHash: ByteArray)

    private fun compute(domain: ByteArray, a: ByteArray, b: ByteArray): List<String> {
        val (first, second) = listOf(a, b).sortedWith(::compareUnsigned)
        val digest = MessageDigest.getInstance("SHA-512").run {
            update(domain)
            update(first)
            digest(second)
        }
        return List(GROUPS) { group ->
            val value = (0 until BYTES_PER_GROUP).fold(0L) { acc, i ->
                (acc shl 8) or (digest[group * BYTES_PER_GROUP + i].toLong() and 0xFF)
            }
            (value % GROUP_MODULUS).toString().padStart(5, '0')
        }
    }

    private fun compareUnsigned(a: ByteArray, b: ByteArray): Int {
        require(a.size == b.size) { "Claves de distinto tamaño" }
        for (i in a.indices) {
            val difference = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (difference != 0) return difference
        }
        return 0
    }
}
