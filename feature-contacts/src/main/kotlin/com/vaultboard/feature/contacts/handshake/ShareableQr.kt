// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/ShareableQr.kt

package com.vaultboard.feature.contacts.handshake

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.lifecycle.ExternalFlow
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Las copias compartidas se borran al compartir de nuevo, con margen para que la otra app las lea. */
private const val SHARED_FILE_LIFETIME_MS = 60 * 60 * 1000L

/** Los dos códigos del intercambio; ambos pueden mostrarse en persona o enviarse a distancia. */
internal enum class QrKind(
    @param:StringRes val image: Int,
    @param:StringRes val description: Int,
    @param:StringRes val shareTitle: Int,
    val filePrefix: String
) {
    INVITATION(R.string.qr_invitation_image, R.string.qr_invitation_description, R.string.qr_share_chooser, "invite"),
    RESPONSE(R.string.qr_response_image, R.string.qr_response_description, R.string.qr_response_share_chooser, "reply")
}

/**
 * QR con sus instrucciones y las opciones de compartir y descargar. Compartir lleva a otra app y por
 * tanto bloquea esta: ningún paso posterior depende de que el código siga en pantalla.
 */
@Composable
internal fun ShareableQr(bitmap: Bitmap, kind: QrKind) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shareTitle = stringResource(kind.shareTitle)
    var exporting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    /** E/S fuera del hilo principal; un fallo se muestra aquí sin perder el código. */
    fun export(@StringRes failure: Int?, action: suspend () -> Unit) {
        exporting = true
        error = null
        scope.launchCatching(onError = {
            exporting = false
            error = failure ?: it.userMessage()
        }) {
            action()
            exporting = false
        }
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = stringResource(kind.image),
            // A todo el ancho: un código denso necesita los cuadros lo más grandes posible.
            modifier = Modifier.fillMaxWidth()
        )
        DescriptionText(stringResource(kind.description))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                stringResource(R.string.qr_share),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
                onClick = { export(failure = null) { shareQr(context, bitmap, kind, shareTitle) } }
            )
            SecondaryButton(
                stringResource(R.string.qr_download),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
                onClick = {
                    export(failure = R.string.qr_save_failed) {
                        saveQrToDownloads(context, bitmap, kind)
                        Toast.makeText(context, R.string.qr_saved, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        error?.let { ErrorText(stringResource(it)) }
    }
}

private suspend fun saveQrToDownloads(context: Context, bitmap: Bitmap, kind: QrKind) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "vaultboard_${kind.filePrefix}_${System.currentTimeMillis()}.png")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("MediaStore no creó el archivo")
    val output = resolver.openOutputStream(uri) ?: throw IOException("MediaStore no abrió el archivo")
    output.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

private suspend fun shareQr(context: Context, bitmap: Bitmap, kind: QrKind, title: String) {
    val uri = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "shared_qr").apply { mkdirs() }
        val expired = System.currentTimeMillis() - SHARED_FILE_LIFETIME_MS
        directory.listFiles { file -> file.lastModified() < expired }?.forEach { it.delete() }
        val file = File(directory, "${kind.filePrefix}_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    // Salida normal, sin ExternalFlow: al abrirse la app elegida, vaultBoard queda bloqueada.
    context.startActivity(Intent.createChooser(intent, title))
}
