// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/ScanQrScreen.kt

package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import androidx.annotation.StringRes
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
import androidx.compose.ui.Modifier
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
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PassphraseField
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.coreui.components.validateAll
import com.vaultboard.feature.contacts.contactNameError
import com.vaultboard.feature.contacts.description
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.HandshakeResult
import com.vaultboard.feature.contacts.handshake.QrKind
import com.vaultboard.feature.contacts.handshake.ScannedCode
import com.vaultboard.feature.contacts.handshake.ShareableQr
import com.vaultboard.feature.contacts.handshake.create.QrCodeGenerator
import com.vaultboard.feature.contacts.title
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
    object ChoosingSource : ScanQrStep()
    object Scanning : ScanQrStep()
    data class Authorizing(val payload: QrPayload) : ScanQrStep()
    data class Inspecting(val payload: QrPayload) : ScanQrStep()
    data class EnteringDetails(val payload: QrPayload, val code: ScannedCode.Usable) : ScanQrStep()
    data class Completing(val details: EnteringDetails) : ScanQrStep()
    data class RespondingAsSecondary(val responseQr: Bitmap) : ScanQrStep()
    data class Error(@param:StringRes val message: Int) : ScanQrStep()
}

/**
 * Lee cualquier QR de vaultBoard y sigue según lo que sea: una respuesta completa el contacto; una
 * invitación lo guarda y genera la respuesta. El código lleva todo lo necesario, así que funciona
 * igual aunque la app se haya bloqueado desde que se envió la invitación.
 *
 * El código es público: se lee antes de autenticar, para no tener ninguna clave en memoria mientras
 * se está en la galería.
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
    var step by remember { mutableStateOf<ScanQrStep>(ScanQrStep.ChoosingSource) }
    var contactName by remember { mutableStateOf("") }
    var mediumPassphrase by remember { mutableStateOf("") }

    val needsPassphraseInput = level == SecurityLevel.MEDIUM
    var scanError by remember { mutableStateOf<Int?>(null) }

    val resources = LocalResources.current
    val nameValidation = rememberFieldValidation(contactName) { name ->
        // El nombre repetido se comprueba al completar: si es el mismo contacto, se renueva.
        resources.contactNameError(name, existingNames = emptyList())
    }
    val passphraseValidation = rememberFieldValidation(mediumPassphrase) {
        if (needsPassphraseInput && it.isEmpty()) resources.getString(R.string.passphrase_error_required) else null
    }

    fun fail(@StringRes message: Int) {
        step = ScanQrStep.Error(message)
    }

    /** El código leído no sirve: vuelve a elegir cómo escanear, con el motivo. */
    fun scanAgain(@StringRes reason: Int) {
        flowState.clear()
        scanError = reason
        step = ScanQrStep.ChoosingSource
    }

    fun handleScan(result: QrScanResult) {
        when (result) {
            is QrScanResult.Failure -> scanAgain(result.reason)
            is QrScanResult.Success -> step = ScanQrStep.Authorizing(result.payload)
        }
    }

    val pickImage = rememberQrImagePickerLauncher(onResult = ::handleScan)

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
                    is ScanQrStep.ChoosingSource -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            DescriptionText(stringResource(R.string.qr_scan_description))
                            scanError?.let { ErrorText(stringResource(it)) }
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PrimaryButton(
                                    stringResource(R.string.qr_open_camera),
                                    onClick = {
                                        scanError = null
                                        step = ScanQrStep.Scanning
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                SecondaryButton(
                                    stringResource(R.string.qr_from_gallery),
                                    onClick = {
                                        scanError = null
                                        pickImage()
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    is ScanQrStep.Scanning -> {
                        CameraPermissionGate(onDenied = { step = ScanQrStep.ChoosingSource }) {
                            QrCameraPreview(onResult = ::handleScan)
                        }
                    }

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
                                step = ScanQrStep.Inspecting(current.payload)
                            },
                            onCancelled = onCancel
                        )
                    }

                    is ScanQrStep.Inspecting -> {
                        LoadingBlock(stringResource(R.string.loading))
                        LaunchedEffect(current) {
                            try {
                                when (val code = handshakeController.inspect(current.payload, flowState.freshDbKey)) {
                                    is ScannedCode.Usable -> {
                                        contactName = code.existingName.orEmpty()
                                        step = ScanQrStep.EnteringDetails(current.payload, code)
                                    }
                                    is ScannedCode.OwnCode -> scanAgain(R.string.qr_error_own_code)
                                    is ScannedCode.OtherRecipient -> scanAgain(R.string.qr_error_other_recipient)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                fail(e.userMessage())
                            }
                        }
                    }

                    is ScanQrStep.EnteringDetails -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            DescriptionText(
                                stringResource(
                                    if (current.payload is QrPayload.Init) R.string.qr_is_invitation
                                    else R.string.qr_is_reply
                                )
                            )
                            ItemCard(
                                title = stringResource(
                                    R.string.contact_encryption, stringResource(current.code.mode.title())
                                ),
                                description = stringResource(current.code.mode.description())
                            )
                            val existingName = current.code.existingName
                            val otherContact = current.code.otherContact
                            if (existingName != null) {
                                DescriptionText(stringResource(R.string.qr_renews_contact, existingName))
                            } else if (otherContact != null) {
                                DescriptionText(
                                    stringResource(
                                        R.string.qr_additional_contact,
                                        otherContact.name,
                                        stringResource(otherContact.ratchetMode.title())
                                    )
                                )
                            }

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

                            PrimaryButton(stringResource(R.string.action_continue), onClick = {
                                if (validateAll(nameValidation, passphraseValidation)) {
                                    step = ScanQrStep.Completing(current)
                                }
                            })
                        }
                    }

                    is ScanQrStep.Completing -> {
                        LoadingBlock(stringResource(R.string.qr_completing))
                        LaunchedEffect(current) {
                            try {
                                val result = handshakeController.completeHandshake(
                                    contactName = contactName.trim(),
                                    scanned = current.details.payload,
                                    passphrase = effectivePassphrase(),
                                    freshDbKeyForHigh = flowState.freshDbKey
                                )
                                when (result) {
                                    is HandshakeResult.Completed -> {
                                        flowState.clear() // key y passphrase ya no hacen falta
                                        mainDataController.setData(result.mainData.contacts)
                                        val response = result.response
                                        if (response != null) {
                                            step = ScanQrStep.RespondingAsSecondary(
                                                QrCodeGenerator.generateBitmap(response)
                                            )
                                        } else {
                                            onFinished()
                                        }
                                    }
                                    is HandshakeResult.NameTaken -> {
                                        nameValidation.reject(resources.getString(R.string.contact_name_error_duplicate))
                                        step = current.details
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: javax.crypto.AEADBadTagException) {
                                if (needsPassphraseInput) {
                                    // Vuelve al formulario sin perder el nombre ni el código leído.
                                    passphraseValidation.reject(resources.getString(R.string.passphrase_error_incorrect))
                                    step = current.details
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
                            ShareableQr(current.responseQr, QrKind.RESPONSE)
                            PrimaryButton(stringResource(R.string.action_done), onClick = onFinished)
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
