// core-session/src/main/kotlin/com/vaultboard/coresession/data/MainDataController.kt

package com.vaultboard.coresession.data

import com.vaultboard.coredomain.data.SecureTransaction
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

    /**
     * Único sitio que carga los datos generales. Se llama con la DB ya abierta en la operación que los
     * cambió: nunca abre otra conexión, así que nunca necesita otra key.
     */
    suspend fun refresh(transaction: SecureTransaction) {
        _data.value = MainAppData(
            contacts = transaction.contacts.getAllSummaries(),
            invitations = transaction.invitations.getAllSummaries()
        )
        // La operación termina aunque se bloquee la sesión. Se mira después de escribir: si el bloqueo
        // llega más tarde, ya borra él.
        if (dataAccess.lockedMeanwhile) clear()
    }

    /** Al cerrar la sesión: los nombres no deben seguir en memoria. */
    fun clear() {
        _data.value = MainAppData()
    }

    suspend fun renameContact(contactId: Long, name: String, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.rename(contactId, name)
            refresh(this)
        }
    }

    /**
     * Mutation + reload in the same DB session, reusing the same freshDbKeyForHigh already derived
     * for this authenticated flow — doc: never trigger a second, separate auth just to refresh.
     */
    suspend fun deleteContact(contactId: Long, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            contacts.deleteById(contactId)
            refresh(this)
        }
    }

    suspend fun cancelInvitation(invitationId: Long, freshDbKeyForHigh: ByteArray? = null) {
        dataAccess.transaction(freshDbKeyForHigh) {
            invitations.deleteById(invitationId)
            refresh(this)
        }
    }
}
