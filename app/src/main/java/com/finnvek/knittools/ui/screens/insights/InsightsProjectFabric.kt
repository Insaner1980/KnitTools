package com.finnvek.knittools.ui.screens.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.ui.components.localizedDateTimePattern
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.theme.InsightsDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.floor

@Composable
internal fun InsightsProjectFabric(
    model: InsightsProjectFabricModel,
    selectedDate: LocalDate?,
    contentDescription: String,
    previousActiveDayLabel: String,
    nextActiveDayLabel: String,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val locale = rememberCurrentLocale()
    val textMeasurer = rememberTextMeasurer()
    val monthFormatter =
        remember(locale) {
            DateTimeFormatter.ofPattern(localizedDateTimePattern(locale, "MMM"), locale)
        }
    val dayFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    val monthLabels =
        remember(model, monthFormatter, locale) {
            projectFabricMonthLabels(model, monthFormatter, locale)
        }
    val monthLabelStyle =
        MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.knitToolsColors.onSurfaceMuted)
    val colors = LocalInsightsProjectColors.current
    val emptyOutlineColor = projectFabricEmptyOutlineColor(MaterialTheme.colorScheme.outlineVariant)
    val selectionColor = MaterialTheme.colorScheme.onSurface
    val stitchShadowColor =
        MaterialTheme.colorScheme.scrim.copy(alpha = InsightsDimens.ChartStitchShadowAlpha)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val gap = InsightsDimens.ProjectFabricCellGap
        val gapPx = with(density) { gap.toPx() }
        val maxCellPx = with(density) { InsightsDimens.ProjectFabricMaxCellSize.toPx() }
        // Solut mitoitetaan näytettävien viikkojen mukaan: enimmäisviikkomäärällä muutaman viikon ruudukko
        // jäi pieneksi vasempaan reunaan ja kuukausinimet porrastuivat päällekkäin.
        val cellSizePx =
            projectFabricCellSize(
                availableWidth = with(density) { maxWidth.toPx() },
                gap = gapPx,
                columns = projectFabricColumnCount(model),
                maxCellSize = maxCellPx,
            )
        val cellSize = with(density) { cellSizePx.toDp() }
        val monthLayouts =
            monthLabels.map {
                textMeasurer.measure(
                    text = it.text,
                    style = monthLabelStyle,
                    maxLines = 1,
                )
            }
        val monthPositions =
            projectFabricMonthLabelPositions(
                monthLabels.map { it.column * (cellSizePx + gapPx) },
                monthLayouts.map { it.size.width.toFloat() },
                with(density) { maxWidth.toPx() },
                with(density) { 8.dp.toPx() },
            )
        val labelLineHeight = (monthLayouts.maxOfOrNull { it.size.height } ?: 0) + with(density) { 4.dp.toPx() }
        val monthLabelHeightPx = labelLineHeight * ((monthPositions.maxOfOrNull { it.second } ?: 0) + 1)
        val canvasHeight =
            with(density) { monthLabelHeightPx.toDp() } + cellSize * DAYS_PER_WEEK + gap * (DAYS_PER_WEEK - 1)
        val strokeWidthPx = with(density) { InsightsDimens.ProjectFabricSelectionStroke.toPx() }
        val cornerPx = with(density) { InsightsDimens.ChartBarCorner.toPx() }
        val lattice =
            remember(
                cellSizePx,
                density,
                InsightsDimens.ChartStitchAspect,
                InsightsDimens.ChartStitchStrokeRatio,
            ) {
                with(density) {
                    knitStitchLattice(
                        widthPx = cellSizePx,
                        heightPx = cellSizePx,
                        targetStitchWidthPx = InsightsDimens.ChartStitchTargetWidth.toPx(),
                    )
                }
            }

        val currentOnSelectDay by rememberUpdatedState(onSelectDay)

        fun moveSelection(step: Int): Boolean {
            val next = moveProjectFabricSelection(model.days, selectedDate, step) ?: return false
            if (next == selectedDate) return false
            currentOnSelectDay(next)
            return true
        }

        fun calendarDay(step: Int): LocalDate? = adjacentProjectFabricDay(model.days, selectedDate, step)

        fun selectCalendarDay(step: Int): Boolean {
            currentOnSelectDay(calendarDay(step) ?: return false)
            return true
        }
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(canvasHeight)
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> moveSelection(STEP_PREVIOUS)
                            Key.DirectionRight -> moveSelection(STEP_NEXT)
                            Key.DirectionUp -> selectCalendarDay(STEP_PREVIOUS)
                            Key.DirectionDown -> selectCalendarDay(STEP_NEXT)
                            else -> false
                        }
                    }.focusable()
                    .pointerInput(model, monthLabelHeightPx, gapPx, maxCellPx) {
                        detectTapGestures { position ->
                            projectFabricDateAt(
                                x = position.x,
                                y = position.y,
                                availableWidth = size.width.toFloat(),
                                monthLabelHeight = monthLabelHeightPx,
                                gap = gapPx,
                                model = model,
                                maxCellSize = maxCellPx,
                            )?.let(currentOnSelectDay)
                        }
                    }.clearAndSetSemantics {
                        this.contentDescription = contentDescription
                        customActions =
                            listOfNotNull(
                                calendarDay(STEP_PREVIOUS)?.let { date ->
                                    CustomAccessibilityAction(
                                        dayFormatter.format(date),
                                    ) { selectCalendarDay(STEP_PREVIOUS) }
                                },
                                calendarDay(STEP_NEXT)?.let { date ->
                                    CustomAccessibilityAction(
                                        dayFormatter.format(date),
                                    ) { selectCalendarDay(STEP_NEXT) }
                                },
                                CustomAccessibilityAction(previousActiveDayLabel) {
                                    moveSelection(STEP_PREVIOUS)
                                },
                                CustomAccessibilityAction(nextActiveDayLabel) {
                                    moveSelection(STEP_NEXT)
                                },
                            )
                    },
        ) {
            val pitch = cellSizePx + gapPx
            monthLayouts.forEachIndexed { index, layout ->
                val position = monthPositions[index]
                drawText(textLayoutResult = layout, topLeft = Offset(position.first, position.second * labelLineHeight))
            }

            model.days.forEach { day ->
                val dayOffset = ChronoUnit.DAYS.between(model.startDate, day.date).toInt()
                val column = dayOffset / DAYS_PER_WEEK
                val row = projectFabricRowIndex(day.date, model.firstDayOfWeek)
                val topLeft = Offset(column * pitch, monthLabelHeightPx + row * pitch)
                val cellPath = projectFabricCellPath(topLeft, cellSizePx, cornerPx)

                if (day.projectIds.isEmpty()) {
                    drawRoundRect(
                        color = emptyOutlineColor,
                        topLeft = topLeft,
                        size = Size(cellSizePx, cellSizePx),
                        cornerRadius = CornerRadius(cornerPx),
                        style = Stroke(width = strokeWidthPx),
                    )
                } else {
                    clipPath(cellPath) {
                        projectFabricStripeBounds(cellSizePx, day.projectIds.size)
                            .forEachIndexed { index, stripe ->
                                drawRect(
                                    color = colors[day.projectIds[index]],
                                    topLeft = Offset(topLeft.x + stripe.left, topLeft.y),
                                    size = Size(stripe.right - stripe.left, cellSizePx),
                                )
                            }
                        translate(left = topLeft.x, top = topLeft.y) {
                            drawPath(
                                path = lattice.path,
                                color = stitchShadowColor,
                                style = Stroke(width = lattice.strokeWidthPx, cap = StrokeCap.Round),
                            )
                        }
                    }
                }

                if (day.date == selectedDate) {
                    drawRoundRect(
                        color = selectionColor,
                        topLeft = topLeft,
                        size = Size(cellSizePx, cellSizePx),
                        cornerRadius = CornerRadius(cornerPx),
                        style = Stroke(width = strokeWidthPx),
                    )
                }
            }
        }
    }
}

internal data class ProjectFabricMonthLabel(
    val column: Int,
    val text: String,
)

internal fun projectFabricMonthLabels(
    model: InsightsProjectFabricModel,
    formatter: DateTimeFormatter,
    locale: Locale,
): List<ProjectFabricMonthLabel> {
    var previousMonth: YearMonth? = null
    return model.days
        .mapNotNull { day ->
            val month = YearMonth.from(day.date)
            if (month == previousMonth) return@mapNotNull null
            previousMonth = month
            ProjectFabricMonthLabel(
                column = ChronoUnit.DAYS.between(model.startDate, day.date).toInt() / DAYS_PER_WEEK,
                text =
                    day.date
                        .format(formatter)
                        .uppercase(locale),
            )
        }
}

internal fun projectFabricEmptyOutlineColor(color: Color): Color =
    color.copy(alpha = color.alpha * InsightsDimens.ProjectFabricEmptyCellAlpha)

private fun projectFabricCellPath(
    topLeft: Offset,
    cellSize: Float,
    corner: Float,
): Path =
    Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(offset = topLeft, size = Size(cellSize, cellSize)),
                cornerRadius = CornerRadius(corner.coerceAtMost(cellSize / 2f)),
            ),
        )
    }

internal data class ProjectFabricStripeBounds(
    val left: Float,
    val right: Float,
)

internal fun projectFabricStripeBounds(
    width: Float,
    projectCount: Int,
): List<ProjectFabricStripeBounds> {
    if (width <= 0f || projectCount <= 0) return emptyList()
    val stripeWidth = width / projectCount
    return List(projectCount) { index ->
        ProjectFabricStripeBounds(
            left = stripeWidth * index,
            right = if (index == projectCount - 1) width else stripeWidth * (index + 1),
        )
    }
}

internal fun projectFabricRowIndex(
    date: LocalDate,
    firstDayOfWeek: DayOfWeek,
): Int = (date.dayOfWeek.value - firstDayOfWeek.value + DAYS_PER_WEEK) % DAYS_PER_WEEK

internal fun adjacentProjectFabricDay(
    days: List<InsightsProjectFabricDay>,
    selectedDate: LocalDate?,
    step: Int,
): LocalDate? {
    val index = days.indexOfFirst { it.date == selectedDate }
    if (index < 0) return (if (step < 0) days.lastOrNull() else days.firstOrNull())?.date
    return days.getOrNull(index + step)?.date
}

internal fun moveProjectFabricSelection(
    days: List<InsightsProjectFabricDay>,
    selectedDate: LocalDate?,
    step: Int,
): LocalDate? {
    val activeDates = days.filter { it.projectIds.isNotEmpty() }.map { it.date }
    if (activeDates.isEmpty()) return null
    return if (step < 0) {
        activeDates.lastOrNull { selectedDate != null && it.isBefore(selectedDate) } ?: activeDates.last()
    } else {
        activeDates.firstOrNull { selectedDate != null && it.isAfter(selectedDate) } ?: activeDates.first()
    }
}

internal fun projectFabricDateAt(
    x: Float,
    y: Float,
    availableWidth: Float,
    monthLabelHeight: Float,
    gap: Float,
    model: InsightsProjectFabricModel,
    maxCellSize: Float = Float.MAX_VALUE,
): LocalDate? {
    if (x < 0f || y < monthLabelHeight || availableWidth <= 0f || gap < 0f) return null
    val columns = projectFabricColumnCount(model)
    val cellSize = projectFabricCellSize(availableWidth, gap, columns, maxCellSize)
    if (cellSize <= 0f) return null
    val pitch = cellSize + gap
    val column = floor(x / pitch).toInt()
    val gridY = y - monthLabelHeight
    val row = floor(gridY / pitch).toInt()
    if (column !in 0 until columns || row !in 0 until DAYS_PER_WEEK) return null
    if (x - column * pitch >= cellSize || gridY - row * pitch >= cellSize) return null

    val date = model.startDate.plusDays((column * DAYS_PER_WEEK + row).toLong())
    return date.takeIf { !it.isAfter(model.endDate) && model.days.any { day -> day.date == it } }
}

private const val DAYS_PER_WEEK = 7

/** Näytettävien viikkosarakkeiden määrä: ruudukko alkaa ensimmäisen istunnon viikosta. */
internal fun projectFabricColumnCount(model: InsightsProjectFabricModel): Int =
    (ChronoUnit.DAYS.between(model.startDate, model.endDate).toInt() / DAYS_PER_WEEK + 1)
        .coerceIn(1, PROJECT_FABRIC_WEEK_COUNT)

/** Solun koko jaetaan sarakkeiden kesken, mutta lyhyellä jaksolla se ei kasva yli [maxCellSize]:n. */
internal fun projectFabricCellSize(
    availableWidth: Float,
    gap: Float,
    columns: Int,
    maxCellSize: Float,
): Float = ((availableWidth - (columns - 1) * gap) / columns).coerceAtMost(maxCellSize)

internal fun projectFabricMonthLabelPositions(
    starts: List<Float>,
    widths: List<Float>,
    availableWidth: Float,
    gap: Float,
): List<Pair<Float, Int>> {
    val laneEnds = mutableListOf<Float>()
    return starts.mapIndexed { index, start ->
        val width = widths[index]
        val x = start.coerceIn(0f, (availableWidth - width).coerceAtLeast(0f))
        val lane = laneEnds.indexOfFirst { it + gap <= x }.let { if (it < 0) laneEnds.size else it }
        if (lane == laneEnds.size) laneEnds.add(x + width) else laneEnds[lane] = x + width
        x to lane
    }
}
