// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/FileExporter.kt

package com.vaultboard.feature.vault

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import com.vaultboard.coredomain.model.VaultFile
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copia descifrada en Descargas: a partir de ahí, vaultBoard ya no la protege. */
internal suspend fun exportToDownloads(context: Context, controller: VaultController, item: VaultFile) =
    withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, item.file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, item.file.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.MediaColumns.IS_PENDING, 1) // invisible para otras apps hasta completarse
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore no creó el archivo")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("MediaStore no abrió el archivo")
            output.use { controller.decrypt(item, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Throwable) { // también si se cancela: no debe quedar una copia a medias
            resolver.delete(uri, null, null)
            throw e
        }
    }
