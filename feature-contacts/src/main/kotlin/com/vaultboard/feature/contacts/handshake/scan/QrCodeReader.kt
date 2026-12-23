// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrCodeReader.kt
package com.vaultboard.feature.contacts.handshake.scan

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.camera.core.ImageProxy
import com.vaultboard.coreformat.QrDecodeException
import com.vaultboard.coreformat.QrPayload
import com.vaultboard.coreformat.QrVersionException
import com.vaultboard.corei18n.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class QrScanResult {
    data class Success(val payload: QrPayload) : QrScanResult()
    /** [conclusive]: el código se leyó bien y no sirve; seguir enfocándolo no cambiará nada. */
    data class Failure(@param:StringRes val reason: Int, val conclusive: Boolean = false) : QrScanResult()
}

/** Lee el QR de un contacto con ZXing, sin red ni servicios de Google: de la cámara o de una imagen. */
object QrCodeReader {

    /** [bitmap] debe estar en memoria normal: uno de tipo HARDWARE no permite leer sus píxeles. */
    suspend fun decodeFromBitmap(bitmap: Bitmap): QrScanResult = withContext(Dispatchers.Default) {
        val row = IntArray(bitmap.width)
        val luminance = ByteArray(bitmap.width * bitmap.height)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
            for (x in row.indices) luminance[y * bitmap.width + x] = luminanceOf(row[x])
        }
        interpret(QrImage(luminance, bitmap.width, bitmap.height).readThoroughly())
    }

    /** Usa solo el plano de brillo del fotograma (YUV_420_888). No hace falta girarlo. */
    fun decodeFrame(frame: ImageProxy): QrScanResult {
        val plane = frame.planes[0]
        val buffer = plane.buffer.apply { rewind() }
        // La última fila puede venir sin su relleno final.
        val luminance = ByteArray(plane.rowStride * frame.height)
        buffer.get(luminance, 0, minOf(buffer.remaining(), luminance.size))
        return interpret(QrImage(luminance, frame.width, frame.height, plane.rowStride).read())
    }

    /** Lo transparente cuenta como blanco. */
    private fun luminanceOf(color: Int): Byte {
        val alpha = color ushr 24
        val gray = ((color shr 16 and 0xFF) * 77 + (color shr 8 and 0xFF) * 150 + (color and 0xFF) * 29) shr 8
        return ((gray * alpha + 255 * (255 - alpha)) / 255).toByte()
    }

    private fun interpret(raw: ByteArray?): QrScanResult {
        if (raw == null) return QrScanResult.Failure(R.string.qr_error_not_found)
        return try {
            QrScanResult.Success(QrPayload.decode(raw))
        } catch (e: QrVersionException) {
            QrScanResult.Failure(R.string.qr_error_version, conclusive = true)
        } catch (e: QrDecodeException) {
            QrScanResult.Failure(R.string.qr_error_invalid)
        }
    }
}
