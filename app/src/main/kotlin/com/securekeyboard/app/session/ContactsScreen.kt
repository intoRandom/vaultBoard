// app/src/main/kotlin/com/securekeyboard/app/session/ContactsScreen.kt

package com.securekeyboard.app.session

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.securekeyboard.app.ui.components.MenuScreen
import com.securekeyboard.corestorage.dao.ContactSummary

@Composable
fun ContactsScreen(
        level: SecurityLevel,
        entryController: EntryController,
        handshakeController: com.securekeyboard.app.ui.qr.HandshakeCompletionController,
        mainDataController: MainDataController,
        onCompleteHandshake: () -> Unit,
        onDeleteContact: (ContactSummary) -> Unit
) {
    val mainData by mainDataController.data.collectAsState()
    var showAddContact by remember { mutableStateOf(false) }

    if (showAddContact) {
        com.securekeyboard.app.ui.qr.AddContactScreen(
                level = level,
                entryController = entryController,
                handshakeController = handshakeController,
                mainDataController = mainDataController,
                onCancel = { showAddContact = false },
                onFinished = { showAddContact = false }
        )
        return
    }

    MenuScreen(
            title = "Contacts",
            blocks =
                    listOf(
                            {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                            "Add a new contact by sharing an invitation, or finish one already in progress."
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Button(onClick = { showAddContact = true }) { Text("New contact") }
                                        if (mainData.pendingHandshake != null) {
                                            Button(onClick = onCompleteHandshake) {
                                                Text("Complete handshake")
                                            }
                                        }
                                    }
                                }
                            },
                            {
                                if (mainData.contacts.isEmpty()) {
                                    Box(
                                            modifier =
                                                    Modifier.fillMaxWidth()
                                                            .padding(vertical = 32.dp),
                                            contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                                "No contacts yet.",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        mainData.contacts.forEach { contact ->
                                            ContactRow(
                                                    contact = contact,
                                                    onDelete = { onDeleteContact(contact) }
                                            )
                                        }
                                    }
                                }
                            }
                    )
    )
}

@Composable
private fun ContactRow(contact: ContactSummary, onDelete: () -> Unit) {
    Card(
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(contact.name)
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete contact")
            }
        }
    }
}
