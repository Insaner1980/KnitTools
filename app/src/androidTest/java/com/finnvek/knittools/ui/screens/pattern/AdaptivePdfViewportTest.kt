package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.percentOffset
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.domain.model.READING_LINE_MAX_Y_FRACTION
import com.finnvek.knittools.ui.pinchZoomIn
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/** Synthetic page geometry uses the production viewport and pointer-to-page transform. */
class AdaptivePdfViewportTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun normalizedGeometryZoomAndScrollSurviveResizeAndSavedStateRestoration() {
        var size by mutableStateOf(360 to 700)
        var layout: PatternViewportLayout? = null
        val page = ImageBitmap(400, 1000)
        val restoration = StateRestorationTester(rule)
        restoration.setContent {
            // Keep the synthetic viewport sizes independent of the test device's display density.
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                KnitToolsTheme(isDarkTheme = false) {
                    Box(Modifier.requiredSize(size.first.dp, size.second.dp)) {
                        PatternDocumentViewport(
                            renderedBitmapProvider = { page },
                            contentDescription = "Synthetic page",
                            modifier = Modifier.fillMaxSize().testTag("reader"),
                            overlay = { viewport ->
                                layout = viewport
                                Canvas(Modifier.fillMaxSize()) {
                                    drawCircle(Color.Red, 8f, Offset(this.size.width * 0.4f, this.size.height * 0.6f))
                                }
                            },
                        )
                    }
                }
            }
        }
        val reader = rule.onNodeWithTag("reader")
        reader.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, height * 0.2f))
            advanceEventTime(250)
            up()
        }
        val scrollMatcher =
            androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(
                SemanticsProperties.VerticalScrollAxisRange,
            )
        val beforeScroll =
            rule
                .onNode(
                    scrollMatcher,
                ).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
                .value()
        assertTrue(beforeScroll > 0)
        val anchor = beforeScroll / checkNotNull(layout).coordinateTransform.pageHeight
        reader.pinchZoomIn()
        rule.waitForIdle()
        val scale = checkNotNull(layout).state.scale
        assertTrue("Pinch changes the viewport", scale > 1f)
        var checkedPixels = 0
        for (next in listOf(800 to 270, 800 to 1100, 1280 to 670, 360 to 700)) {
            rule.runOnIdle { size = next }
            rule.waitForIdle()
            val viewport = checkNotNull(layout)
            assertEquals(scale, viewport.state.scale, 0.01f)
            val point = NormalizedPatternPoint(0.4f, 0.6f)
            val screen = checkNotNull(viewport.coordinateTransform.pageToScreen(point))
            val roundTrip = checkNotNull(viewport.coordinateTransform.screenToPage(screen))
            assertEquals(point.x, roundTrip.x, 0.0001f)
            assertEquals(point.y, roundTrip.y, 0.0001f)
            val range =
                rule
                    .onNode(
                        scrollMatcher,
                    ).fetchSemanticsNode()
                    .config[SemanticsProperties.VerticalScrollAxisRange]
            val expected = (anchor * viewport.coordinateTransform.pageHeight).coerceAtMost(range.maxValue())
            assertTrue("Page anchor after $next", abs(expected - range.value()) < 3f)
            val image = reader.captureToImage()
            val node = reader.fetchSemanticsNode()
            val x = screen.x.toInt()
            val y = (screen.y - range.value()).toInt()
            val visibleBounds = rule.onRoot().fetchSemanticsNode().boundsInRoot
            // Oversized synthetic viewports include pixels outside the physical window that Android does not draw.
            val visiblePoint = node.positionInRoot + Offset(x.toFloat(), y.toFloat())
            if (x in 1 until image.width - 1 && y in 1 until image.height - 1 && visibleBounds.contains(visiblePoint)) {
                val pixel = image.toPixelMap()[x, y]
                // Device capture can map the solid red marker below 0.9; verify its position and red hue.
                assertTrue(
                    "Overlay at $next: pixel=$pixel expected=($x,$y)",
                    pixel.red > 0.8f && pixel.green < 0.1f && pixel.blue < 0.1f,
                )
                checkedPixels++
            }
        }
        assertTrue("At least one transformed marker was visually checked", checkedPixels > 0)
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertEquals(scale, checkNotNull(layout).state.scale, 0.01f)
        val range = rule.onNode(scrollMatcher).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(abs(anchor * checkNotNull(layout).coordinateTransform.pageHeight - range.value()) < 3f)
    }

    @Test
    fun resizeCancelsAnInterruptedStrokeWithoutCommittingOrApplyingTheTransformTwice() {
        var width by mutableStateOf(360)
        var layout: PatternViewportLayout? = null
        var started: NormalizedPatternPoint? = null
        var commits = 0
        var cancels = 0
        rule.setContent {
            KnitToolsTheme(isDarkTheme = true) {
                Box(Modifier.requiredSize(width.dp, 400.dp)) {
                    PatternDocumentViewport(
                        renderedBitmapProvider = { ImageBitmap(400, 400) },
                        contentDescription = "Synthetic page",
                        modifier = Modifier.fillMaxSize(),
                        interactionOverlay = {
                            layout = it
                            PatternAnnotationInputOverlay(
                                activeTool = PatternAnnotationTool.PEN,
                                coordinateTransform = it.coordinateTransform,
                                viewportScale = it.state.scale,
                                pressureEnabled = false,
                                actions =
                                    PatternAnnotationInputActions(
                                        { point, _ -> started = point },
                                        {},
                                        { commits++ },
                                        { cancels++ },
                                        {},
                                        {},
                                    ),
                                modifier = Modifier.fillMaxSize().testTag("drawing"),
                            )
                        },
                    )
                }
            }
        }
        rule.onNodeWithTag("drawing").performTouchInput { down(percentOffset(0.4f, 0.6f)) }
        rule.runOnIdle { width = 800 }
        rule.waitForIdle()
        assertEquals(0, commits)
        assertTrue(cancels > 0)
        assertEquals(0.4f, checkNotNull(started).x, 0.01f)
        assertEquals(0.6f, checkNotNull(started).y, 0.01f)
        assertEquals(800 * rule.density.density, checkNotNull(layout).coordinateTransform.pageWidth, 1f)
        rule.onNodeWithTag("drawing").performTouchInput { up() }
        assertEquals(0, commits)
    }

    @Test
    fun zoomedHandleOwnsTheDragWithoutMovingThePage() {
        var preview by mutableStateOf(0.5f)
        var committed = 0.5f
        var cancels = 0
        var layout: PatternViewportLayout? = null
        var lineArgb = 0
        var expectedThickness = 0f
        val page = ImageBitmap(400, 400)
        rule.setContent {
            KnitToolsTheme {
                lineArgb = MaterialTheme.colorScheme.primary.toArgb()
                expectedThickness = with(LocalDensity.current) { 2.dp.toPx() }
                PatternDocumentViewport(
                    renderedBitmapProvider = { page },
                    contentDescription = "Synthetic chart",
                    modifier = Modifier.size(360.dp).testTag("reader"),
                    readingLine =
                        PatternReadingLine(
                            yFraction = preview,
                            followingCurrentRow = false,
                            actions =
                                ReadingLineOverlayActions(
                                    onDragStart = {},
                                    onYFractionChange = { preview = it },
                                    onYFractionCommit = {
                                        preview = it
                                        committed = it
                                    },
                                    onDragCancel = {
                                        cancels++
                                        preview = committed
                                    },
                                ),
                        ),
                    overlay = { viewport ->
                        layout = viewport
                        ReadingLineOverlay(
                            yFraction = preview,
                            modifier = Modifier.fillMaxSize(),
                            pageScale = viewport.state.scale,
                        )
                    },
                )
            }
        }

        val reader = rule.onNodeWithTag("reader")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val handle = rule.onNodeWithContentDescription(context.getString(R.string.pattern_horizontal_reading_line))

        fun strokeThickness(): Int {
            val pixels = reader.captureToImage().toPixelMap()
            return (0 until pixels.height).count { y -> pixels[pixels.width / 2, y].toArgb() == lineArgb }
        }

        fun checkStroke() {
            val measured = strokeThickness()
            assertTrue(
                "Expected ${expectedThickness}px stroke, measured ${measured}px",
                measured > 0 && abs(measured - expectedThickness) <= 2f,
            )
        }

        fun dragAndCheck(deltaY: Float) {
            rule.waitForIdle()
            val before = requireNotNull(layout)
            val initial = committed
            handle.assertIsDisplayed().assertWidthIsEqualTo(48.dp)
            assertEquals(
                reader.fetchSemanticsNode().boundsInRoot.right,
                handle.fetchSemanticsNode().boundsInRoot.right,
                1f,
            )
            handle.performTouchInput {
                val start = center + Offset(0f, 10f)
                swipe(start, start + Offset(-8f, deltaY), durationMillis = 350)
            }
            rule.runOnIdle {
                val scaledHeight = before.coordinateTransform.pageHeight * before.state.scale
                assertEquals(initial + deltaY / scaledHeight, committed, 0.001f)
                assertEquals(before, layout)
            }
        }

        checkStroke()
        dragAndCheck(50f)
        reader.pinchZoomIn()
        rule.waitForIdle()
        val zoomed = requireNotNull(layout)
        assertTrue(zoomed.state.scale > 1f)
        checkStroke()
        reader.performTouchInput { swipe(center, center + Offset(225f, 0f), durationMillis = 350) }
        rule.waitForIdle()
        val panned = requireNotNull(layout)
        assertTrue("A drag outside the handle pans the page", panned.state.offset.x > zoomed.state.offset.x)
        dragAndCheck(-85f)

        repeat(3) { reader.pinchZoomIn() }
        rule.waitForIdle()
        assertEquals(5f, requireNotNull(layout).state.scale)
        checkStroke()
        reader.performTouchInput { swipe(center, center - Offset(340f, 0f), durationMillis = 350) }
        dragAndCheck(50f)
        dragAndCheck(-50f)

        val initial = committed
        val coordinates = handle.fetchSemanticsNode().boundsInRoot.center - reader.fetchSemanticsNode().positionInRoot
        reader.performTouchInput {
            down(0, coordinates)
            for (dy in 20..100 step 20) moveTo(0, coordinates - Offset(0f, dy.toFloat()))
        }
        rule.runOnIdle { assertTrue(preview < initial) }
        reader.performTouchInput {
            down(1, center)
            up(1)
            up(0)
        }
        rule.runOnIdle {
            assertEquals(1, cancels)
            assertEquals(initial, committed)
            assertEquals(initial, preview)
        }
    }

    @Test
    fun calibrationRevealsPausedLineAfterActiveScrollEnds() {
        var enteringNumber by mutableStateOf(false)
        var lineFraction by mutableStateOf(0.6f)
        val page = ImageBitmap(300, 600)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.setContent {
            KnitToolsTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { page },
                    contentDescription = "Synthetic chart",
                    modifier = Modifier.size(300.dp, if (enteringNumber) 140.dp else 240.dp).testTag("reader"),
                    readingLine =
                        PatternReadingLine(
                            yFraction = lineFraction,
                            followingCurrentRow = false,
                            followingPaused = true,
                            actions = ReadingLineOverlayActions({}, {}, {}, {}),
                        ),
                    revealReadingLineOnResize = enteringNumber,
                )
            }
        }
        val reader = rule.onNodeWithTag("reader")
        val handle = rule.onNodeWithContentDescription(context.getString(R.string.pattern_horizontal_reading_line))
        reader.performTouchInput {
            down(center)
            moveTo(center - Offset(0f, height * 0.25f))
        }
        rule.runOnIdle { enteringNumber = true }
        handle.assertDoesNotExist()
        rule.runOnIdle { lineFraction = 0.85f }
        handle.assertDoesNotExist()
        reader.performTouchInput {
            advanceEventTime(250)
            up()
        }
        handle.assertIsDisplayed()
        assertEquals(
            context.getString(R.string.pattern_reading_line_paused_state, 85),
            handle.fetchSemanticsNode().config[SemanticsProperties.StateDescription],
        )
    }

    @Test
    fun counterLabelKeepsItsSizeAndFollowsTheVisibleLine() {
        var fraction by mutableStateOf(0.5f)
        var layout: PatternViewportLayout? = null
        val page = ImageBitmap(400, 400)
        val countSlot = MainCounterCountSlot(99_999, MainCounterLabelType.CUSTOM, "Lace pattern repeats")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val labelText =
            context.getString(R.string.main_counter_custom_current_format, countSlot.customLabel, countSlot.count)
        rule.setContent {
            KnitToolsTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { page },
                    contentDescription = "Synthetic chart",
                    modifier = Modifier.size(360.dp).testTag("reader"),
                    readingLine =
                        PatternReadingLine(
                            yFraction = fraction,
                            followingCurrentRow = false,
                            actions = ReadingLineOverlayActions({}, {}, {}, {}),
                            countSlot = countSlot,
                        ),
                    overlay = { viewport ->
                        layout = viewport
                        ReadingLineOverlay(fraction, Modifier.fillMaxSize(), pageScale = viewport.state.scale)
                    },
                )
            }
        }

        val reader = rule.onNodeWithTag("reader")
        val label = rule.onNodeWithText(labelText)
        val handle = rule.onNodeWithContentDescription(context.getString(R.string.pattern_horizontal_reading_line))

        fun labelBounds() =
            label
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot

        fun handleCenterY(): Float {
            val bounds = handle.fetchSemanticsNode().boundsInRoot
            return bounds.center.y
        }

        assertEquals(
            context.getString(R.string.pattern_reading_line_manual_state, 50),
            handle.fetchSemanticsNode().config[SemanticsProperties.StateDescription],
        )
        val normal = labelBounds()
        val viewport = reader.fetchSemanticsNode().boundsInRoot
        assertTrue(normal.bottom < handleCenterY())

        rule.runOnIdle { fraction = 0.05f }
        assertTrue(labelBounds().top > handleCenterY())
        rule.runOnIdle { fraction = 0.85f }
        assertTrue(labelBounds().bottom < handleCenterY())
        rule.runOnIdle { fraction = 0.5f }

        reader.performTouchInput {
            down(0, percentOffset(0.46f, 0.5f))
            down(1, percentOffset(0.54f, 0.5f))
            for (step in 6..44 step 2) {
                val distance = step / 100f
                updatePointerTo(0, percentOffset(0.5f - distance, 0.5f))
                updatePointerTo(1, percentOffset(0.5f + distance, 0.5f))
                move()
            }
            up(0)
            up(1)
        }
        rule.runOnIdle { assertEquals(5f, requireNotNull(layout).state.scale) }
        val beforeLabelPan = requireNotNull(layout).state.offset.x
        val labelCenter = labelBounds().center - viewport.topLeft
        reader.performTouchInput { swipe(labelCenter, labelCenter - Offset(150f, 0f), durationMillis = 350) }
        rule.runOnIdle {
            assertTrue(
                "A drag starting on the counter label pans the page",
                requireNotNull(layout).state.offset.x < beforeLabelPan,
            )
        }
        for ((startX, endX) in listOf(0.15f to 0.85f, 0.85f to 0.15f)) {
            reader.performTouchInput {
                swipe(percentOffset(startX, 0.5f), percentOffset(endX, 0.5f), durationMillis = 350)
            }
            val bounds = labelBounds()
            assertEquals(normal.size, bounds.size)
            assertTrue(bounds.left >= viewport.left && bounds.right <= viewport.right)
            val handleBounds = handle.fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.bottom <= handleBounds.top || bounds.right < handleBounds.left)
        }
        rule.runOnIdle { fraction = 0.05f }
        label.assertIsNotDisplayed()
        handle.assertIsNotDisplayed()
    }

    @Test
    fun shortPageHandleCanBeDraggedFromTheClearSpaceBelowThePage() {
        var fraction by mutableStateOf(READING_LINE_MAX_Y_FRACTION)
        var committed = fraction
        var layout: PatternViewportLayout? = null
        val page = ImageBitmap(400, 60)
        rule.setContent {
            KnitToolsTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { page },
                    contentDescription = "Short chart",
                    modifier = Modifier.fillMaxWidth().height(220.dp).testTag("reader"),
                    readingLine =
                        PatternReadingLine(
                            yFraction = fraction,
                            followingCurrentRow = false,
                            actions =
                                ReadingLineOverlayActions(
                                    onDragStart = {},
                                    onYFractionChange = { fraction = it },
                                    onYFractionCommit = { committed = it },
                                    onDragCancel = { fraction = committed },
                                ),
                        ),
                    overlay = { layout = it },
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val handle = rule.onNodeWithContentDescription(context.getString(R.string.pattern_horizontal_reading_line))
        handle
            .assertIsDisplayed()
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsEqualTo(48.dp)
        val readerY =
            rule
                .onNodeWithTag("reader")
                .fetchSemanticsNode()
                .positionInRoot
                .y
        val before = requireNotNull(layout)
        val pageHeight = before.coordinateTransform.pageHeight
        val bounds = handle.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.center.y + bounds.height / 3f - readerY > pageHeight)
        val delta = pageHeight / 3f
        handle.performTouchInput {
            val start = center + Offset(0f, height / 3f)
            swipe(start, start - Offset(0f, delta), durationMillis = 350)
        }
        rule.runOnIdle {
            assertEquals(READING_LINE_MAX_Y_FRACTION - 1f / 3f, committed, 0.001f)
            assertEquals(before, layout)
        }
    }
}
