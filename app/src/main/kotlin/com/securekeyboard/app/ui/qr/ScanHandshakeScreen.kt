// app/src/main/kotlin/com/securekeyboard/app/ui/qr/ScanHandshakeScreen.kt

package com.securekeyboard.app.ui.qr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.securekeyboard.app.session.EntryController
import com.securekeyboard.app.session.MainAppData
import com.securekeyboard.app.session.MainDataController
import com.securekeyboard.app.session.SecurityLevel
import com.securekeyboard.app.ui.components.AuthBlockMode
import com.securekeyboard.app.ui.components.MenuScreen
import com.securekeyboard.app.ui.components.PassphraseField
import com.securekeyboard.app.ui.components.SecurityAuthBlock
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.launch

/** Everything transient/sensitive this flow ever holds — cleared unconditionally on dispose
 * regardless of how the screen is exited. */
private class ScanHandshakeFlowState {
    var freshDbKey: ByteArray? = null
    var passphrase: String = ""

    fun clear() {
        freshDbKey?.fill(0)
        freshDbKey = null
        passphrase = ""
    }
}

private sealed class ScanHandshakeStep {
    object Authorizing : ScanHandshakeStep()
    object Scanning : ScanHandshakeStep()
    object Completing : ScanHandshakeStep()
    data class Error(val message: String) : ScanHandshakeStep()
}

@Composable
fun ScanHandshakeScreen(
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val flowState = remember { ScanHandshakeFlowState() }
    var step by remember { mutableStateOf<ScanHandshakeStep>(ScanHandshakeStep.Authorizing) }
    var contactName by remember { mutableStateOf("") }
    var mediumPassphrase by remember { mutableStateOf("") }
    var pendingResponsePublicKey by remember { mutableStateOf<ByteArray?>(null) }

    val needsPassphraseInput = level == SecurityLevel.MEDIUM
    val nameValid = contactName.trim().length >= 5
    var nameDuplicate by remember { mutableStateOf(false) }

    fun validateName(mainData: MainAppData) {
        nameDuplicate = mainData.contacts.any { it.name.equals(contactName.trim(), ignoreCase = true) }
    }

    fun fail(message: String) {
        step = ScanHandshakeStep.Error(message)
    }

    MenuScreen(
        title = "Complete handshake",
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is ScanHandshakeStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                if (level == SecurityLevel.HIGH) {
                                    flowState.passphrase = result.currentPassphrase
                                }
                                step = ScanHandshakeStep.Scanning
                            },
                            onError = { message -> fail(message) },
                            onCancelled = onCancel
                        )
                    }

                    is ScanHandshakeStep.Scanning -> {
                        val mainDataSnapshot = mainDataController.data.value
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("Enter the contact's name, then scan the invitation they sent back.")

                            TextField(
                                value = contactName,
                                onValueChange = {
                                    contactName = it
                                    validateName(mainDataSnapshot)
                                },
                                label = { Text("Contact name") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (contactName.isNotEmpty() && !nameValid) {
                                Text("Minimum 5 characters", color = MaterialTheme.colorScheme.error)
                            }
                            if (nameDuplicate) {
                                Text("A contact with this name already exists", color = MaterialTheme.colorScheme.error)
                            }

                            if (needsPassphraseInput) {
                                PassphraseField(
                                    value = mediumPassphrase,
                                    onValueChange = { mediumPassphrase = it }
                                )
                            }

                            val canProceed = nameValid && !nameDuplicate &&
                                (!needsPassphraseInput || mediumPassphrase.isNotEmpty())

                            fun handleResult(result: QrScanResult) {
                                if (!canProceed) return
                                when (result) {
                                    is QrScanResult.Failure -> fail(result.reason)
                                    is QrScanResult.Success -> {
                                        val payload = result.payload
                                        if (payload !is QrPayload.Response) {
                                            fail("The scanned code isn't a valid response.")
                                            return
                                        }
                                        pendingResponsePublicKey = payload.publicKey
                                        if (needsPassphraseInput) {
                                            flowState.passphrase = mediumPassphrase
                                        }
                                        step = ScanHandshakeStep.Completing
                                    }
                                }
                            }

                            val pickImage = rememberQrImagePickerLauncher(onResult = ::handleResult)

                            if (canProceed) {
                                QrScanScreen(onResult = ::handleResult)
                            }

                            androidx.compose.material3.Button(
                                onClick = pickImage,
                                enabled = canProceed
                            ) { Text("Upload image instead") }
                        }
                    }

                    is ScanHandshakeStep.Completing -> {
                        Text("Completing...")
                        val remotePublicKey = pendingResponsePublicKey
                        if (remotePublicKey == null) {
                            fail("Missing scanned public key")
                        } else {
                            androidx.compose.runtime.LaunchedEffect(Unit) {
                                try {
                                    val localPublicKey =
                                        handshakeController.readLocalPublicKey(flowState.freshDbKey)
                                    val effectivePassphrase =
                                        when (level) {
                                            SecurityLevel.LOW -> ""
                                            SecurityLevel.MEDIUM -> mediumPassphrase
                                            SecurityLevel.HIGH -> flowState.passphrase
                                        }
                                    val mainData = handshakeController.completeHandshake(
                                        contactName = contactName.trim(),
                                        localPublicKey = localPublicKey,
                                        remotePublicKey = remotePublicKey,
                                        passphrase = effectivePassphrase,
                                        freshDbKeyForHigh = flowState.freshDbKey
                                    )
                                    mainDataController.setData(mainData.contacts, mainData.pendingHandshake)
                                    flowState.clear()
                                    onFinished()
                                } catch (e: javax.crypto.AEADBadTagException) {
                                    fail("Incorrect passphrase")
                                } catch (e: Exception) {
                                    fail(e.message ?: "Unknown error")
                                }
                            }
                        }
                    }

                    is ScanHandshakeStep.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(current.message, color = MaterialTheme.colorScheme.error)
                            androidx.compose.material3.Button(onClick = onCancel) { Text("Cancel") }
                        }
                    }
                }
            }
        )
    )
}

