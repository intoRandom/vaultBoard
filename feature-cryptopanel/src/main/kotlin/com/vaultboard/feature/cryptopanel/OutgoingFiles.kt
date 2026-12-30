// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/OutgoingFiles.kt

package com.vaultboard.feature.cryptopanel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.vaultboard.corecrypto.FileCipher
import com.vaultboard.coreformat.VltbFile
import com.vaultboard.coresession.files.SharedCopies
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** File chosen to be sent. [size] is null if the app offering it does not say. */
data class Attachment(val uri: Uri, val name: String, val mimeType: String, val size: Long?)

/**
 * Reads the chosen file and leaves its encrypted version ready to share (definitions.md §14). The
 * original is never copied: it is encrypted as it is read, and only the result stays on disk.
 */
class OutgoingFiles(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    suspend fun describe(uri: Uri): Attachment = withContext(Dispatchers.IO) {
        var name: String? = null
        var size: Long? = null
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let(cursor::getString)
                size = cursor.getColumnIndex(OpenableColumns.SIZE)
                    .takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)
            }
        }
        Attachment(uri, name?.takeIf { it.isNotBlank() } ?: "file", resolver.getType(uri) ?: VltbFile.MIME_TYPE, size)
    }

    /** The real name only travels encrypted: the shared file's name is random. */
    suspend fun encrypt(attachment: Attachment, key: ByteArray, envelope: String): Uri =
        SharedCopies.create(appContext, "${UUID.randomUUID()}.${VltbFile.EXTENSION}") { output ->
            val job = currentCoroutineContext()
            val input = resolver.openInputStream(attachment.uri) ?: throw IOException("Could not open the file")
            input.use {
                VltbFile.writeHeader(output, envelope)
                FileCipher.encrypt(key, it, output, VltbFile.MAX_CONTENT_BYTES, onChunk = { job.ensureActive() })
            }
        }
}
