// core-session/src/main/kotlin/com/vaultboard/coresession/data/MainAppData.kt

package com.vaultboard.coresession.data

import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.InvitationSummary

/**
 * Snapshot loaded once right after unlock (doc: "general information") and refreshed explicitly
 * after any mutation (add/delete contact) — never re-queried ad hoc by individual screens.
 */
data class MainAppData(
        val contacts: List<ContactSummary> = emptyList(),
        /** May include some that expired since it was loaded. */
        val invitations: List<InvitationSummary> = emptyList()
)
