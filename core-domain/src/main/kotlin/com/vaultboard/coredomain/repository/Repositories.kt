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
 * Contratos de acceso a datos. Solo existen dentro de una SecureTransaction abierta (la DB está
 * cifrada y únicamente se abre con DB_KEY), por eso ninguno se inyecta suelto.
 *
 * Para agregar un dominio nuevo (como el vault): definir su repositorio aquí,
 * exponerlo en SecureTransaction e implementarlo en core-storage.
 */

interface ContactRepository {
    /** Inserta y devuelve el id asignado. Falla si ya existe. */
    suspend fun insert(contact: Contact): Long
    suspend fun update(contact: Contact)
    suspend fun rename(contactId: Long, name: String)
    suspend fun setVerified(contactId: Long, verified: Boolean)
    suspend fun deleteById(contactId: Long)
    suspend fun getById(contactId: Long): Contact?
    suspend fun getAll(): List<Contact>
    suspend fun getAllSummaries(): List<ContactSummary>
}

/** Textos y archivos guardados por el usuario (definitions.md §15). Eliminar un contacto no los elimina. */
interface VaultRepository {
    /** Guarda un texto que envió [contact] y devuelve su id. */
    suspend fun saveText(contact: Contact, text: String, savedAt: Long): Long
    /** [sourceTag] identifica el mensaje que lo trajo. El contenido ya debe estar guardado. */
    suspend fun saveFile(contact: Contact, file: StoredFile, sourceTag: ByteArray, savedAt: Long): Long
    /** Id del archivo que llegó con ese mensaje, si sigue guardado. */
    suspend fun findFile(sourceTag: ByteArray): Long?
    /** storedName de todos los archivos: lo que haya en disco y no esté aquí sobra. */
    suspend fun getStoredNames(): Set<String>
    /** Los más recientes primero. */
    suspend fun getAllSummaries(): List<VaultItemSummary>
    suspend fun getById(itemId: Long): VaultItem?
    suspend fun deleteById(itemId: Long)
}

interface RatchetStateRepository {
    /** Inserta (id = 0) o reemplaza esa sesión, incluidas las claves saltadas. */
    suspend fun save(state: RatchetState)
    suspend fun getByContactId(contactId: Long): ContactSessions?
    /** Por id de contacto. */
    suspend fun getAll(): Map<Long, ContactSessions>
    suspend fun delete(sessionId: Long)
}

interface IdentityRepository {
    suspend fun get(): StoredIdentity?
    /** Inserta o reemplaza (identidad única). */
    suspend fun save(identity: StoredIdentity)
}

/** Invitaciones propias sin responder (definitions.md §8). */
interface InvitationRepository {
    suspend fun insert(invitation: PendingInvitation): Long
    suspend fun getById(id: Long): PendingInvitation?
    /** [code]: el que lleva la respuesta. */
    suspend fun getByCode(code: ByteArray): PendingInvitation?
    /** Las más recientes primero. */
    suspend fun getAllSummaries(): List<InvitationSummary>
    suspend fun deleteById(id: Long)
    suspend fun deleteExpired(now: Long)
}

interface SettingsRepository {
    /** level_db (definitions.md §4.3): fuente de verdad del nivel. */
    suspend fun getSecurityLevel(): SecurityLevel?
    suspend fun setSecurityLevel(level: SecurityLevel)
}
