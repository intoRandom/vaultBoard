// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/create/QrCodeGenerator.kt
package com.vaultboard.feature.contacts.handshake.create

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import com.vaultboard.coreformat.QrPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object QrCodeGenerator {

    /** Margen blanco que exige el estándar, en cuadros. */
    private const val QUIET_ZONE = 4

    /** Los chats recomprimen la imagen: con menos píxeles por cuadro, un código denso no se lee. */
    private const val MIN_PIXELS_PER_MODULE = 10
    private const val MIN_SIZE_PX = 512

    /** Redundancia mínima (L): el código post-cuántico es denso y así tiene los cuadros más grandes. */
    suspend fun generateBitmap(payload: QrPayload): Bitmap = withContext(Dispatchers.Default) {
        // ISO-8859-1 preserves raw byte values 1:1 as chars (no UTF-8 mangling)
        val content = String(QrPayload.encode(payload), Charsets.ISO_8859_1)
        val modules = Encoder.encode(content, ErrorCorrectionLevel.L).matrix
        val side = modules.width + QUIET_ZONE * 2
        val scale = maxOf(MIN_PIXELS_PER_MODULE, (MIN_SIZE_PX + side - 1) / side)
        val size = side * scale

        val pixels = IntArray(size * size) { index ->
            val x = index % size / scale - QUIET_ZONE
            val y = index / size / scale - QUIET_ZONE
            val dark = x in 0 until modules.width && y in 0 until modules.height && modules.get(x, y).toInt() == 1
            if (dark) Color.BLACK else Color.WHITE
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.RGB_565)
    }
}
