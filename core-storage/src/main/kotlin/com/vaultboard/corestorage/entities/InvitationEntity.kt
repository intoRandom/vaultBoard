// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/InvitationEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Invitación propia pendiente (definitions.md §8). Sus claves temporales no llevan capa de passphrase:
 * duran poco y no bastan sin la clave privada de la identidad.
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
