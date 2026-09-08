// core-storage/src/main/kotlin/com/securekeyboard/corestorage/entities/RatchetStateEntity.kt

package com.securekeyboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Persists SymmetricRatchet's mutable chain-key state per contact, so the ratchet survives app
 * restarts. counterSend/counterReceive track position in the chain (matches Sk1Header's counter
 * field, doc section 3).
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
data class RatchetStateEntity(
        @PrimaryKey val contactId: Long,
        val chainKeySend: ByteArray,
        val chainKeyReceive: ByteArray,
        val counterSend: Long = 0,
        val counterReceive: Long = 0
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RatchetStateEntity) return false
        return contactId == other.contactId &&
                chainKeySend.contentEquals(other.chainKeySend) &&
                chainKeyReceive.contentEquals(other.chainKeyReceive) &&
                counterSend == other.counterSend &&
                counterReceive == other.counterReceive
    }

    override fun hashCode(): Int {
        var result = contactId.hashCode()
        result = 31 * result + chainKeySend.contentHashCode()
        result = 31 * result + chainKeyReceive.contentHashCode()
        result = 31 * result + counterSend.hashCode()
        result = 31 * result + counterReceive.hashCode()
        return result
    }
}
