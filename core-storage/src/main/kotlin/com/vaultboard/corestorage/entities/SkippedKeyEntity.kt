// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/SkippedKeyEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey

/** Clave de un mensaje que todavía no llegó (definitions.md §4.1). Se borra al usarse. */
@Entity(
    tableName = "skipped_keys",
    primaryKeys = ["sessionId", "position"],
    foreignKeys =
            [
                    ForeignKey(
                            entity = RatchetStateEntity::class,
                            parentColumns = ["id"],
                            childColumns = ["sessionId"],
                            onDelete = ForeignKey.CASCADE
                    )]
)
internal class SkippedKeyEntity(val sessionId: Long, val position: Long, val messageKey: ByteArray)
