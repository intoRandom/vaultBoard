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

/** Temporary copies to share with other apps. They must never contain unencrypted private data. */
object SharedCopies {

    /** Must match file_paths.xml. */
    private const val DIRECTORY = "shared_files"

    /** Copies are deleted on the next share, leaving time for the other app to read them. */
    private const val LIFETIME_MS = 60 * 60 * 1000L

    /** If [write] fails or is cancelled, no copy remains. */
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
     * Opens [targetPackage] with the copy; without it, or if it does not accept files, shows the Share menu.
     * It is a normal exit, with no LockException: vaultBoard ends up locked.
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
                // Continues with the menu.
            } catch (e: SecurityException) {
                // The app declares the screen, but does not let it be opened.
            }
        }
        from.startActivity(Intent.createChooser(intent, chooserTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
