// core-storage/src/main/kotlin/com/vaultboard/corestorage/entities/VaultItemEntity.kt

package com.vaultboard.corestorage.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Elemento del vault (definitions.md §15). Un texto solo usa [text]; un archivo, las columnas que le
 * siguen: su contenido cifrado está en disco como [storedName] y se abre con [fileKey]. [sourceTag]
 * identifica el mensaje con el que llegó.
 *
 * [contactName] solo se usa cuando el contacto ya no existe.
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
        /** Valores persistidos: no reutilizar. */
        const val TYPE_TEXT = 0
        const val TYPE_FILE = 1
    }
}
