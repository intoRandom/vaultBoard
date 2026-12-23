// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/CryptoPanelScreen.kt

package com.vaultboard.feature.cryptopanel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.SelectField
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.coreui.components.validateAll
import com.vaultboard.feature.cryptopanel.CryptoPanelState.Notice

@Composable
internal fun CryptoPanelScreen(viewModel: CryptoPanelViewModel, onOpenMainApp: () -> Unit) {
    MenuScreen(
        title = stringResource(R.string.app_title),
        onBack = viewModel::close,
        blocks = listOf(
            {
                when (val state = viewModel.uiState) {
                    is CryptoPanelUiState.Loading -> LoadingBlock(stringResource(R.string.loading))

                    is CryptoPanelUiState.Locked -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        DescriptionText(stringResource(R.string.panel_unlock_description))
                        SecurityAuthBlock(
                            mode = AuthBlockMode.LOGIN,
                            currentLevel = state.level,
                            entryController = viewModel.entryController,
                            onReady = { viewModel.onAuthReady(state.level, it) },
                            onCancelled = {}
                        )
                    }

                    is CryptoPanelUiState.Unlocked -> when (val panelState = state.panelState) {
                        is CryptoPanelState.Init -> ComposeMessage(viewModel, panelState.notice)
                        is CryptoPanelState.Reply -> ReceivedMessage(
                            contact = panelState.contact,
                            plaintext = panelState.plaintext,
                            onReply = viewModel::reply,
                            onExit = viewModel::exitMessage
                        )
                    }

                    is CryptoPanelUiState.NeedsSetup -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        DescriptionText(stringResource(R.string.panel_needs_setup))
                        PrimaryButton(stringResource(R.string.keyboard_open_app), onClick = onOpenMainApp)
                    }

                    is CryptoPanelUiState.Error -> ErrorBlock(
                        stringResource(state.message),
                        actionLabel = stringResource(R.string.action_retry),
                        onAction = viewModel::retry
                    )
                }
            }
        )
    )
}

@Composable
private fun ComposeMessage(viewModel: CryptoPanelViewModel, notice: Notice?) {
    val resources = LocalResources.current
    val contacts = viewModel.contacts
    val selected = contacts.firstOrNull { it.id == viewModel.selectedContactId }

    val contactValidation = rememberFieldValidation(selected?.name.orEmpty()) {
        when {
            it.isNotEmpty() -> null
            contacts.isEmpty() -> resources.getString(R.string.panel_no_contacts)
            else -> resources.getString(R.string.panel_contact_required)
        }
    }
    val messageValidation = rememberFieldValidation(viewModel.message) {
        if (it.isBlank()) resources.getString(R.string.panel_message_required) else null
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DescriptionText(stringResource(R.string.panel_compose_description))
        when (notice) {
            null -> Unit
            is Notice.Own -> Text(stringResource(R.string.panel_own_message, notice.contactName))
            is Notice.AlreadyRead -> Text(stringResource(R.string.panel_already_read, notice.contactName))
            is Notice.OutOfSync -> ErrorText(stringResource(R.string.panel_out_of_sync, notice.contactName))
            is Notice.UnsupportedVersion -> ErrorText(stringResource(R.string.panel_unsupported_version))
            is Notice.UnknownSender -> ErrorText(stringResource(R.string.panel_unknown_sender))
        }
        SelectField(
            label = stringResource(R.string.panel_contact),
            options = if (viewModel.contactLocked) emptyList() else contacts,
            selected = selected,
            optionLabel = { it.name },
            onSelected = viewModel::onContactSelected,
            error = contactValidation.error
        )
        if (selected?.verified == false) NotVerifiedWarning(selected.name)
        VaultTextField(
            value = viewModel.message,
            onValueChange = viewModel::onMessageChange,
            label = stringResource(R.string.panel_message),
            error = messageValidation.error,
            singleLine = false,
            // Sin autocorrección: el teclado no debe sugerir ni aprender lo que se escribe aquí.
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                autoCorrectEnabled = false
            )
        )
        PrimaryButton(stringResource(R.string.panel_encrypt), onClick = {
            if (validateAll(contactValidation, messageValidation)) viewModel.encrypt()
        })
    }
}

/** Solo avisa: nunca impide leer ni enviar. */
@Composable
private fun NotVerifiedWarning(contactName: String) {
    ErrorText(stringResource(R.string.panel_not_verified, contactName))
}

@Composable
private fun ReceivedMessage(
    contact: Contact,
    plaintext: String,
    onReply: (Contact) -> Unit,
    onExit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            stringResource(R.string.contact_labeled, contact.name),
            style = MaterialTheme.typography.titleMedium
        )
        if (!contact.verified) NotVerifiedWarning(contact.name)
        DescriptionText(stringResource(R.string.panel_received_description))
        SelectionContainer { Text(plaintext) }
        PrimaryButton(stringResource(R.string.panel_reply), onClick = { onReply(contact) })
        SecondaryButton(stringResource(R.string.action_close), onClick = onExit)
    }
}
