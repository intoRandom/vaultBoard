// feature-vault/src/main/kotlin/com/vaultboard/feature/vault/FileViewer.kt

package com.vaultboard.feature.vault

import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toAndroidRectF
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vaultboard.coredomain.model.VaultFile
import com.vaultboard.corei18n.R
import com.vaultboard.coresession.files.decodeReducedImage
import com.vaultboard.coreui.components.DescriptionText
import com.vaultboard.coreui.components.ErrorText
import com.vaultboard.coreui.components.FullScreen
import com.vaultboard.coreui.components.LoadingBlock
import com.vaultboard.coreui.components.SecondaryButton
import com.vaultboard.coreui.components.ZoomableBox
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val PDF_PAGE_WIDTH = 1600
private const val MAX_TEXT_BYTES = 1024 * 1024
private const val HEAD_BYTES = 16

/** Contenido listo para mostrar. */
internal sealed interface FilePreview : AutoCloseable {
    override fun close() = Unit

    class Image(val bitmap: Bitmap) : FilePreview
    class PlainText(val pages: List<String>) : FilePreview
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

    /** La página entera; null si ya se cerró. */
    suspend fun render(index: Int): Bitmap? = drawing(index) { page ->
        val height = (PDF_PAGE_WIDTH.toLong() * page.height / page.width.coerceAtLeast(1))
            .coerceIn(1, PDF_PAGE_WIDTH * 4L).toInt()
        draw(page, PDF_PAGE_WIDTH, height, transform = null)
    }

    /** Solo [area] (fracciones de la página, de 0 a 1), a [width] × [height] píxeles; null si ya se cerró. */
    suspend fun render(index: Int, area: Rect, width: Int, height: Int): Bitmap? = drawing(index) { page ->
        draw(page, width, height, Matrix().apply {
            setTranslate(-area.left * page.width, -area.top * page.height)
            postScale(width / (area.width * page.width), height / (area.height * page.height))
        })
    }

    private suspend fun drawing(index: Int, draw: (PdfRenderer.Page) -> Bitmap): Bitmap? = try {
        withContext(Dispatchers.IO) { mutex.withLock { if (closed) null else renderer.openPage(index).use(draw) } }
    } finally {
        closeIfPending() // también si se canceló
    }

    private fun draw(page: PdfRenderer.Page, width: Int, height: Int, transform: Matrix?): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(Color.WHITE) // el papel no forma parte del PDF
            page.render(it, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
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
                FilePreview.Image(decodeReducedImage(source))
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
                    ?.let { FilePreview.PlainText(textPages(it)) } ?: FilePreview.None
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
        is FilePreview.Image -> ImageView(preview.bitmap)
        is FilePreview.PlainText -> TextPages(preview.pages)
        is FilePreview.Pdf -> PdfPages(preview.document)
        is FilePreview.None -> DescriptionText(stringResource(R.string.vault_no_preview))
    }
}

/** Los controles van encima: al pasar de página se empieza a leer desde arriba. */
@Composable
internal fun TextPages(pages: List<String>) {
    var index by remember(pages) { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (pages.size > 1) PageControls(index, pages.size, onChange = { index = it })
        SelectionContainer { Text(pages[index]) }
    }
}

/** Proporción de una hoja A4 vertical: hueco que se reserva antes de conocer el contenido. */
private const val UNKNOWN_RATIO = 210f / 297f

/** Una imagen más alargada queda entera dentro del marco: sin límite, su alto cerraría la app. */
private const val MAX_FRAME_RATIO = 4f

/**
 * Marco único del visor: ocupa su sitio desde el principio para que nada salte al cargar. [bitmap] es lo
 * último que se pudo mostrar; [onOpen], tocarlo; [overlay] se dibuja encima (carga o error).
 */
@Composable
internal fun PreviewFrame(
    bitmap: Bitmap?,
    description: String?,
    onOpen: (() -> Unit)? = null,
    overlay: (@Composable () -> Unit)? = null
) {
    val ratio = (bitmap?.ratio ?: UNKNOWN_RATIO).coerceIn(1 / MAX_FRAME_RATIO, MAX_FRAME_RATIO)
    Box(
        modifier = Modifier.fillMaxWidth().aspectRatio(ratio).background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (onOpen == null) Modifier
                else Modifier.clickable(onClickLabel = stringResource(R.string.vault_full_screen), onClick = onOpen)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = description,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
        overlay?.invoke()
    }
}

@Composable
private fun ImageView(bitmap: Bitmap) {
    var fullScreen by remember(bitmap) { mutableStateOf(false) }
    val description = stringResource(R.string.vault_image)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PreviewFrame(bitmap, description, onOpen = { fullScreen = true })
        DescriptionText(stringResource(R.string.vault_full_screen_hint))
    }
    if (fullScreen) FullScreenPreview(onClose = { fullScreen = false }) {
        ZoomableBox(bitmap, bitmap.ratio, description, Modifier.fillMaxSize()) { drawBitmap(bitmap, it) }
    }
}

/** Contenido ampliable y, debajo, [controls] y Cerrar. */
@Composable
private fun FullScreenPreview(
    onClose: () -> Unit,
    controls: @Composable () -> Unit = {},
    content: @Composable () -> Unit
) = FullScreen(onClose) {
    Column {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            controls()
            SecondaryButton(stringResource(R.string.action_close), onClick = onClose)
        }
    }
}

private val Bitmap.ratio get() = width.toFloat() / height

private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)

/** Con decimales: redondear a píxeles movería la zona nítida respecto a la página. */
private fun DrawScope.drawBitmap(bitmap: Bitmap, place: Rect) =
    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null, place.toAndroidRectF(), smooth)

/** [index]: página a la que corresponde [bitmap]; null si no se pudo dibujar. */
private class ShownPage(val index: Int, val bitmap: Bitmap?)

/** [area] de la página (fracciones), dibujada a la resolución de la pantalla. */
private class SharpArea(val area: Rect, val bitmap: Bitmap)

private suspend fun orNull(draw: suspend () -> Bitmap?): Bitmap? = try {
    draw()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

@Composable
private fun PdfPages(document: PdfDocument) {
    var index by remember(document) { mutableIntStateOf(0) }
    var fullScreen by remember(document) { mutableStateOf(false) }
    // La página anterior sigue a la vista hasta que la nueva está dibujada.
    var shown by remember(document) { mutableStateOf<ShownPage?>(null) }
    LaunchedEffect(document, index) { shown = ShownPage(index, orNull { document.render(index) }) }

    val page = shown
    val overlay: (@Composable () -> Unit)? = when {
        page == null -> { { LoadingBlock(stringResource(R.string.loading)) } }
        page.bitmap == null -> { { ErrorText(stringResource(R.string.vault_page_failed)) } }
        else -> null
    }
    val controls: @Composable () -> Unit = { PageControls(index, document.pageCount, onChange = { index = it }) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PreviewFrame(
            page?.bitmap,
            description = page?.let { stringResource(R.string.vault_page, it.index + 1, document.pageCount) },
            onOpen = { fullScreen = true },
            overlay = overlay
        )
        DescriptionText(stringResource(R.string.vault_full_screen_hint))
        controls()
    }
    if (fullScreen) FullScreenPreview(onClose = { fullScreen = false }, controls) {
        if (page?.bitmap != null) ZoomablePage(document, page.index, page.bitmap) else overlay?.invoke()
    }
}

@Composable
private fun PageControls(index: Int, count: Int, onChange: (Int) -> Unit) {
    DescriptionText(stringResource(R.string.vault_page, index + 1, count))
    if (count > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(
                stringResource(R.string.vault_page_previous), onClick = { onChange(index - 1) },
                modifier = Modifier.weight(1f), enabled = index > 0
            )
            SecondaryButton(
                stringResource(R.string.vault_page_next), onClick = { onChange(index + 1) },
                modifier = Modifier.weight(1f), enabled = index < count - 1
            )
        }
    }
}

/** Al parar de ampliar, dibuja encima lo que se ve con más detalle que [bitmap], la página entera. */
@Composable
private fun ZoomablePage(document: PdfDocument, index: Int, bitmap: Bitmap) {
    var sharp by remember(bitmap) { mutableStateOf<SharpArea?>(null) }
    ZoomableBox(
        contentKey = bitmap,
        ratio = bitmap.ratio,
        description = stringResource(R.string.vault_page, index + 1, document.pageCount),
        modifier = Modifier.fillMaxSize(),
        onSettled = { content, view ->
            val visible = content.intersect(Rect(Offset.Zero, view))
            sharp = if (content.width <= bitmap.width || visible.isEmpty) null else {
                val area = Rect(
                    (visible.left - content.left) / content.width, (visible.top - content.top) / content.height,
                    (visible.right - content.left) / content.width, (visible.bottom - content.top) / content.height
                )
                orNull {
                    document.render(
                        index, area, visible.width.roundToInt().coerceAtLeast(1), visible.height.roundToInt().coerceAtLeast(1)
                    )
                }?.let { SharpArea(area, it) }
            }
        }
    ) { content ->
        drawBitmap(bitmap, content)
        sharp?.let {
            drawBitmap(
                it.bitmap, Rect(
                    content.left + it.area.left * content.width, content.top + it.area.top * content.height,
                    content.left + it.area.right * content.width, content.top + it.area.bottom * content.height
                )
            )
        }
    }
}
