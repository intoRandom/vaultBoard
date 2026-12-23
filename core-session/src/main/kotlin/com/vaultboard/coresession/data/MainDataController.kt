// core-session/src/main/kotlin/com/vaultboard/coresession/data/MainDataController.kt

package com.vaultboard.coresession.data

import com.vaultboard.coredomain.model.ContactSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Owns MainAppData's lifecycle: populated as part of the auth batch (EntryController) and
 * refreshed after any mutation (add/delete contact, handshake completed) — always the full reload,
 * no incremental patching, since this snapshot is small and simplicity beats micro-optimizing it.
 */
class MainDataController(private val dataAccess: SecureDataAccess) {

    private val _data = MutableStateFlow(MainAppData())
    val data: StateFlow<MainAppData> = _data

    /** Called by whoever already has the DB open in the current authenticated flow — never opens
     * its own DB connection, so it never needs its own key derivation. */
    fun setData(contacts: List<ContactSummary>) {
        _data.value = MainAppData(contacts = contacts)
    }

    suspend fun renameContact(contactId: Long, name: String, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.rename(contactId, name)
            setData(contacts = contacts.getAllSummaries())
        }
    }

    /**
     * Mutation + reload in the same DB session, reusing the same freshDbKeyForHigh already derived
     * for this authenticated flow — doc: never trigger a second, separate auth just to refresh.
     */
    suspend fun deleteContact(contactId: Long, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.deleteById(contactId)
            setData(contacts = contacts.getAllSummaries())
        }
    }
}
