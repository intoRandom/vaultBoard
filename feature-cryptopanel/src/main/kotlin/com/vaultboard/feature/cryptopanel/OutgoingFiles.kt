// feature-cryptopanel/src/main/kotlin/com/vaultboard/feature/cryptopanel/OutgoingFiles.kt

package com.vaultboard.feature.cryptopanel

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.vaultboard.corecrypto.FileCipher
import com.vaultboard.coreformat.VltbFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Archivo elegido para enviar. [size] es null si la app que lo ofrece no lo dice. */
data class Attachment(val uri: Uri, val name: String, val mimeType: String, val size: Long?)

/**
 * Lee el archivo elegido y deja su versión cifrada lista para compartir (definitions.md §14). El
 * original nunca se copia: se cifra según se lee, y en disco solo queda el resultado.
 */
class OutgoingFiles(context: Context) {

    companion object {
        const val MAX_BYTES = 100L * 1024 * 1024

        /** Debe coincidir con file_paths.xml. */
        private const val DIRECTORY = "shared_files"

        /** Las copias se borran al compartir de nuevo, con margen para que la otra app las lea. */
        private const val LIFETIME_MS = 60 * 60 * 1000L
        private const val GENERIC_MIME = "application/octet-stream"
    }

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
        Attachment(uri, name?.takeIf { it.isNotBlank() } ?: "file", resolver.getType(uri) ?: GENERIC_MIME, size)
    }

    /** El nombre real solo viaja cifrado: el del archivo compartido es aleatorio. */
    suspend fun encrypt(attachment: Attachment, key: ByteArray, envelope: String): Uri = withContext(Dispatchers.IO) {
        val directory = File(appContext.cacheDir, DIRECTORY).apply { mkdirs() }
        val expired = System.currentTimeMillis() - LIFETIME_MS
        directory.listFiles { file -> file.lastModified() < expired }?.forEach { it.delete() }

        val file = File(directory, "${UUID.randomUUID()}.${VltbFile.EXTENSION}")
        try {
            val input = resolver.openInputStream(attachment.uri) ?: throw IOException("No se pudo abrir el archivo")
            input.use {
                BufferedOutputStream(FileOutputStream(file)).use { output ->
                    VltbFile.writeHeader(output, envelope)
                    FileCipher.encrypt(key, input, output, MAX_BYTES, onChunk = { ensureActive() })
                }
            }
        } catch (e: Throwable) { // también si se cancela al cerrarse el panel
            file.delete()
            throw e
        }
        FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
    }

    /**
     * Abre [hostPackage] con el archivo. Si no acepta archivos, muestra el menú Compartir. Es una
     * salida normal, sin ExternalFlow: vaultBoard queda bloqueada.
     */
    fun share(from: Context, uri: Uri, hostPackage: String?, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = GENERIC_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (hostPackage != null) {
            try {
                from.startActivity(Intent(intent).setPackage(hostPackage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // Sigue con el menú.
            } catch (e: SecurityException) {
                // La app declara la pantalla, pero no deja abrirla.
            }
        }
        from.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
