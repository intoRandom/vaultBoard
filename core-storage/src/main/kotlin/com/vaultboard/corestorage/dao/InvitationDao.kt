// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/InvitationDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.vaultboard.corestorage.entities.InvitationEntity

internal data class InvitationSummaryRow(val id: Long, val ratchetMode: Int, val createdAt: Long, val expiresAt: Long)

@Dao
internal interface InvitationDao {

    @Insert suspend fun insert(invitation: InvitationEntity): Long

    @Query("SELECT * FROM invitations WHERE id = :id")
    suspend fun getById(id: Long): InvitationEntity?

    @Query("SELECT * FROM invitations WHERE code = :code")
    suspend fun getByCode(code: ByteArray): InvitationEntity?

    @Query("SELECT id, ratchetMode, createdAt, expiresAt FROM invitations ORDER BY createdAt DESC, id DESC")
    suspend fun getAllSummaries(): List<InvitationSummaryRow>

    @Query("DELETE FROM invitations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM invitations WHERE expiresAt <= :now")
    suspend fun deleteExpired(now: Long)
}
