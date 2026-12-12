// feature-contacts/src/main/kotlin/com/securekeyboard/feature/contacts/handshake/create/QrCodeGenerator.kt
package com.securekeyboard.feature.contacts.handshake.create

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.securekeyboard.coreformat.QrPayload

object QrCodeGenerator {

    fun generateBitmap(payload: QrPayload, sizePx: Int = 512): Bitmap {
        val bytes = QrPayload.encode(payload)
        // ISO-8859-1 preserves raw byte values 1:1 as chars (no UTF-8 mangling)
        val content = String(bytes, Charsets.ISO_8859_1)

        val matrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx
        )

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }
}