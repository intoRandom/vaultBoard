// app/src/main/kotlin/com/securekeyboard/app/ui/qr/AddContactScreen.kt

package com.securekeyboard.app.ui.qr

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.securekeyboard.app.session.EntryController
import com.securekeyboard.app.session.MainDataController
import com.securekeyboard.app.session.SecurityLevel
import com.securekeyboard.app.ui.components.AuthBlockMode
import com.securekeyboard.app.ui.components.MenuScreen
import com.securekeyboard.app.ui.components.SecurityAuthBlock
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

/** Holds every transient, sensitive value loaded during this flow — cleared by MenuScreen's
 * onDispose regardless of how the screen is exited (back, navbar, gesture). */
private class AddContactFlowState {
    var freshDbKey: ByteArray? = null
    var localPublicKey: ByteArray? = null
    var qrBitmap: Bitmap? = null

    fun clear() {
        freshDbKey?.fill(0)
        freshDbKey = null
        localPublicKey?.fill(0)
        localPublicKey = null
        qrBitmap = null
    }
}

private sealed class AddContactStep {
    object Authorizing : AddContactStep()
    object Configuring : AddContactStep()
    object ShowingQr : AddContactStep()
    data class Error(val message: String) : AddContactStep()
}

@Composable
fun AddContactScreen(
    level: SecurityLevel,
    entryController: EntryController,
    handshakeController: HandshakeCompletionController,
    mainDataController: MainDataController,
    onCancel: () -> Unit,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScopeCompat()
    val flowState = remember { AddContactFlowState() }
    var step by remember { mutableStateOf<AddContactStep>(AddContactStep.Authorizing) }

    MenuScreen(
        title = "Add contact",
        onBack = onCancel,
        onDispose = { flowState.clear() },
        blocks = listOf(
            {
                when (val current = step) {
                    is AddContactStep.Authorizing -> {
                        SecurityAuthBlock(
                            mode = AuthBlockMode.CRITICAL_ACTION,
                            currentLevel = level,
                            entryController = entryController,
                            onReady = { result ->
                                flowState.freshDbKey = result.freshDbKey
                                step = AddContactStep.Configuring
                            },
                            onError = { message -> step = AddContactStep.Error(message) },
                            onCancelled = onCancel
                        )
                    }

                    is AddContactStep.Configuring -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(
                                "Generate an invitation code to share with your contact. They'll " +
                                    "scan it to start the exchange."
                            )
                            Text(
                                "Protection: Symmetric ratchet",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = {
                                scope.launch {
                                    try {
                                        val mainData = handshakeController.recordPendingInit(
                                            version = QrPayload.CURRENT_VERSION.toInt(),
                                            ratchetMode = 0,
                                            freshDbKeyForHigh = flowState.freshDbKey
                                        )
                                        val publicKey =
                                            handshakeController.readLocalPublicKey(flowState.freshDbKey)
                                        flowState.localPublicKey = publicKey
                                        flowState.qrBitmap =
                                            QrCodeGenerator.generateBitmap(
                                                QrPayload.Init(
                                                    version = QrPayload.CURRENT_VERSION,
                                                    publicKey = publicKey,
                                                    ratchetMode = 0
                                                )
                                            )
                                        mainDataController.setData(mainData.contacts, mainData.pendingHandshake)
                                        step = AddContactStep.ShowingQr
                                    } catch (e: Exception) {
                                        step = AddContactStep.Error(e.message ?: "Unknown error")
                                    }
                                }
                            }) { Text("Generate QR") }
                        }
                    }

                    is AddContactStep.ShowingQr -> {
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
                                    flowState.clear()
                                    onFinished()
                                    if (toSave != null) saveQrToDownloads(context, toSave)
                                }) { Text("Download") }
                                Button(onClick = {
                                    val toShare = flowState.qrBitmap
                                    flowState.clear()
                                    onFinished()
                                    if (toShare != null) shareQrImage(context, toShare)
                                }) { Text("Share") }
                            }
                        }
                    }

                    is AddContactStep.Error -> {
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

@Composable
private fun rememberCoroutineScopeCompat() = androidx.compose.runtime.rememberCoroutineScope()

private fun saveQrToDownloads(context: android.content.Context, bitmap: Bitmap) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "secure_keyboard_invite_${System.currentTimeMillis()}.png")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    } else {
        @Suppress("DEPRECATION")
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val file = File(downloadsDir, "secure_keyboard_invite_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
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