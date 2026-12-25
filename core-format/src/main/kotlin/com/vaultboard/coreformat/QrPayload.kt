// core-format/src/main/kotlin/com/vaultboard/coreformat/QrPayload.kt

package com.vaultboard.coreformat

import java.nio.ByteBuffer

/**
 * Contenido binario del QR al agregar un contacto (definitions.md §8). Independiente de SK1.
 *
 * Formato (tamaños fijos, sin delimitadores, enteros big-endian):
 *   [0]       type           (0 = INIT, 1 = RESPONSE)
 *   [1]       version
 *   [2]       ratchetMode    (RatchetMode.code: tipo de encriptación del contacto)
 *   [3..34]   publicKey      (32 bytes, X25519: la identidad de quien hizo el código)
 *   INIT:     ephemeralKey (32) + createdAt (4) + validity (4), en segundos
 *             post-cuántico: + kemPublicKey (1184)
 *   RESPONSE: invitationId (16) + ephemeralKey (32)
 *             post-cuántico: + kemCiphertext (1088)
 *             + seal (16)
 *
 * Las claves temporales (X25519 y ML-KEM) son nuevas en cada código y se borran al terminar.
 */
sealed class QrPayload {
    abstract val publicKey: ByteArray
    abstract val ephemeralKey: ByteArray

    /** RatchetMode.code. Depende de si el código lleva material ML-KEM: no pueden contradecirse. */
    abstract val ratchetMode: Byte

    class Init(
        override val publicKey: ByteArray,
        override val ephemeralKey: ByteArray,
        /** Segundos desde 1970, según el reloj de quien invita. */
        val createdAt: Long,
        val validitySeconds: Long,
        /** Clave ML-KEM temporal de quien invita; null en un contacto Standard. */
        val kemPublicKey: ByteArray? = null
    ) : QrPayload() {
        override val ratchetMode: Byte get() = if (kemPublicKey == null) MODE_STANDARD else MODE_POST_QUANTUM
    }

    class Response(
        override val publicKey: ByteArray,
        /** Invitación a la que responde. */
        val invitationId: ByteArray,
        override val ephemeralKey: ByteArray,
        /** null en un contacto Standard. */
        val kemCiphertext: ByteArray? = null,
        /** Demuestra que nadie cambió ninguno de los dos códigos. Cubre [encodeUnsealed]. */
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

        /** El código más corto de cualquier versión: tipo, versión y clave. */
        private const val MIN_SIZE = 2 + KEY_SIZE

        fun encode(payload: QrPayload): ByteArray = when (payload) {
            is Init -> header(TYPE_INIT, payload) + payload.ephemeralKey + time(payload.createdAt) +
                time(payload.validitySeconds) + (payload.kemPublicKey ?: ByteArray(0))

            is Response -> encodeUnsealed(payload) + payload.seal
        }

        /** Todo menos el sello, que se calcula sobre esto. */
        fun encodeUnsealed(payload: Response): ByteArray = header(TYPE_RESPONSE, payload) + payload.invitationId +
            payload.ephemeralKey + (payload.kemCiphertext ?: ByteArray(0))

        private fun header(type: Byte, payload: QrPayload) =
            byteArrayOf(type, CURRENT_VERSION, payload.ratchetMode) + payload.publicKey

        private fun time(seconds: Long): ByteArray {
            require(seconds in 0..MAX_TIME) { "Tiempo fuera de rango: $seconds" }
            return ByteBuffer.allocate(TIME_SIZE).putInt(seconds.toInt()).array()
        }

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
            if (offset != bytes.size) throw QrDecodeException("Tamaño de QR inválido: ${bytes.size}")
            return payload
        }
    }
}

open class QrDecodeException(message: String) : Exception(message)

/** Código de vaultBoard hecho con una versión incompatible: alguno de los dos debe actualizar. */
class QrVersionException(message: String) : QrDecodeException(message)
