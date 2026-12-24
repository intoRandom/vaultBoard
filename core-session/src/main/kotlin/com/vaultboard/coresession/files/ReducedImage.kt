// core-session/src/main/kotlin/com/vaultboard/coresession/files/ReducedImage.kt

package com.vaultboard.coresession.files

import android.graphics.Bitmap
import android.graphics.ImageDecoder

/** Un lado mayor gastaría memoria sin verse ni leerse mejor. */
private const val MAX_IMAGE_SIDE = 2400

/** Abre una imagen, reducida si es muy grande. [readablePixels]: el código va a leer sus píxeles. */
fun decodeReducedImage(source: ImageDecoder.Source, readablePixels: Boolean = false): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        if (readablePixels) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val largest = maxOf(info.size.width, info.size.height)
        if (largest > MAX_IMAGE_SIDE) decoder.setTargetSize(
            (info.size.width * MAX_IMAGE_SIDE / largest).coerceAtLeast(1),
            (info.size.height * MAX_IMAGE_SIDE / largest).coerceAtLeast(1)
        )
    }
