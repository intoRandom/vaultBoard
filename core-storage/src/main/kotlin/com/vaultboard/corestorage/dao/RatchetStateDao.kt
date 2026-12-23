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

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(state: RatchetStateEntity)

    @Query("SELECT * FROM ratchet_states WHERE contactId = :contactId")
    suspend fun getByContactId(contactId: Long): RatchetStateEntity?

	@Query("SELECT * FROM ratchet_states")
    suspend fun getAll(): List<RatchetStateEntity>

    @Insert suspend fun insertSkippedKeys(keys: List<SkippedKeyEntity>)

    @Query("DELETE FROM skipped_keys WHERE contactId = :contactId")
    suspend fun deleteSkippedKeys(contactId: Long)

    @Query("SELECT * FROM skipped_keys WHERE contactId = :contactId ORDER BY position")
    suspend fun getSkippedKeys(contactId: Long): List<SkippedKeyEntity>

    @Query("SELECT * FROM skipped_keys ORDER BY contactId, position")
    suspend fun getAllSkippedKeys(): List<SkippedKeyEntity>
}
