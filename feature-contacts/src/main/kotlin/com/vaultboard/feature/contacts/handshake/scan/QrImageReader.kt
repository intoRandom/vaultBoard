// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrImageReader.kt

package com.vaultboard.feature.contacts.handshake.scan

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.files.decodeReducedImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads the QR of an already chosen image, with the same [QrCodeReader] as the camera. */
internal suspend fun readQrFromImage(context: Context, uri: Uri): QrScanResult = try {
    val bitmap = withContext(Dispatchers.IO) {
        decodeReducedImage(ImageDecoder.createSource(context.contentResolver, uri), readablePixels = true)
    }
    QrCodeReader.decodeFromBitmap(bitmap)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    QrScanResult.Failure(R.string.qr_error_image)
}
