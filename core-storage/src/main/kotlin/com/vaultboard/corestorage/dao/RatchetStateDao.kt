// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/RatchetStateDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.vaultboard.corestorage.entities.RatchetStateEntity

@Dao
internal interface RatchetStateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(state: RatchetStateEntity)

    @Update suspend fun update(state: RatchetStateEntity)

    @Query("SELECT * FROM ratchet_states WHERE contactId = :contactId")
    suspend fun getByContactId(contactId: Long): RatchetStateEntity?

    @Query("DELETE FROM ratchet_states WHERE contactId = :contactId")
    suspend fun deleteByContactId(contactId: Long)

	@Query("SELECT * FROM ratchet_states")
    suspend fun getAll(): List<RatchetStateEntity>
}
