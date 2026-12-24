// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/MessageLocator.kt

package com.vaultboard.corecrypto

import com.vaultboard.corecrypto.Hashes.hmacSha256
import java.nio.ByteBuffer

/**
 * Identificador de mensaje (definitions.md §4, "Routing tag"). Usa una clave propia por contacto y
 * dirección (tagKey), independiente de la cadena del ratchet: el tag cambia en cada mensaje, pero
 * quien tiene la tagKey reconoce cualquier posición sin recorrer la cadena.
 *
 * La posición viaja enmascarada con el nonce del mensaje, así que un observador no ve ni el orden ni
 * la cantidad de mensajes. No da anonimato frente al transporte, que ya conoce al remitente.
 */
object MessageLocator {

    const val TAG_SIZE_BYTES = 8
    private val TAG_DOMAIN = byteArrayOf(0x01)
    private val MASK_DOMAIN = byteArrayOf(0x02)

    fun tag(tagKey: ByteArray, position: Long): ByteArray =
        hmacSha256(tagKey, TAG_DOMAIN, ByteBuffer.allocate(Long.SIZE_BYTES).putLong(position).array())
            .copyOf(TAG_SIZE_BYTES)

    /** XOR con un valor derivado del nonce: la misma operación enmascara y desenmascara. */
    fun mask(tagKey: ByteArray, nonce: ByteArray, position: Long): Long =
        position xor ByteBuffer.wrap(hmacSha256(tagKey, MASK_DOMAIN, nonce)).long

    /** Posición del mensaje si pertenece a [tagKey]; null si es de otra conversación o dirección. */
    fun locate(tagKey: ByteArray, tag: ByteArray, nonce: ByteArray, maskedPosition: Long): Long? =
        mask(tagKey, nonce, maskedPosition).takeIf { it >= 0 && tag(tagKey, it).contentEquals(tag) }
}
