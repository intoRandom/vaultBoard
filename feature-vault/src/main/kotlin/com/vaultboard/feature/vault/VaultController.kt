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

/** To check a file without keeping its content. */
private object Discard : OutputStream() {
    override fun write(b: Int) = Unit
    override fun write(b: ByteArray, off: Int, len: Int) = Unit
}

/** Result of saving a received file. */
internal sealed interface ImportResult {
    /** Also if it had already been saved before. */
    data class Stored(val item: VaultItem) : ImportResult
    data class Rejected(@param:StringRes val reason: Int, val contactName: String? = null) : ImportResult
}

/**
 * Access to what was saved. In High, the screen passes the key it was opened with.
 *
 * Files are saved as they arrived, encrypted, in internal storage; their key is in the DB
 * (definitions.md §15). Decrypted content is never written to disk, except when exporting.
 */
internal class VaultController(
    context: Context,
    private val dataAccess: SecureDataAccess,
    private val engine: MessageEngine = MessageEngine()
) {
    private companion object {
        /** Cleaning must not coincide with a file that was just moved and is not in the DB yet. */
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
        dataAccess.transaction(keyForHigh) { vault.getById(itemId) ?: error("Item not found") }

    /** Deletes and returns the updated list. The row goes first: a file without one is cleaned up by itself. */
    suspend fun delete(item: VaultItem, keyForHigh: ByteArray?): List<VaultItemSummary> {
        dataAccess.transaction(keyForHigh) { vault.deleteById(item.id) }
        return list(keyForHigh)
    }

    /**
     * Saves [file] in the vault. The ratchet only advances once all the content is checked and in place: if
     * anything fails before that, the original attachment can be opened again.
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
            // From here on it is not interrupted: moving the file and saving its key go together.
            return withContext(NonCancellable) {
                filesMutex.withLock { store(file, message, envelope, size, keyForHigh) }
                    .also { IncomingFile.finish(file) } // even if the screen closes: it is no longer there
            }
        } catch (e: AEADBadTagException) {
            return ImportResult.Rejected(R.string.vault_error_damaged)
        }
    }

    private suspend fun store(
        file: File, message: Sk1Message, envelope: String, size: Long, keyForHigh: ByteArray?
    ): ImportResult {
        val stored = File(directory.apply { mkdirs() }, UUID.randomUUID().toString())
        if (!file.renameTo(stored)) throw IOException("Could not move the file")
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
            } catch (e: IOException) { // authentic, but malformed: retrying would not help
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

    /** Decrypts the content into [output]. */
    suspend fun decrypt(item: VaultFile, output: OutputStream) {
        decrypt(File(directory, item.file.storedName), item.file.key, output)
    }

    /** Returns the size of the encrypted body. */
    private suspend fun decrypt(file: File, key: ByteArray, output: OutputStream): Long = withContext(Dispatchers.IO) {
        file.inputStream().use { input: InputStream ->
            if (VltbFile.readHeader(input) !is VltbFile.Header.Valid) throw IOException("Invalid header")
            FileCipher.decrypt(key, input, output, onChunk = { ensureActive() })
        }
    }
}
