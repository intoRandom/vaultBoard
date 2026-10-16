// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/RatchetInit.kt

package com.securekeyboard.corecrypto

/**
 * Derives the two initial, independent chain keys (send/receive) for a
 * contact session from a raw ECDH shared secret (CP3 output).
 *
 * Direction is fixed deterministically by lexicographic comparison of the
 * two public keys involved, so both sides derive matching cross chains
 * without needing to coordinate who "started" the conversation.
 */
object RatchetInit {

    private const val CHAIN_KEY_SIZE_BYTES = 32
    private val HKDF_SALT = "intoRandom".toByteArray(Charsets.UTF_8)

    data class Chains(
        val sendChainKey: ByteArray,
        val receiveChainKey: ByteArray
    )

    fun deriveInitialChains(
        sharedSecret: ByteArray,
        localPublicKey: ByteArray,
        remotePublicKey: ByteArray
    ): Chains {
        val localIsFirst = compareBytes(localPublicKey, remotePublicKey) < 0

        val infoAToB = "chain-A-to-B".toByteArray(Charsets.UTF_8)
        val infoBToA = "chain-B-to-A".toByteArray(Charsets.UTF_8)

        val sendInfo = if (localIsFirst) infoAToB else infoBToA
        val receiveInfo = if (localIsFirst) infoBToA else infoAToB

        val sendChainKey = Hkdf.derive(sharedSecret, HKDF_SALT, sendInfo, CHAIN_KEY_SIZE_BYTES)
        val receiveChainKey = Hkdf.derive(sharedSecret, HKDF_SALT, receiveInfo, CHAIN_KEY_SIZE_BYTES)

        return Chains(sendChainKey, receiveChainKey)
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