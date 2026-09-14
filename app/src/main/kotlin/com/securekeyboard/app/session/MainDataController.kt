// app/src/main/kotlin/com/securekeyboard/app/session/MainDataController.kt

package com.securekeyboard.app.session

import android.content.Context
import com.securekeyboard.corestorage.SecureDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns MainAppData's lifecycle: load() runs once right after unlock (doc: populate general info —
 * contacts name+ratchet, pending handshake). refresh() re-runs the same load after any mutation
 * (add/delete contact, handshake completed/cancelled) — always the full reload, no incremental
 * patching, since this snapshot is small and simplicity beats micro-optimizing it.
 */
class MainDataController(
        private val context: Context,
        private val sessionVault: SessionVault
) {
    private val _data = MutableStateFlow(MainAppData())
    val data: StateFlow<MainAppData> = _data

    /** Called by whoever already has the DB open in the current authenticated flow (EntryController
     * on login, this controller's own mutation methods) — never opens its own DB connection, so it
     * never needs its own key derivation. */
    fun setData(contacts: List<com.securekeyboard.corestorage.dao.ContactSummary>, pendingHandshake: com.securekeyboard.corestorage.entities.PendingHandshakeEntity?) {
        _data.value = MainAppData(contacts = contacts, pendingHandshake = pendingHandshake)
    }

    /**
     * Mutation + reload in the same DB session, reusing the same freshDbKeyForHigh already derived
     * for this authenticated flow — doc: never trigger a second, separate auth just to refresh.
     */
    suspend fun deleteContact(contactId: Long, freshDbKeyForHigh: ByteArray? = null) {
        sessionVault.withDbKey(freshDbKeyForHigh) { dbKey ->
            val database = SecureDatabase.open(context, dbKey)
            try {
                database.contactDao().deleteById(contactId)
                setData(
                        contacts = database.contactDao().getAllSummaries(),
                        pendingHandshake = database.pendingHandshakeDao().get()
                )
            } finally {
                database.close()
            }
        }
    }
}