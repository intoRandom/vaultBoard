// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/handshake/scan/QrCodeReader.kt
package com.securekeyboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.securekeyboard.coreformat.QrDecodeException
import com.securekeyboard.coreformat.QrPayload
import kotlinx.coroutines.tasks.await

sealed class QrScanResult {
    data class Success(val payload: QrPayload) : QrScanResult()
    data class Failure(val reason: String) : QrScanResult()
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
            return QrScanResult.Failure("No se pudo procesar la imagen")
        }

        val raw = barcodes
            .firstOrNull { it.format == Barcode.FORMAT_QR_CODE }
            ?.rawBytes
            ?: return QrScanResult.Failure("No se detectó un código QR")

        return try {
            QrScanResult.Success(QrPayload.decode(raw))
        } catch (e: QrDecodeException) {
            QrScanResult.Failure("QR inválido o no reconocido")
        }
    }
}