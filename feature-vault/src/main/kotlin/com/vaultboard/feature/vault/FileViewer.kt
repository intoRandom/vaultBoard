// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/FileViewer.kt

package com.vaultboard.feature.vault

import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.corei18n.R
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.SecondaryButton
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Un lado mayor gastaría memoria sin verse mejor. */
private const val MAX_IMAGE_SIDE = 2400
private const val PDF_PAGE_WIDTH = 1600
private const val MAX_TEXT_BYTES = 1024 * 1024
private const val HEAD_BYTES = 16

/** Contenido listo para mostrar. */
internal sealed interface FilePreview : AutoCloseable {
    override fun close() = Unit

    class Image(val bitmap: Bitmap) : FilePreview
    class PlainText(val text: String) : FilePreview
    class Pdf(val document: PdfDocument) : FilePreview {
        override fun close() = document.close()
    }

    /** La app no lo sabe mostrar, o el archivo está mal hecho. */
    data object None : FilePreview
}

/** Las páginas se dibujan de una en una: PdfRenderer no admite varias abiertas ni varios hilos. */
internal class PdfDocument(descriptor: ParcelFileDescriptor) : AutoCloseable {
    private val renderer = PdfRenderer(descriptor)
    private val mutex = Mutex()
    private var closed = false
    val pageCount = renderer.pageCount

    @Volatile
    private var closeRequested = false

    /** null si ya se cerró. */
    suspend fun render(index: Int): Bitmap? = try {
        withContext(Dispatchers.IO) { mutex.withLock { if (closed) null else draw(index) } }
    } finally {
        closeIfPending() // también si se canceló
    }

    private fun draw(index: Int): Bitmap = renderer.openPage(index).use { page ->
        val height = (PDF_PAGE_WIDTH.toLong() * page.height / page.width.coerceAtLeast(1))
            .coerceIn(1, PDF_PAGE_WIDTH * 4L).toInt()
        Bitmap.createBitmap(PDF_PAGE_WIDTH, height, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE) // el papel no forma parte del PDF
            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }

    /** Si se está dibujando una página, se cierra al terminar. */
    override fun close() {
        closeRequested = true
        closeIfPending()
    }

    private fun closeIfPending() {
        if (!closeRequested || !mutex.tryLock()) return
        try {
            if (!closed) {
                closed = true
                renderer.close()
            }
        } finally {
            mutex.unlock()
        }
    }
}

/** Descifra [item] en un archivo que solo existe en memoria: nada llega al disco. */
internal suspend fun loadPreview(controller: VaultController, item: VaultFile): FilePreview = withContext(Dispatchers.IO) {
    val memory = Os.memfd_create("vault", 0)
    try {
        // Duplicado: cerrar el flujo no debe cerrar el original.
        ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(memory)).use {
            controller.decrypt(item, it)
        }
        val size = Os.fstat(memory).st_size
        fun read(count: Int): ByteArray {
            Os.lseek(memory, 0, OsConstants.SEEK_SET)
            val bytes = ByteArray(count)
            var filled = 0
            while (filled < count) {
                val read = Os.read(memory, bytes, filled, count - filled)
                if (read <= 0) throw IOException("Lectura incompleta")
                filled += read
            }
            Os.lseek(memory, 0, OsConstants.SEEK_SET)
            return bytes
        }
        when (fileKindOf(read(minOf(size, HEAD_BYTES.toLong()).toInt()))) {
            FileKind.IMAGE -> attempt {
                val source = ImageDecoder.createSource {
                    AssetFileDescriptor(ParcelFileDescriptor.dup(memory), 0, size)
                }
                FilePreview.Image(ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val largest = maxOf(info.size.width, info.size.height)
                    if (largest > MAX_IMAGE_SIDE) decoder.setTargetSize(
                        (info.size.width * MAX_IMAGE_SIDE / largest).coerceAtLeast(1),
                        (info.size.height * MAX_IMAGE_SIDE / largest).coerceAtLeast(1)
                    )
                })
            }
            FileKind.PDF -> attempt {
                val descriptor = ParcelFileDescriptor.dup(memory)
                try {
                    FilePreview.Pdf(PdfDocument(descriptor))
                } catch (e: Exception) { // dañado o con contraseña
                    descriptor.close()
                    throw e
                }
            }
            FileKind.OTHER ->
                (if (size <= MAX_TEXT_BYTES) textOf(read(size.toInt())) else null)
                    ?.let { FilePreview.PlainText(it) } ?: FilePreview.None
        }
    } finally {
        Os.close(memory)
    }
}

private inline fun attempt(show: () -> FilePreview): FilePreview = try {
    show()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    FilePreview.None
}

@Composable
internal fun FilePreviewBlock(preview: FilePreview) {
    DisposableEffect(preview) { onDispose { preview.close() } }
    when (preview) {
        is FilePreview.Image -> FullWidthImage(preview.bitmap, stringResource(R.string.vault_image))
        is FilePreview.PlainText -> SelectionContainer { Text(preview.text) }
        is FilePreview.Pdf -> PdfPages(preview.document)
        is FilePreview.None -> DescriptionText(stringResource(R.string.vault_no_preview))
    }
}

@Composable
private fun FullWidthImage(bitmap: Bitmap, description: String) {
    Image(
        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
        contentDescription = description,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth()
    )
}

private sealed interface PageState {
    data object Loading : PageState
    data object Failed : PageState
    class Ready(val bitmap: Bitmap) : PageState
}

@Composable
private fun PdfPages(document: PdfDocument) {
    var index by remember(document) { mutableIntStateOf(0) }
    val page by produceState<PageState>(PageState.Loading, document, index) {
        value = PageState.Loading
        value = try {
            document.render(index)?.let { PageState.Ready(it) } ?: PageState.Failed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PageState.Failed
        }
    }
    val label = stringResource(R.string.vault_page, index + 1, document.pageCount)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (val current = page) {
            is PageState.Loading -> LoadingBlock(stringResource(R.string.loading))
            is PageState.Failed -> ErrorText(stringResource(R.string.vault_page_failed))
            is PageState.Ready -> FullWidthImage(current.bitmap, label)
        }
        DescriptionText(label)
        if (document.pageCount > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(
                    stringResource(R.string.vault_page_previous), onClick = { index-- },
                    modifier = Modifier.weight(1f), enabled = index > 0
                )
                SecondaryButton(
                    stringResource(R.string.vault_page_next), onClick = { index++ },
                    modifier = Modifier.weight(1f), enabled = index < document.pageCount - 1
                )
            }
        }
    }
}
