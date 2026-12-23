// core-format/src/main/kotlin/com/vaultboard/coreformat/QrPayload.kt

package com.vaultboard.coreformat

/**
 * Contenido binario del QR al agregar un contacto (definitions.md §8). Independiente de SK1.
 *
 * Formato (tamaños fijos, sin delimitadores):
 *   [0]       type           (0 = INIT, 1 = RESPONSE)
 *   [1]       version
 *   [2..33]   publicKey      (32 bytes, X25519)
 *   INIT:     ratchetMode (1) + initNonce (16)
 *   RESPONSE: recipient (8) + initNonce (16) + responseNonce (16)
 *
 * Los dos nonces forman el salt de la sesión. RESPONSE repite el de INIT para que quien invitó no
 * tenga que guardar nada mientras espera la respuesta.
 */
sealed class QrPayload {
    abstract val publicKey: ByteArray

    class Init(
        override val publicKey: ByteArray,
        val nonce: ByteArray,
        val ratchetMode: Byte = 0 // reservado
    ) : QrPayload()

    class Response(
        override val publicKey: ByteArray,
        /** Referencia corta a la identidad de quien invitó (Fingerprint.shortBytes). */
        val recipient: ByteArray,
        val initNonce: ByteArray,
        val responseNonce: ByteArray
    ) : QrPayload() {
        val sessionSalt: ByteArray
            get() = initNonce + responseNonce
    }

    companion object {
        const val CURRENT_VERSION: Byte = 2
        const val NONCE_SIZE = 16
        const val RECIPIENT_SIZE = 8
        private const val PUBLIC_KEY_SIZE = 32
        private const val TYPE_INIT: Byte = 0
        private const val TYPE_RESPONSE: Byte = 1
        private const val COMMON_SIZE = 2 + PUBLIC_KEY_SIZE
        private const val INIT_SIZE = COMMON_SIZE + 1 + NONCE_SIZE
        private const val RESPONSE_SIZE = COMMON_SIZE + RECIPIENT_SIZE + NONCE_SIZE * 2

        fun encode(payload: QrPayload): ByteArray = when (payload) {
            is Init -> byteArrayOf(TYPE_INIT, CURRENT_VERSION) + payload.publicKey +
                payload.ratchetMode + payload.nonce

            is Response -> byteArrayOf(TYPE_RESPONSE, CURRENT_VERSION) + payload.publicKey +
                payload.recipient + payload.initNonce + payload.responseNonce
        }

        /** Lanza [QrVersionException] si el código es de otra versión y [QrDecodeException] si no es válido. */
        fun decode(bytes: ByteArray): QrPayload {
            if (bytes.size < COMMON_SIZE || (bytes[0] != TYPE_INIT && bytes[0] != TYPE_RESPONSE)) {
                throw QrDecodeException("No es un QR de vaultBoard")
            }
            if (bytes[1] != CURRENT_VERSION) throw QrVersionException("Versión de QR ${bytes[1]}")

            val expectedSize = if (bytes[0] == TYPE_INIT) INIT_SIZE else RESPONSE_SIZE
            if (bytes.size != expectedSize) throw QrDecodeException("Tamaño de QR inválido: ${bytes.size}")

            var offset = 2
            fun take(size: Int) = bytes.copyOfRange(offset, offset + size).also { offset += size }

            val publicKey = take(PUBLIC_KEY_SIZE)
            return if (bytes[0] == TYPE_INIT) {
                val ratchetMode = take(1)[0]
                Init(publicKey, nonce = take(NONCE_SIZE), ratchetMode = ratchetMode)
            } else {
                Response(
                    publicKey,
                    recipient = take(RECIPIENT_SIZE),
                    initNonce = take(NONCE_SIZE),
                    responseNonce = take(NONCE_SIZE)
                )
            }
        }
    }
}

open class QrDecodeException(message: String) : Exception(message)

/** Código de vaultBoard hecho con una versión incompatible: alguno de los dos debe actualizar. */
class QrVersionException(message: String) : QrDecodeException(message)
