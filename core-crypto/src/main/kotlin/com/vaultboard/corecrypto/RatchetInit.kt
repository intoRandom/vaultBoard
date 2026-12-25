// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/RatchetInit.kt

package com.vaultboard.corecrypto

/**
 * Deriva las claves iniciales de una sesión con un contacto a partir del secreto del intercambio
 * ([QrKeyExchange]): una cadena y una tagKey ([MessageLocator]) por dirección.
 *
 * La dirección se fija comparando las dos claves públicas: ambas partes obtienen las mismas claves
 * cruzadas sin acordar quién empezó.
 */
object RatchetInit {

    private const val KEY_SIZE_BYTES = 32
    private const val CONTEXT = "vaultboard-session-v3"

    class SessionKeys(
        val sendChainKey: ByteArray,
        val receiveChainKey: ByteArray,
        val sendTagKey: ByteArray,
        val receiveTagKey: ByteArray
    )

    /** [salt]: distinto en cada intercambio, así que volver a agregar a un contacto nunca repite claves. */
    fun deriveSession(
        sharedSecret: ByteArray,
        localPublicKey: ByteArray,
        remotePublicKey: ByteArray,
        salt: ByteArray
    ): SessionKeys {
        val localIsFirst = compareUnsigned(localPublicKey, remotePublicKey) < 0
        val send = if (localIsFirst) "A-to-B" else "B-to-A"
        val receive = if (localIsFirst) "B-to-A" else "A-to-B"
        fun derive(purpose: String) = derive(purpose, sharedSecret, localPublicKey, remotePublicKey, salt)

        return SessionKeys(
            sendChainKey = derive("chain:$send"),
            receiveChainKey = derive("chain:$receive"),
            sendTagKey = derive("tag:$send"),
            receiveTagKey = derive("tag:$receive")
        )
    }

    /** Clave del sello de la respuesta: igual en los dos teléfonos y distinta de las de sesión. */
    internal fun deriveSealKey(
        sharedSecret: ByteArray, localPublicKey: ByteArray, remotePublicKey: ByteArray, salt: ByteArray
    ): ByteArray = derive("seal", sharedSecret, localPublicKey, remotePublicKey, salt)

    private fun derive(purpose: String, secret: ByteArray, a: ByteArray, b: ByteArray, salt: ByteArray): ByteArray {
        val (first, second) = if (compareUnsigned(a, b) < 0) a to b else b to a
        return Hkdf.derive(
            inputKeyMaterial = secret,
            salt = salt,
            info = "$CONTEXT:$purpose:".toByteArray(Charsets.UTF_8) + first + second,
            outputLengthBytes = KEY_SIZE_BYTES
        )
    }
}
