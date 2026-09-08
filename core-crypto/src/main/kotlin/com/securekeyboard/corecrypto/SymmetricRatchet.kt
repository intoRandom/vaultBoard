// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/SymmetricRatchet.kt

package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter

/**
 * Symmetric ratchet: advances a chain key one step at a time, deriving a
 * distinct message key per step. One-way (HMAC) — a compromised chain key
 * cannot reconstruct prior message keys (backward secrecy), but does allow
 * deriving all future ones (no forward secrecy without a DH ratchet, see
 * doc section 4.2, future feature).
 *
 * Holds mutable state on purpose: each call to `advance()` discards the
 * previous chain key.
 */
class SymmetricRatchet(initialChainKey: ByteArray) {

    private var chainKey: ByteArray = initialChainKey.copyOf()

    companion object {
        private const val MESSAGE_KEY_CONSTANT: Byte = 0x01
        private const val CHAIN_KEY_CONSTANT: Byte = 0x02
    }

    /**
     * Advances the chain by one step. Returns the message key for this step;
     * internal chain key state moves forward and is not reusable.
     */
    fun advance(): ByteArray {
        val messageKey = hmac(chainKey, byteArrayOf(MESSAGE_KEY_CONSTANT))
        val nextChainKey = hmac(chainKey, byteArrayOf(CHAIN_KEY_CONSTANT))
        chainKey = nextChainKey
        return messageKey
    }

    /**
     * Read-only peek at the current chain key, without advancing. Used to derive the routing tag for
     * this step before consuming it via advance().
     */
    fun currentChainKey(): ByteArray = chainKey.copyOf()


    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = HMac(SHA256Digest())
        mac.init(KeyParameter(key))
        mac.update(data, 0, data.size)
        val output = ByteArray(mac.macSize)
        mac.doFinal(output, 0)
        return output
    }
}