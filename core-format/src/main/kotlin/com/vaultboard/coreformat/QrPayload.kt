// core-format/src/main/kotlin/com/vaultboard/coreformat/QrPayload.kt

package com.vaultboard.coreformat

/**
 * Contenido binario del QR al agregar un contacto (definitions.md §8). Independiente de SK1.
 *
 * Formato (tamaños fijos, sin delimitadores):
 *   [0]       type           (0 = INIT, 1 = RESPONSE)
 *   [1]       version
 *   [2]       ratchetMode    (RatchetMode.code: tipo de encriptación del contacto)
 *   [3..34]   publicKey      (32 bytes, X25519)
 *   INIT:     initNonce (16)
 *             post-cuántico: + kemPublicKey (1184)
 *   RESPONSE: recipient (8) + initNonce (16) + responseNonce (16)
 *             post-cuántico: + kemKeyHash (32) + kemCiphertext (1088)
 *
 * Los dos nonces forman el salt de la sesión. RESPONSE repite el de INIT, y el tipo, para que quien
 * invitó no tenga que guardar nada mientras espera la respuesta.
 */
sealed class QrPayload {
    abstract val publicKey: ByteArray

    /** RatchetMode.code. Depende de si el código lleva material ML-KEM: no pueden contradecirse. */
    abstract val ratchetMode: Byte

    class Init(
        override val publicKey: ByteArray,
        val nonce: ByteArray,
        /** Clave ML-KEM de quien invita; null en un contacto Standard. */
        val kemPublicKey: ByteArray? = null
    ) : QrPayload() {
        override val ratchetMode: Byte get() = if (kemPublicKey == null) MODE_STANDARD else MODE_POST_QUANTUM
    }

    class Response(
        override val publicKey: ByteArray,
        /** Referencia corta a la identidad de quien invitó (Fingerprint.shortBytes). */
        val recipient: ByteArray,
        val initNonce: ByteArray,
        val responseNonce: ByteArray,
        /** null en un contacto Standard. */
        val kem: KemReply? = null
    ) : QrPayload() {
        override val ratchetMode: Byte get() = if (kem == null) MODE_STANDARD else MODE_POST_QUANTUM

        val sessionSalt: ByteArray
            get() = initNonce + responseNonce
    }

    /** [keyHash]: resumen de la clave ML-KEM de quien responde, para el código de seguridad. */
    class KemReply(val keyHash: ByteArray, val ciphertext: ByteArray)

    companion object {
        const val CURRENT_VERSION: Byte = 3
        const val NONCE_SIZE = 16
        const val RECIPIENT_SIZE = 8
        private const val PUBLIC_KEY_SIZE = 32
        private const val KEM_PUBLIC_KEY_SIZE = 1184
        private const val KEM_CIPHERTEXT_SIZE = 1088
        private const val KEM_KEY_HASH_SIZE = 32
        private const val TYPE_INIT: Byte = 0
        private const val TYPE_RESPONSE: Byte = 1
        private const val MODE_STANDARD: Byte = 0
        private const val MODE_POST_QUANTUM: Byte = 3

        /** El código más corto de cualquier versión: tipo, versión y clave. */
        private const val MIN_SIZE = 2 + PUBLIC_KEY_SIZE

        fun encode(payload: QrPayload): ByteArray = when (payload) {
            is Init -> header(TYPE_INIT, payload) + payload.nonce + (payload.kemPublicKey ?: ByteArray(0))

            is Response -> header(TYPE_RESPONSE, payload) + payload.recipient + payload.initNonce +
                payload.responseNonce + (payload.kem?.let { it.keyHash + it.ciphertext } ?: ByteArray(0))
        }

        private fun header(type: Byte, payload: QrPayload) =
            byteArrayOf(type, CURRENT_VERSION, payload.ratchetMode) + payload.publicKey

        /** Lanza [QrVersionException] si el código es de otra versión y [QrDecodeException] si no es válido. */
        fun decode(bytes: ByteArray): QrPayload {
            if (bytes.size < MIN_SIZE || (bytes[0] != TYPE_INIT && bytes[0] != TYPE_RESPONSE)) {
                throw QrDecodeException("No es un QR de vaultBoard")
            }
            if (bytes[1] != CURRENT_VERSION) throw QrVersionException("Versión de QR ${bytes[1]}")
            // Un tipo de encriptación que esta versión no conoce.
            if (bytes[2] != MODE_STANDARD && bytes[2] != MODE_POST_QUANTUM) {
                throw QrVersionException("Tipo de encriptación ${bytes[2]}")
            }
            val postQuantum = bytes[2] == MODE_POST_QUANTUM

            var offset = 3
            fun take(size: Int): ByteArray {
                if (bytes.size - offset < size) throw QrDecodeException("QR incompleto: ${bytes.size} bytes")
                return bytes.copyOfRange(offset, offset + size).also { offset += size }
            }

            val publicKey = take(PUBLIC_KEY_SIZE)
            val payload = if (bytes[0] == TYPE_INIT) {
                Init(
                    publicKey,
                    nonce = take(NONCE_SIZE),
                    kemPublicKey = if (postQuantum) take(KEM_PUBLIC_KEY_SIZE) else null
                )
            } else {
                Response(
                    publicKey,
                    recipient = take(RECIPIENT_SIZE),
                    initNonce = take(NONCE_SIZE),
                    responseNonce = take(NONCE_SIZE),
                    kem = if (postQuantum) KemReply(take(KEM_KEY_HASH_SIZE), take(KEM_CIPHERTEXT_SIZE)) else null
                )
            }
            if (offset != bytes.size) throw QrDecodeException("Tamaño de QR inválido: ${bytes.size}")
            return payload
        }
    }
}

open class QrDecodeException(message: String) : Exception(message)

/** Código de vaultBoard hecho con una versión incompatible: alguno de los dos debe actualizar. */
class QrVersionException(message: String) : QrDecodeException(message)
