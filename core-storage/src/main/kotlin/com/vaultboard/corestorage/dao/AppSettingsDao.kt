// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/AppSettingsDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.vaultboard.corestorage.entities.AppSettingsEntity

@Dao
internal interface AppSettingsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(settings: AppSettingsEntity)

    @Query("SELECT * FROM app_settings WHERE id = ${AppSettingsEntity.SINGLE_ROW_ID} LIMIT 1")
    suspend fun get(): AppSettingsEntity?
}
