// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/QrKeyExchange.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Key agreement between the inviter and the responder (docs/design.md §8). Combines the four pairs of
 * X25519 keys, the long-term and the ephemeral one of each side:
 * - the long-term keys prove who each side is;
 * - the ephemeral keys are erased at the end: without them, stealing a long-term key does not open what was
 *   already sent.
 *
 * A post-quantum contact adds the ML-KEM secret: both schemes have to be broken.
 *
 * Both complete codes go into the derivation. If someone changes a single byte of either, neither the
 * keys nor the seal match.
 */
object QrKeyExchange {

    private const val INVITATION_ID_SIZE = 16
    private const val SEAL_SIZE = 16

    /** This side's private keys for one exchange. The caller zeroizes them. */
    class LocalKeys(val identity: ByteArray, val ephemeral: ByteArray)

    class RemoteKeys(val identity: ByteArray, val ephemeral: ByteArray)

    class Result(val session: RatchetInit.SessionKeys, val seal: ByteArray)

    /** Identifies an invitation by its entire content: if anything changes, it is another one. */
    fun invitationId(invitation: ByteArray): ByteArray = Hashes.sha256(invitation).copyOf(INVITATION_ID_SIZE)

    /** In constant time. */
    fun isSameSeal(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    /** [unsealedResponse]: the response without its seal. [kemSecret]: null for a Standard contact. */
    fun asInviter(
        local: LocalKeys, localIdentityPublic: ByteArray, remote: RemoteKeys, kemSecret: ByteArray?,
        invitation: ByteArray, unsealedResponse: ByteArray
    ): Result = combine(
        listOf(
            { KeyAgreement.deriveSharedSecret(local.identity, remote.identity) },
            { KeyAgreement.deriveSharedSecret(local.identity, remote.ephemeral) },
            { KeyAgreement.deriveSharedSecret(local.ephemeral, remote.identity) },
            { KeyAgreement.deriveSharedSecret(local.ephemeral, remote.ephemeral) }
        ),
        kemSecret, localIdentityPublic, remote.identity, invitation, unsealedResponse
    )

    /** Same agreements and same order as [asInviter], seen from the other side. */
    fun asResponder(
        local: LocalKeys, localIdentityPublic: ByteArray, remote: RemoteKeys, kemSecret: ByteArray?,
        invitation: ByteArray, unsealedResponse: ByteArray
    ): Result = combine(
        listOf(
            { KeyAgreement.deriveSharedSecret(local.identity, remote.identity) },
            { KeyAgreement.deriveSharedSecret(local.ephemeral, remote.identity) },
            { KeyAgreement.deriveSharedSecret(local.identity, remote.ephemeral) },
            { KeyAgreement.deriveSharedSecret(local.ephemeral, remote.ephemeral) }
        ),
        kemSecret, localIdentityPublic, remote.identity, invitation, unsealedResponse
    )

    private fun combine(
        agreements: List<() -> ByteArray>, kemSecret: ByteArray?,
        localPublic: ByteArray, remotePublic: ByteArray, invitation: ByteArray, unsealedResponse: ByteArray
    ): Result {
        val size = X25519KeyPair.X25519_KEY_SIZE_BYTES
        val secret = ByteArray(agreements.size * size + (kemSecret?.size ?: 0))
        try {
            agreements.forEachIndexed { index, agree ->
                val shared = agree()
                shared.copyInto(secret, index * size)
                shared.fill(0)
            }
            kemSecret?.copyInto(secret, agreements.size * size)

            val transcript = Hashes.sha256(Hashes.sha256(invitation), Hashes.sha256(unsealedResponse))
            val sealKey = RatchetInit.deriveSealKey(secret, localPublic, remotePublic, transcript)
            val seal = Hashes.hmacSha256(sealKey, transcript).copyOf(SEAL_SIZE)
            sealKey.fill(0)
            return Result(RatchetInit.deriveSession(secret, localPublic, remotePublic, transcript), seal)
        } finally {
            secret.fill(0)
        }
    }
}
