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
 * Archivos `.vltb` recibidos que esperan a que se abra el vault. Se copian al llegar porque el permiso para
 * leerlos es temporal, y vaultBoard suele estar bloqueada. Siguen cifrados: no hace falta desbloquear para
 * copiarlos. Se abren por orden de llegada.
 */
object IncomingFile {

    private val queue = FileQueue()

    /** El siguiente que hay que abrir. */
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
        if (queue.isFull) return@withContext Result.TOO_MANY // sin copiarlo
        val directory = directory(context).apply { mkdirs() }
        val file = File.createTempFile("incoming", null, directory)
        var result = Result.UNREADABLE
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir")
            val fits = input.use { source ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (total <= VltbFile.MAX_FILE_BYTES) {
                        ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        // Lo ajeno se rechaza sin copiarlo entero.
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
        } catch (e: SecurityException) { // permiso caducado
            result = Result.UNREADABLE
        } finally {
            if (result == Result.READY && !queue.add(file)) result = Result.TOO_MANY
            if (result != Result.READY) file.delete()
        }
        result
    }

    /** Ya se guardó o no se puede guardar. */
    internal fun finish(file: File) {
        queue.remove(file)
        file.delete()
    }

    /** Copias de una ejecución anterior, que ya nadie espera. */
    internal fun deleteLeftovers(context: Context) {
        directory(context).listFiles { file -> file !in queue }?.forEach { it.delete() }
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "incoming")
}

/**
 * Archivos en espera. Cualquier app puede enviar uno: el nuevo nunca quita a los anteriores, y hay un
 * máximo para que no llenen el teléfono.
 */
internal class FileQueue {
    private val files = ArrayDeque<File>()
    private val _next = MutableStateFlow<File?>(null)
    val next: StateFlow<File?> = _next

    val isFull: Boolean @Synchronized get() = files.size >= MAX_FILES

    /** False si no cabe. */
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
 * Otra app elige el [Uri]: no debe poder hacer que vaultBoard lea sus propios archivos. La autoridad
 * puede llevar delante un usuario ("10@autoridad").
 */
internal fun isForeignContent(scheme: String?, authority: String?, ownPackage: String): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT && authority != null &&
        !authority.substringAfterLast('@').startsWith(ownPackage)
