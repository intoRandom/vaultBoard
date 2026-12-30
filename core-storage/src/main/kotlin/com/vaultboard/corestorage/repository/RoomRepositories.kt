// core-storage/src/main/kotlin/com/vaultboard/corestorage/repository/RoomRepositories.kt

package com.vaultboard.corestorage.repository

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
import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.InvitationRepository
import com.vaultboard.coredomain.repository.RatchetStateRepository
import com.vaultboard.coredomain.repository.SettingsRepository
import com.vaultboard.coredomain.repository.VaultRepository
import com.vaultboard.corestorage.dao.AppSettingsDao
import com.vaultboard.corestorage.dao.ContactDao
import com.vaultboard.corestorage.dao.IdentityDao
import com.vaultboard.corestorage.dao.InvitationDao
import com.vaultboard.corestorage.dao.RatchetStateDao
import com.vaultboard.corestorage.dao.VaultItemDao
import com.vaultboard.corestorage.entities.AppSettingsEntity
import com.vaultboard.corestorage.entities.IdentityEntity
import com.vaultboard.corestorage.entities.SkippedKeyEntity
import com.vaultboard.corestorage.entities.VaultItemEntity

internal class RoomContactRepository(
    private val dao: ContactDao,
    private val vaultDao: VaultItemDao
) : ContactRepository {
    override suspend fun insert(contact: Contact): Long = dao.insert(contact.toEntity())
    override suspend fun update(contact: Contact) = dao.update(contact.toEntity())
    override suspend fun rename(contactId: Long, name: String) = dao.rename(contactId, name)
    override suspend fun setVerified(contactId: Long, verified: Boolean) = dao.setVerified(contactId, verified)
    override suspend fun deleteById(contactId: Long) {
        vaultDao.keepSenderName(contactId)
        dao.deleteById(contactId)
    }
    override suspend fun getById(contactId: Long): Contact? = dao.getById(contactId)?.toDomain()
    override suspend fun getAll(): List<Contact> = dao.getAll().map { it.toDomain() }
    override suspend fun getAllSummaries(): List<ContactSummary> = dao.getAllSummaries().map { it.toDomain() }
}

internal class RoomRatchetStateRepository(private val dao: RatchetStateDao) : RatchetStateRepository {
    override suspend fun save(state: RatchetState) {
        val id = dao.insert(state.toEntity())
        dao.deleteSkippedKeys(id)
        dao.insertSkippedKeys(state.skippedKeys.map { SkippedKeyEntity(id, it.position, it.messageKey) })
    }

    override suspend fun getByContactId(contactId: Long): ContactSessions? =
        dao.getByContactId(contactId).map { it.toDomain(dao.getSkippedKeys(it.id)) }
            .takeIf { it.isNotEmpty() }?.let(::ContactSessions)

    override suspend fun getAll(): Map<Long, ContactSessions> {
        val skipped = dao.getAllSkippedKeys().groupBy { it.sessionId }
        return dao.getAll().map { it.toDomain(skipped[it.id].orEmpty()) }
            .groupBy { it.contactId }.mapValues { (_, sessions) -> ContactSessions(sessions) }
    }

    override suspend fun delete(sessionId: Long) = dao.delete(sessionId)
}

internal class RoomIdentityRepository(private val dao: IdentityDao) : IdentityRepository {
    override suspend fun get(): StoredIdentity? = dao.get(IdentityEntity.IDENTITY_ROW_ID)?.toDomain()
    override suspend fun save(identity: StoredIdentity) = dao.insert(identity.toEntity())
}

internal class RoomInvitationRepository(private val dao: InvitationDao) : InvitationRepository {
    override suspend fun insert(invitation: PendingInvitation): Long = dao.insert(invitation.toEntity())
    override suspend fun getById(id: Long): PendingInvitation? = dao.getById(id)?.toDomain()
    override suspend fun getByCode(code: ByteArray): PendingInvitation? = dao.getByCode(code)?.toDomain()
    override suspend fun getAllSummaries(): List<InvitationSummary> = dao.getAllSummaries().map { it.toDomain() }
    override suspend fun deleteById(id: Long) = dao.deleteById(id)
    override suspend fun deleteExpired(now: Long) = dao.deleteExpired(now)
}

internal class RoomSettingsRepository(private val dao: AppSettingsDao) : SettingsRepository {
    override suspend fun getSecurityLevel(): SecurityLevel? =
        dao.get()?.securityLevel?.let { SecurityLevel.entries.getOrNull(it) }

    override suspend fun setSecurityLevel(level: SecurityLevel) =
        dao.insert(AppSettingsEntity(securityLevel = level.ordinal))
}

internal class RoomVaultRepository(private val dao: VaultItemDao) : VaultRepository {
    override suspend fun saveText(contact: Contact, text: String, savedAt: Long): Long =
        dao.insert(
            VaultItemEntity(
                type = VaultItemEntity.TYPE_TEXT, contactId = contact.id, contactName = contact.name,
                savedAt = savedAt, text = text
            )
        )

    override suspend fun getAllSummaries(): List<VaultItemSummary> = dao.getAllSummaries().map { it.toDomain() }
    override suspend fun getById(itemId: Long): VaultItem? = dao.getById(itemId)?.toDomain()

    override suspend fun saveFile(contact: Contact, file: StoredFile, sourceTag: ByteArray, savedAt: Long): Long =
        dao.insert(
            VaultItemEntity(
                type = VaultItemEntity.TYPE_FILE, contactId = contact.id, contactName = contact.name,
                savedAt = savedAt, fileName = file.name, mimeType = file.mimeType, size = file.size,
                storedName = file.storedName, fileKey = file.key, sourceTag = sourceTag
            )
        )

    override suspend fun findFile(sourceTag: ByteArray): Long? = dao.findBySourceTag(sourceTag)
    override suspend fun getStoredNames(): Set<String> = dao.getStoredNames().toSet()
    override suspend fun deleteById(itemId: Long) = dao.deleteById(itemId)
}
