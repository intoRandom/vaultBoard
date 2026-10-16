// core-format/src/main/kotlin/com/securekeyboard/coreformat/Sk1Header.kt

package com.securekeyboard.coreformat

import java.nio.ByteBuffer

/**
 * SK1 message header — fixed-size binary layout, stable across all future
 * ratchet modes (doc section 4.2). The ratchet_mode field is a switch for
 * the crypto layer (core-crypto); this parser never needs to know what each
 * mode means, only extract the fields.
 *
 * Wire layout (10 bytes total, no delimiters):
 *   [0]     version       (format version, currently 1)
 *   [1]     ratchetMode   (0 = none, 1 = symmetric [current], 2 = full DH [future])
 *   [2..9]  counter       (8 bytes, big-endian Long — chain position)
 */
data class Sk1Header(
    val version: Byte,
    val ratchetMode: Byte,
    val counter: Long
) {
    companion object {
        const val CURRENT_VERSION: Byte = 1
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