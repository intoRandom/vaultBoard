// core-crypto/src/main/kotlin/com/securekeyboard/corecrypto/RoutingTag.kt

package com.securekeyboard.corecrypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.params.KeyParameter

/**
 * Derives the per-message routing tag from the current chain key, reusing
 * material already produced by the ratchet (no new derivation step). Both
 * sides compute this independently: the sender when encrypting, the
 * receiver when trying to match incoming messages against each local
 * contact's expected next chain key.
 *
 * Protects against passive traffic correlation only — not anonymity from
 * the transport itself (sender/number is already visible there).
 */
object RoutingTag {

    private const val TAG_SIZE_BYTES = 8
    private val CONTEXT = "routing".toByteArray(Charsets.UTF_8)

    fun derive(chainKey: ByteArray): ByteArray {
        val mac = HMac(SHA256Digest())
        mac.init(KeyParameter(chainKey))
        mac.update(CONTEXT, 0, CONTEXT.size)

        val fullOutput = ByteArray(mac.macSize)
        mac.doFinal(fullOutput, 0)

        return fullOutput.copyOf(TAG_SIZE_BYTES)
    }
}