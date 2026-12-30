// core-format/src/main/kotlin/com/vaultboard/coreformat/QrPayload.kt

package com.vaultboard.coreformat

import java.nio.ByteBuffer

/**
 * Binary content of the QR used to add a contact (definitions.md §8). Independent of SK1.
 *
 * Format (fixed sizes, no delimiters, big-endian integers):
 *   [0]       type           (0 = INIT, 1 = RESPONSE)
 *   [1]       version
 *   [2]       ratchetMode    (RatchetMode.code: the contact's encryption type)
 *   [3..34]   publicKey      (32 bytes, X25519: the identity of whoever made the code)
 *   INIT:     ephemeralKey (32) + createdAt (4) + validity (4), in seconds
 *             post-quantum: + kemPublicKey (1184)
 *   RESPONSE: invitationId (16) + ephemeralKey (32)
 *             post-quantum: + kemCiphertext (1088)
 *             + seal (16)
 *
 * The ephemeral keys (X25519 and ML-KEM) are new in every code and are erased at the end.
 */
sealed class QrPayload {
    abstract val publicKey: ByteArray
    abstract val ephemeralKey: ByteArray

    /** RatchetMode.code. Depends on whether the code carries ML-KEM material: they cannot contradict each other. */
    abstract val ratchetMode: Byte

    class Init(
        override val publicKey: ByteArray,
        override val ephemeralKey: ByteArray,
        /** Seconds since 1970, according to the inviter's clock. */
        val createdAt: Long,
        val validitySeconds: Long,
        /** The inviter's ephemeral ML-KEM key; null for a Standard contact. */
        val kemPublicKey: ByteArray? = null
    ) : QrPayload() {
        override val ratchetMode: Byte get() = if (kemPublicKey == null) MODE_STANDARD else MODE_POST_QUANTUM
    }

    class Response(
        override val publicKey: ByteArray,
        /** The invitation it answers. */
        val invitationId: ByteArray,
        override val ephemeralKey: ByteArray,
        /** null for a Standard contact. */
        val kemCiphertext: ByteArray? = null,
        /** Proves that nobody changed either of the two codes. Covers [encodeUnsealed]. */
        val seal: ByteArray
    ) : QrPayload() {
        override val ratchetMode: Byte get() = if (kemCiphertext == null) MODE_STANDARD else MODE_POST_QUANTUM
    }

    companion object {
        const val CURRENT_VERSION: Byte = 4
        const val INVITATION_ID_SIZE = 16
        const val SEAL_SIZE = 16
        private const val KEY_SIZE = 32
        private const val TIME_SIZE = 4
        private const val KEM_PUBLIC_KEY_SIZE = 1184
        private const val KEM_CIPHERTEXT_SIZE = 1088
        private const val TYPE_INIT: Byte = 0
        private const val TYPE_RESPONSE: Byte = 1
        private const val MODE_STANDARD: Byte = 0
        private const val MODE_POST_QUANTUM: Byte = 3
        private const val MAX_TIME = 0xFFFF_FFFFL

        /** The shortest code of any version: type, version and key. */
        private const val MIN_SIZE = 2 + KEY_SIZE

        fun encode(payload: QrPayload): ByteArray = when (payload) {
            is Init -> header(TYPE_INIT, payload) + payload.ephemeralKey + time(payload.createdAt) +
                time(payload.validitySeconds) + (payload.kemPublicKey ?: ByteArray(0))

            is Response -> encodeUnsealed(payload) + payload.seal
        }

        /** Everything but the seal, which is computed over this. */
        fun encodeUnsealed(payload: Response): ByteArray = header(TYPE_RESPONSE, payload) + payload.invitationId +
            payload.ephemeralKey + (payload.kemCiphertext ?: ByteArray(0))

        private fun header(type: Byte, payload: QrPayload) =
            byteArrayOf(type, CURRENT_VERSION, payload.ratchetMode) + payload.publicKey

        private fun time(seconds: Long): ByteArray {
            require(seconds in 0..MAX_TIME) { "Time out of range: $seconds" }
            return ByteBuffer.allocate(TIME_SIZE).putInt(seconds.toInt()).array()
        }

        /** Throws [QrVersionException] if the code is from another version and [QrDecodeException] if it is not valid. */
        fun decode(bytes: ByteArray): QrPayload {
            if (bytes.size < MIN_SIZE || (bytes[0] != TYPE_INIT && bytes[0] != TYPE_RESPONSE)) {
                throw QrDecodeException("Not a vaultBoard QR")
            }
            if (bytes[1] != CURRENT_VERSION) throw QrVersionException("QR version ${bytes[1]}")
            // An encryption type this version does not know.
            if (bytes[2] != MODE_STANDARD && bytes[2] != MODE_POST_QUANTUM) {
                throw QrVersionException("Encryption type ${bytes[2]}")
            }
            val postQuantum = bytes[2] == MODE_POST_QUANTUM

            var offset = 3
            fun take(size: Int): ByteArray {
                if (bytes.size - offset < size) throw QrDecodeException("Incomplete QR: ${bytes.size} bytes")
                return bytes.copyOfRange(offset, offset + size).also { offset += size }
            }
            fun takeTime(): Long = ByteBuffer.wrap(take(TIME_SIZE)).int.toLong() and MAX_TIME

            val publicKey = take(KEY_SIZE)
            val payload = if (bytes[0] == TYPE_INIT) {
                Init(
                    publicKey,
                    ephemeralKey = take(KEY_SIZE),
                    createdAt = takeTime(),
                    validitySeconds = takeTime(),
                    kemPublicKey = if (postQuantum) take(KEM_PUBLIC_KEY_SIZE) else null
                )
            } else {
                Response(
                    publicKey,
                    invitationId = take(INVITATION_ID_SIZE),
                    ephemeralKey = take(KEY_SIZE),
                    kemCiphertext = if (postQuantum) take(KEM_CIPHERTEXT_SIZE) else null,
                    seal = take(SEAL_SIZE)
                )
            }
            if (offset != bytes.size) throw QrDecodeException("Invalid QR size: ${bytes.size}")
            return payload
        }
    }
}

open class QrDecodeException(message: String) : Exception(message)

/** A vaultBoard code made with an incompatible version: one of the two must update. */
class QrVersionException(message: String) : QrDecodeException(message)
