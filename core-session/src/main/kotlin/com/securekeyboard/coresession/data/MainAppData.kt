// core-session/src/main/kotlin/com/securekeyboard/coresession/data/MainAppData.kt

package com.securekeyboard.coresession.data

import com.securekeyboard.coredomain.model.ContactSummary

/**
 * Snapshot loaded once right after unlock (doc: "informacion general") and refreshed explicitly
 * after any mutation (add/delete contact) — never re-queried ad hoc by individual screens.
 */
data class MainAppData(
        val contacts: List<ContactSummary> = emptyList(),
)
