// core-storage/src/main/kotlin/com/securekeyboard/corestorage/dao/ContactDao.kt

package com.securekeyboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.securekeyboard.corestorage.entities.ContactEntity

@Dao
interface ContactDao {

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(contact: ContactEntity): Long

    @Update suspend fun update(contact: ContactEntity)

    @Delete suspend fun delete(contact: ContactEntity)

    @Query("SELECT * FROM contacts WHERE id = :contactId")
    suspend fun getById(contactId: Long): ContactEntity?

    @Query("SELECT * FROM contacts ORDER BY name ASC") suspend fun getAll(): List<ContactEntity>

    /**
     * Used by the crypto panel's routing-tag matching (doc section 3): try the incoming tag against
     * each local contact's fingerprint.
     */
    @Query("SELECT * FROM contacts WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): ContactEntity?
}
