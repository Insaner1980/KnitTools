package com.finnvek.knittools.ui.screens.counter

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoViewportStateTest {
    @Test
    fun pinchKeepsTheImagePointUnderTheFingersWhilePanning() {
        val pivot = Offset(100f, 200f)
        val zoomed = PhotoViewportState().transform(2f, Offset(10f, 0f), viewport, portrait, pivot)
        assertEquals(Offset(110f, 100f), zoomed.offset(viewport, portrait))
        val next = zoomed.transform(1.5f, Offset.Zero, viewport, portrait, pivot)
        val moved = next.offset(viewport, portrait)
        assertEquals(215f, moved.x, 0.001f)
        assertEquals(200f, moved.y, 0.001f)
    }

    private val viewport = Size(400f, 600f)
    private val portrait = Size(800f, 1200f)

    @Test
    fun `buttons share current zoom and clamp to actionable boundaries`() {
        var state = PhotoViewportState()
        assertEquals(100, state.zoomPercent)
        assertFalse(state.canZoomOut)
        assertTrue(state.canZoomIn)

        for (percent in 125..500 step 25) {
            state = state.zoomBy(0.25f, viewport, portrait)
            assertEquals(percent, state.zoomPercent)
        }
        assertFalse(state.canZoomIn)
        assertEquals(state, state.zoomBy(0.25f, viewport, portrait))

        for (percent in 475 downTo 100 step 25) {
            state = state.zoomBy(-0.25f, viewport, portrait)
            assertEquals(percent, state.zoomPercent)
        }
        assertEquals(PhotoViewportState(), state.zoomBy(-0.25f, viewport, portrait))
        val pinched = state.transform(1.37f, Offset.Zero, viewport, portrait)
        assertEquals(162, pinched.zoomBy(0.25f, viewport, portrait).zoomPercent)
        assertEquals(101, state.transform(1.001f, Offset.Zero, viewport, portrait).zoomPercent)
        assertEquals(499, state.transform(4.999f, Offset.Zero, viewport, portrait).zoomPercent)
        assertEquals(state, state.transform(Float.NaN, Offset.Zero, viewport, portrait))
    }

    @Test
    fun `button magnification keeps viewed area and resetting to fit clears pan`() {
        val panned = PhotoViewportState().transform(2f, Offset(40f, -80f), viewport, portrait)
        val enlarged = panned.zoomBy(0.25f, viewport, portrait)
        assertEquals(Offset(45f, -90f), enlarged.offset(viewport, portrait))
        assertEquals(
            panned.offset(viewport, portrait),
            enlarged.zoomBy(-0.25f, viewport, portrait).offset(viewport, portrait),
        )
        assertEquals(PhotoViewportState(), panned.zoomBy(-1f, viewport, portrait))
        assertEquals(PhotoViewportState(), panned.transform(0.1f, Offset(90f, 90f), viewport, portrait))
    }

    @Test
    fun `bounds follow real image dimensions across wide and tall viewports`() {
        val hugePan = Offset(1600f, -1600f)
        val wide = Size(800f, 200f)
        val tall = Size(200f, 1200f)
        val wideZoom = PhotoViewportState().transform(2f, hugePan, viewport, wide)
        val tallZoom = PhotoViewportState().transform(2f, hugePan, viewport, tall)
        val wideOffset = wideZoom.offset(viewport, wide)
        val tallOffset = tallZoom.offset(viewport, tall)
        assertEquals(200f, wideOffset.x, 0.001f)
        assertEquals(0f, wideOffset.y, 0.001f)
        assertEquals(0f, tallOffset.x, 0.001f)
        assertEquals(-300f, tallOffset.y, 0.001f)

        val landscape = Size(800f, 400f)
        assertEquals(0f, tallZoom.offset(landscape, tall).x, 0.001f)
        assertEquals(-200f, tallZoom.offset(landscape, tall).y, 0.001f)
        assertEquals(Offset.Zero, PhotoViewportState().transform(1f, hugePan, viewport, wide).offset(viewport, wide))
    }
}
