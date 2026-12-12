// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/ContactsScreen.kt

package com.securekeyboard.feature.contacts

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coreui.components.MenuScreen
import com.securekeyboard.feature.contacts.handshake.HandshakeCompletionController
import com.securekeyboard.feature.contacts.handshake.create.CreateQrScreen
import com.securekeyboard.feature.contacts.handshake.scan.ScanQrScreen

import com.securekeyboard.coredomain.model.SecurityLevel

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
import com.securekeyboard.coredomain.model.ContactSummary

@Composable
fun ContactsScreen(
        level: SecurityLevel,
        entryController: EntryController,
        handshakeController: HandshakeCompletionController,
        mainDataController: MainDataController,
) {
    val mainData by mainDataController.data.collectAsState()
    var showCreateQr by remember { mutableStateOf(false) }
    var showScanQr by remember { mutableStateOf(false) }
    var contactToDelete by remember { mutableStateOf<ContactSummary?>(null) }

    if (showCreateQr) {
        CreateQrScreen(
                level = level,
                entryController = entryController,
                handshakeController = handshakeController,
                mainDataController = mainDataController,
                onCancel = { showCreateQr = false },
                onFinished = { showCreateQr = false }
        )
        return
    }

    if (showScanQr) {
        ScanQrScreen(
                level = level,
                entryController = entryController,
                handshakeController = handshakeController,
                mainDataController = mainDataController,
                onCancel = { showScanQr = false },
                onFinished = { showScanQr = false }
        )
        return
    }

    contactToDelete?.let { contact ->
        DeleteContactScreen(
                contact = contact,
                level = level,
                entryController = entryController,
                mainDataController = mainDataController,
                onCancel = { contactToDelete = null },
                onFinished = { contactToDelete = null }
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
                                        Button(onClick = { showCreateQr = true }) { Text("New contact") }
                                        Button(onClick = { showScanQr = true }) { Text("Scan QR") }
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
                                                    onDelete = { contactToDelete = contact }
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
