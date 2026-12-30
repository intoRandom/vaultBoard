// core-storage/src/main/kotlin/com/vaultboard/corestorage/RoomSecureStoreOpener.kt

package com.vaultboard.corestorage

import android.content.Context
import androidx.room.withTransaction
import com.vaultboard.coredomain.data.SecureStoreOpener
import com.vaultboard.coredomain.data.SecureStoreSession
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.corestorage.repository.RoomContactRepository
import com.vaultboard.corestorage.repository.RoomIdentityRepository
import com.vaultboard.corestorage.repository.RoomInvitationRepository
import com.vaultboard.corestorage.repository.RoomRatchetStateRepository
import com.vaultboard.corestorage.repository.RoomSettingsRepository
import com.vaultboard.corestorage.repository.RoomVaultRepository

/**
 * The only public door to the encrypted DB (Room + SQLCipher). Entities, DAOs and SecureDatabase are
 * internal to this module: the rest of the app only sees core-domain's repositories.
 */
class RoomSecureStoreOpener(context: Context) : SecureStoreOpener {

    private val appContext = context.applicationContext

    override fun open(dbKey: ByteArray): SecureStoreSession {
        val rawKey = SqlCipherRawKey.encode(dbKey)
        return RoomSecureStoreSession(SecureDatabase.open(appContext, rawKey), rawKey)
    }
}

private class RoomSecureStoreSession(
    private val database: SecureDatabase,
    private val rawKey: ByteArray
) : SecureStoreSession {
    override val contacts = RoomContactRepository(database.contactDao(), database.vaultItemDao())
    override val ratchetStates = RoomRatchetStateRepository(database.ratchetStateDao())
    override val identity = RoomIdentityRepository(database.identityDao())
    override val invitations = RoomInvitationRepository(database.invitationDao())
    override val settings = RoomSettingsRepository(database.appSettingsDao())
    override val vault = RoomVaultRepository(database.vaultItemDao())

    override suspend fun <T> atomically(block: suspend SecureTransaction.() -> T): T =
        database.withTransaction { block() }

    override fun close() {
        try {
            database.close()
        } finally {
            rawKey.fill(0)
        }
    }
}
