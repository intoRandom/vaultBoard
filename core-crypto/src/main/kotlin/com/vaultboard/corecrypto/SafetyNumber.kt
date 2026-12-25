// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SafetyNumber.kt

package com.vaultboard.corecrypto

/**
 * Código que dos contactos comparan de viva voz para detectar un QR sustituido (definitions.md §4).
 * Depende de las dos identidades X25519 y sale igual en ambos teléfonos. No es secreto. Lo demás que
 * llevan los códigos, incluida la parte ML-KEM, lo protege el sello de la respuesta ([QrKeyExchange]).
 *
 * 60 dígitos: con menos, un atacante podría buscar dos claves falsas que dieran el mismo código.
 *
 * Cambiar el cálculo hace que dos versiones distintas de la app muestren códigos distintos: exige
 * cambiar también su etiqueta.
 */
object SafetyNumber {

    const val GROUPS = 12
    private const val BYTES_PER_GROUP = 5
    private const val GROUP_MODULUS = 100_000L
    private val DOMAIN = "vaultBoard safety number v2".toByteArray(Charsets.US_ASCII)

    /** [GROUPS] grupos de 5 dígitos. El orden de las claves no importa. */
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
