// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/VaultItemDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import com.vaultboard.corestorage.entities.VaultItemEntity

internal data class VaultItemSummaryRow(
    val id: Long, val contactId: Long?, val senderName: String, val senderVerified: Boolean, val savedAt: Long,
    val title: String, val size: Long?
)

/** [senderName]: el nombre actual del contacto, o el último que tuvo. [senderVerified]: false si se eliminó. */
internal class VaultItemRow(@Embedded val item: VaultItemEntity, val senderName: String, val senderVerified: Boolean)

@Dao
internal interface VaultItemDao {

    @Insert suspend fun insert(item: VaultItemEntity): Long

    @Query(
        "SELECT v.id, v.contactId, COALESCE(c.name, v.contactName) AS senderName, COALESCE(c.verified, 0) AS senderVerified, v.savedAt, " +
            "COALESCE(v.fileName, SUBSTR(v.text, 1, 80), '') AS title, v.size " +
            "FROM vault_items v LEFT JOIN contacts c ON c.id = v.contactId ORDER BY v.savedAt DESC, v.id DESC"
    )
    suspend fun getAllSummaries(): List<VaultItemSummaryRow>

    @Query(
        "SELECT v.*, COALESCE(c.name, v.contactName) AS senderName, COALESCE(c.verified, 0) AS senderVerified " +
            "FROM vault_items v LEFT JOIN contacts c ON c.id = v.contactId WHERE v.id = :id"
    )
    suspend fun getById(id: Long): VaultItemRow?

    @Query("SELECT id FROM vault_items WHERE sourceTag = :sourceTag LIMIT 1")
    suspend fun findBySourceTag(sourceTag: ByteArray): Long?

    @Query("SELECT storedName FROM vault_items WHERE storedName IS NOT NULL")
    suspend fun getStoredNames(): List<String>

    @Query("DELETE FROM vault_items WHERE id = :id") suspend fun deleteById(id: Long)

    /** Antes de eliminar un contacto: conserva el nombre actual, que pudo cambiar desde que se guardó. */
    @Query(
        "UPDATE vault_items SET contactName = (SELECT name FROM contacts WHERE id = :contactId) " +
            "WHERE contactId = :contactId AND EXISTS (SELECT 1 FROM contacts WHERE id = :contactId)"
    )
    suspend fun keepSenderName(contactId: Long)
}
