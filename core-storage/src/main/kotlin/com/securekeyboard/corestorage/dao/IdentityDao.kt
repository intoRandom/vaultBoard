// core-storage/src/main/kotlin/com/securekeyboard/corestorage/dao/IdentityDao.kt

package com.securekeyboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.securekeyboard.corestorage.entities.IdentityEntity

@Dao
internal interface IdentityDao {

    /**
     * Single-row table (doc: IdentityEntity.SINGLE_ROW_ID) — replace is safe since setup only ever
     * runs once per app install, and rotation (pending checkpoint) would intentionally overwrite
     * this row.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(identity: IdentityEntity)

    @Query("SELECT * FROM identity WHERE id = ${IdentityEntity.SINGLE_ROW_ID} LIMIT 1")
    suspend fun get(): IdentityEntity?
}
