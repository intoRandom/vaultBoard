// core-storage/src/main/kotlin/com/securekeyboard/corestorage/dao/PendingHandshakeDao.kt

package com.securekeyboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.securekeyboard.corestorage.entities.PendingHandshakeEntity

@Dao
interface PendingHandshakeDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(handshake: PendingHandshakeEntity)

    @Query(
            "SELECT * FROM pending_handshake WHERE id = ${PendingHandshakeEntity.SINGLE_ROW_ID} LIMIT 1"
    )
    suspend fun get(): PendingHandshakeEntity?

    @Query("DELETE FROM pending_handshake") suspend fun clear()
}
