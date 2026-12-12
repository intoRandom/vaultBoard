// core-storage/src/main/kotlin/com/securekeyboard/corestorage/repository/RoomRepositories.kt

package com.securekeyboard.corestorage.repository

import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.ContactSummary
import com.securekeyboard.coredomain.model.RatchetState
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coredomain.model.StoredIdentity
import com.securekeyboard.coredomain.repository.ContactRepository
import com.securekeyboard.coredomain.repository.IdentityRepository
import com.securekeyboard.coredomain.repository.RatchetStateRepository
import com.securekeyboard.coredomain.repository.SettingsRepository
import com.securekeyboard.corestorage.dao.AppSettingsDao
import com.securekeyboard.corestorage.dao.ContactDao
import com.securekeyboard.corestorage.dao.IdentityDao
import com.securekeyboard.corestorage.dao.RatchetStateDao
import com.securekeyboard.corestorage.entities.AppSettingsEntity

internal class RoomContactRepository(private val dao: ContactDao) : ContactRepository {
    override suspend fun insert(contact: Contact): Long = dao.insert(contact.toEntity())
    override suspend fun deleteById(contactId: Long) = dao.deleteById(contactId)
    override suspend fun getById(contactId: Long): Contact? = dao.getById(contactId)?.toDomain()
    override suspend fun getAll(): List<Contact> = dao.getAll().map { it.toDomain() }
    override suspend fun getAllSummaries(): List<ContactSummary> = dao.getAllSummaries().map { it.toDomain() }
}

internal class RoomRatchetStateRepository(private val dao: RatchetStateDao) : RatchetStateRepository {
    override suspend fun save(state: RatchetState) = dao.insert(state.toEntity())
    override suspend fun getByContactId(contactId: Long): RatchetState? = dao.getByContactId(contactId)?.toDomain()
    override suspend fun getAll(): List<RatchetState> = dao.getAll().map { it.toDomain() }
}

internal class RoomIdentityRepository(private val dao: IdentityDao) : IdentityRepository {
    override suspend fun get(): StoredIdentity? = dao.get()?.toDomain()
    override suspend fun save(identity: StoredIdentity) = dao.insert(identity.toEntity())
}

internal class RoomSettingsRepository(private val dao: AppSettingsDao) : SettingsRepository {
    override suspend fun getSecurityLevel(): SecurityLevel? =
        dao.get()?.securityLevel?.let { SecurityLevel.entries.getOrNull(it) }

    override suspend fun setSecurityLevel(level: SecurityLevel) =
        dao.insert(AppSettingsEntity(securityLevel = level.ordinal))
}
