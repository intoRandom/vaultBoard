// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/RatchetStateDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.vaultboard.corestorage.entities.RatchetStateEntity
import com.vaultboard.corestorage.entities.SkippedKeyEntity

@Dao
internal interface RatchetStateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(state: RatchetStateEntity): Long

    @Query("SELECT * FROM ratchet_states WHERE contactId = :contactId ORDER BY id")
    suspend fun getByContactId(contactId: Long): List<RatchetStateEntity>

    @Query("SELECT * FROM ratchet_states ORDER BY id")
    suspend fun getAll(): List<RatchetStateEntity>

    @Query("DELETE FROM ratchet_states WHERE id = :sessionId")
    suspend fun delete(sessionId: Long)

    @Insert suspend fun insertSkippedKeys(keys: List<SkippedKeyEntity>)

    @Query("DELETE FROM skipped_keys WHERE sessionId = :sessionId")
    suspend fun deleteSkippedKeys(sessionId: Long)

    @Query("SELECT * FROM skipped_keys WHERE sessionId = :sessionId ORDER BY position")
    suspend fun getSkippedKeys(sessionId: Long): List<SkippedKeyEntity>

    @Query("SELECT * FROM skipped_keys ORDER BY sessionId, position")
    suspend fun getAllSkippedKeys(): List<SkippedKeyEntity>
}
