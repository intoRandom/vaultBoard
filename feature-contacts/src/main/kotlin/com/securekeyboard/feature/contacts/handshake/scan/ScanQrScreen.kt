// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/handshake/scan/ScanQrScreen.kt

package com.securekeyboard.feature.contacts.handshake.scan

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen
import com.securekeyboard.coreui.components.PassphraseField
import com.securekeyboard.feature.contacts.handshake.HandshakeCompletionController
import com.securekeyboard.feature.contacts.handshake.create.QrCodeGenerator

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.launch

/** Every transient/sensitive value this flow holds — cleared on dispose regardless of exit path. */
private class ScanQrFlowState {
    var freshDbKey: ByteArray? = null
    var passphrase: String = ""

    fun clear() {
        freshDbKey?.fill(0)
        freshDbKey = null
        passphrase = ""
    }
}

private enum class ScanMode { CAMERA }

private sealed class ScanQrStep {
    object Authorizing : ScanQrStep()
    object EnteringDetails : ScanQrStep()
    object Completing : ScanQrStep()
    data class RespondingAsSecondary(val localPublicKey: ByteArray, val ratchetMode: Byte, val remoteVersion: Byte) : ScanQrStep()
    data class Error(val message: String) : ScanQrStep()
}

/**
 * Scans any QR — INIT or RESPONSE, doc: "el qr no es iniciador, completar registro; el qr es
 * iniciador, completar registro y generar qr como no iniciador". No PendingHandshake dependency:
 * the payload itself carries everything needed, so this works regardless of whether the user
 * generated their own INIT in this session or is resuming after an interruption.
 */
@Composable
fun ScanQrScreen(
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val flowState = remember { ScanQrFlowState() }
    var step by remember { mutableStateOf<ScanQrStep>(ScanQrStep.Authorizing) }
    var contactName by remember { mutableStateOf("") }
    var mediumPassphrase by remember { mutableStateOf("") }
    var scannedPayload by remember { mutableStateOf<QrPayload?>(null) }

    val needsPassphraseInput = level == SecurityLevel.MEDIUM
    val nameValid = contactName.trim().length >= 5
    var nameDuplicate by remember { mutableStateOf(false) }

    fun fail(message: String) {
        step = ScanQrStep.Error(message)
    }

    fun effectivePassphrase(): String = when (level) {
        SecurityLevel.LOW -> ""
        SecurityLevel.MEDIUM -> mediumPassphrase
        SecurityLevel.HIGH -> flowState.passphrase
    }

    MenuScreen(
        title = "Scan QR",
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is ScanQrStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                if (level == SecurityLevel.HIGH) {
                                    flowState.passphrase = result.currentPassphrase
                                }
                                step = ScanQrStep.EnteringDetails
                            },
                            onError = { message -> fail(message) },
                            onCancelled = onCancel
                        )
                    }

                    is ScanQrStep.EnteringDetails -> {
                        var scanMode by remember { mutableStateOf<ScanMode?>(null) }
                        val mainDataSnapshot = mainDataController.data.value

                        fun validateNow(): Boolean {
                            nameDuplicate = mainDataSnapshot.contacts.any {
                                it.name.equals(contactName.trim(), ignoreCase = true)
                            }
                            return nameValid && !nameDuplicate &&
                                (!needsPassphraseInput || mediumPassphrase.isNotEmpty())
                        }

                        fun handleResult(result: QrScanResult) {
                            when (result) {
                                is QrScanResult.Failure -> fail(result.reason)
                                is QrScanResult.Success -> {
                                    scannedPayload = result.payload
                                    if (needsPassphraseInput) {
                                        flowState.passphrase = mediumPassphrase
                                    }
                                    step = ScanQrStep.Completing
                                }
                            }
                        }

                        val pickImage = rememberQrImagePickerLauncher(onResult = ::handleResult)

                        if (scanMode == ScanMode.CAMERA) {
                            CameraPermissionGate(onDenied = { scanMode = null }) {
                                QrCameraPreview(onResult = ::handleResult)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("Enter the contact's name, then scan their code.")

                                TextField(
                                    value = contactName,
                                    onValueChange = { contactName = it },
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

                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Button(onClick = { if (validateNow()) scanMode = ScanMode.CAMERA }) {
                                        Text("Open camera")
                                    }
                                    Button(onClick = { if (validateNow()) pickImage() }) {
                                        Text("Choose from gallery")
                                    }
                                }
                            }
                        }
                    }

                    is ScanQrStep.Completing -> {
                        Text("Completing...")
                        val payload = scannedPayload
                        LaunchedEffect(Unit) {
                            if (payload == null) {
                                fail("Missing scanned code")
                                return@LaunchedEffect
                            }
                            try {
                                val localPublicKey =
                                    handshakeController.readLocalPublicKey(flowState.freshDbKey)

                                val mainData = handshakeController.completeHandshake(
                                    contactName = contactName.trim(),
                                    localPublicKey = localPublicKey,
                                    remotePublicKey = payload.publicKey,
                                    passphrase = effectivePassphrase(),
                                    freshDbKeyForHigh = flowState.freshDbKey
                                )
                                mainDataController.setData(mainData.contacts)

                                if (payload is QrPayload.Init) {
                                    // Doc: scanning an INIT completes the contact AND replies with my
                                    // own RESPONSE, carrying over the same version/ratchetMode.
                                    step = ScanQrStep.RespondingAsSecondary(
                                        localPublicKey = localPublicKey,
                                        ratchetMode = payload.ratchetMode,
                                        remoteVersion = payload.version
                                    )
                                } else {
                                    flowState.clear()
                                    onFinished()
                                }
                            } catch (e: javax.crypto.AEADBadTagException) {
                                fail("Incorrect passphrase")
                            } catch (e: Exception) {
                                fail(e.message ?: "Unknown error")
                            }
                        }
                    }

                    is ScanQrStep.RespondingAsSecondary -> {
                        val bitmap = remember(current.localPublicKey) {
                            QrCodeGenerator.generateBitmap(
                                QrPayload.Response(
                                    version = current.remoteVersion,
                                    publicKey = current.localPublicKey
                                )
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Response QR code"
                            )
                            Text("Contact added. Show this code back to complete their side too.")
                            Button(onClick = {
                                flowState.clear()
                                onFinished()
                            }) { Text("Done") }
                        }
                    }

                    is ScanQrStep.Error -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(current.message, color = MaterialTheme.colorScheme.error)
                            Button(onClick = onCancel) { Text("Cancel") }
                        }
                    }
                }
            }
        )
    )
}