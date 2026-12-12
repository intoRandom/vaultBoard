// feature-ime/src/main/kotlin/com/securekeyboard/feature/ime/cryptopanel/CryptoPanelHost.kt

package com.securekeyboard.feature.ime.cryptopanel

import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.securekeyboard.coredomain.model.ContactSummary
import com.securekeyboard.coredomain.model.Contact

/** Contenido del panel cripto que el teclado muestra como overlay mientras está abierto. */
@Composable
fun CryptoPanelHost(panel: CryptoPanelStateHolder) {
    val currentLevel = panel.level ?: return

    MenuScreen(
            title = "vaultBoard",
            onBack = panel::close,
            blocks = listOf(
                    {
                        when (val uiState = panel.uiState) {
                            is CryptoPanelUiState.Idle -> {
                                SecurityAuthBlock(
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
                                Text("Cargando...")
                            }
                            is CryptoPanelUiState.Error -> {
                                Text(uiState.message)
                                Button(onClick = panel::retry) { Text("Retry") }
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
    val selectedName = contacts.firstOrNull { it.id == selectedContactId }?.name ?: "Select contact"

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (warning) {
            CryptoPanelState.WarningType.NO_MESSAGE -> Text("Sin mensaje cifrado detectado")
            CryptoPanelState.WarningType.UNKNOWN_SENDER -> Text("No se pudo verificar el remitente")
            CryptoPanelState.WarningType.NONE -> {}
        }

		Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(onClick = { if (presetContactId == null) expanded = !expanded }) { Text(selectedName) }
            if (expanded && presetContactId == null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    contacts.forEach { contact ->
                        Button(
                                onClick = {
                                    selectedContactId = contact.id
                                    expanded = false
                                }
                        ) { Text(contact.name) }
                    }
                }
            }
        }

        OutlinedTextField(
                value = messageValue,
                onValueChange = {},
                readOnly = true,
                placeholder = { Text("Mensaje") }
        )

        Button(
                onClick = { selectedContactId?.let { onEncryptAndSend(it, messageValue) } },
                enabled = selectedContactId != null && messageValue.isNotBlank()
        ) { Text("Cifrar y enviar") }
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
        OutlinedTextField(
                value = plaintext,
                onValueChange = {},
                readOnly = true,
                label = { Text("Mensaje") }
        )
        Button(onClick = { onReply(contact) }) { Text("Responder") }
        Button(onClick = onExit) { Text("Salir") }
    }
}