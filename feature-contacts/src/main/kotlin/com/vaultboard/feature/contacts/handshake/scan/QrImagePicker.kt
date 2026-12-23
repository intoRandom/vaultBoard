// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrImagePicker.kt
package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.coroutines.launchCatching
import com.vaultboard.coresession.lifecycle.ExternalFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Launches the system image picker (e.g. to select a QR screenshot forwarded
 * from a chat) and decodes it through the same QrCodeReader path used by
 * live camera scanning.
 *
 * Returns a launcher function to invoke (e.g. from a button's onClick).
 */
@Composable
fun rememberQrImagePickerLauncher(
    onResult: (QrScanResult) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        scope.launchCatching(onError = { onResult(QrScanResult.Failure(R.string.qr_error_image)) }) {
            val bitmap = decodeBitmapFromUri(uri, context)
            if (bitmap == null) {
                onResult(QrScanResult.Failure(R.string.qr_error_image))
                return@launchCatching
            }
            onResult(QrCodeReader.decodeFromBitmap(bitmap))
        }
    }

    return remember {
        { ExternalFlow.launch { launcher.launch("image/*") } }
    }
}

/** Una foto más grande se reduce: gastaría memoria sin leerse mejor. */
private const val MAX_IMAGE_SIDE = 2400

private suspend fun decodeBitmapFromUri(uri: Uri, context: android.content.Context): Bitmap? = withContext(Dispatchers.IO) {
    try {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE // QrCodeReader lee los píxeles
            val largest = maxOf(info.size.width, info.size.height)
            if (largest > MAX_IMAGE_SIDE) {
                decoder.setTargetSize(
                    (info.size.width * MAX_IMAGE_SIDE / largest).coerceAtLeast(1),
                    (info.size.height * MAX_IMAGE_SIDE / largest).coerceAtLeast(1)
                )
            }
        }
    } catch (e: Exception) {
        null
    }
}
