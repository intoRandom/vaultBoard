// core-storage/src/main/kotlin/com/securekeyboard/corestorage/entities/IdentityEntity.kt

package com.securekeyboard.corestorage.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Single-row table: the app's own identity. Never more than one row (id is fixed).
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
        @PrimaryKey val id: Int = SINGLE_ROW_ID,
        val publicKey: ByteArray,
        val innerCiphertext: ByteArray,
        val innerIv: ByteArray,
        val envelopeCiphertext: ByteArray,
        val envelopeIv: ByteArray,
        val envelopeSalt: ByteArray
) {
    companion object {
        const val SINGLE_ROW_ID = 0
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
