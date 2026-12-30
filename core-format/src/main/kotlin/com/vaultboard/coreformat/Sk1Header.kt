// core-format/src/main/kotlin/com/vaultboard/coreformat/Sk1Header.kt

package com.vaultboard.coreformat

import java.nio.ByteBuffer

/**
 * SK1 message header — fixed-size binary layout, stable across all future
 * ratchet modes (doc section 4.2). The ratchet_mode field is a switch for
 * the crypto layer (core-crypto); this parser never needs to know what each
 * mode means, only extract the fields.
 *
 * Wire layout (10 bytes total, no delimiters):
 *   [0]     version       (2 = text message, 3 = envelope of a .vltb file)
 *   [1]     ratchetMode   (RatchetMode.code)
 *   [2..9]  counter       (8 bytes, big-endian Long — chain position, masked by the sender)
 */
data class Sk1Header(
    val version: Byte,
    val ratchetMode: Byte,
    val counter: Long
) {
    companion object {
        const val CURRENT_VERSION: Byte = 2

        /** A file's envelope. If pasted as text, it is rejected without spending its key. */
        const val FILE_VERSION: Byte = 3
        const val ENCODED_SIZE_BYTES = 10

        fun decode(bytes: ByteArray): Sk1Header {
            if (bytes.size != ENCODED_SIZE_BYTES) {
                throw Sk1FormatException("Invalid header size: ${bytes.size}, expected $ENCODED_SIZE_BYTES")
            }

            val buffer = ByteBuffer.wrap(bytes)
            val version = buffer.get()
            val ratchetMode = buffer.get()
            val counter = buffer.long

            return Sk1Header(version, ratchetMode, counter)
        }
    }

    fun encode(): ByteArray {
        val buffer = ByteBuffer.allocate(ENCODED_SIZE_BYTES)
        buffer.put(version)
        buffer.put(ratchetMode)
        buffer.putLong(counter)
        return buffer.array()
    }
}

class Sk1FormatException(message: String) : Exception(message)