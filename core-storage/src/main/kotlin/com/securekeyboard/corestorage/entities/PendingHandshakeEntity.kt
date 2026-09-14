// core-storage/src/main/kotlin/com/securekeyboard/corestorage/entities/PendingHandshakeEntity.kt

package com.securekeyboard.corestorage.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Single-row table: at most one handshake in flight at a time (doc section 5). Only the initiator
 * role persists state here — the responder completes its half of the exchange in one sitting (scan
 * INIT -> show RESPONSE -> derive), nothing to resume. Holds no private key material, only the
 * public INIT payload's shape, so it needs no extra protection beyond DB_KEY.
 */
@Entity(tableName = "pending_handshake")
data class PendingHandshakeEntity(
        @PrimaryKey val id: Int = SINGLE_ROW_ID,
        val version: Int,
        val ratchetMode: Int,
        val createdAt: Long
) {
    companion object {
        const val SINGLE_ROW_ID = 0
    }
}
