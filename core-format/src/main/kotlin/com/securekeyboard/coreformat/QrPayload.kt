// core-format/src/main/kotlin/com/securekeyboard/coreformat/QrPayload.kt

package com.securekeyboard.coreformat

/**
 * Minimal binary payload exchanged via QR during contact setup (CP3).
 *
 * Not part of the SK1 message format (that's CP5) — this is scoped strictly
 * to the identity/condition handshake done at contact-add time.
 *
 * Wire layout (all fixed-size, no delimiters needed):
 *   [0]      type          (0 = INIT, 1 = RESPONSE)
 *   [1]      version       (protocol/metadata version)
 *   [2..33]  publicKey     (32 bytes, X25519)
 *   [34]     ratchetMode   (only present when type == INIT; reserved, unused logic yet)
 */

enum class QrType(val code: Byte) {
    INIT(0),
    RESPONSE(1);

    companion object {
        fun fromCode(code: Byte): QrType =
            entries.find { it.code == code }
                ?: throw QrDecodeException("Unknown QR type code: $code")
    }
}

enum class QrIncompatibilityReason {
    LOCAL_VERSION_TOO_OLD,   // local device must update
    REMOTE_VERSION_TOO_OLD,  // other device must update
    WRONG_TYPE                // e.g. initiator scanned another INIT instead of a RESPONSE
}

class QrDecodeException(message: String) : Exception(message)

sealed class QrPayload {
    abstract val version: Byte
    abstract val publicKey: ByteArray

    data class Init(
        override val version: Byte,
        override val publicKey: ByteArray,
        val ratchetMode: Byte // reserved, no behavior yet (future feature)
    ) : QrPayload()

    data class Response(
        override val version: Byte,
        override val publicKey: ByteArray
    ) : QrPayload()

    companion object {
        const val CURRENT_VERSION: Byte = 1
        private const val PUBLIC_KEY_SIZE = 32

        fun encode(payload: QrPayload): ByteArray {
            return when (payload) {
                is Init -> byteArrayOf(QrType.INIT.code, payload.version) +
                    payload.publicKey +
                    byteArrayOf(payload.ratchetMode)

                is Response -> byteArrayOf(QrType.RESPONSE.code, payload.version) +
                    payload.publicKey
            }
        }

        fun decode(bytes: ByteArray): QrPayload {
            if (bytes.size < 2 + PUBLIC_KEY_SIZE) {
                throw QrDecodeException("Payload too short: ${bytes.size} bytes")
            }

            val type = QrType.fromCode(bytes[0])
            val version = bytes[1]
            val publicKey = bytes.copyOfRange(2, 2 + PUBLIC_KEY_SIZE)

            return when (type) {
                QrType.INIT -> {
                    if (bytes.size != 2 + PUBLIC_KEY_SIZE + 1) {
                        throw QrDecodeException("Invalid INIT payload size: ${bytes.size}")
                    }
                    val ratchetMode = bytes[2 + PUBLIC_KEY_SIZE]
                    Init(version, publicKey, ratchetMode)
                }
                QrType.RESPONSE -> {
                    if (bytes.size != 2 + PUBLIC_KEY_SIZE) {
                        throw QrDecodeException("Invalid RESPONSE payload size: ${bytes.size}")
                    }
                    Response(version, publicKey)
                }
            }
        }

        /**
         * Validates a scanned RESPONSE against the INIT that originated it.
         * Returns null if compatible, or a reason if not.
         */
        fun checkResponseCompatibility(
            init: Init,
            response: Response
        ): QrIncompatibilityReason? {
            return when {
                response.version < init.version -> QrIncompatibilityReason.REMOTE_VERSION_TOO_OLD
                response.version > init.version -> QrIncompatibilityReason.LOCAL_VERSION_TOO_OLD
                else -> null
            }
        }
    }
}