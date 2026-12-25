// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/IdentityDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.vaultboard.corestorage.entities.IdentityEntity

@Dao
internal interface IdentityDao {

    /**
     * Single fixed row (see IdentityEntity) — replace is safe: it only re-wraps the same key, or overwrites
     * it on purpose (setup, future rotation).
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(identity: IdentityEntity)

    @Query("SELECT * FROM identity WHERE id = :id")
    suspend fun get(id: Int): IdentityEntity?
}
