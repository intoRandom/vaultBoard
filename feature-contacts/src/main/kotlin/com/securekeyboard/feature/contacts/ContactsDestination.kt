// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/ContactsDestination.kt

package com.securekeyboard.feature.contacts

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RecentActors
import androidx.compose.runtime.remember
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coresession.SessionComponents
import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coreui.navigation.MainDestination
import com.securekeyboard.feature.contacts.handshake.HandshakeCompletionController

fun contactsDestination(session: SessionComponents, entryController: EntryController) =
    MainDestination(id = "contacts", label = "Contacts", icon = Icons.Filled.RecentActors) {
        ContactsScreen(
            level = session.sessionVault.currentLevel ?: SecurityLevel.LOW,
            entryController = entryController,
            handshakeController = remember { HandshakeCompletionController(session.secureDataAccess) },
            mainDataController = session.mainDataController
        )
    }
