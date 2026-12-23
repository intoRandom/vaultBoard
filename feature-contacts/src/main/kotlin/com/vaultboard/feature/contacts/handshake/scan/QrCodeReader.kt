// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrCodeReader.kt
package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import androidx.annotation.StringRes
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.vaultboard.coreformat.QrDecodeException
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.coreformat.QrVersionException
import com.vaultboard.corei18n.R
import kotlinx.coroutines.tasks.await

sealed class QrScanResult {
    data class Success(val payload: QrPayload) : QrScanResult()
    /** [conclusive]: el código se leyó bien y no sirve; seguir enfocándolo no cambiará nada. */
    data class Failure(@param:StringRes val reason: Int, val conclusive: Boolean = false) : QrScanResult()
}

/**
 * Wraps ML Kit's on-device barcode scanner. Used both for live camera frames
 * (via ImageAnalysis in QrCameraPreview) and for gallery-picked images — same
 * decode path for both, per the single-pipeline requirement.
 */
object QrCodeReader {

    private val scanner = BarcodeScanning.getClient()

    suspend fun decodeFromBitmap(bitmap: Bitmap): QrScanResult {
        val image = InputImage.fromBitmap(bitmap, 0)
        return decode(image)
    }

    suspend fun decodeFromImageProxyBytes(inputImage: InputImage): QrScanResult {
        return decode(inputImage)
    }

    private suspend fun decode(image: InputImage): QrScanResult {
        val barcodes = try {
            scanner.process(image).await()
        } catch (e: Exception) {
            return QrScanResult.Failure(R.string.qr_error_image)
        }

        val raw = barcodes
            .firstOrNull { it.format == Barcode.FORMAT_QR_CODE }
            ?.rawBytes
            ?: return QrScanResult.Failure(R.string.qr_error_not_found)

        return try {
            QrScanResult.Success(QrPayload.decode(raw))
        } catch (e: QrVersionException) {
            QrScanResult.Failure(R.string.qr_error_version, conclusive = true)
        } catch (e: QrDecodeException) {
            QrScanResult.Failure(R.string.qr_error_invalid)
        }
    }
}
