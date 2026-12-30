// core-session/src/main/kotlin/com/vaultboard/coresession/files/Downloads.kt

package com.vaultboard.coresession.files

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Saves to Downloads whatever [write] writes. If it fails or is cancelled, no partial copy remains.
 *
 * The type comes from the extension of [fileName]: with another one, Android adds its own ("photo.jpg" would
 * become "photo.jpg.apk"), and a received file's type is chosen by its sender.
 */
suspend fun saveToDownloads(context: Context, fileName: String, write: suspend (OutputStream) -> Unit) = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeTypeOf(fileName))
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.MediaColumns.IS_PENDING, 1) // invisible to other apps until complete
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("MediaStore did not create the file")
    try {
        val output = resolver.openOutputStream(uri) ?: throw IOException("MediaStore did not open the file")
        output.use { write(it) }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
    } catch (e: Throwable) {
        resolver.delete(uri, null, null)
        throw e
    }
    Unit
}

private fun mimeTypeOf(fileName: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(fileName.substringAfterLast('.', "").lowercase())
        ?: "application/octet-stream"
