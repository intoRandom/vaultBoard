// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/SkippedKeyEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey

/** Key of a message that has not arrived yet (definitions.md §4.1). Deleted once used. */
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
