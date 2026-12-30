// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/RatchetInit.kt

package com.vaultboard.corecrypto

/**
 * Derives the initial keys of a session with a contact from the exchange secret ([QrKeyExchange]):
 * one chain and one tagKey ([MessageLocator]) per direction.
 *
 * The direction is fixed by comparing the two public keys: both sides get the same crossed keys
 * without agreeing on who started.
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

    /** [salt]: different in every exchange, so adding a contact again never repeats keys. */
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

    /** Key for the response seal: the same on both phones and different from the session keys. */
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
