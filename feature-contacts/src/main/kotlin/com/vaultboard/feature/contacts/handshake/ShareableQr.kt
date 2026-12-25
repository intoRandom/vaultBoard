// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/ShareableQr.kt

package com.vaultboard.feature.contacts.handshake

import android.graphics.Bitmap
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.files.SharedCopies
import com.vaultboard.coresession.files.saveToDownloads
import com.vaultboard.coresession.ui.dateTimeText
import com.vaultboard.coresession.ui.userMessage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.PrimaryButton
import com.vaultboard.coreui.components.SecondaryButton
import java.io.IOException
import java.io.OutputStream

private const val PNG = "image/png"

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
internal fun ShareableQr(bitmap: Bitmap, kind: QrKind, expiresAt: Long? = null) {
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
        expiresAt?.let {
            Text(
                stringResource(R.string.invitation_valid_until, dateTimeText(it)),
                style = MaterialTheme.typography.titleMedium
            )
        }
        DescriptionText(stringResource(kind.description))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton(
                stringResource(R.string.qr_share),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
                onClick = { export(failure = null) {
                    val uri = SharedCopies.create(context, kind.fileName(), bitmap::writePng)
                    SharedCopies.send(context, uri, PNG, shareTitle)
                 } }
            )
            SecondaryButton(
                stringResource(R.string.qr_download),
                modifier = Modifier.weight(1f),
                enabled = !exporting,
                onClick = {
                    export(failure = R.string.qr_save_failed) {
                        saveToDownloads(context, kind.fileName(), PNG, bitmap::writePng)
                        Toast.makeText(context, R.string.qr_saved, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }
        error?.let { ErrorText(stringResource(it)) }
    }
}

private fun QrKind.fileName() = "vaultboard_${filePrefix}_${System.currentTimeMillis()}.png"

private fun Bitmap.writePng(output: OutputStream) {
    if (!compress(Bitmap.CompressFormat.PNG, 100, output)) throw IOException("No se pudo escribir la imagen")
}
