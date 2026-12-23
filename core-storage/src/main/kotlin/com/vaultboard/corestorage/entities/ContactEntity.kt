// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/ContactEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * fingerprint is derived (SHA-256 of publicKey, truncated for display), not a separate
 * cryptographic artifact — stored for fast lookup/display without recomputing on every read.
 *
 * ratchetMode is reserved for the future per-contact protection level (doc section 4.2:
 * none/symmetric/full Double Ratchet). Only symmetric exists today; this column exists so a future
 * value doesn't require a schema migration, but no logic branches on it yet.
 */
@Entity(tableName = "contacts")
internal data class ContactEntity(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val name: String,
        val publicKey: ByteArray,
        val fingerprint: String,
        val ratchetMode: Int = RATCHET_MODE_SYMMETRIC,
        @ColumnInfo(defaultValue = "0") val verified: Boolean = false
) {
    companion object {
        const val RATCHET_MODE_SYMMETRIC = 0
        // Reserved for future use (doc section 4.2):
        // const val RATCHET_MODE_NONE = 1
        // const val RATCHET_MODE_FULL_DOUBLE_RATCHET = 2
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContactEntity) return false
        return id == other.id &&
                name == other.name &&
                publicKey.contentEquals(other.publicKey) &&
                fingerprint == other.fingerprint &&
                ratchetMode == other.ratchetMode &&
                verified == other.verified
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + publicKey.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + ratchetMode
        result = 31 * result + verified.hashCode()
        return result
    }
}
