// core-domain/src/main/kotlin/com/securekeyboard/coredomain/repository/Repositories.kt

package com.securekeyboard.coredomain.repository

import com.securekeyboard.coredomain.model.Contact
import com.securekeyboard.coredomain.model.ContactSummary
import com.securekeyboard.coredomain.model.RatchetState
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coredomain.model.StoredIdentity

/*
 * Contratos de acceso a datos. Solo existen dentro de una SecureTransaction abierta (la DB está
 * cifrada y únicamente se abre con DB_KEY), por eso ninguno se inyecta suelto.
 *
 * Para agregar un dominio nuevo (p. ej. vault de notas, archivos): definir su repositorio aquí,
 * exponerlo en SecureTransaction e implementarlo en core-storage.
 */

interface ContactRepository {
    /** Inserta y devuelve el id asignado. Falla si ya existe. */
    suspend fun insert(contact: Contact): Long
    suspend fun deleteById(contactId: Long)
    suspend fun getById(contactId: Long): Contact?
    suspend fun getAll(): List<Contact>
    suspend fun getAllSummaries(): List<ContactSummary>
}

interface RatchetStateRepository {
    /** Inserta o reemplaza. */
    suspend fun save(state: RatchetState)
    suspend fun getByContactId(contactId: Long): RatchetState?
    suspend fun getAll(): List<RatchetState>
}

interface IdentityRepository {
    suspend fun get(): StoredIdentity?
    /** Inserta o reemplaza (identidad única). */
    suspend fun save(identity: StoredIdentity)
}

interface SettingsRepository {
    /** level_db (definitions.md §4.3): fuente de verdad del nivel. */
    suspend fun getSecurityLevel(): SecurityLevel?
    suspend fun setSecurityLevel(level: SecurityLevel)
}
