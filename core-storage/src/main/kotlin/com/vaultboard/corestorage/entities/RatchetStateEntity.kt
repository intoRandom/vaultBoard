// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/RatchetStateEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Persists SymmetricRatchet's mutable chain-key state per contact, so the ratchet survives app
 * restarts. counterSend/counterReceive track position in the chain; tagKey* identify messages.
 */
@Entity(
    tableName = "ratchet_states",
    foreignKeys =
            [
                    ForeignKey(
                            entity = ContactEntity::class,
                            parentColumns = ["id"],
                            childColumns = ["contactId"],
                            onDelete = ForeignKey.CASCADE
                    )]
)
internal data class RatchetStateEntity(
    @PrimaryKey val contactId: Long,
    val chainKeySend: ByteArray,
    val chainKeyReceive: ByteArray,
    val tagKeySend: ByteArray,
    val tagKeyReceive: ByteArray,
    val counterSend: Long = 0,
    val counterReceive: Long = 0,
    val answeredInitNonce: ByteArray? = null,
    val answeredResponseNonce: ByteArray? = null,
    val answeredKemCiphertext: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RatchetStateEntity) return false
        return contactId == other.contactId &&
                chainKeySend.contentEquals(other.chainKeySend) &&
                chainKeyReceive.contentEquals(other.chainKeyReceive) &&
                tagKeySend.contentEquals(other.tagKeySend) &&
                tagKeyReceive.contentEquals(other.tagKeyReceive) &&
                counterSend == other.counterSend &&
                counterReceive == other.counterReceive &&
                answeredInitNonce.contentEquals(other.answeredInitNonce) &&
                answeredResponseNonce.contentEquals(other.answeredResponseNonce) &&
                answeredKemCiphertext.contentEquals(other.answeredKemCiphertext)
    }

    override fun hashCode(): Int {
        var result = contactId.hashCode()
        result = 31 * result + chainKeySend.contentHashCode()
        result = 31 * result + chainKeyReceive.contentHashCode()
        result = 31 * result + tagKeySend.contentHashCode()
        result = 31 * result + tagKeyReceive.contentHashCode()
        result = 31 * result + counterSend.hashCode()
        result = 31 * result + counterReceive.hashCode()
        result = 31 * result + answeredInitNonce.contentHashCode()
        result = 31 * result + answeredResponseNonce.contentHashCode()
        result = 31 * result + answeredKemCiphertext.contentHashCode()
        return result
    }
}
