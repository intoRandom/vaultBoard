// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/PendingInvitationScreen.kt

package com.vaultboard.feature.contacts.handshake

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.InvitationSummary
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.ConfirmAction
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.dateTimeText
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coresession.vault.rememberHighKey
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.DestructiveButton
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.feature.contacts.handshake.create.QrCodeGenerator
import com.vaultboard.feature.contacts.title

private sealed interface PendingInvitationStep {
    class Details(@param:StringRes val error: Int? = null) : PendingInvitationStep
    data object Authorizing : PendingInvitationStep
    data object Loading : PendingInvitationStep
    class ShowingQr(val bitmap: Bitmap, val expiresAt: Long) : PendingInvitationStep
    data object Cancelling : PendingInvitationStep
}

/** Una invitación sin responder: volver a mostrar su QR o cancelarla. */
@Composable
internal fun PendingInvitationScreen(
    invitation: InvitationSummary,
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<PendingInvitationStep>(PendingInvitationStep.Details()) }
    val highKey = rememberHighKey(onClear = {
        if (step is PendingInvitationStep.ShowingQr) step = PendingInvitationStep.Details()
    })

    if (step is PendingInvitationStep.Cancelling) {
        ConfirmAction(
            title = stringResource(R.string.invitation_cancel),
            warning = stringResource(R.string.invitation_cancel_warning),
            destructive = true,
            level = level,
            entryController = entryController,
            onCancel = { step = PendingInvitationStep.Details() }
        ) { keyForHigh ->
            mainDataController.cancelInvitation(invitation.id, keyForHigh)
            onClose()
        }
        return
    }

    fun showQr() {
        step = PendingInvitationStep.Loading
        scope.launchCatching(onError = { step = PendingInvitationStep.Details(it.userMessage()) }) {
            val payload = handshakeController.pendingInvitation(invitation.id, highKey.value)
            val bitmap = payload?.let { QrCodeGenerator.generateBitmap(it) }
            highKey.clear() // el código puede quedar visible un buen rato
            step = if (bitmap == null) PendingInvitationStep.Details(R.string.invitation_gone)
            else PendingInvitationStep.ShowingQr(bitmap, payload.period().expiresAt)
        }
    }

    MenuScreen(
        title = stringResource(R.string.invitation_title),
        onBack = onClose,
        blocks = listOf {
            when (val current = step) {
                is PendingInvitationStep.Details -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        stringResource(R.string.contact_encryption, stringResource(invitation.ratchetMode.title())),
                        style = MaterialTheme.typography.titleMedium
                    )
                    DescriptionText(
                        stringResource(R.string.invitation_valid_until, dateTimeText(invitation.period.expiresAt))
                    )
                    current.error?.let { ErrorText(stringResource(it)) }
                    PrimaryButton(
                        stringResource(R.string.invitation_show),
                        onClick = { step = PendingInvitationStep.Authorizing }
                    )
                    DestructiveButton(
                        stringResource(R.string.invitation_cancel),
                        onClick = { step = PendingInvitationStep.Cancelling }
                    )
                }

                PendingInvitationStep.Authorizing -> SecurityAuthBlock(
                    mode = AuthBlockMode.CRITICAL_ACTION,
                    currentLevel = level,
                    entryController = entryController,
                    onReady = { result ->
                        highKey.replace(result.freshDbKey)
                        showQr()
                    },
                    onCancelled = { step = PendingInvitationStep.Details() }
                )

                is PendingInvitationStep.ShowingQr -> ShareableQr(current.bitmap, QrKind.INVITATION, current.expiresAt)

                PendingInvitationStep.Loading, PendingInvitationStep.Cancelling ->
                    LoadingBlock(stringResource(R.string.loading))
            }
        }
    )
}
