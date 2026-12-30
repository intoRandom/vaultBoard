// core-domain/src/main/kotlin/com/vaultboard/coredomain/data/SecureTransaction.kt

package com.vaultboard.coredomain.data

import com.vaultboard.coredomain.repository.ContactRepository
import com.vaultboard.coredomain.repository.IdentityRepository
import com.vaultboard.coredomain.repository.InvitationRepository
import com.vaultboard.coredomain.repository.RatchetStateRepository
import com.vaultboard.coredomain.repository.SettingsRepository
import com.vaultboard.coredomain.repository.VaultRepository

/**
 * View of the encrypted data during ONE authenticated operation. Obtained only through
 * SecureDataAccess.transaction { … } (core-session), which opens the DB with DB_KEY and closes it at
 * the end — nobody keeps repositories or a connection outside the block (a High level requirement).
 */
interface SecureTransaction {
    val contacts: ContactRepository
    val ratchetStates: RatchetStateRepository
    val identity: IdentityRepository
    val invitations: InvitationRepository
    val settings: SettingsRepository
    val vault: VaultRepository
}

/** Opens the encrypted DB with a DB_KEY in the clear. Implemented by core-storage. */
fun interface SecureStoreOpener {
    fun open(dbKey: ByteArray): SecureStoreSession
}

/** An open [SecureTransaction]; it must always be closed (use { }). */
interface SecureStoreSession : SecureTransaction, AutoCloseable {
    /** All or nothing: if [block] fails or the process dies halfway, no change remains. */
    suspend fun <T> atomically(block: suspend SecureTransaction.() -> T): T
}
