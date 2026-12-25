package com.vaultboard.feature.contacts.handshake.scan

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrImageTest {

    private val random = Random(7)

    /** Bytes al azar con todos los valores posibles, como los de un código real. */
    private fun content(size: Int) = random.nextBytes(size).also { it[0] = 0 }

    /** El código de [bytes] ocupando [side] píxeles, con bordes suavizados como al reescalar una imagen. */
    private fun render(bytes: ByteArray, side: Int): ByteArray {
        val modules = Encoder.encode(String(bytes, Charsets.ISO_8859_1), ErrorCorrectionLevel.L).matrix
        val total = modules.width + 8
        fun dark(x: Int, y: Int) = x in 0 until modules.width && y in 0 until modules.height &&
            modules.get(x, y).toInt() == 1
        return ByteArray(side * side) { index ->
            var darkSamples = 0
            for (dy in 0 until 4) for (dx in 0 until 4) {
                val x = ((index % side + (dx + 0.5f) / 4) * total / side).toInt() - 4
                val y = ((index / side + (dy + 0.5f) / 4) * total / side).toInt() - 4
                if (dark(x, y)) darkSamples++
            }
            (255 - 255 * darkSamples / 16).toByte()
        }
    }

    @Test
    fun standardCode_isReadExactly() {
        val bytes = content(51)
        assertArrayEquals(bytes, QrImage(render(bytes, 512), 512, 512).read())
    }

    /** El tamaño probado entre teléfonos: un código con más cuadros costaría más de leer. */
    @Test
    fun largestCode_keeps117ModulesPerSide() {
        val text = String(content(1259), Charsets.ISO_8859_1)
        assertEquals(117, Encoder.encode(text, ErrorCorrectionLevel.L).matrix.width)
    }

    @Test
    fun denseCode_isReadAtTheSizesChatsUse() {
        val sizes = 500..1600 step 50
        val read = sizes.count { side ->
            val bytes = content(1259)
            QrImage(render(bytes, side), side, side).readThoroughly()?.contentEquals(bytes) == true
        }
        assertTrue("Leídos $read de ${sizes.count()}", read >= sizes.count() - 1)
    }

    /** Los fotogramas de la cámara pueden traer relleno al final de cada fila. */
    @Test
    fun rowPadding_isIgnored() {
        val bytes = content(51)
        val side = 500
        val stride = 544
        val image = render(bytes, side)
        val padded = ByteArray(stride * side) { 0x55 }
        for (y in 0 until side) image.copyInto(padded, y * stride, y * side, (y + 1) * side)
        assertArrayEquals(bytes, QrImage(padded, side, side, stride).read())
    }

    @Test
    fun imageWithoutCode_givesNothing() {
        assertNull(QrImage(random.nextBytes(300 * 300), 300, 300).readThoroughly())
    }
}
