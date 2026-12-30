// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactsDestination.kt

package com.vaultboard.feature.contacts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RecentActors
import androidx.compose.runtime.remember
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.SessionComponents
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coreui.navigation.MainDestination
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController

/** [onViewSaved] opens what was saved from a contact; the vault is another feature and the app connects them. */
fun contactsDestination(
    session: SessionComponents,
    entryController: EntryController,
    onViewSaved: (ContactSummary) -> Unit
) =
    MainDestination(id = "contacts", label = R.string.contacts_title, icon = Icons.Filled.RecentActors) {
        ContactsScreen(
            level = session.sessionVault.currentLevel ?: SecurityLevel.LOW,
            entryController = entryController,
            handshakeController = remember {
                HandshakeCompletionController(session.secureDataAccess, session.mainDataController)
            },
            verificationController = remember {
                ContactVerificationController(session.secureDataAccess, session.mainDataController)
            },
            mainDataController = session.mainDataController,
            onViewSaved = onViewSaved
        )
    }
