package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.PatternPageCoordinateTransform
import com.finnvek.knittools.domain.calculator.PatternScreenPoint
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.domain.model.sanitizeReadingLineYFraction
import com.finnvek.knittools.ui.theme.PatternViewerDimens
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class ReadingLineOverlayActions(
    val onDragStart: () -> Unit,
    val onYFractionChange: (Float) -> Unit,
    val onYFractionCommit: (Float) -> Unit,
    val onDragCancel: () -> Unit,
)

internal data class PatternReadingLine(
    val yFraction: Float,
    val followingCurrentRow: Boolean?,
    val actions: ReadingLineOverlayActions,
    val countSlot: MainCounterCountSlot? = null,
    val followingPaused: Boolean = false,
    val documentId: Long? = null,
)

@Composable
internal fun PatternReadingLineViewport(
    readingLine: PatternReadingLine?,
    pageTransform: PatternPageCoordinateTransform,
    viewportSize: Size,
    scrollState: ScrollState,
    currentPage: Int,
    content: @Composable () -> Unit,
) {
    val scrolledTransform by remember(pageTransform, scrollState) {
        derivedStateOf { pageTransform.copy(pageTop = pageTransform.pageTop - scrollState.value) }
    }
    val transform = readingLine?.let { scrolledTransform }
    val density = LocalDensity.current
    val position =
        if (readingLine != null && transform != null) {
            with(density) {
                readingLineHandlePosition(
                    transform,
                    viewportSize,
                    readingLine.yFraction,
                    touchSize = PatternViewerDimens.ReadingLineHandleSize.roundToPx().toFloat(),
                    handleRadius = PatternViewerDimens.ReadingLineHandleRadius.toPx(),
                )
            }
        } else {
            null
        }
    val latestReadingLine by rememberUpdatedState(readingLine)
    val latestPosition by rememberUpdatedState(position)

    Box(
        modifier =
            Modifier.fillMaxSize().pointerInput(transform, viewportSize, currentPage, readingLine?.documentId) {
                if (transform != null) {
                    detectReadingLineDrag(transform, { latestReadingLine }, { latestPosition })
                }
            },
    ) {
        content()
        if (readingLine != null && position != null) {
            PatternReadingLineHandle(readingLine, position)
            readingLine.countSlot?.let { countSlot ->
                Layout(
                    content = { ReadingLineRowLabel(countSlot) },
                    modifier = Modifier.matchParentSize(),
                ) { measurables, constraints ->
                    val label = measurables.single().measure(Constraints())
                    val gap = PatternViewerDimens.ReadingLineLabelGap.toPx()
                    val bandHeight =
                        maxOf(
                            pageTransform.pageHeight * PatternViewerDimens.READING_LINE_BAND_HEIGHT_FRACTION,
                            PatternViewerDimens.ReadingLineMinimumBandHeight.toPx(),
                        )
                    val handleInset =
                        PatternViewerDimens.ReadingLineHandleSize / 2f + PatternViewerDimens.ReadingLineHandleRadius
                    val offset =
                        position.labelOffset(
                            IntSize(label.width, label.height),
                            gap,
                            bandHeight / 2f + gap,
                            handleInset.toPx() + gap,
                        )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        offset?.let { label.place(it.x, it.y) }
                    }
                }
            }
        }
    }
}

internal data class ReadingLineHandlePosition(
    val touchBounds: Rect,
    val lineY: Float,
    val centerY: Float,
    val radius: Float,
    val visiblePage: Rect,
) {
    fun labelOffset(
        size: IntSize,
        gap: Float,
        preferredDistance: Float,
        endInset: Float,
    ): IntOffset? {
        val left = ceil(visiblePage.left).toInt()
        val preferredRight = visiblePage.right - endInset

        fun placeAt(y: Int): IntOffset? {
            if (y < visiblePage.top || y + size.height > visiblePage.bottom) return null
            val clearOfHandle = y + size.height + gap <= touchBounds.top || y - gap >= touchBounds.bottom
            val right = if (clearOfHandle) visiblePage.right else touchBounds.left - gap
            val x = (floor(minOf(preferredRight, right)).toInt() - size.width).coerceAtLeast(left)
            return IntOffset(x, y).takeIf { x + size.width <= right }
        }

        fun placeNearLine(distance: Float) =
            placeAt(floor(lineY - distance - size.height).toInt())
                ?: placeAt(ceil(lineY + distance).toInt())

        return placeNearLine(preferredDistance)
            ?: placeNearLine(gap)
            ?: placeAt(floor(touchBounds.top - gap - size.height).toInt())
            ?: placeAt(ceil(touchBounds.bottom + gap).toInt())
    }
}

internal fun readingLineHandlePosition(
    transform: PatternPageCoordinateTransform,
    viewport: Size,
    yFraction: Float,
    touchSize: Float,
    handleRadius: Float,
): ReadingLineHandlePosition? {
    val pageTopLeft = transform.pageToScreen(NormalizedPatternPoint(0f, 0f)) ?: return null
    val pageBottomRight = transform.pageToScreen(NormalizedPatternPoint(1f, 1f)) ?: return null
    val fraction = sanitizeReadingLineYFraction(yFraction)
    val line = transform.pageToScreen(NormalizedPatternPoint(1f, fraction)) ?: return null
    val left = maxOf(0f, pageTopLeft.x)
    val right = minOf(viewport.width, pageBottomRight.x)
    val top = maxOf(0f, pageTopLeft.y)
    val bottom = minOf(viewport.height, pageBottomRight.y)
    if (left >= right || top >= bottom || line.y !in top..bottom) return null

    val width = minOf(touchSize, viewport.width)
    val height = minOf(touchSize, viewport.height)
    val bounds =
        Rect(
            offset =
                Offset(
                    (right - width).roundToInt().toFloat().coerceIn(0f, viewport.width - width),
                    (line.y - height / 2f).roundToInt().toFloat().coerceIn(0f, viewport.height - height),
                ),
            size = Size(width, height),
        )
    val radius = minOf(handleRadius, width / 2f, height / 2f)
    val centerY = line.y.coerceIn(radius, viewport.height - radius)
    return ReadingLineHandlePosition(bounds, line.y, centerY, radius, Rect(left, top, right, bottom))
}

@Composable
private fun PatternReadingLineHandle(
    readingLine: PatternReadingLine,
    position: ReadingLineHandlePosition,
) {
    val fraction = sanitizeReadingLineYFraction(readingLine.yFraction)
    val lineColor = MaterialTheme.colorScheme.primary
    val description = stringResource(R.string.pattern_horizontal_reading_line)
    val stateText =
        stringResource(
            when {
                readingLine.followingCurrentRow == null -> R.string.pattern_reading_line_position_state
                readingLine.followingCurrentRow -> R.string.pattern_reading_line_following_state
                readingLine.followingPaused -> R.string.pattern_reading_line_paused_state
                else -> R.string.pattern_reading_line_manual_state
            },
            (fraction * 100).toInt(),
        )
    val moveUp = stringResource(R.string.pattern_reading_line_move_up)
    val moveDown = stringResource(R.string.pattern_reading_line_move_down)
    val bounds = position.touchBounds
    val density = LocalDensity.current
    Canvas(
        modifier =
            Modifier
                .absoluteOffset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                .semantics {
                    contentDescription = description
                    stateDescription = stateText
                    customActions =
                        listOf(
                            CustomAccessibilityAction(moveUp) {
                                readingLine.adjust(forward = false)
                            },
                            CustomAccessibilityAction(moveDown) {
                                readingLine.adjust(forward = true)
                            },
                        )
                },
    ) {
        drawCircle(lineColor, position.radius, Offset(center.x, position.centerY - bounds.top))
    }
}

private fun PatternReadingLine.adjust(forward: Boolean): Boolean {
    val current = sanitizeReadingLineYFraction(yFraction)
    val next = horizontalReadingLineAccessibilityStep(current, forward)
    if (next != current) {
        actions.onYFractionChange(next)
        actions.onYFractionCommit(next)
    }
    return true
}

private suspend fun PointerInputScope.detectReadingLineDrag(
    transform: PatternPageCoordinateTransform,
    readingLine: () -> PatternReadingLine?,
    handle: () -> ReadingLineHandlePosition?,
) {
    awaitEachGesture {
        // The viewport sees Initial before its scrolling, zooming and annotation children.
        val down = awaitFirstDown(pass = PointerEventPass.Initial)
        val line = readingLine() ?: return@awaitEachGesture
        val position = handle() ?: return@awaitEachGesture
        if (!position.touchBounds.contains(down.position)) return@awaitEachGesture

        down.consume()
        dragReadingLine(down, line, position.lineY, transform)
    }
}

private suspend fun AwaitPointerEventScope.dragReadingLine(
    down: PointerInputChange,
    line: PatternReadingLine,
    initialLineY: Float,
    transform: PatternPageCoordinateTransform,
) {
    val initialFraction = sanitizeReadingLineYFraction(line.yFraction)

    fun fractionAt(pointerY: Float): Float {
        val lineY = initialLineY + (pointerY - down.position.y)
        val point = transform.screenToPage(PatternScreenPoint(0f, lineY))
        return sanitizeReadingLineYFraction(point?.y ?: initialFraction)
    }

    var fraction = initialFraction
    var dragging = false
    var committed = false
    try {
        var change = awaitReadingLinePointer(down.id) ?: return
        while (change.pressed) {
            change.consume()
            val deltaY = change.position.y - down.position.y
            val next = fractionAt(change.position.y)
            if (next != fraction && (dragging || abs(deltaY) > viewConfiguration.touchSlop)) {
                if (!dragging) line.actions.onDragStart()
                dragging = true
                fraction = next
                line.actions.onYFractionChange(next)
            }
            change = awaitReadingLinePointer(down.id) ?: return
        }
        change.consume()
        val releasedFraction = fractionAt(change.position.y)
        if (dragging && releasedFraction != initialFraction) {
            line.actions.onYFractionCommit(releasedFraction)
            committed = true
        }
    } finally {
        if (dragging && !committed) line.actions.onDragCancel()
    }
}

private suspend fun AwaitPointerEventScope.awaitReadingLinePointer(id: PointerId): PointerInputChange? =
    awaitPointerEvent(PointerEventPass.Initial)
        .changes
        .singleOrNull { it.id == id || it.pressed }
        ?.takeIf { it.id == id && !it.isConsumed }
