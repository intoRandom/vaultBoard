// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SafetyNumber.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Código que dos contactos comparan de viva voz para detectar un QR sustituido (definitions.md §4).
 * Depende de las dos claves públicas y sale igual en ambos teléfonos. No es secreto.
 *
 * Cambiar el cálculo hace que dos versiones distintas de la app muestren códigos distintos: exige
 * cambiar también [DOMAIN].
 */
object SafetyNumber {

    const val GROUPS = 8
    private const val BYTES_PER_GROUP = 5
    private const val GROUP_MODULUS = 100_000L
    private val DOMAIN = "vaultBoard safety number v1".toByteArray(Charsets.US_ASCII)

    /** [GROUPS] grupos de 5 dígitos. El orden de las claves no importa. */
    fun of(publicKeyA: ByteArray, publicKeyB: ByteArray): List<String> {
        val (first, second) = listOf(publicKeyA, publicKeyB).sortedWith(::compareUnsigned)
        val digest = MessageDigest.getInstance("SHA-512").run {
            update(DOMAIN)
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
