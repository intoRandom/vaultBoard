// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/SymmetricRatchet.kt

package com.vaultboard.corecrypto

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
        private val MESSAGE_KEY_CONSTANT = byteArrayOf(0x01)
        private val CHAIN_KEY_CONSTANT = byteArrayOf(0x02)
    }

    /**
     * Advances the chain by one step. Returns the message key for this step;
     * internal chain key state moves forward and is not reusable.
     */
    fun advance(): ByteArray {
        val messageKey = Hashes.hmacSha256(chainKey, MESSAGE_KEY_CONSTANT)
        val nextChainKey = Hashes.hmacSha256(chainKey, CHAIN_KEY_CONSTANT)
        chainKey = nextChainKey
        return messageKey
    }

    /**
     * Copy of the current chain key, without advancing: the state to persist after advance().
     */
    fun currentChainKey(): ByteArray = chainKey.copyOf()
}
