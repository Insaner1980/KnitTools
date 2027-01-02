package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.finnvek.knittools.domain.calculator.PatternScreenPoint
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.domain.model.READING_LINE_MAX_Y_FRACTION
import com.finnvek.knittools.domain.model.READING_LINE_MIN_Y_FRACTION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternDocumentViewportTest {
    @Test
    fun `calibration only shifts the viewport when the selected line would be obscured`() {
        assertEquals(100, calibrationRevealScrollOffset(100, 210f, 160, 24))
        assertEquals(164, calibrationRevealScrollOffset(100, 300f, 160, 24))
        assertEquals(56, calibrationRevealScrollOffset(100, 80f, 160, 24))
        assertEquals(280, calibrationRevealScrollOffset(100, 300f, 40, 24))
    }

    @Test
    fun `zoomed page passes only the remaining vertical drag to the scroll container`() {
        val page = Size(400f, 800f)

        fun scroll(y: Float) = PatternViewportState(2f, Offset(0f, y)).unconsumedScrollY(page)
        assertEquals(0f, scroll(-390f))
        assertEquals(25f, scroll(-425f))
        assertEquals(-25f, scroll(425f))
    }

    @Test
    fun `viewport starts at identity transform`() {
        val state = PatternViewportState()

        assertEquals(1f, state.scale)
        assertEquals(Offset.Zero, state.offset)
    }

    @Test
    fun `zoom stays between current one and five limits`() {
        val zoomedOut = PatternViewportState(scale = 2f).applyTransform(zoomChange = 0.1f, panChange = Offset.Zero)
        val zoomedIn = PatternViewportState(scale = 2f).applyTransform(zoomChange = 10f, panChange = Offset.Zero)

        assertEquals(1f, zoomedOut.scale)
        assertEquals(5f, zoomedIn.scale)
    }

    @Test
    fun `pinch keeps the page point under the centroid at a bounded scale`() {
        val anchor = Offset(40f, -30f)
        val original = PatternViewportState(scale = 2f, offset = Offset(20f, -10f))
        val pagePoint = (anchor - original.offset) / original.scale
        val zoomed = original.applyTransform(zoomChange = 10f, panChange = Offset.Zero, centroidFromCenter = anchor)

        assertEquals(5f, zoomed.scale)
        assertEquals(anchor, pagePoint * zoomed.scale + zoomed.offset)
        assertEquals(Offset.Zero, PatternViewportState().applyTransform(2f, Offset.Zero).offset)
    }

    @Test
    fun `pan accumulates only while zoomed in`() {
        val zoomed =
            PatternViewportState()
                .applyTransform(zoomChange = 2f, panChange = Offset(12f, -8f))
                .applyTransform(zoomChange = 1f, panChange = Offset(3f, 5f))
        val resetByZoomOut = zoomed.applyTransform(zoomChange = 0.1f, panChange = Offset(100f, 100f))

        assertEquals(Offset(15f, -3f), zoomed.offset)
        assertEquals(Offset.Zero, resetByZoomOut.offset)
    }

    @Test
    fun `panning cannot move the zoomed page outside its frame`() {
        val size = Size(100f, 60f)
        assertEquals(Offset(50f, -30f), PatternViewportState(2f, Offset(500f, -500f)).constrainedTo(size).offset)
        val withinBounds = PatternViewportState(2f, Offset(20f, 15f))
        assertEquals(withinBounds, withinBounds.constrainedTo(size))
    }

    @Test
    fun `double tap reset returns identity transform`() {
        val zoomed = PatternViewportState(scale = 4f, offset = Offset(80f, -20f))

        assertEquals(PatternViewportState(), zoomed.reset())
    }

    @Test
    fun `page index is clamped to rendered document bounds`() {
        assertEquals(0, clampPatternPage(page = -1, pageCount = 4))
        assertEquals(2, clampPatternPage(page = 2, pageCount = 4))
        assertEquals(3, clampPatternPage(page = 8, pageCount = 4))
        assertEquals(0, clampPatternPage(page = 2, pageCount = 0))
    }

    @Test
    fun `bitmap aspect ratio uses a finite positive fallback for invalid dimensions`() {
        assertEquals(2f, patternBitmapAspectRatio(width = 200, height = 100), 0.0001f)
        assertEquals(0.707f, patternBitmapAspectRatio(width = 0, height = 100), 0.0001f)
        assertEquals(0.707f, patternBitmapAspectRatio(width = 100, height = 0), 0.0001f)
    }

    @Test
    fun `viewport creates one center pivot transform for screen and page coordinates`() {
        val viewport = PatternViewportState(scale = 2f, offset = Offset(15f, -25f))
        val transform =
            viewport.toPageCoordinateTransform(
                pageSize = Size(400f, 800f),
                viewportOrigin = Offset(20f, 40f),
            )

        val screenPoint = requireNotNull(transform.pageToScreen(NormalizedPatternPoint(0.25f, 0.75f)))
        val pagePoint = requireNotNull(transform.screenToPage(screenPoint))

        assertEquals(PatternScreenPoint(35f, 815f), screenPoint)
        assertEquals(NormalizedPatternPoint(0.25f, 0.75f), pagePoint)
    }

    @Test
    fun `identity viewport preserves page aspect ratio coordinates`() {
        val wide =
            PatternViewportState().toPageCoordinateTransform(
                pageSize = Size(1_200f, 600f),
                viewportOrigin = Offset(8f, 16f),
            )
        val tall =
            PatternViewportState().toPageCoordinateTransform(
                pageSize = Size(600f, 1_200f),
                viewportOrigin = Offset(8f, 16f),
            )

        assertEquals(PatternScreenPoint(908f, 166f), wide.pageToScreen(NormalizedPatternPoint(0.75f, 0.25f)))
        assertEquals(PatternScreenPoint(458f, 316f), tall.pageToScreen(NormalizedPatternPoint(0.75f, 0.25f)))
    }

    @Test
    fun `handle uses visible right edge and keeps its touch size across pan and zoom`() {
        val page = Size(400f, 600f)
        val viewport = Size(400f, 800f)
        for (scale in listOf(1f, 1.5f, 2f, 3f, 4f, 5f)) {
            val limit = page.width * (scale - 1f) / 2f
            for (panX in listOf(-limit, 0f, limit)) {
                val transform = PatternViewportState(scale, Offset(panX, 40f)).toPageCoordinateTransform(page)
                val position = requireNotNull(readingLineHandlePosition(transform, viewport, 0.5f, 48f, 6f))

                assertEquals(Rect(352f, 316f, 400f, 364f), position.touchBounds)
                assertEquals(340f, position.centerY)
                assertEquals(0.5f, requireNotNull(transform.screenToPage(PatternScreenPoint(400f, position.lineY))).y)
            }
        }
    }

    @Test
    fun `scrolling clips the handle without moving the line in the document`() {
        val viewport = Size(900f, 200f)
        val page = Size(900f, 300f)
        val state = PatternViewportState(2f, Offset(-450f, 15f))
        val transform = state.toPageCoordinateTransform(page, viewportOrigin = Offset(0f, -160f))

        val nearTop = requireNotNull(readingLineHandlePosition(transform, viewport, 0.5f, 48f, 6f))
        val nearBottom = requireNotNull(readingLineHandlePosition(transform, viewport, 0.8f, 48f, 6f))
        assertEquals(Rect(852f, 0f, 900f, 48f), nearTop.touchBounds)
        assertEquals(5f, nearTop.lineY)
        assertEquals(6f, nearTop.centerY)
        assertEquals(Rect(852f, 152f, 900f, 200f), nearBottom.touchBounds)
        assertEquals(185f, nearBottom.lineY)
        assertNull(readingLineHandlePosition(transform, viewport, 0.49f, 48f, 6f))
        assertNull(readingLineHandlePosition(transform, viewport, 0.84f, 48f, 6f))
        assertEquals(0.5f, requireNotNull(transform.screenToPage(PatternScreenPoint(900f, nearTop.lineY))).y)
    }

    @Test
    fun `short visible page can borrow viewport space for its touch target`() {
        val viewport = Size(900f, 200f)
        val transform = PatternViewportState().toPageCoordinateTransform(Size(900f, 30f))
        val position = requireNotNull(readingLineHandlePosition(transform, viewport, 0.5f, 48f, 6f))

        assertEquals(Rect(852f, 0f, 900f, 48f), position.touchBounds)
        assertEquals(15f, position.lineY)
    }

    @Test
    fun `short page keeps the circle on the line while the touch area extends beyond the page`() {
        val viewport = Size(900f, 200f)
        val transform = PatternViewportState().toPageCoordinateTransform(Size(900f, 135f))
        val top = requireNotNull(readingLineHandlePosition(transform, viewport, READING_LINE_MIN_Y_FRACTION, 48f, 6f))
        val bottom =
            requireNotNull(readingLineHandlePosition(transform, viewport, READING_LINE_MAX_Y_FRACTION, 48f, 6f))

        assertEquals(Rect(852f, 0f, 900f, 48f), top.touchBounds)
        assertEquals(6.75f, top.lineY, 0.001f)
        assertEquals(top.lineY, top.centerY)
        assertEquals(6f, top.radius)
        assertEquals(Rect(852f, 104f, 900f, 152f), bottom.touchBounds)
        assertEquals(128.25f, bottom.lineY, 0.001f)
        assertEquals(bottom.lineY, bottom.centerY)
        assertEquals(6f, bottom.radius)
        assertEquals(Rect(0f, 0f, 900f, 135f), bottom.visiblePage)
    }

    @Test
    fun `handle uses only the displacement needed to fit its radius in the viewport`() {
        val viewport = Size(900f, 200f)
        val pages =
            listOf(
                Triple(Size(900f, 70f), PatternViewportState(), Offset.Zero),
                Triple(Size(900f, 900f), PatternViewportState(), Offset.Zero),
                Triple(Size(900f, 1200f), PatternViewportState(), Offset(0f, -300f)),
                Triple(Size(900f, 500f), PatternViewportState(3f, Offset(-200f, 35f)), Offset(0f, -160f)),
            )
        val fractions =
            listOf(READING_LINE_MIN_Y_FRACTION, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, READING_LINE_MAX_Y_FRACTION)
        for ((page, state, origin) in pages) {
            val transform = state.toPageCoordinateTransform(page, origin)
            for (fraction in fractions) {
                val line = requireNotNull(transform.pageToScreen(NormalizedPatternPoint(0.5f, fraction)))
                val position = readingLineHandlePosition(transform, viewport, fraction, 48f, 6f)
                if (line.y in 0f..viewport.height) {
                    val handle = requireNotNull(position)
                    assertEquals(line.y, handle.lineY)
                    assertEquals(line.y.coerceIn(6f, 194f), handle.centerY)
                    assertEquals(48f, handle.touchBounds.width)
                    assertEquals(48f, handle.touchBounds.height)
                    assertTrue(handle.centerY - handle.radius >= handle.touchBounds.top)
                    assertTrue(handle.centerY + handle.radius <= handle.touchBounds.bottom)
                } else {
                    assertNull(position)
                }
            }
        }

        val tinyViewport = Size(900f, 8f)
        val transform = PatternViewportState().toPageCoordinateTransform(Size(900f, 30f))
        val tinyHandle = requireNotNull(readingLineHandlePosition(transform, tinyViewport, 0.1f, 48f, 6f))
        assertEquals(3f, tinyHandle.lineY)
        assertEquals(4f, tinyHandle.centerY)
        assertEquals(4f, tinyHandle.radius)
        assertEquals(Rect(852f, 0f, 900f, 8f), tinyHandle.touchBounds)
    }

    @Test
    fun `counter label stays on the visible page and clear of the handle`() {
        val viewport = Size(400f, 200f)
        val transform = PatternViewportState().toPageCoordinateTransform(viewport)
        val label = IntSize(100, 32)

        fun position(fraction: Float) =
            requireNotNull(readingLineHandlePosition(transform, viewport, fraction, 48f, 6f))

        assertEquals(IntOffset(248, 26), position(0.05f).labelOffset(label, 4f, 16f, 34f))
        assertEquals(IntOffset(248, 142), position(0.95f).labelOffset(label, 4f, 16f, 34f))
        assertEquals(IntOffset(0, 40), position(0.5f).labelOffset(IntSize(370, 32), 4f, 16f, 34f))
        assertNull(position(0.5f).labelOffset(IntSize(401, 32), 4f, 16f, 34f))
        assertNull(position(0.5f).labelOffset(IntSize(100, 97), 4f, 16f, 34f))
    }

    @Test
    fun `focus request waits for its rendered page`() {
        val request = PatternViewportFocusRequest(requestId = 9L, pageIndex = 2, yFraction = 0.7f)

        assertNull(eligiblePatternViewportFocusRequest(currentPage = 1, renderedPageReady = true, request = request))
        assertNull(eligiblePatternViewportFocusRequest(currentPage = 2, renderedPageReady = false, request = request))
        assertEquals(
            request,
            eligiblePatternViewportFocusRequest(
                currentPage = 2,
                renderedPageReady = true,
                request = request,
            ),
        )
    }

    @Test
    fun `focus offset centers bookmark and clamps malformed fractions`() {
        assertEquals(
            300,
            patternViewportFocusScrollOffset(
                pageHeightPx = 1_000,
                viewportHeightPx = 400,
                yFraction = 0.5f,
                scale = 1f,
                translationY = 0f,
            ),
        )
        assertEquals(
            0,
            patternViewportFocusScrollOffset(
                pageHeightPx = 1_000,
                viewportHeightPx = 400,
                yFraction = -5f,
                scale = 1f,
                translationY = 0f,
            ),
        )
    }
}
