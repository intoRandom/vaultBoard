// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/IncomingFile.kt

package com.vaultboard.feature.vault

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import com.vaultboard.corei18n.R
import com.vaultboard.coreformat.VltbFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Received `.vltb` files waiting for the vault to open. They are copied on arrival because the permission to
 * read them is temporary, and vaultBoard is usually locked. They stay encrypted: no unlock is needed to copy
 * them. They are opened in order of arrival.
 */
object IncomingFile {

    private val queue = FileQueue()

    /** The next one to open. */
    val pending: StateFlow<File?> = queue.next

    internal enum class Result(@param:StringRes val error: Int?) {
        READY(null),
        NOT_VLTB(R.string.vault_error_not_vltb),
        UNSUPPORTED_VERSION(R.string.vault_error_version),
        TOO_MANY(R.string.vault_error_too_many),
        TOO_LARGE(R.string.vault_error_too_large),
        UNREADABLE(R.string.vault_error_unreadable)
    }

    internal suspend fun receive(context: Context, uri: Uri): Result = withContext(Dispatchers.IO) {
        if (!isForeignContent(uri.scheme, uri.authority, context.packageName)) return@withContext Result.UNREADABLE
        if (queue.isFull) return@withContext Result.TOO_MANY // without copying it
        val directory = directory(context).apply { mkdirs() }
        val file = File.createTempFile("incoming", null, directory)
        var result = Result.UNREADABLE
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open")
            val fits = input.use { source ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (total <= VltbFile.MAX_FILE_BYTES) {
                        ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        // Anything that is not ours is rejected without copying it all.
                        if (total == 0L && read >= 4 && !VltbFile.hasMagic(buffer)) return@withContext Result.NOT_VLTB
                        output.write(buffer, 0, read)
                        total += read
                    }
                    total <= VltbFile.MAX_FILE_BYTES
                }
            }
            result = if (!fits) Result.TOO_LARGE else when (file.inputStream().use(VltbFile::readHeader)) {
                is VltbFile.Header.Valid -> Result.READY
                is VltbFile.Header.NotVltb -> Result.NOT_VLTB
                is VltbFile.Header.UnsupportedVersion -> Result.UNSUPPORTED_VERSION
            }
        } catch (e: IOException) {
            result = Result.UNREADABLE
        } catch (e: SecurityException) { // expired permission
            result = Result.UNREADABLE
        } finally {
            if (result == Result.READY && !queue.add(file)) result = Result.TOO_MANY
            if (result != Result.READY) file.delete()
        }
        result
    }

    /** Already saved, or cannot be saved. */
    internal fun finish(file: File) {
        queue.remove(file)
        file.delete()
    }

    /** Copies from a previous run, which nobody is waiting for anymore. */
    internal fun deleteLeftovers(context: Context) {
        directory(context).listFiles { file -> file !in queue }?.forEach { it.delete() }
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "incoming")
}

/**
 * Waiting files. Any app can send one: a new one never removes the earlier ones, and there is a maximum so
 * that they don't fill up the phone.
 */
internal class FileQueue {
    private val files = ArrayDeque<File>()
    private val _next = MutableStateFlow<File?>(null)
    val next: StateFlow<File?> = _next

    val isFull: Boolean @Synchronized get() = files.size >= MAX_FILES

    /** False if it does not fit. */
    @Synchronized
    fun add(file: File): Boolean {
        if (isFull) return false
        files += file
        _next.value = files.first()
        return true
    }

    @Synchronized
    fun remove(file: File) {
        files -= file
        _next.value = files.firstOrNull()
    }

    @Synchronized
    operator fun contains(file: File): Boolean = file in files

    companion object {
        const val MAX_FILES = 5
    }
}

/**
 * Another app chooses the [Uri]: it must not be able to make vaultBoard read its own files. The authority
 * may be prefixed with a user ("10@authority").
 */
internal fun isForeignContent(scheme: String?, authority: String?, ownPackage: String): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT && authority != null &&
        !authority.substringAfterLast('@').startsWith(ownPackage)
