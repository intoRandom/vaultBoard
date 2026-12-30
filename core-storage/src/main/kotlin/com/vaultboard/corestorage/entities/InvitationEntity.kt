// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/InvitationEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Own pending invitation (definitions.md §8). Its ephemeral keys have no passphrase layer: they are
 * short-lived and are not enough without the identity's private key.
 */
@Entity(tableName = "invitations", indices = [Index("code", unique = true)])
internal class InvitationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: ByteArray,
    val ratchetMode: Int,
    val createdAt: Long,
    val expiresAt: Long,
    val payload: ByteArray,
    val ephemeralPrivateKey: ByteArray,
    val kemPrivateKey: ByteArray? = null
)
