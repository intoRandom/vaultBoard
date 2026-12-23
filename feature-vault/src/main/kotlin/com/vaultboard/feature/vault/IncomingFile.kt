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
 * Archivo `.vltb` recibido que espera a que se abra el vault. Se copia al llegar porque el permiso para
 * leerlo es temporal, y vaultBoard suele estar bloqueada. Sigue cifrado: no hace falta desbloquear para
 * copiarlo. Solo se conserva el último.
 */
object IncomingFile {

    /** Original de 100 MB más lo que añade el cifrado y la cabecera. */
    private const val MAX_BYTES = 101L * 1024 * 1024

    private val _pending = MutableStateFlow<File?>(null)
    val pending: StateFlow<File?> = _pending

    internal enum class Result(@param:StringRes val error: Int?) {
        READY(null),
        NOT_VLTB(R.string.vault_error_not_vltb),
        UNSUPPORTED_VERSION(R.string.vault_error_version),
        TOO_LARGE(R.string.vault_error_too_large),
        UNREADABLE(R.string.vault_error_unreadable)
    }

    internal suspend fun receive(context: Context, uri: Uri): Result = withContext(Dispatchers.IO) {
        if (!isForeignContent(uri.scheme, uri.authority, context.packageName)) return@withContext Result.UNREADABLE
        val directory = directory(context).apply { mkdirs() }
        val file = File.createTempFile("incoming", null, directory)
        var result = Result.UNREADABLE
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir")
            val fits = input.use { source ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (total <= MAX_BYTES) {
                        ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        // Lo ajeno se rechaza sin copiarlo entero.
                        if (total == 0L && read >= 4 && !VltbFile.hasMagic(buffer)) return@withContext Result.NOT_VLTB
                        output.write(buffer, 0, read)
                        total += read
                    }
                    total <= MAX_BYTES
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
            if (result == Result.READY) replace(file) else file.delete()
        }
        result
    }

    private fun replace(file: File) {
        _pending.value?.delete()
        _pending.value = file
    }

    /** Ya se guardó o no se puede guardar. */
    internal fun finish(file: File) {
        _pending.compareAndSet(file, null)
        file.delete()
    }

    /** Copias de una ejecución anterior, que ya nadie espera. */
    internal fun deleteLeftovers(context: Context) {
        val current = _pending.value ?: return run { directory(context).listFiles()?.forEach { it.delete() } }
        directory(context).listFiles { file -> file != current }?.forEach { it.delete() }
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "incoming")
}

/**
 * Otra app elige el [Uri]: no debe poder hacer que vaultBoard lea sus propios archivos. La autoridad
 * puede llevar delante un usuario ("10@autoridad").
 */
internal fun isForeignContent(scheme: String?, authority: String?, ownPackage: String): Boolean =
    scheme == ContentResolver.SCHEME_CONTENT && authority != null &&
        !authority.substringAfterLast('@').startsWith(ownPackage)
