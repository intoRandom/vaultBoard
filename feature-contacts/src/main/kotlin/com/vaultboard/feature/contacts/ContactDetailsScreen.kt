// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/ContactDetailsScreen.kt

package com.vaultboard.feature.contacts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation

private sealed class ContactDetailsStep {
    object Viewing : ContactDetailsStep()
    object EditingName : ContactDetailsStep()
    object Authorizing : ContactDetailsStep()
    object Saving : ContactDetailsStep()
    data class Error(@param:StringRes val message: Int) : ContactDetailsStep()
}

/** Datos de un contacto. El nombre se puede cambiar; el tipo de encriptación, no (definitions.md §4). */
@Composable
internal fun ContactDetailsScreen(
    contact: ContactSummary,
    otherNames: List<String>,
    level: SecurityLevel,
    entryController: EntryController,
    mainDataController: MainDataController,
    onViewSaved: () -> Unit,
    onVerify: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var step by remember { mutableStateOf<ContactDetailsStep>(ContactDetailsStep.Viewing) }
    var name by remember { mutableStateOf(contact.name) }
    val validation = rememberFieldValidation(name) { resources.contactNameError(it, otherNames) }

    fun view() {
        step = ContactDetailsStep.Viewing
    }

    MenuScreen(
        title = if (step is ContactDetailsStep.Viewing) contact.name else stringResource(R.string.contact_edit_name),
        onBack = { if (step is ContactDetailsStep.Viewing) onClose() else view() },
        blocks = listOf(
            {
                when (val current = step) {
                    is ContactDetailsStep.Viewing -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        ItemCard(
                            title = stringResource(
                                R.string.contact_encryption, stringResource(contact.ratchetMode.title())
                            ),
                            description = stringResource(contact.ratchetMode.description())
                        )
                        ItemCard(
                            title = stringResource(
                                if (contact.verified) R.string.contact_verified else R.string.contact_not_verified
                            ),
                            description = stringResource(
                                if (contact.verified) R.string.contact_verified_description
                                else R.string.contact_not_verified_description
                            )
                        )
                        SecondaryButton(stringResource(R.string.contact_saved_items), onClick = onViewSaved)
                        SecondaryButton(stringResource(R.string.contact_edit_name), onClick = {
                            name = contact.name
                            step = ContactDetailsStep.EditingName
                        })
                        PrimaryButton(stringResource(R.string.verify_title), onClick = onVerify)
                        DestructiveButton(stringResource(R.string.contact_delete), onClick = onDelete)
                    }

                    is ContactDetailsStep.EditingName -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        VaultTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = stringResource(R.string.contact_name),
                            error = validation.error,
                            description = stringResource(R.string.contact_name_private)
                        )
                        PrimaryButton(stringResource(R.string.action_save), onClick = {
                            if (validation.validate()) {
                                if (name.trim() == contact.name) view() else step = ContactDetailsStep.Authorizing
                            }
                        })
                    }

                    is ContactDetailsStep.Authorizing -> SecurityAuthBlock(
                        mode = AuthBlockMode.CRITICAL_ACTION,
                        currentLevel = level,
                        entryController = entryController,
                        onReady = { result ->
                            step = ContactDetailsStep.Saving
                            scope.launchCatching(onError = { step = ContactDetailsStep.Error(it.userMessage()) }) {
                                try {
                                    mainDataController.renameContact(contact.id, name.trim(), result.freshDbKey)
                                } finally {
                                    result.freshDbKey?.fill(0)
                                }
                                view()
                            }
                        },
                        onCancelled = { step = ContactDetailsStep.EditingName }
                    )

                    is ContactDetailsStep.Saving -> LoadingBlock(stringResource(R.string.loading))

                    is ContactDetailsStep.Error -> ErrorBlock(
                        stringResource(current.message),
                        actionLabel = stringResource(R.string.action_cancel),
                        onAction = ::view
                    )
                }
            }
        )
    )
}
