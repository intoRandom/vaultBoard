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

/** Archivo elegido para enviar. [size] es null si la app que lo ofrece no lo dice. */
data class Attachment(val uri: Uri, val name: String, val mimeType: String, val size: Long?)

/**
 * Lee el archivo elegido y deja su versión cifrada lista para compartir (definitions.md §14). El
 * original nunca se copia: se cifra según se lee, y en disco solo queda el resultado.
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

    /** El nombre real solo viaja cifrado: el del archivo compartido es aleatorio. */
    suspend fun encrypt(attachment: Attachment, key: ByteArray, envelope: String): Uri =
        SharedCopies.create(appContext, "${UUID.randomUUID()}.${VltbFile.EXTENSION}") { output ->
            val job = currentCoroutineContext()
            val input = resolver.openInputStream(attachment.uri) ?: throw IOException("No se pudo abrir el archivo")
            input.use {
                VltbFile.writeHeader(output, envelope)
                FileCipher.encrypt(key, it, output, VltbFile.MAX_CONTENT_BYTES, onChunk = { job.ensureActive() })
            }
        }
}
