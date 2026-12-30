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
import com.vaultboard.coredomain.model.InvitationValidity
import com.vaultboard.coredomain.model.RatchetMode
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.durationText
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.OptionSelector
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.SelectField
import com.vaultboard.coreui.components.SelectorOption
import com.vaultboard.feature.contacts.description
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.QrKind
import com.vaultboard.feature.contacts.handshake.ShareableQr
import com.vaultboard.feature.contacts.handshake.period
import com.vaultboard.feature.contacts.handshake.scan.ScanQrScreen
import com.vaultboard.feature.contacts.title

private sealed class CreateQrStep {
    object ChoosingType : CreateQrStep()
    object Authorizing : CreateQrStep()
    object Creating : CreateQrStep()
    class ShowingQr(val expiresAt: Long) : CreateQrStep()
    data class Error(@param:StringRes val message: Int) : CreateQrStep()
}

/**
 * Crea una invitación para una sola persona. Queda pendiente en la DB, así que si el flujo se interrumpe
 * (p. ej. al compartir) se termina después con Scan QR, y su código se puede volver a ver en Contacts.
 */
@Composable
fun CreateQrScreen(
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var step by remember { mutableStateOf<CreateQrStep>(CreateQrStep.ChoosingType) }
    var mode by remember { mutableStateOf(RatchetMode.SYMMETRIC) }
    var validity by remember { mutableStateOf(InvitationValidity.DEFAULT) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val highKey = rememberHighKey(onClear = { qrBitmap = null })
    var showScanQr by remember { mutableStateOf(false) }

    fun launchStep(block: suspend () -> Unit) {
        step = CreateQrStep.Creating
        scope.launchCatching(onError = { step = CreateQrStep.Error(it.userMessage()) }) { block() }
    }

    fun createQr() = launchStep {
        val invitation = handshakeController.createInvitation(mode, validity, highKey.value)
        qrBitmap = QrCodeGenerator.generateBitmap(invitation)
        highKey.clear() // el código puede quedar visible un buen rato
        step = CreateQrStep.ShowingQr(invitation.period().expiresAt)
    }

    if (showScanQr) {
        ScanQrScreen(
            level = level,
            entryController = entryController,
            handshakeController = handshakeController,
            onCancel = { showScanQr = false },
            onFinished = onFinished
        )
        return
    }

    MenuScreen(
        title = stringResource(R.string.qr_create_title),
        onBack = onCancel,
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
                            SelectField(
                                label = stringResource(R.string.invitation_validity),
                                options = InvitationValidity.entries,
                                selected = validity,
                                optionLabel = { resources.durationText(it.millis) },
                                onSelected = { validity = it }
                            )
                            DescriptionText(stringResource(R.string.invitation_validity_description))
                            PrimaryButton(
                                stringResource(R.string.action_continue),
                                onClick = { step = CreateQrStep.Authorizing }
                            )
                        }
                    }

                    is CreateQrStep.Creating -> LoadingBlock(stringResource(R.string.loading))

                    is CreateQrStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                highKey.replace(result.freshDbKey)
                                createQr()
                            },
                            onCancelled = onCancel
                        )
                    }

                    is CreateQrStep.ShowingQr -> {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            qrBitmap?.let { ShareableQr(it, QrKind.INVITATION, current.expiresAt) }
                            if (mode.responderWaitsForFirstMessage) {
                                DescriptionText(stringResource(R.string.qr_invitation_write_first))
                            }

                            DescriptionText(stringResource(R.string.qr_have_reply))
                            SecondaryButton(stringResource(R.string.qr_scan), onClick = {
                                qrBitmap = null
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
