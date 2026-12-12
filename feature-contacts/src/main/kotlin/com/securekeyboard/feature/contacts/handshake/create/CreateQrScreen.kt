// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/handshake/create/CreateQrScreen.kt

package com.securekeyboard.feature.contacts.handshake.create

import com.securekeyboard.coresession.auth.EntryController
import com.securekeyboard.coresession.data.MainDataController
import com.securekeyboard.coresession.ui.AuthBlockMode
import com.securekeyboard.coresession.ui.SecurityAuthBlock
import com.securekeyboard.coreui.components.MenuScreen
import com.securekeyboard.feature.contacts.handshake.HandshakeCompletionController
import com.securekeyboard.feature.contacts.handshake.scan.ScanQrScreen

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.securekeyboard.coredomain.model.SecurityLevel
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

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
    data class Error(val message: String) : CreateQrStep()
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

    MenuScreen(
        title = "Add contact",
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
                                scope.launch {
                                    try {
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
                                    } catch (e: Exception) {
                                        step = CreateQrStep.Error(e.message ?: "Unknown error")
                                    }
                                }
                            },
                            onError = { message -> step = CreateQrStep.Error(message) },
                            onCancelled = onCancel
                        )
                    }

                    is CreateQrStep.ShowingQr -> {
                        val bitmap = flowState.qrBitmap
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Invitation QR code"
                                )
                            }
                            Text("Show this code to your contact, or send it to them.")
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Button(onClick = {
                                    val toSave = flowState.qrBitmap
                                    if (toSave != null) {
										val ok = saveQrToDownloads(context, toSave)
										val toast = android.widget.Toast.makeText(
											context,
											if (ok) "Saved to Downloads" else "Couldn't save image",
											android.widget.Toast.LENGTH_SHORT
										)
										toast.setGravity(android.view.Gravity.TOP, 0, 100)
										toast.show()
									}
									flowState.clear()
									onFinished()
                                }) { Text("Download") }
                                Button(onClick = {
                                    val toShare = flowState.qrBitmap
                                    flowState.clear()
                                    onFinished()
                                    if (toShare != null) shareQrImage(context, toShare)
                                }) { Text("Share") }
                            }

                            Text("Already have their reply? Scan it to finish adding them.")
                            Button(onClick = {
                                flowState.clear()
                                showScanQr = true
                            }) { Text("Scan QR") }
                        }
                    }

                    is CreateQrStep.Error -> {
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

private fun saveQrToDownloads(context: android.content.Context, bitmap: Bitmap): Boolean {
    return try {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "secure_keyboard_invite_${System.currentTimeMillis()}.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadsDir, "secure_keyboard_invite_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        }
        true
    } catch (e: Exception) {
        false
    }
}

private fun shareQrImage(context: android.content.Context, bitmap: Bitmap) {
    val cacheDir = File(context.cacheDir, "shared_qr").apply { mkdirs() }
    val file = File(cacheDir, "invite_${System.currentTimeMillis()}.png")
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share invitation"))
}