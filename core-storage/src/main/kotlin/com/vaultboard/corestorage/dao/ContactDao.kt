// core-storage/src/main/kotlin/com/vaultboard/corestorage/dao/ContactDao.kt

package com.vaultboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.vaultboard.corestorage.entities.ContactEntity

/**
 * Lightweight projection for Main App's contact list — doc 4.5: never load full contact rows
 * (publicKey, fingerprint) just to render a list.
 */
internal data class ContactSummaryRow(val id: Long, val name: String, val ratchetMode: Int, val verified: Boolean)

@Dao
internal interface ContactDao {

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(contact: ContactEntity): Long

    @Update suspend fun update(contact: ContactEntity)

    @Query("UPDATE contacts SET name = :name WHERE id = :contactId")
    suspend fun rename(contactId: Long, name: String)

    @Query("UPDATE contacts SET verified = :verified WHERE id = :contactId")
    suspend fun setVerified(contactId: Long, verified: Boolean)

    @Delete suspend fun delete(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE id = :contactId") suspend fun deleteById(contactId: Long)

    @Query("SELECT * FROM contacts WHERE id = :contactId")
    suspend fun getById(contactId: Long): ContactEntity?

    @Query("SELECT * FROM contacts ORDER BY name ASC") suspend fun getAll(): List<ContactEntity>

    /** Main App contact list: only what's needed to render a row, nothing sensitive. */
    @Query("SELECT id, name, ratchetMode, verified FROM contacts ORDER BY name ASC")
    suspend fun getAllSummaries(): List<ContactSummaryRow>
}
