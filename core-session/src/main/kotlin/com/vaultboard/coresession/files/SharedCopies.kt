// core-session/src/main/kotlin/com/vaultboard/coresession/files/SharedCopies.kt

package com.vaultboard.coresession.files

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copias temporales para compartir con otras apps. Nunca deben contener datos privados sin cifrar. */
object SharedCopies {

    /** Debe coincidir con file_paths.xml. */
    private const val DIRECTORY = "shared_files"

    /** Las copias se borran al compartir de nuevo, con margen para que la otra app las lea. */
    private const val LIFETIME_MS = 60 * 60 * 1000L

    /** Si [write] falla o se cancela, no queda ninguna copia. */
    suspend fun create(context: Context, fileName: String, write: suspend (OutputStream) -> Unit): Uri =
        withContext(Dispatchers.IO) {
            val directory = File(context.cacheDir, DIRECTORY).apply { mkdirs() }
            val expired = System.currentTimeMillis() - LIFETIME_MS
            directory.listFiles { file -> file.lastModified() < expired }?.forEach { it.delete() }

            val file = File(directory, fileName)
            try {
                file.outputStream().buffered().use { write(it) }
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }

    /**
     * Abre [targetPackage] con la copia; sin él, o si no acepta archivos, muestra el menú Compartir. Es
     * una salida normal, sin LockException: vaultBoard queda bloqueada.
     */
    fun send(from: Context, uri: Uri, mimeType: String, chooserTitle: String, targetPackage: String? = null) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (targetPackage != null) {
            try {
                from.startActivity(Intent(intent).setPackage(targetPackage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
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
