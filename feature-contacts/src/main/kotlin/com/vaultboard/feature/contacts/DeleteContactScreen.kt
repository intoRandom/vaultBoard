// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/DeleteContactScreen.kt

package com.vaultboard.feature.contacts

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.ConfirmAction

@Composable
fun DeleteContactScreen(
    contact: ContactSummary,
    level: SecurityLevel,
    entryController: EntryController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) = ConfirmAction(
    title = stringResource(R.string.contact_delete),
    warning = stringResource(R.string.contact_delete_warning),
    subject = stringResource(R.string.contact_labeled, contact.name),
    destructive = true,
    level = level,
    entryController = entryController,
    onCancel = onCancel
) { keyForHigh ->
    mainDataController.deleteContact(contactId = contact.id, freshDbKeyForHigh = keyForHigh)
    onFinished()
}
