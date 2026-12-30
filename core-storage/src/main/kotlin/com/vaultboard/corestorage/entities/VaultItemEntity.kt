// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/VaultItemEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Vault item (docs/design.md §15). A text only uses [text]; a file, the columns that follow it: its
 * encrypted content is on disk as [storedName] and is opened with [fileKey]. [sourceTag] identifies the
 * message it came with.
 *
 * [contactName] is only used when the contact no longer exists.
 */
@Entity(
    tableName = "vault_items",
    foreignKeys = [
        ForeignKey(
            entity = ContactEntity::class,
            parentColumns = ["id"],
            childColumns = ["contactId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("contactId")]
)
internal class VaultItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: Int,
    val contactId: Long?,
    val contactName: String,
    val savedAt: Long,
    val text: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val size: Long? = null,
    val storedName: String? = null,
    val fileKey: ByteArray? = null,
    val sourceTag: ByteArray? = null
) {
    companion object {
        /** Persisted values: do not reuse. */
        const val TYPE_TEXT = 0
        const val TYPE_FILE = 1
    }
}
