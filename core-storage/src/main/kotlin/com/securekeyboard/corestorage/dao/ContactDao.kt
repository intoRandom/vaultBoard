// core-storage/src/main/kotlin/com/securekeyboard/corestorage/dao/ContactDao.kt

package com.securekeyboard.corestorage.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.securekeyboard.corestorage.entities.ContactEntity

/**
 * Lightweight projection for Main App's contact list — doc 4.5: never load full contact rows
 * (publicKey, fingerprint) just to render a list.
 */
internal data class ContactSummaryRow(val id: Long, val name: String, val ratchetMode: Int)

@Dao
internal interface ContactDao {

    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(contact: ContactEntity): Long

    @Update suspend fun update(contact: ContactEntity)

    @Delete suspend fun delete(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE id = :contactId") suspend fun deleteById(contactId: Long)

    @Query("SELECT * FROM contacts WHERE id = :contactId")
    suspend fun getById(contactId: Long): ContactEntity?

    @Query("SELECT * FROM contacts ORDER BY name ASC") suspend fun getAll(): List<ContactEntity>

    /** Main App contact list: only what's needed to render a row, nothing sensitive. */
    @Query("SELECT id, name, ratchetMode FROM contacts ORDER BY name ASC")
    suspend fun getAllSummaries(): List<ContactSummaryRow>

    /**
     * IME's routing-tag matching (doc section 3): a single point lookup, already minimal — the
     * publicKey is required here to derive the message key, so this is not an over-fetch.
     */
    @Query("SELECT * FROM contacts WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): ContactEntity?
}
