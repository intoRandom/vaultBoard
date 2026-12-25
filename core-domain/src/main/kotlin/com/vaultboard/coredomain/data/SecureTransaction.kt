// core-domain/src/main/kotlin/com/vaultboard/coredomain/data/SecureTransaction.kt

package com.vaultboard.coredomain.data

import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.InvitationRepository
import com.vaultboard.coredomain.repository.RatchetStateRepository
import com.vaultboard.coredomain.repository.SettingsRepository
import com.vaultboard.coredomain.repository.VaultRepository

/**
 * Vista de los datos cifrados durante UNA operación autenticada. Se obtiene solo vía
 * SecureDataAccess.transaction { … } (core-session), que abre la DB con DB_KEY y la cierra al
 * terminar — nadie retiene repositorios ni conexión fuera del bloque (requisito del nivel High).
 */
interface SecureTransaction {
    val contacts: ContactRepository
    val ratchetStates: RatchetStateRepository
    val identity: IdentityRepository
    val invitations: InvitationRepository
    val settings: SettingsRepository
    val vault: VaultRepository
}

/** Abre la DB cifrada con una DB_KEY en claro. Implementado por core-storage. */
fun interface SecureStoreOpener {
    fun open(dbKey: ByteArray): SecureStoreSession
}

/** Una [SecureTransaction] abierta; debe cerrarse siempre (use { }). */
interface SecureStoreSession : SecureTransaction, AutoCloseable {
    /** Todo o nada: si [block] falla o el proceso muere a medias, no queda ningún cambio. */
    suspend fun <T> atomically(block: suspend SecureTransaction.() -> T): T
}
