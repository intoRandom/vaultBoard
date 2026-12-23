// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/RatchetInit.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Deriva las claves iniciales de una sesión con un contacto a partir del secreto ECDH: una cadena y
 * una tagKey ([MessageLocator]) por dirección.
 *
 * El secreto ECDH es siempre el mismo entre dos identidades; [deriveSession] lo combina con un salt
 * aleatorio por intercambio de QR, así que volver a agregar a un contacto nunca repite claves.
 *
 * La dirección se fija comparando las dos claves públicas: ambas partes obtienen las mismas claves
 * cruzadas sin acordar quién empezó.
 */
object RatchetInit {

    private const val KEY_SIZE_BYTES = 32
    private const val CONTEXT = "vaultboard-session-v2"
    private const val CONTEXT_POST_QUANTUM = "vaultboard-session-pq-v1"

    class SessionKeys(
        val sendChainKey: ByteArray,
        val receiveChainKey: ByteArray,
        val sendTagKey: ByteArray,
        val receiveTagKey: ByteArray
    )

    fun deriveSession(
        sharedSecret: ByteArray,
        localPublicKey: ByteArray,
        remotePublicKey: ByteArray,
        sessionSalt: ByteArray
    ): SessionKeys = derive(CONTEXT, sharedSecret, localPublicKey, remotePublicKey, sessionSalt)

    /**
     * Sesión híbrida (definitions.md §9): hacen falta los dos secretos, el de X25519 y el de ML-KEM. La
     * clave y el cifrado ML-KEM entran en la derivación: si alguien los cambia, las claves no coinciden.
     */
    fun derivePostQuantumSession(
        sharedSecret: ByteArray,
        kemSecret: ByteArray,
        kemPublicKey: ByteArray,
        kemCiphertext: ByteArray,
        localPublicKey: ByteArray,
        remotePublicKey: ByteArray,
        sessionSalt: ByteArray
    ): SessionKeys {
        val exchange = MessageDigest.getInstance("SHA-256").run {
            update(kemPublicKey)
            digest(kemCiphertext)
        }
        val combined = sharedSecret + kemSecret
        try {
            return derive(CONTEXT_POST_QUANTUM, combined, localPublicKey, remotePublicKey, sessionSalt, exchange)
        } finally {
            combined.fill(0)
        }
    }

    private fun derive(
        context: String,
        secret: ByteArray,
        localPublicKey: ByteArray,
        remotePublicKey: ByteArray,
        sessionSalt: ByteArray,
        exchange: ByteArray = ByteArray(0)
    ): SessionKeys {
        val localIsFirst = compareBytes(localPublicKey, remotePublicKey) < 0
        val first = if (localIsFirst) localPublicKey else remotePublicKey
        val second = if (localIsFirst) remotePublicKey else localPublicKey
        val send = if (localIsFirst) "A-to-B" else "B-to-A"
        val receive = if (localIsFirst) "B-to-A" else "A-to-B"

        fun derive(purpose: String, direction: String): ByteArray = Hkdf.derive(
            inputKeyMaterial = secret,
            salt = sessionSalt,
            info = "$context:$purpose:$direction:".toByteArray(Charsets.UTF_8) + first + second + exchange,
            outputLengthBytes = KEY_SIZE_BYTES
        )

        return SessionKeys(
            sendChainKey = derive("chain", send),
            receiveChainKey = derive("chain", receive),
            sendTagKey = derive("tag", send),
            receiveTagKey = derive("tag", receive)
        )
    }

    private fun compareBytes(a: ByteArray, b: ByteArray): Int {
        val minLength = minOf(a.size, b.size)
        for (i in 0 until minLength) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }
}
