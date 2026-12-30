// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/MessageLocator.kt

package com.vaultboard.corecrypto

import com.vaultboard.corecrypto.Hashes.hmacSha256
import java.nio.ByteBuffer

/**
 * Message identifier (docs/design.md §4, "Routing tag"). Uses its own key per contact and direction
 * (tagKey), independent of the ratchet chain: the tag changes with every message, but whoever holds the
 * tagKey recognizes any position without walking the chain.
 *
 * The position travels masked with the message nonce, so an observer sees neither the order nor the
 * number of messages. It gives no anonymity from the transport, which already knows the sender.
 */
object MessageLocator {

    const val TAG_SIZE_BYTES = 8
    private val TAG_DOMAIN = byteArrayOf(0x01)
    private val MASK_DOMAIN = byteArrayOf(0x02)

    fun tag(tagKey: ByteArray, position: Long): ByteArray =
        hmacSha256(tagKey, TAG_DOMAIN, ByteBuffer.allocate(Long.SIZE_BYTES).putLong(position).array())
            .copyOf(TAG_SIZE_BYTES)

    /** XOR with a value derived from the nonce: the same operation masks and unmasks. */
    fun mask(tagKey: ByteArray, nonce: ByteArray, position: Long): Long =
        position xor ByteBuffer.wrap(hmacSha256(tagKey, MASK_DOMAIN, nonce)).long

    /** Position of the message if it belongs to [tagKey]; null if it is from another conversation or direction. */
    fun locate(tagKey: ByteArray, tag: ByteArray, nonce: ByteArray, maskedPosition: Long): Long? =
        mask(tagKey, nonce, maskedPosition).takeIf { it >= 0 && tag(tagKey, it).contentEquals(tag) }
}
