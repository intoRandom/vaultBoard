// feature-ime/src/main/kotlin/com/vaultboard/feature/ime/cryptopanel/CryptoPanelHost.kt

package com.vaultboard.feature.ime.cryptopanel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.Contact
import com.vaultboard.coredomain.model.ContactSummary
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation

/** Contenido del panel cripto que el teclado muestra como overlay mientras está abierto. */
@Composable
fun CryptoPanelHost(panel: CryptoPanelStateHolder) {
    MenuScreen(
            title = "vaultBoard",
            onBack = panel::close,
            blocks = listOf(
                    {
                        when (val uiState = panel.uiState) {
                            is CryptoPanelUiState.Idle -> {
                                val currentLevel = panel.level
                                if (currentLevel != null) SecurityAuthBlock(
                                        mode = AuthBlockMode.LOGIN,
                                        currentLevel = currentLevel,
                                        entryController = panel.entryController,
                                        externalCurrentPassphrase = panel.passphrase,
                                        onExternalCurrentPassphraseChange = { panel.passphrase = it },
                                        onReady = panel::onAuthReady,
                                        onError = panel::onAuthError,
                                        onCancelled = panel::close
                                )
                            }
                            is CryptoPanelUiState.Unlocked -> {
                                when (val panelState = uiState.panelState) {
                                    is CryptoPanelState.Init -> ComposeMessageBlock(
                                            warning = panelState.warning,
                                            presetContactId = panel.presetContactId,
                                            contacts = panel.contacts,
                                            messageValue = panel.messageInput,
                                            onEncryptAndSend = panel::encryptAndSend
                                    )
                                    is CryptoPanelState.Reply -> ReceivedMessageBlock(
                                            contact = panelState.contact,
                                            plaintext = panelState.plaintext,
                                            onReply = panel::reply,
                                            onExit = panel::exit
                                    )
                                }
                            }
                            is CryptoPanelUiState.Loading -> {
                                LoadingBlock("Cargando...")
                            }
                            is CryptoPanelUiState.Error -> {
                                ErrorBlock(uiState.message, actionLabel = "Reintentar", onAction = panel::retry)
                            }
                        }
                    }
            )
    )
}

@Composable
private fun ComposeMessageBlock(
        warning: CryptoPanelState.WarningType,
        presetContactId: Long?,
        contacts: List<ContactSummary>,
        messageValue: String,
        onEncryptAndSend: (Long, String) -> Unit
) {
    var selectedContactId by remember(presetContactId) { mutableStateOf(presetContactId) }
    var expanded by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    val messageValidation = rememberFieldValidation(messageValue) {
        if (it.isBlank()) "Escribe un mensaje" else null
    }
    val selectedName = contacts.firstOrNull { it.id == selectedContactId }?.name ?: "Seleccionar contacto"

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (warning) {
            CryptoPanelState.WarningType.NO_MESSAGE -> Text("Sin mensaje cifrado detectado")
            CryptoPanelState.WarningType.UNKNOWN_SENDER -> Text("No se pudo verificar el remitente")
            CryptoPanelState.WarningType.NONE -> {}
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SecondaryButton(selectedName, onClick = { if (presetContactId == null) expanded = !expanded })
            if (expanded && presetContactId == null) {
                contacts.forEach { contact ->
                    PrimaryButton(contact.name, onClick = {
                        selectedContactId = contact.id
                        expanded = false
                    })
                }
            }
            if (attempted && selectedContactId == null) {
                ErrorText(if (contacts.isEmpty()) "Agrega un contacto desde la app" else "Selecciona un contacto")
            }
        }

        VaultTextField(
                value = messageValue,
                onValueChange = {},
                label = "Mensaje",
                error = messageValidation.error,
                readOnly = true,
                singleLine = false
        )

        PrimaryButton("Cifrar y enviar", onClick = {
            attempted = true
            val contactId = selectedContactId
            if (messageValidation.validate() && contactId != null) onEncryptAndSend(contactId, messageValue)
        })
    }
}

@Composable
private fun ReceivedMessageBlock(
        contact: Contact,
        plaintext: String,
        onReply: (Contact) -> Unit,
        onExit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Contacto: ${contact.name}")
        VaultTextField(
                value = plaintext,
                onValueChange = {},
                label = "Mensaje",
                readOnly = true,
                singleLine = false
        )
        PrimaryButton("Responder", onClick = { onReply(contact) })
        SecondaryButton("Salir", onClick = onExit)
    }
}
