// core-domain/src/main/kotlin/com/vaultboard/coredomain/repository/Repositories.kt

package com.vaultboard.coredomain.repository

import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSessions
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.InvitationSummary
import com.vaultboard.coredomain.model.PendingInvitation
import com.vaultboard.coredomain.model.RatchetState
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coredomain.model.StoredIdentity
import com.vaultboard.coredomain.model.StoredFile
import com.vaultboard.coredomain.model.VaultItem
import com.vaultboard.coredomain.model.VaultItemSummary

/*
 * Data access contracts. They only exist inside an open SecureTransaction (the DB is encrypted
 * and only opens with DB_KEY), which is why none of them is injected on its own.
 *
 * To add a new domain (like the vault): define its repository here,
 * expose it in SecureTransaction and implement it in core-storage.
 */

interface ContactRepository {
    /** Inserts and returns the assigned id. Fails if it already exists. */
    suspend fun insert(contact: Contact): Long
    suspend fun update(contact: Contact)
    suspend fun rename(contactId: Long, name: String)
    suspend fun setVerified(contactId: Long, verified: Boolean)
    suspend fun deleteById(contactId: Long)
    suspend fun getById(contactId: Long): Contact?
    suspend fun getAll(): List<Contact>
    suspend fun getAllSummaries(): List<ContactSummary>
}

/** Texts and files saved by the user (docs/design.md §15). Deleting a contact does not delete them. */
interface VaultRepository {
    /** Saves a text sent by [contact] and returns its id. */
    suspend fun saveText(contact: Contact, text: String, savedAt: Long): Long
    /** [sourceTag] identifies the message that brought it. The content must already be saved. */
    suspend fun saveFile(contact: Contact, file: StoredFile, sourceTag: ByteArray, savedAt: Long): Long
    /** Id of the file that came with that message, if it is still saved. */
    suspend fun findFile(sourceTag: ByteArray): Long?
    /** storedName of every file: anything on disk that is not here is leftover. */
    suspend fun getStoredNames(): Set<String>
    /** Most recent first. */
    suspend fun getAllSummaries(): List<VaultItemSummary>
    suspend fun getById(itemId: Long): VaultItem?
    suspend fun deleteById(itemId: Long)
}

interface RatchetStateRepository {
    /** Inserts (id = 0) or replaces that session, including its skipped keys. */
    suspend fun save(state: RatchetState)
    suspend fun getByContactId(contactId: Long): ContactSessions?
    /** By contact id. */
    suspend fun getAll(): Map<Long, ContactSessions>
    suspend fun delete(sessionId: Long)
}

interface IdentityRepository {
    suspend fun get(): StoredIdentity?
    /** Inserts or replaces (single identity). */
    suspend fun save(identity: StoredIdentity)
}

/** Own invitations not answered yet (docs/design.md §8). */
interface InvitationRepository {
    suspend fun insert(invitation: PendingInvitation): Long
    suspend fun getById(id: Long): PendingInvitation?
    /** [code]: the one the response carries. */
    suspend fun getByCode(code: ByteArray): PendingInvitation?
    /** Most recent first. */
    suspend fun getAllSummaries(): List<InvitationSummary>
    suspend fun deleteById(id: Long)
    suspend fun deleteExpired(now: Long)
}

interface SettingsRepository {
    /** level_db (docs/design.md §5.3): source of truth for the level. */
    suspend fun getSecurityLevel(): SecurityLevel?
    suspend fun setSecurityLevel(level: SecurityLevel)
}
