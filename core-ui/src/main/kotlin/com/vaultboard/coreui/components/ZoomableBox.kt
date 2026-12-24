// core-ui/src/main/kotlin/com/vaultboard/coreui/components/ZoomableBox.kt

package com.vaultboard.coreui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.delay

internal const val MAX_ZOOM = 5f
internal const val DOUBLE_TAP_ZOOM = 2.5f

/** Sin gestos durante este tiempo, la vista se considera quieta. */
private const val SETTLED_MS = 200L

/** Ampliación actual. [offset]: distancia del centro del contenido al centro de la vista. */
internal data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {

    /** Dónde queda el contenido, que a escala 1 cabe entero en [view]. */
    fun contentRect(view: Size, ratio: Float): Rect {
        val fitted = if (view.width / view.height > ratio) Size(view.height * ratio, view.height)
        else Size(view.width, view.width / ratio)
        val size = fitted * scale
        return Rect(Offset(view.width - size.width, view.height - size.height) / 2f + offset, size)
    }

    /** Dentro de los límites: ni más pequeño que la vista, ni con huecos a un lado y contenido oculto al otro. */
    fun within(view: Size, ratio: Float): Zoom {
        val limited = copy(scale = scale.coerceIn(1f, MAX_ZOOM))
        val size = limited.contentRect(view, ratio).size
        val maxX = ((size.width - view.width) / 2).coerceAtLeast(0f)
        val maxY = ((size.height - view.height) / 2).coerceAtLeast(0f)
        return limited.copy(offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY)))
    }

    /** Amplía por [factor] sin mover lo que hay bajo [point] (en la vista) y desplaza [pan]. */
    fun transformed(factor: Float, point: Offset, pan: Offset, view: Size, ratio: Float): Zoom {
        val newScale = (scale * factor).coerceIn(1f, MAX_ZOOM)
        val fromCenter = point - Offset(view.width, view.height) / 2f
        val newOffset = fromCenter - (fromCenter - offset) * (newScale / scale) + pan
        return Zoom(newScale, newOffset).within(view, ratio)
    }

    fun toggled(point: Offset, view: Size, ratio: Float): Zoom =
        if (scale > 1f) Zoom() else transformed(DOUBLE_TAP_ZOOM, point, Offset.Zero, view, ratio)
}

/**
 * Amplía y desplaza lo que dibuja [draw], con dos dedos, doble toque o arrastrando. No sabe qué es: [draw]
 * recibe el sitio que ocupa todo el contenido, de proporción [ratio]. Con otra [contentKey] vuelve a escala 1.
 *
 * [onSettled] se llama al parar, con ese mismo sitio y el tamaño de la vista; se cancela si se vuelve a mover.
 */
@Composable
fun ZoomableBox(
    contentKey: Any,
    ratio: Float,
    description: String,
    modifier: Modifier = Modifier,
    onSettled: suspend (content: Rect, view: Size) -> Unit = { _, _ -> },
    draw: DrawScope.(content: Rect) -> Unit
) {
    var view by remember { mutableStateOf(Size.Zero) }
    var zoom by remember(contentKey) { mutableStateOf(Zoom()) }
    val currentOnSettled by rememberUpdatedState(onSettled)

    LaunchedEffect(contentKey, ratio, view, zoom) {
        if (view.isEmpty()) return@LaunchedEffect
        delay(SETTLED_MS)
        currentOnSettled(zoom.within(view, ratio).contentRect(view, ratio), view)
    }

    Canvas(
        modifier
            .clipToBounds()
            .semantics { contentDescription = description }
            .onSizeChanged { view = it.toSize() }
            .pointerInput(contentKey, ratio) {
                detectTapGestures(onDoubleTap = { zoom = zoom.toggled(it, size.toSize(), ratio) })
            }
            .pointerInput(contentKey, ratio) {
                detectTransformGestures { centroid, pan, factor, _ ->
                    zoom = zoom.transformed(factor, centroid, pan, size.toSize(), ratio)
                }
            }
    ) {
        // Al girar el teléfono cambian los límites.
        if (!size.isEmpty()) draw(zoom.within(size, ratio).contentRect(size, ratio))
    }
}
