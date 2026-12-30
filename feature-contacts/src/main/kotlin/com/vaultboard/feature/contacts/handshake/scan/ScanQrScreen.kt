// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/ScanQrScreen.kt

package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.files.PickFileButton
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.ItemCard
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.VaultTextField
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.feature.contacts.contactNameError
import com.vaultboard.feature.contacts.description
import com.vaultboard.feature.contacts.handshake.CodeRejection
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.HandshakeResult
import com.vaultboard.feature.contacts.handshake.QrKind
import com.vaultboard.feature.contacts.handshake.ScannedCode
import com.vaultboard.feature.contacts.handshake.ShareableQr
import com.vaultboard.feature.contacts.handshake.create.QrCodeGenerator
import com.vaultboard.feature.contacts.title
import kotlinx.coroutines.CancellationException

private sealed class ScanQrStep {
    object ChoosingSource : ScanQrStep()
    object Scanning : ScanQrStep()
    data class ReadingImage(val uri: Uri) : ScanQrStep()
    data class Authorizing(val payload: QrPayload) : ScanQrStep()
    data class Inspecting(val payload: QrPayload) : ScanQrStep()
    data class EnteringDetails(val payload: QrPayload, val code: ScannedCode.Usable) : ScanQrStep()
    data class Completing(val details: EnteringDetails) : ScanQrStep()
    data class RespondingAsSecondary(val responseQr: Bitmap, @param:StringRes val note: Int?) : ScanQrStep()
    /** Quien invitó ya terminó, pero conviene que escriba primero. */
    data class WriteFirst(@param:StringRes val note: Int) : ScanQrStep()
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
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    var step by remember { mutableStateOf<ScanQrStep>(ScanQrStep.ChoosingSource) }
    var contactName by remember { mutableStateOf("") }
    /** La del desbloqueo (vacía en Low): abre la clave privada propia al completar. */
    var passphrase by remember { mutableStateOf("") }
    val highKey = rememberHighKey(onClear = { passphrase = "" })

    var scanError by remember { mutableStateOf<Int?>(null) }

    val resources = LocalResources.current
    val nameValidation = rememberFieldValidation(contactName) { name ->
        // El nombre repetido se comprueba al completar: si es el mismo contacto, se renueva.
        resources.contactNameError(name, existingNames = emptyList())
    }

    fun fail(@StringRes message: Int) {
        step = ScanQrStep.Error(message)
    }

    /** El código leído no sirve: vuelve a elegir cómo escanear, con el motivo. */
    fun scanAgain(@StringRes reason: Int) {
        highKey.clear()
        passphrase = ""
        scanError = reason
        step = ScanQrStep.ChoosingSource
    }

    fun handleScan(result: QrScanResult) {
        when (result) {
            is QrScanResult.Failure -> scanAgain(result.reason)
            is QrScanResult.Success -> step = ScanQrStep.Authorizing(result.payload)
        }
    }

    val context = LocalContext.current

    MenuScreen(
        title = stringResource(R.string.qr_scan),
        onBack = onCancel,
        blocks = listOf(
            {
                when (val current = step) {
                    is ScanQrStep.ChoosingSource -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            DescriptionText(stringResource(R.string.qr_scan_description))
                            scanError?.let { ErrorText(stringResource(it)) }
                            PrimaryButton(
                                stringResource(R.string.qr_open_camera),
                                onClick = {
                                    scanError = null
                                    step = ScanQrStep.Scanning
                                }
                            )
                            PickFileButton(
                                stringResource(R.string.qr_from_image),
                                mimeType = "image/*",
                                onOpen = { scanError = null }
                            ) { uri -> step = ScanQrStep.ReadingImage(uri) }
                        }
                    }

                    // Mientras se lee no se puede abrir otro código, y al salir se cancela: una imagen lenta
                    // nunca sustituye a lo que se escaneó después.
                    is ScanQrStep.ReadingImage -> {
                        LoadingBlock(stringResource(R.string.loading))
                        LaunchedEffect(current) { handleScan(readQrFromImage(context, current.uri)) }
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
                            usesPrivateKey = true,
                            entryController = entryController,
                            onReady = { result ->
                                highKey.replace(result.freshDbKey)
                                passphrase = result.currentPassphrase
                                step = ScanQrStep.Inspecting(current.payload)
                            },
                            onCancelled = onCancel
                        )
                    }

                    is ScanQrStep.Inspecting -> {
                        LoadingBlock(stringResource(R.string.loading))
                        LaunchedEffect(current) {
                            try {
                                when (val code = handshakeController.inspect(current.payload, highKey.value)) {
                                    is ScannedCode.Usable -> {
                                        contactName = code.existingName.orEmpty()
                                        step = ScanQrStep.EnteringDetails(current.payload, code)
                                    }
                                    is ScannedCode.Rejected -> scanAgain(code.reason.message())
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

                            PrimaryButton(stringResource(R.string.action_continue), onClick = {
                                if (nameValidation.validate()) {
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
                                    passphrase = passphrase,
                                    freshDbKeyForHigh = highKey.value
                                )
                                when (result) {
                                    is HandshakeResult.Completed -> {
                                        highKey.clear()
                                        passphrase = ""
                                        val response = result.response
                                        val note = result.firstMessageNote(current.details.code.mode)
                                        if (response != null) {
                                            step = ScanQrStep.RespondingAsSecondary(
                                                QrCodeGenerator.generateBitmap(response), note
                                            )
                                        } else if (note != null) {
                                            step = ScanQrStep.WriteFirst(note)
                                        } else {
                                            onFinished()
                                        }
                                    }
                                    is HandshakeResult.Rejected -> scanAgain(result.reason.message())
                                    is HandshakeResult.NameTaken -> {
                                        nameValidation.reject(resources.getString(R.string.contact_name_error_duplicate))
                                        step = current.details
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: javax.crypto.AEADBadTagException) {
                                fail(R.string.qr_error_identity) // la passphrase ya se comprobó
                            } catch (e: Exception) {
                                fail(e.userMessage())
                            }
                        }
                    }

                    is ScanQrStep.RespondingAsSecondary -> {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            ShareableQr(current.responseQr, QrKind.RESPONSE)
                            current.note?.let { DescriptionText(stringResource(it)) }
                            PrimaryButton(stringResource(R.string.action_done), onClick = onFinished)
                        }
                    }

                    is ScanQrStep.WriteFirst -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        DescriptionText(stringResource(current.note))
                        PrimaryButton(stringResource(R.string.action_done), onClick = onFinished)
                    }

                    is ScanQrStep.Error -> {
                        ErrorBlock(stringResource(current.message), actionLabel = stringResource(R.string.action_cancel), onAction = onCancel)
                    }
                }
            }
        )
    )
}

/** Qué falta para usar las claves nuevas; null si no hay nada que explicar. */
@StringRes
private fun HandshakeResult.Completed.firstMessageNote(mode: RatchetMode): Int? = when {
    renewing -> if (response != null) R.string.qr_response_renewed else R.string.qr_completed_renewed
    !mode.responderWaitsForFirstMessage -> null
    response != null -> R.string.qr_response_wait_first_message
    else -> R.string.qr_completed_write_first
}

@StringRes
private fun CodeRejection.message(): Int = when (this) {
    CodeRejection.OWN_CODE -> R.string.qr_error_own_code
    CodeRejection.EXPIRED -> R.string.qr_error_expired
    CodeRejection.CLOCK_MISMATCH -> R.string.qr_error_clock
    CodeRejection.NOT_PENDING -> R.string.qr_error_not_pending
    CodeRejection.ALTERED -> R.string.qr_error_altered
}
