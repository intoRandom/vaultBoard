// core-session/src/main/kotlin/com/vaultboard/coresession/files/ReducedImage.kt

package com.vaultboard.coresession.files

import android.graphics.Bitmap
import android.graphics.ImageDecoder

/** A larger side would use memory without looking or reading any better. */
private const val MAX_IMAGE_SIDE = 2400

/** Opens an image, reduced if it is very large. [readablePixels]: the code is going to read its pixels. */
fun decodeReducedImage(source: ImageDecoder.Source, readablePixels: Boolean = false): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        if (readablePixels) decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val largest = maxOf(info.size.width, info.size.height)
        if (largest > MAX_IMAGE_SIDE) decoder.setTargetSize(
            (info.size.width * MAX_IMAGE_SIDE / largest).coerceAtLeast(1),
            (info.size.height * MAX_IMAGE_SIDE / largest).coerceAtLeast(1)
        )
    }
