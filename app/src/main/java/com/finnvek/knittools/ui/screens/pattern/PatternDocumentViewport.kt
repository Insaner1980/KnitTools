package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.finnvek.knittools.domain.calculator.PatternPageCoordinateTransform
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.ui.theme.PatternViewerDimens
import kotlinx.coroutines.flow.first

internal const val PATTERN_VIEWPORT_MIN_SCALE = 1f
internal const val PATTERN_VIEWPORT_MAX_SCALE = 5f

internal data class PatternViewportState(
    val scale: Float = PATTERN_VIEWPORT_MIN_SCALE,
    val offset: Offset = Offset.Zero,
) {
    fun applyTransform(
        zoomChange: Float,
        panChange: Offset,
        centroidFromCenter: Offset = Offset.Zero,
    ): PatternViewportState {
        val nextScale = (scale * zoomChange).coerceIn(PATTERN_VIEWPORT_MIN_SCALE, PATTERN_VIEWPORT_MAX_SCALE)
        return copy(
            scale = nextScale,
            offset =
                if (nextScale > PATTERN_VIEWPORT_MIN_SCALE) {
                    centroidFromCenter + (offset - centroidFromCenter) * (nextScale / scale) + panChange
                } else {
                    Offset.Zero
                },
        )
    }

    fun constrainedTo(pageSize: Size): PatternViewportState {
        val overflow = (scale - PATTERN_VIEWPORT_MIN_SCALE) / 2f
        val maxX = pageSize.width * overflow
        val maxY = pageSize.height * overflow
        return copy(offset = Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY)))
    }

    fun unconsumedScrollY(pageSize: Size): Float = constrainedTo(pageSize).offset.y - offset.y

    fun reset(): PatternViewportState = PatternViewportState()

    fun toPageCoordinateTransform(
        pageSize: Size,
        viewportOrigin: Offset = Offset.Zero,
    ): PatternPageCoordinateTransform {
        val transformedWidth = pageSize.width * scale
        val transformedHeight = pageSize.height * scale
        return PatternPageCoordinateTransform(
            pageLeft = viewportOrigin.x + (pageSize.width - transformedWidth) / 2f,
            pageTop = viewportOrigin.y + (pageSize.height - transformedHeight) / 2f,
            pageWidth = pageSize.width,
            pageHeight = pageSize.height,
            scale = scale,
            offsetX = offset.x,
            offsetY = offset.y,
        )
    }
}

internal data class PatternViewportLayout(
    val state: PatternViewportState,
    val coordinateTransform: PatternPageCoordinateTransform,
)

internal data class PatternViewportFocusRequest(
    val requestId: Long,
    val pageIndex: Int,
    val yFraction: Float,
)

@Composable
@Suppress("kotlin:S107") // Viewport välittää renderöinnin, sivun ja fokuspyynnön tilat eksplisiittisesti.
internal fun PatternDocumentViewport(
    renderedBitmapProvider: @Composable () -> ImageBitmap,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    currentPage: Int = 0,
    focusRequest: PatternViewportFocusRequest? = null,
    onFocusRequestConsumed: (Long) -> Unit = {},
    readingLine: PatternReadingLine? = null,
    revealReadingLineOnResize: Boolean = false,
    overlay: @Composable BoxScope.(PatternViewportLayout) -> Unit = {},
    interactionOverlay: @Composable BoxScope.(PatternViewportLayout) -> Unit = {},
) {
    val renderedBitmap = renderedBitmapProvider()
    var scale by rememberSaveable { mutableFloatStateOf(1f) }
    var panX by rememberSaveable { mutableFloatStateOf(0f) }
    var panY by rememberSaveable { mutableFloatStateOf(0f) }
    var scrollFraction by rememberSaveable { mutableFloatStateOf(0f) }
    val scrollState = rememberScrollState()
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var pageHeightPx by remember { mutableIntStateOf(0) }
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val aspectRatio = patternBitmapAspectRatio(renderedBitmap.width, renderedBitmap.height)
        val pageHeight = maxWidth / aspectRatio
        val pageSize =
            with(LocalDensity.current) {
                Size(maxWidth.roundToPx().toFloat(), pageHeight.roundToPx().toFloat())
            }
        val viewportState =
            PatternViewportState(
                scale,
                Offset(panX * pageSize.width, panY * pageSize.height),
            ).constrainedTo(pageSize)

        fun updateViewport(next: PatternViewportState) {
            val bounded = next.constrainedTo(pageSize)
            scale = bounded.scale
            panX = bounded.offset.x / pageSize.width.coerceAtLeast(1f)
            panY = bounded.offset.y / pageSize.height.coerceAtLeast(1f)
        }
        val transformableState =
            rememberTransformableState { centroid, zoomChange, panChange, _ ->
                val current = PatternViewportState(scale, Offset(panX * pageSize.width, panY * pageSize.height))
                val pageCenter = Offset(pageSize.width / 2f, pageSize.height / 2f)
                val anchor = if (centroid.isSpecified) centroid - pageCenter else Offset.Zero
                val transformed = current.applyTransform(zoomChange, panChange, anchor)
                updateViewport(transformed)
                if (zoomChange == 1f && current.scale > 1f) {
                    val remaining = transformed.unconsumedScrollY(pageSize)
                    if (remaining != 0f) {
                        scrollState.dispatchRawDelta(remaining)
                        scrollFraction = scrollState.value / pageSize.height.coerceAtLeast(1f)
                    }
                }
            }
        val layout = PatternViewportLayout(viewportState, viewportState.toPageCoordinateTransform(pageSize))
        val viewportSize = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val lineMarginPx = with(LocalDensity.current) { PatternViewerDimens.ReadingLineHandleSize.roundToPx() / 2 }
        val currentLineFraction by rememberUpdatedState(readingLine?.yFraction)
        val currentTransform by rememberUpdatedState(layout.coordinateTransform)
        // Keep the page-relative top anchor; the temporary entry viewport may need to reveal the line.
        LaunchedEffect(pageHeightPx, viewportHeightPx, scrollState.maxValue, revealReadingLineOnResize) {
            if (pageHeightPx <= 0 || viewportHeightPx <= 0) return@LaunchedEffect
            val top =
                if (scrollState.isScrollInProgress) {
                    if (!revealReadingLineOnResize) return@LaunchedEffect
                    snapshotFlow { scrollState.isScrollInProgress }.first { !it }
                    scrollState.value
                } else {
                    (scrollFraction * pageHeightPx).toInt().coerceIn(0, scrollState.maxValue)
                }
            val lineFraction = currentLineFraction
            val target =
                if (revealReadingLineOnResize && lineFraction != null) {
                    val point = currentTransform.pageToScreen(NormalizedPatternPoint(0f, lineFraction))
                    point?.let {
                        val desired = calibrationRevealScrollOffset(top, it.y, viewportHeightPx, lineMarginPx)
                        val bounded = desired.coerceIn(0, scrollState.maxValue)
                        if (bounded != desired && viewportState.scale > 1f) {
                            val shift = Offset(0f, (bounded - desired).toFloat())
                            updateViewport(viewportState.copy(offset = viewportState.offset + shift))
                        }
                        bounded
                    } ?: top
                } else {
                    top
                }
            // Resize adjustments leave the saved scroll anchor and canonical line position intact.
            scrollState.dispatchRawDelta((target - scrollState.value).toFloat())
        }
        LaunchedEffect(scrollState) {
            var wasScrolling = false
            snapshotFlow { Triple(scrollState.value, scrollState.isScrollInProgress, pageHeightPx) }
                .collect { (value, scrolling, pageHeight) ->
                    // Layout clamping during an idle resize must not overwrite the saved reading position.
                    if (pageHeight > 0 && (scrolling || wasScrolling)) scrollFraction = value.toFloat() / pageHeight
                    wasScrolling = scrolling
                }
        }
        val eligibleFocusRequest =
            eligiblePatternViewportFocusRequest(
                currentPage = currentPage,
                renderedPageReady = renderedBitmap.width > 0 && renderedBitmap.height > 0,
                request = focusRequest,
            )
        LaunchedEffect(eligibleFocusRequest?.requestId, scrollState) {
            val request = eligibleFocusRequest ?: return@LaunchedEffect
            scrollState.interactionSource.interactions.collect {
                if (it is DragInteraction.Start) onFocusRequestConsumed(request.requestId)
            }
        }
        LaunchedEffect(eligibleFocusRequest?.requestId, viewportHeightPx, pageHeightPx, scrollState.maxValue) {
            val request = eligibleFocusRequest ?: return@LaunchedEffect
            if (viewportHeightPx <= 0 || pageHeightPx <= 0) return@LaunchedEffect
            val focusViewport = viewportState.reset()
            updateViewport(focusViewport)
            val target =
                patternViewportFocusScrollOffset(
                    pageHeightPx = pageHeightPx,
                    viewportHeightPx = viewportHeightPx,
                    yFraction = request.yFraction,
                    scale = focusViewport.scale,
                    translationY = focusViewport.offset.y,
                ).coerceIn(0, scrollState.maxValue)
            scrollState.animateScrollTo(target)
            scrollFraction = target.toFloat() / pageHeightPx
            onFocusRequestConsumed(request.requestId)
        }
        PatternReadingLineViewport(
            readingLine = readingLine,
            pageTransform = layout.coordinateTransform,
            viewportSize = viewportSize,
            scrollState = scrollState,
            currentPage = currentPage,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportHeightPx = it.height }
                        .verticalScroll(scrollState),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(pageHeight)
                            .onSizeChanged { pageHeightPx = it.height }
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { updateViewport(viewportState.reset()) })
                            }.transformable(state = transformableState, canPan = { viewportState.scale > 1f }),
                ) {
                    Box(
                        modifier =
                            Modifier.fillMaxSize().graphicsLayer(
                                scaleX = viewportState.scale,
                                scaleY = viewportState.scale,
                                translationX = viewportState.offset.x,
                                translationY = viewportState.offset.y,
                            ),
                    ) {
                        Image(
                            bitmap = renderedBitmap,
                            contentDescription = contentDescription,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize(),
                        )
                        overlay(layout)
                    }
                    interactionOverlay(layout)
                }
            }
        }
    }
}

private const val DEFAULT_PAGE_ASPECT_RATIO = 0.707f

internal fun patternBitmapAspectRatio(
    width: Int,
    height: Int,
): Float = if (width > 0 && height > 0) width.toFloat() / height else DEFAULT_PAGE_ASPECT_RATIO

internal fun eligiblePatternViewportFocusRequest(
    currentPage: Int,
    renderedPageReady: Boolean,
    request: PatternViewportFocusRequest?,
): PatternViewportFocusRequest? = request?.takeIf { renderedPageReady && it.pageIndex == currentPage }

internal fun calibrationRevealScrollOffset(
    top: Int,
    lineY: Float,
    viewportHeight: Int,
    handleHalfSize: Int,
): Int {
    val margin = minOf(handleHalfSize, viewportHeight / 2)
    val visibleLineY = lineY - top
    return when {
        visibleLineY < margin -> (lineY - margin).toInt()
        visibleLineY > viewportHeight - margin -> (lineY - viewportHeight + margin).toInt()
        else -> top
    }
}

internal fun patternViewportFocusScrollOffset(
    pageHeightPx: Int,
    viewportHeightPx: Int,
    yFraction: Float,
    scale: Float,
    translationY: Float,
): Int {
    val pageCenter = pageHeightPx / 2f
    val targetOnTransformedPage =
        pageCenter + (((pageHeightPx * yFraction.coerceIn(0f, 1f)) - pageCenter) * scale) + translationY
    return (targetOnTransformedPage - (viewportHeightPx / 2f)).toInt().coerceAtLeast(0)
}

internal fun clampPatternPage(
    page: Int,
    pageCount: Int,
): Int = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
