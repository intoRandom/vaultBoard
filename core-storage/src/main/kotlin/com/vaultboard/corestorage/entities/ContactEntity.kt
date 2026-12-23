// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/ContactEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * fingerprint is derived (SHA-256 of publicKey, truncated for display), not a separate
 * cryptographic artifact — stored for fast lookup/display without recomputing on every read.
 *
 * ratchetMode is RatchetMode.code (per-contact encryption type). kemKeyHash is only set for
 * post-quantum contacts.
 */
@Entity(tableName = "contacts")
internal data class ContactEntity(
        @PrimaryKey(autoGenerate = true) val id: Long = 0,
        val name: String,
        val publicKey: ByteArray,
        val fingerprint: String,
        val ratchetMode: Int,
        @ColumnInfo(defaultValue = "0") val verified: Boolean = false,
        val kemKeyHash: ByteArray? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContactEntity) return false
        return id == other.id &&
                name == other.name &&
                publicKey.contentEquals(other.publicKey) &&
                fingerprint == other.fingerprint &&
                ratchetMode == other.ratchetMode &&
                verified == other.verified &&
                kemKeyHash.contentEquals(other.kemKeyHash)
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + publicKey.contentHashCode()
        result = 31 * result + fingerprint.hashCode()
        result = 31 * result + ratchetMode
        result = 31 * result + verified.hashCode()
        result = 31 * result + kemKeyHash.contentHashCode()
        return result
    }
}
