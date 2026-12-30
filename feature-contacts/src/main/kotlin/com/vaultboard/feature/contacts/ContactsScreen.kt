// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactsScreen.kt

package com.vaultboard.feature.contacts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.dateTimeText
import com.vaultboard.coreui.components.EmptyState
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.PendingInvitationScreen
import com.vaultboard.feature.contacts.handshake.create.CreateQrScreen
import com.vaultboard.feature.contacts.handshake.scan.ScanQrScreen

@Composable
fun ContactsScreen(
        level: SecurityLevel,
        entryController: EntryController,
        handshakeController: HandshakeCompletionController,
        verificationController: ContactVerificationController,
        mainDataController: MainDataController,
        onViewSaved: (ContactSummary) -> Unit,
) {
    val mainData by mainDataController.data.collectAsState()
    var showCreateQr by remember { mutableStateOf(false) }
    var showScanQr by remember { mutableStateOf(false) }
    var selectedContactId by remember { mutableStateOf<Long?>(null) }
    var selectedInvitationId by remember { mutableStateOf<Long?>(null) }
    var contactToVerify by remember { mutableStateOf<ContactSummary?>(null) }
    var contactToDelete by remember { mutableStateOf<ContactSummary?>(null) }

    if (showCreateQr) {
        CreateQrScreen(
                level = level,
                entryController = entryController,
                handshakeController = handshakeController,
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

    contactToVerify?.let { contact ->
        VerifyContactScreen(
                contact = contact,
                level = level,
                entryController = entryController,
                verificationController = verificationController,
                onDelete = {
                    contactToVerify = null
                    contactToDelete = contact
                },
                onClose = { contactToVerify = null }
        )
        return
    }

    // By id: after editing it the new data is shown, and if it is deleted it returns to the list.
    mainData.contacts.firstOrNull { it.id == selectedContactId }?.let { contact ->
        ContactDetailsScreen(
                contact = contact,
                otherNames = mainData.contacts.filter { it.id != contact.id }.map { it.name },
                level = level,
                entryController = entryController,
                mainDataController = mainDataController,
                onViewSaved = { onViewSaved(contact) },
                onVerify = { contactToVerify = contact },
                onDelete = { contactToDelete = contact },
                onClose = { selectedContactId = null }
        )
        return
    }

    // Those that expired since the last load are no longer valid: they are deleted when creating another or unlocking.
    val now = System.currentTimeMillis()
    val invitations = mainData.invitations.filter { now < it.period.expiresAt }

    // By id: if it is used, cancelled or expires, it returns to the list.
    invitations.firstOrNull { it.id == selectedInvitationId }?.let { invitation ->
        PendingInvitationScreen(
                invitation = invitation,
                level = level,
                entryController = entryController,
                handshakeController = handshakeController,
                mainDataController = mainDataController,
                onClose = { selectedInvitationId = null }
        )
        return
    }

    MenuScreen(
            title = stringResource(R.string.contacts_title),
            description = stringResource(R.string.contacts_description),
            blocks =
                    listOfNotNull<@Composable () -> Unit>(
                            {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    PrimaryButton(
                                            stringResource(R.string.contacts_new),
                                            onClick = { showCreateQr = true },
                                            modifier = Modifier.weight(1f)
                                    )
                                    SecondaryButton(
                                            stringResource(R.string.qr_scan),
                                            onClick = { showScanQr = true },
                                            modifier = Modifier.weight(1f)
                                    )
                                }
                            },
                            if (invitations.isEmpty()) null else {
                                {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                                stringResource(R.string.invitations_pending),
                                                style = MaterialTheme.typography.titleMedium
                                        )
                                        invitations.forEach { invitation ->
                                            ItemCard(
                                                    title = stringResource(
                                                            R.string.contact_encryption,
                                                            stringResource(invitation.ratchetMode.title())
                                                    ),
                                                    description = stringResource(
                                                            R.string.invitation_valid_until,
                                                            dateTimeText(invitation.period.expiresAt)
                                                    ),
                                                    onClick = { selectedInvitationId = invitation.id }
                                            )
                                        }
                                    }
                                }
                            },
                            // Without invitations, the contact list does not need to be separated from anything.
                            if (invitations.isEmpty()) null else {
                                {
                                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                        HorizontalDivider()
                                        Text(
                                                stringResource(R.string.contacts_title),
                                                style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }
                            },
                            {
                                if (mainData.contacts.isEmpty()) {
                                    EmptyState(stringResource(R.string.contacts_empty))
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        mainData.contacts.forEach { contact ->
                                            ItemCard(
                                                    title = contact.name,
                                                    description = stringResource(
                                                            R.string.contact_summary,
                                                            stringResource(
                                                                    if (contact.verified) R.string.contact_verified
                                                                    else R.string.contact_not_verified
                                                            ),
                                                            stringResource(contact.ratchetMode.title())
                                                    ),
                                                    onClick = { selectedContactId = contact.id }
                                            )
                                        }
                                    }
                                }
                            }
                    )
    )
}
