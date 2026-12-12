// core-storage/src/main/kotlin/com/securekeyboard/corestorage/RoomSecureStoreOpener.kt

package com.securekeyboard.corestorage

import android.content.Context
import com.securekeyboard.coredomain.data.SecureStoreOpener
import com.securekeyboard.coredomain.data.SecureStoreSession
import com.securekeyboard.corestorage.repository.RoomContactRepository
import com.securekeyboard.corestorage.repository.RoomIdentityRepository
import com.securekeyboard.corestorage.repository.RoomRatchetStateRepository
import com.securekeyboard.corestorage.repository.RoomSettingsRepository

/**
 * Única puerta pública a la DB cifrada (Room + SQLCipher). Entidades, DAOs y SecureDatabase son
 * internos a este módulo: el resto de la app solo ve los repositorios de core-domain.
 */
class RoomSecureStoreOpener(context: Context) : SecureStoreOpener {

    private val appContext = context.applicationContext

    override fun open(dbKey: ByteArray): SecureStoreSession =
        RoomSecureStoreSession(SecureDatabase.open(appContext, dbKey))
}

private class RoomSecureStoreSession(private val database: SecureDatabase) : SecureStoreSession {
    override val contacts = RoomContactRepository(database.contactDao())
    override val ratchetStates = RoomRatchetStateRepository(database.ratchetStateDao())
    override val identity = RoomIdentityRepository(database.identityDao())
    override val settings = RoomSettingsRepository(database.appSettingsDao())

    override fun close() = database.close()
}
