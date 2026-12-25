// core-crypto/src/main/kotlin/com/vaultboard/corecrypto/QrKeyExchange.kt

package com.vaultboard.corecrypto

import java.security.MessageDigest

/**
 * Acuerdo de claves entre quien invita y quien responde (definitions.md §8). Combina las cuatro parejas
 * de claves X25519, la fija y la temporal de cada lado:
 * - las fijas demuestran quién es cada uno;
 * - las temporales se borran al terminar: sin ellas, robar una clave fija no abre lo ya enviado.
 *
 * En un contacto post-cuántico se suma el secreto ML-KEM: hay que romper los dos esquemas.
 *
 * Los dos códigos completos entran en la derivación. Si alguien cambia un solo byte de cualquiera, ni las
 * claves ni el sello coinciden.
 */
object QrKeyExchange {

    private const val INVITATION_ID_SIZE = 16
    private const val SEAL_SIZE = 16

    /** Claves privadas propias de un intercambio. El caller las zeroiza. */
    class LocalKeys(val identity: ByteArray, val ephemeral: ByteArray)

    class RemoteKeys(val identity: ByteArray, val ephemeral: ByteArray)

    class Result(val session: RatchetInit.SessionKeys, val seal: ByteArray)

    /** Identifica una invitación por todo su contenido: si cambia algo, es otra. */
    fun invitationId(invitation: ByteArray): ByteArray = Hashes.sha256(invitation).copyOf(INVITATION_ID_SIZE)

    /** En tiempo constante. */
    fun isSameSeal(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    /** [unsealedResponse]: la respuesta sin su sello. [kemSecret]: null en un contacto Standard. */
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

    /** Mismos acuerdos y mismo orden que [asInviter], vistos desde el otro lado. */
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
