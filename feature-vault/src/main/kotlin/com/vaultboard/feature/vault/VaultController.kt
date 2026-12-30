// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/VaultController.kt

package com.vaultboard.feature.vault

import android.content.Context
import androidx.annotation.StringRes
import com.vaultboard.corecrypto.FileCipher
import com.vaultboard.coredomain.data.SecureTransaction
import com.vaultboard.coredomain.model.StoredFile
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.coredomain.model.VaultItem
import com.vaultboard.coredomain.model.VaultItemSummary
import com.vaultboard.coredomain.model.saveReceived
import com.vaultboard.corei18n.R
import com.vaultboard.coreformat.Sk1Header
import com.vaultboard.coreformat.Sk1Message
import com.vaultboard.coreformat.VltbFile
import com.vaultboard.coremessaging.Decrypted
import com.vaultboard.coremessaging.IncomingMatch
import com.vaultboard.coremessaging.MessageEngine
import com.vaultboard.coremessaging.content.MessageContent
import com.vaultboard.coresession.data.SecureDataAccess
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Para comprobar un archivo sin conservar su contenido. */
private object Discard : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

/** Resultado de guardar un archivo recibido. */
internal sealed interface ImportResult {
    /** También si ya se había guardado antes. */
    data class Stored(val item: VaultItem) : ImportResult
    data class Rejected(@param:StringRes val reason: Int, val contactName: String? = null) : ImportResult
}

/**
 * Acceso a lo guardado. En High, la pantalla pasa la key con la que se abrió.
 *
 * Los archivos se guardan tal como llegaron, cifrados, en almacenamiento interno; su clave está en la
 * DB (definitions.md §15). Lo descifrado nunca se escribe en disco, salvo al exportar.
 */
internal class VaultController(
    context: Context,
    private val dataAccess: SecureDataAccess,
    private val engine: MessageEngine = MessageEngine()
) {
    private companion object {
        /** Limpiar no debe coincidir con un archivo recién movido que aún no está en la DB. */
        val filesMutex = Mutex()
    }

    private val appContext = context.applicationContext
    private val directory = File(appContext.noBackupFilesDir, "vault")

    suspend fun list(keyForHigh: ByteArray?): List<VaultItemSummary> = filesMutex.withLock {
        val (items, stored) = dataAccess.transaction(keyForHigh) { vault.getAllSummaries() to vault.getStoredNames() }
        withContext(Dispatchers.IO) {
            IncomingFile.deleteLeftovers(appContext)
            directory.listFiles { file -> file.name !in stored }?.forEach { it.delete() }
        }
        items
    }

    suspend fun open(itemId: Long, keyForHigh: ByteArray?): VaultItem =
        dataAccess.transaction(keyForHigh) { vault.getById(itemId) ?: error("Elemento no encontrado") }

    /** Elimina y devuelve la lista actualizada. Primero la fila: un archivo sin ella se limpia solo. */
    suspend fun delete(item: VaultItem, keyForHigh: ByteArray?): List<VaultItemSummary> {
        dataAccess.transaction(keyForHigh) { vault.deleteById(item.id) }
        return list(keyForHigh)
    }

    /**
     * Guarda [file] en el vault. El ratchet solo avanza cuando todo el contenido está comprobado y en
     * su sitio: si algo falla antes, el adjunto original se puede volver a abrir.
     */
    suspend fun import(file: File, keyForHigh: ByteArray?): ImportResult {
        val header = withContext(Dispatchers.IO) { file.inputStream().use(VltbFile::readHeader) }
        val envelope = (header as? VltbFile.Header.Valid)?.envelope
            ?: return ImportResult.Rejected(R.string.vault_error_not_vltb)
        val message = Sk1Message.parse(envelope) ?: return ImportResult.Rejected(R.string.vault_error_damaged)

        try {
            val content = when (val found = dataAccess.transaction(keyForHigh) { locate(message, envelope) }) {
                is Located.Result -> return found.result
                is Located.New -> found.decrypted.content as MessageContent.File
            }
            val size = try {
                FileCipher.plainSize(decrypt(file, content.key, Discard))
            } finally {
                content.key.fill(0)
            }
            // A partir de aquí no se interrumpe: mover el archivo y guardar su clave van juntos.
            return withContext(NonCancellable) {
                filesMutex.withLock { store(file, message, envelope, size, keyForHigh) }
                    .also { IncomingFile.finish(file) } // aunque la pantalla se cierre: ya no está ahí
            }
        } catch (e: AEADBadTagException) {
            return ImportResult.Rejected(R.string.vault_error_damaged)
        }
    }

    private suspend fun store(
        file: File, message: Sk1Message, envelope: String, size: Long, keyForHigh: ByteArray?
    ): ImportResult {
        val stored = File(directory.apply { mkdirs() }, UUID.randomUUID().toString())
        if (!file.renameTo(stored)) throw IOException("No se pudo mover el archivo")
        var saved = false
        try {
            val result = dataAccess.transaction(keyForHigh) {
                when (val found = locate(message, envelope)) {
                    is Located.Result -> found.result
                    is Located.New -> {
                        val content = found.decrypted.content as MessageContent.File
                        ratchetStates.saveReceived(found.decrypted.nextState)
                        val id = vault.saveFile(
                            found.match.contact,
                            StoredFile(safeFileName(content.name), content.mimeType, size, stored.name, content.key),
                            message.routingTag,
                            System.currentTimeMillis()
                        )
                        saved = true
                        ImportResult.Stored(vault.getById(id)!!)
                    }
                }
            }
            return result
        } catch (e: Exception) {
            saved = false
            throw e
        } finally {
            if (!saved) stored.renameTo(file)
        }
    }

    private sealed interface Located {
        class New(val match: IncomingMatch.Readable, val decrypted: Decrypted) : Located
        class Result(val result: ImportResult) : Located
    }

    private suspend fun SecureTransaction.locate(message: Sk1Message, envelope: String): Located {
        vault.findFile(message.routingTag)?.let { return Located.Result(ImportResult.Stored(vault.getById(it)!!)) }

        fun rejected(@StringRes reason: Int, name: String? = null) = Located.Result(ImportResult.Rejected(reason, name))
        val sessions = ratchetStates.getAll()
        val match = engine.identify(envelope, contacts.getAll(), Sk1Header.FILE_VERSION, sessions::get)
        return when (match) {
            is IncomingMatch.Readable -> try {
                Located.New(match, engine.decrypt(match))
            } catch (e: IOException) { // auténtico, pero mal formado: reintentar no serviría
                rejected(R.string.vault_error_damaged)
            }
            is IncomingMatch.Own -> rejected(R.string.vault_error_own, match.contact.name)
            is IncomingMatch.AlreadyRead -> rejected(R.string.vault_error_already_read, match.contact.name)
            is IncomingMatch.OutOfSync -> rejected(R.string.vault_error_out_of_sync, match.contact.name)
            is IncomingMatch.UnknownSender -> rejected(R.string.vault_error_unknown_sender)
            is IncomingMatch.UnsupportedVersion -> rejected(R.string.vault_error_version)
            is IncomingMatch.NoMessage -> rejected(R.string.vault_error_damaged)
        }
    }

    /** Descifra el contenido en [output]. */
    suspend fun decrypt(item: VaultFile, output: OutputStream) {
        decrypt(File(directory, item.file.storedName), item.file.key, output)
    }

    /** Devuelve el tamaño del cuerpo cifrado. */
    private suspend fun decrypt(file: File, key: ByteArray, output: OutputStream): Long = withContext(Dispatchers.IO) {
        file.inputStream().use { input: InputStream ->
            if (VltbFile.readHeader(input) !is VltbFile.Header.Valid) throw IOException("Cabecera no válida")
            FileCipher.decrypt(key, input, output, onChunk = { ensureActive() })
        }
    }
}
