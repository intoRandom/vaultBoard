// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/IdentityEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The app's own key pairs, one fixed row each: X25519 identity ([IDENTITY_ROW_ID]) and, once a
 * post-quantum contact is used, ML-KEM ([KEM_ROW_ID]). Same double wrapping for both.
 *
 * The private key is wrapped twice before reaching this table (doc: identity key requires
 * passphrase, not biometrics — the DB itself is the biometric gate):
 * 1. Keystore-wrapped (AES-GCM, biometric-gated at unlock time) -> inner ciphertext/iv.
 * 2. That result wrapped again with a passphrase-derived key (Argon2id, same pattern as
 * ```
 *      DbEnvelope) -> outer ciphertext/iv/salt. Empty passphrase ("") for Low — same code path.
 * ```
 * publicKey is stored in the clear: it's shared via QR by design, not sensitive.
 */
@Entity(tableName = "identity")
internal data class IdentityEntity(
        @PrimaryKey val id: Int,
        val publicKey: ByteArray,
        val innerCiphertext: ByteArray,
        val innerIv: ByteArray,
        val envelopeCiphertext: ByteArray,
        val envelopeIv: ByteArray,
        val envelopeSalt: ByteArray
) {
    companion object {
        const val IDENTITY_ROW_ID = 0
        const val KEM_ROW_ID = 1
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is IdentityEntity) return false
        return id == other.id &&
                publicKey.contentEquals(other.publicKey) &&
                innerCiphertext.contentEquals(other.innerCiphertext) &&
                innerIv.contentEquals(other.innerIv) &&
                envelopeCiphertext.contentEquals(other.envelopeCiphertext) &&
                envelopeIv.contentEquals(other.envelopeIv) &&
                envelopeSalt.contentEquals(other.envelopeSalt)
    }

    override fun hashCode(): Int {
        var result = id
        result = 31 * result + publicKey.contentHashCode()
        result = 31 * result + innerCiphertext.contentHashCode()
        result = 31 * result + innerIv.contentHashCode()
        result = 31 * result + envelopeCiphertext.contentHashCode()
        result = 31 * result + envelopeIv.contentHashCode()
        result = 31 * result + envelopeSalt.contentHashCode()
        return result
    }
}
