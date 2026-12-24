// core-session/src/main/kotlin/com/vaultboard/coresession/files/Downloads.kt

package com.vaultboard.coresession.files

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Guarda en Descargas lo que escriba [write]. Si falla o se cancela, no queda una copia a medias. */
suspend fun saveToDownloads(
    context: Context, fileName: String, mimeType: String, write: suspend (OutputStream) -> Unit
) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.MediaColumns.IS_PENDING, 1) // invisible para otras apps hasta completarse
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("MediaStore no creó el archivo")
    try {
        val output = resolver.openOutputStream(uri) ?: throw IOException("MediaStore no abrió el archivo")
        output.use { write(it) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        resolver.delete(uri, null, null)
        throw e
    }
    Unit
}
