// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/create/CreateQrScreen.kt

package com.vaultboard.feature.contacts.handshake.create

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.OptionSelector
import com.vaultboard.coreui.components.PassphraseField
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.SelectorOption
import com.vaultboard.coreui.components.rememberFieldValidation
import com.vaultboard.feature.contacts.description
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.QrKind
import com.vaultboard.feature.contacts.handshake.ShareableQr
import com.vaultboard.feature.contacts.handshake.scan.ScanQrScreen
import com.vaultboard.feature.contacts.title
import javax.crypto.AEADBadTagException

/** Every transient/sensitive value this flow holds — cleared on dispose regardless of exit path. */
private class CreateQrFlowState {
    var freshDbKey: ByteArray? = null
    var passphrase: String = ""
    var qrBitmap: Bitmap? = null

    fun clearKey() {
        freshDbKey?.fill(0)
        freshDbKey = null
        passphrase = ""
    }

    fun clear() {
        clearKey()
        qrBitmap = null
    }
}

private sealed class CreateQrStep {
    object ChoosingType : CreateQrStep()
    object Authorizing : CreateQrStep()
    object EnteringPassphrase : CreateQrStep()
    object Creating : CreateQrStep()
    object ShowingQr : CreateQrStep()
    data class Error(@param:StringRes val message: Int) : CreateQrStep()
}

/**
 * Always produces an INIT QR (doc: "Generar QR produce un qr iniciador"). No PendingHandshake
 * persistence — the QR itself is the only state; if the flow is interrupted (e.g. after Share),
 * it's resumable later purely via Scan QR (doc "flujo 3").
 */
@Composable
fun CreateQrScreen(
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val flowState = remember { CreateQrFlowState() }
    var step by remember { mutableStateOf<CreateQrStep>(CreateQrStep.ChoosingType) }
    var mode by remember { mutableStateOf(RatchetMode.SYMMETRIC) }
    var passphraseInput by remember { mutableStateOf("") }
    var showScanQr by remember { mutableStateOf(false) }

    val resources = LocalResources.current
    val passphraseValidation = rememberFieldValidation(passphraseInput) {
        if (it.isEmpty()) resources.getString(R.string.passphrase_error_required) else null
    }

    fun createQr() {
        step = CreateQrStep.Creating
        scope.launchCatching(onError = { e ->
            if (e is AEADBadTagException && level == SecurityLevel.MEDIUM) {
                passphraseValidation.reject(resources.getString(R.string.passphrase_error_incorrect))
                step = CreateQrStep.EnteringPassphrase
            } else {
                step = CreateQrStep.Error(e.userMessage())
            }
        }) {
            // Low no tiene passphrase y High la acaba de dar; en Medium hay que pedirla.
            if (level == SecurityLevel.MEDIUM && flowState.passphrase.isEmpty() &&
                handshakeController.invitationNeedsPassphrase(mode, flowState.freshDbKey)
            ) {
                step = CreateQrStep.EnteringPassphrase
                return@launchCatching
            }
            flowState.qrBitmap = QrCodeGenerator.generateBitmap(
                handshakeController.createInvitation(mode, flowState.passphrase, flowState.freshDbKey)
            )
            flowState.clearKey() // el código puede quedar visible un buen rato
            passphraseInput = ""
            step = CreateQrStep.ShowingQr
        }
    }

    if (showScanQr) {
        ScanQrScreen(
            level = level,
            entryController = entryController,
            handshakeController = handshakeController,
            mainDataController = mainDataController,
            onCancel = { showScanQr = false },
            onFinished = onFinished
        )
        return
    }

    // En segundo plano Compose no se redibuja: la key se borra ya, sin esperar a onDispose.
    OnSessionInvalidated {
        flowState.clear()
        passphraseInput = ""
    }

    MenuScreen(
        title = stringResource(R.string.qr_create_title),
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is CreateQrStep.ChoosingType -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            DescriptionText(stringResource(R.string.encryption_choose))
                            OptionSelector(
                                options = RatchetMode.entries.map {
                                    SelectorOption(it, stringResource(it.title()), stringResource(it.description()))
                                },
                                selected = mode,
                                onSelected = { mode = it }
                            )
                            PrimaryButton(
                                stringResource(R.string.action_continue),
                                onClick = { step = CreateQrStep.Authorizing }
                            )
                        }
                    }

                    is CreateQrStep.EnteringPassphrase -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            PassphraseField(
                                value = passphraseInput,
                                onValueChange = { passphraseInput = it },
                                error = passphraseValidation.error,
                                description = stringResource(R.string.encryption_passphrase_reason)
                            )
                            PrimaryButton(stringResource(R.string.action_continue), onClick = {
                                if (passphraseValidation.validate()) {
                                    flowState.passphrase = passphraseInput
                                    createQr()
                                }
                            })
                        }
                    }

                    is CreateQrStep.Creating -> LoadingBlock(stringResource(R.string.loading))

                    is CreateQrStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                if (level == SecurityLevel.HIGH) flowState.passphrase = result.currentPassphrase
                                createQr()
                            },
                            onCancelled = onCancel
                        )
                    }

                    is CreateQrStep.ShowingQr -> {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            flowState.qrBitmap?.let { ShareableQr(it, QrKind.INVITATION) }

                            DescriptionText(stringResource(R.string.qr_have_reply))
                            SecondaryButton(stringResource(R.string.qr_scan), onClick = {
                                flowState.clear()
                                showScanQr = true
                            })
                        }
                    }

                    is CreateQrStep.Error -> {
                        ErrorBlock(stringResource(current.message), actionLabel = stringResource(R.string.action_cancel), onAction = onCancel)
                    }
                }
            }
        )
    )
}
