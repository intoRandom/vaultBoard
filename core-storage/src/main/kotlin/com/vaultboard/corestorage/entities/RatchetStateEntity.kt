// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/RatchetStateEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persists SymmetricRatchet's mutable chain-key state per contact, so the ratchet survives app
 * restarts. Two rows per contact while it is being renewed (ContactSessions). counterSend/counterReceive track position in the chain; tagKey* identify messages.
 */
@Entity(
    tableName = "ratchet_states",
    indices = [Index("contactId")],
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
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contactId: Long,
    val chainKeySend: ByteArray,
    val chainKeyReceive: ByteArray,
    val tagKeySend: ByteArray,
    val tagKeyReceive: ByteArray,
    val counterSend: Long = 0,
    val counterReceive: Long = 0,
    val answeredCode: ByteArray? = null,
    val answeredResponse: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RatchetStateEntity) return false
        return id == other.id &&
                contactId == other.contactId &&
                chainKeySend.contentEquals(other.chainKeySend) &&
                chainKeyReceive.contentEquals(other.chainKeyReceive) &&
                tagKeySend.contentEquals(other.tagKeySend) &&
                tagKeyReceive.contentEquals(other.tagKeyReceive) &&
                counterSend == other.counterSend &&
                counterReceive == other.counterReceive &&
                answeredCode.contentEquals(other.answeredCode) &&
                answeredResponse.contentEquals(other.answeredResponse)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + contactId.hashCode()
        result = 31 * result + chainKeySend.contentHashCode()
        result = 31 * result + chainKeyReceive.contentHashCode()
        result = 31 * result + tagKeySend.contentHashCode()
        result = 31 * result + tagKeyReceive.contentHashCode()
        result = 31 * result + counterSend.hashCode()
        result = 31 * result + counterReceive.hashCode()
        result = 31 * result + answeredCode.contentHashCode()
        result = 31 * result + answeredResponse.contentHashCode()
        return result
    }
}
