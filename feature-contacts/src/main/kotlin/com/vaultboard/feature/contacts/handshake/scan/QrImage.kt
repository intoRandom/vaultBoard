// feature-contacts/src/main/kotlin/com/vaultboard/feature/contacts/handshake/scan/QrImage.kt
package com.vaultboard.feature.contacts.handshake.scan

import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.ResultMetadataType
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

/** Imagen en escala de grises (un byte por píxel) de la que ZXing extrae los bytes de un QR. */
internal class QrImage(
    private val luminance: ByteArray,
    private val width: Int,
    private val height: Int,
    private val rowStride: Int = width
) {
    /** Un intento, para fotogramas de la cámara: si falla, llega otro enseguida. */
    fun read(): ByteArray? = decode(DecodeHintType.TRY_HARDER)

    /**
     * Para una imagen fija, que no tiene segunda oportunidad. Con códigos densos, ZXing calcula mal el
     * número de cuadros en ciertos tamaños de imagen; al cambiarle el tamaño, acierta.
     */
    fun readThoroughly(): ByteArray? = SCALES.firstNotNullOfOrNull { scale ->
        when {
            scale == 1f -> this
            maxOf(width, height) * scale > MAX_SCALED_SIDE -> null
            else -> scaled(scale)
        }?.let { it.read() ?: it.decode(DecodeHintType.PURE_BARCODE) }
    }

    private fun decode(hint: DecodeHintType): ByteArray? = try {
        val source = PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
        val result = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(hint to true))
        // Los bytes tal cual: el texto del resultado pasa por una codificación que los alteraría.
        (result.resultMetadata?.get(ResultMetadataType.BYTE_SEGMENTS) as? List<*>)
            ?.filterIsInstance<ByteArray>()
            ?.reduceOrNull(ByteArray::plus)
    } catch (_: ReaderException) {
        null
    }

    /** Interpolación bilineal. */
    private fun scaled(scale: Float): QrImage {
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        val out = ByteArray(newWidth * newHeight)
        for (y in 0 until newHeight) {
            val sourceY = ((y + 0.5f) * height / newHeight - 0.5f).coerceIn(0f, height - 1f)
            val top = sourceY.toInt()
            val bottom = minOf(top + 1, height - 1)
            for (x in 0 until newWidth) {
                val sourceX = ((x + 0.5f) * width / newWidth - 0.5f).coerceIn(0f, width - 1f)
                val left = sourceX.toInt()
                val right = minOf(left + 1, width - 1)
                val upper = mix(at(left, top), at(right, top), sourceX - left)
                val lower = mix(at(left, bottom), at(right, bottom), sourceX - left)
                out[y * newWidth + x] = mix(upper, lower, sourceY - top).toInt().toByte()
            }
        }
        return QrImage(out, newWidth, newHeight)
    }

    private fun at(x: Int, y: Int): Float = (luminance[y * rowStride + x].toInt() and 0xFF).toFloat()

    private fun mix(a: Float, b: Float, amount: Float): Float = a + (b - a) * amount

    private companion object {
        val SCALES = listOf(1f, 1.5f, 0.8f, 1.25f, 2f, 0.6f, 1.1f, 0.9f)
        const val MAX_SCALED_SIDE = 3000
    }
}
