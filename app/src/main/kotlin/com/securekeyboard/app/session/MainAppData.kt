// app/src/main/kotlin/com/securekeyboard/app/session/MainAppData.kt

package com.securekeyboard.app.session

import com.securekeyboard.corestorage.dao.ContactSummary
import com.securekeyboard.corestorage.entities.PendingHandshakeEntity

/**
 * Snapshot loaded once right after unlock (doc: "informacion general") and refreshed explicitly
 * after any mutation (add/delete contact) — never re-queried ad hoc by individual screens.
 */
data class MainAppData(
        val contacts: List<ContactSummary> = emptyList(),
        val pendingHandshake: PendingHandshakeEntity? = null
)
