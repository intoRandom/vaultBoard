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

/** With no gestures during this time, the view is considered still. */
private const val SETTLED_MS = 200L

/** Current zoom. [offset]: distance from the center of the content to the center of the view. */
internal data class Zoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {

    /** Where the content ends up; at scale 1 it fits entirely in [view]. */
    fun contentRect(view: Size, ratio: Float): Rect {
        val fitted = if (view.width / view.height > ratio) Size(view.height * ratio, view.height)
        else Size(view.width, view.width / ratio)
        val size = fitted * scale
        return Rect(Offset(view.width - size.width, view.height - size.height) / 2f + offset, size)
    }

    /** Within limits: neither smaller than the view, nor with gaps on one side and hidden content on the other. */
    fun within(view: Size, ratio: Float): Zoom {
        val limited = copy(scale = scale.coerceIn(1f, MAX_ZOOM))
        val size = limited.contentRect(view, ratio).size
        val maxX = ((size.width - view.width) / 2).coerceAtLeast(0f)
        val maxY = ((size.height - view.height) / 2).coerceAtLeast(0f)
        return limited.copy(offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY)))
    }

    /** Zooms by [factor] without moving what is under [point] (in the view) and shifts by [pan]. */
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
 * Zooms and moves what [draw] draws, with two fingers, a double tap or by dragging. It does not know what it
 * is: [draw] receives the place taken by the whole content, of proportion [ratio]. With another [contentKey] it
 * returns to scale 1.
 *
 * [onSettled] is called when it stops, with that same place and the view size; it is cancelled if it moves again.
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
        // Rotating the phone changes the limits.
        if (!size.isEmpty()) draw(zoom.within(size, ratio).contentRect(size, ratio))
    }
}
