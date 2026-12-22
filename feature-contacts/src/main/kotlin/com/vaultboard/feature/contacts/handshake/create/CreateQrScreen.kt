// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/create/CreateQrScreen.kt

package com.vaultboard.feature.contacts.handshake.create

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.vaultboard.coredomain.model.SecurityLevel
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.auth.EntryController
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.data.MainDataController
import com.vaultboard.coresession.lifecycle.ExternalFlow
import com.vaultboard.coresession.lifecycle.OnSessionInvalidated
import com.vaultboard.coresession.ui.AuthBlockMode
import com.vaultboard.coresession.ui.SecurityAuthBlock
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorBlock
import com.vaultboard.coreui.components.MenuScreen
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.feature.contacts.handshake.HandshakeCompletionController
import com.vaultboard.feature.contacts.handshake.scan.ScanQrScreen
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every transient/sensitive value this flow holds — cleared on dispose regardless of exit path. */
private class CreateQrFlowState {
    var freshDbKey: ByteArray? = null
    var qrBitmap: Bitmap? = null

    fun clear() {
        freshDbKey?.fill(0)
        freshDbKey = null
        qrBitmap = null
    }
}

private sealed class CreateQrStep {
    object Authorizing : CreateQrStep()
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val flowState = remember { CreateQrFlowState() }
    var step by remember { mutableStateOf<CreateQrStep>(CreateQrStep.Authorizing) }
    var showScanQr by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    fun fail(e: Exception) {
        step = CreateQrStep.Error(e.userMessage())
    }

    /** Guarda o comparte el QR (E/S fuera del hilo principal) y cierra el flujo al terminar. */
    fun export(action: suspend (Bitmap) -> Unit) {
        val qr = flowState.qrBitmap ?: return
        exporting = true
        scope.launchCatching(onError = ::fail) {
            action(qr)
            flowState.clear()
            onFinished()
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
    OnSessionInvalidated { flowState.clear() }

    MenuScreen(
        title = stringResource(R.string.qr_create_title),
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is CreateQrStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                scope.launchCatching(onError = ::fail) {
                                    val publicKey =
                                        handshakeController.readLocalPublicKey(flowState.freshDbKey)
                                    flowState.qrBitmap =
                                        QrCodeGenerator.generateBitmap(
                                            QrPayload.Init(
                                                version = QrPayload.CURRENT_VERSION,
                                                publicKey = publicKey,
                                                ratchetMode = 0
                                            )
                                        )
                                    step = CreateQrStep.ShowingQr
                                }
                            },
                            onCancelled = onCancel
                        )
                    }

                    is CreateQrStep.ShowingQr -> {
                        val bitmap = flowState.qrBitmap
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.qr_invitation_image),
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )
                            }
                            DescriptionText(stringResource(R.string.qr_invitation_description))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                PrimaryButton(stringResource(R.string.qr_share), modifier = Modifier.weight(1f), enabled = !exporting, onClick = {
                                    export { qr -> shareQrImage(context, qr) }
                                })
                                SecondaryButton(stringResource(R.string.qr_download), modifier = Modifier.weight(1f), enabled = !exporting, onClick = {
                                    export { qr ->
                                        val ok = saveQrToDownloads(context, qr)
                                        val toast = android.widget.Toast.makeText(
                                            context,
                                            if (ok) R.string.qr_saved else R.string.qr_save_failed,
                                            android.widget.Toast.LENGTH_SHORT
                                        )
                                        toast.setGravity(android.view.Gravity.TOP, 0, 100)
                                        toast.show()
                                    }
                                })
                            }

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

private suspend fun saveQrToDownloads(context: android.content.Context, bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "vaultboard_invite_${System.currentTimeMillis()}.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
        resolver.openOutputStream(uri)?.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        true
    } catch (e: Exception) {
        false
    }
}

private suspend fun shareQrImage(context: android.content.Context, bitmap: Bitmap) {
    val uri = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "shared_qr").apply { mkdirs() }
        val file = File(cacheDir, "invite_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ExternalFlow.launch {
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.qr_share_chooser)))
    }
}
