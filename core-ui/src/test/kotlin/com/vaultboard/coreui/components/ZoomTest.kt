package com.vaultboard.coreui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomTest {

    private val view = Size(1000f, 2000f)
    private val center = Offset(500f, 1000f)

    @Test
    fun startsFitted_andCentered() {
        assertEquals(Rect(0f, 500f, 1000f, 1500f), Zoom().contentRect(view, 1f))
        assertEquals(Rect(250f, 0f, 750f, 2000f), Zoom().contentRect(view, 0.25f))
    }

    @Test
    fun scale_staysBetweenFittedAndMaximum() {
        assertEquals(Zoom(), Zoom().transformed(0.1f, center, Offset.Zero, view, 1f))
        assertEquals(MAX_ZOOM, Zoom().transformed(50f, center, Offset.Zero, view, 1f).scale)
    }

    @Test
    fun content_neverLeavesTheView() {
        // A escala 1 no hay nada oculto: arrastrar no lo mueve.
        assertEquals(Zoom(), Zoom().transformed(1f, center, Offset(300f, 300f), view, 1f))

        val far = Zoom(4f).transformed(1f, center, Offset(99_999f, -99_999f), view, 1f).contentRect(view, 1f)
        assertEquals(0f, far.left)
        assertEquals(view.height, far.bottom)
    }

    @Test
    fun zooming_keepsThePointUnderTheFingers() {
        val point = Offset(700f, 1100f)
        val before = Zoom(2f).contentRect(view, 1f)
        val after = Zoom(2f).transformed(1.5f, point, Offset.Zero, view, 1f).contentRect(view, 1f)
        assertEquals((point.x - before.left) / before.width, (point.x - after.left) / after.width, 0.001f)
        assertEquals((point.y - before.top) / before.height, (point.y - after.top) / after.height, 0.001f)
    }

    @Test
    fun doubleTap_alternates() {
        val zoomed = Zoom().toggled(center, view, 1f)
        assertEquals(DOUBLE_TAP_ZOOM, zoomed.scale)
        assertEquals(Zoom(), zoomed.toggled(center, view, 1f))
    }

    @Test
    fun rotating_bringsTheContentBackInside() {
        val rotated = Size(2000f, 1000f)
        val atTheTop = Zoom(2f).transformed(1f, center, Offset(0f, 9_999f), Size(1000f, 1200f), 0.5f)
        assertEquals(600f, atTheTop.offset.y) // límite en vertical
        assertEquals(0f, Zoom(2f, atTheTop.offset).within(rotated, 0.5f).contentRect(rotated, 0.5f).top)
    }
}
