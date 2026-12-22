// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/ScanQrScreen.kt

package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PassphraseField
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.coreui.components.validateAll
import com.vaultboard.feature.contacts.contactNameError
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.create.QrCodeGenerator
import kotlinx.coroutines.CancellationException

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

private sealed class ScanQrStep {
    object Authorizing : ScanQrStep()
    object EnteringDetails : ScanQrStep()
    object Completing : ScanQrStep()
    data class RespondingAsSecondary(val responseQr: Bitmap) : ScanQrStep()
    data class Error(@param:StringRes val message: Int) : ScanQrStep()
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
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<Int?>(null) }

    val resources = LocalResources.current
    val nameValidation = rememberFieldValidation(contactName) { name ->
        resources.contactNameError(name, mainDataController.data.value.contacts.map { it.name })
    }
    val passphraseValidation = rememberFieldValidation(mediumPassphrase) {
        if (needsPassphraseInput && it.isEmpty()) resources.getString(R.string.passphrase_error_required) else null
    }

    fun fail(@StringRes message: Int) {
        step = ScanQrStep.Error(message)
    }

    fun effectivePassphrase(): String = when (level) {
        SecurityLevel.LOW -> ""
        SecurityLevel.MEDIUM -> mediumPassphrase
        SecurityLevel.HIGH -> flowState.passphrase
    }

    // En segundo plano Compose no se redibuja: la key se borra ya, sin esperar a onDispose.
    OnSessionInvalidated { flowState.clear() }

    MenuScreen(
        title = stringResource(R.string.qr_scan),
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
                            onCancelled = onCancel
                        )
                    }

                    is ScanQrStep.EnteringDetails -> {
                        fun startScan(open: () -> Unit) {
                            scanError = null
                            if (validateAll(nameValidation, passphraseValidation)) open()
                        }

                        fun handleResult(result: QrScanResult) {
                            scanning = false
                            when (result) {
                                is QrScanResult.Failure -> scanError = result.reason
                                is QrScanResult.Success -> {
                                    scannedPayload = result.payload
                                    step = ScanQrStep.Completing
                                }
                            }
                        }

                        val pickImage = rememberQrImagePickerLauncher(onResult = ::handleResult)

                        if (scanning) {
                            CameraPermissionGate(onDenied = { scanning = false }) {
                                QrCameraPreview(onResult = ::handleResult)
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                DescriptionText(stringResource(R.string.qr_scan_description))

                                VaultTextField(
                                    value = contactName,
                                    onValueChange = { contactName = it },
                                    label = stringResource(R.string.contact_name),
                                    error = nameValidation.error
                                )

                                if (needsPassphraseInput) {
                                    PassphraseField(
                                        value = mediumPassphrase,
                                        onValueChange = { mediumPassphrase = it },
                                        error = passphraseValidation.error,
                                        description = stringResource(R.string.qr_passphrase_reason)
                                    )
                                }

                                scanError?.let { ErrorText(stringResource(it)) }

                                if (scannedPayload != null) {
                                    // Se volvió aquí a corregir un dato: el código ya leído sigue siendo válido.
                                    DescriptionText(stringResource(R.string.qr_already_scanned))
                                    PrimaryButton(stringResource(R.string.action_continue), onClick = {
                                        startScan { step = ScanQrStep.Completing }
                                    })
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        PrimaryButton(
                                            stringResource(R.string.qr_open_camera),
                                            onClick = { startScan { scanning = true } },
                                            modifier = Modifier.weight(1f)
                                        )
                                        SecondaryButton(
                                            stringResource(R.string.qr_from_gallery),
                                            onClick = { startScan(pickImage) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is ScanQrStep.Completing -> {
                        LoadingBlock(stringResource(R.string.qr_completing))
                        val payload = scannedPayload
                        LaunchedEffect(Unit) {
                            if (payload == null) {
                                fail(R.string.error_generic)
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
                                    // own RESPONSE, carrying over the same version.
                                    step = ScanQrStep.RespondingAsSecondary(
                                        QrCodeGenerator.generateBitmap(
                                            QrPayload.Response(
                                                version = payload.version,
                                                publicKey = localPublicKey
                                            )
                                        )
                                    )
                                } else {
                                    flowState.clear()
                                    onFinished()
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: javax.crypto.AEADBadTagException) {
                                if (needsPassphraseInput) {
                                    // Vuelve al formulario sin perder el nombre ni el código leído.
                                    passphraseValidation.reject(resources.getString(R.string.passphrase_error_incorrect))
                                    step = ScanQrStep.EnteringDetails
                                } else {
                                    fail(R.string.qr_error_identity)
                                }
                            } catch (e: Exception) {
                                fail(e.userMessage())
                            }
                        }
                    }

                    is ScanQrStep.RespondingAsSecondary -> {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Image(
                                bitmap = current.responseQr.asImageBitmap(),
                                contentDescription = stringResource(R.string.qr_response_image),
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            )
                            DescriptionText(stringResource(R.string.qr_response_description))
                            PrimaryButton(stringResource(R.string.action_done), onClick = {
                                flowState.clear()
                                onFinished()
                            })
                        }
                    }

                    is ScanQrStep.Error -> {
                        ErrorBlock(stringResource(current.message), actionLabel = stringResource(R.string.action_cancel), onAction = onCancel)
                    }
                }
            }
        )
    )
}
