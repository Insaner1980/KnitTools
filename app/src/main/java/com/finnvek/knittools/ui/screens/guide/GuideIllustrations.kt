package com.finnvek.knittools.ui.screens.guide

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.CounterStepSymbol
import com.finnvek.knittools.ui.components.ExtraCounterStepFace
import com.finnvek.knittools.ui.components.MainCounterStepFace
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import com.finnvek.knittools.ui.theme.CounterDimens
import com.finnvek.knittools.ui.theme.PatternAnnotationTokens
import com.finnvek.knittools.ui.theme.counterExtraName
import com.finnvek.knittools.ui.theme.counterExtraValue
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.text.NumberFormat
import java.util.GregorianCalendar

@Composable
internal fun GuideExample(id: String) {
    when (id) {
        "count", "undo" -> {
            MainButtons(1)
        }

        "choose" -> {
            listOf("up", "repeat", "shape", "section").forEach { key ->
                val item = GuideTopic.byId.getValue(key)
                Caption(stringResource(item.title), stringResource(requireNotNull(item.subtitle)))
            }
        }

        "repeat" -> {
            Swatch()
            GuideDivider()
            Text(stringResource(R.string.manual_create_repeat), style = MaterialTheme.typography.titleLarge)
        }

        "stripes" -> {
            Stripes()
        }

        "calibrate", "chart" -> {
            Chart(calibration = id == "calibrate")
        }

        "line", "follow", "stuck", "marker" -> {
            ReadingLine()
        }

        "usage" -> {
            Yarn()
        }

        "timer", "stop" -> {
            Timeline()
        }

        "highlight" -> {
            Highlight()
        }
    }
}

@Composable
internal fun MainButtons(step: Int) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(R.drawable.counter_minus_button),
                    null,
                    Modifier
                        .size(
                            CounterDimens.CounterMinusVisualSize,
                        ).offset(y = CounterDimens.CounterMinusOpticalOffsetY),
                )
                Text(stringResource(R.string.counter_decrease), style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(0.65f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(CounterDimens.CounterPrimaryVisualSize), contentAlignment = Alignment.Center) {
                    MainCounterStepFace(
                        step,
                        stringResource(R.string.counter_step_multiplier, step),
                        CounterDimens.StepRingMinimumSize,
                    )
                }
                Text(
                    stringResource(R.string.step_size),
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center,
                )
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painterResource(R.drawable.counter_plus_button),
                    null,
                    Modifier.size(CounterDimens.CounterPrimaryVisualSize),
                )
                Text(stringResource(R.string.counter_increase), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (step == 1) {
            Image(
                painterResource(R.drawable.counter_undo_button),
                null,
                Modifier.size(CounterDimens.CounterUndoVisualSize),
            )
            Text(stringResource(R.string.pattern_annotation_undo), style = MaterialTheme.typography.labelLarge)
        } else {
            val numbers = exampleNumbers()
            Caption(stringResource(R.string.counter_increase), "${numbers.format(24)} → ${numbers.format(24 + step)}")
            Caption(stringResource(R.string.counter_decrease), "${numbers.format(24)} → ${numbers.format(24 - step)}")
        }
    }
}

@Composable
private fun exampleNumbers(): NumberFormat {
    val locale = rememberCurrentLocale()
    return remember(locale) { NumberFormat.getNumberInstance(locale) }
}

// Sovelluksen tyyleissä ei ole määriteltyä rivikorkeutta, joten rivin todellinen korkeus mitataan.
@Composable
private fun measuredLineHeight(style: TextStyle): Dp {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    return remember(measurer, density, style) {
        with(density) {
            measurer
                .measure("0", style)
                .size.height
                .toDp()
        }
    }
}

@Composable
private fun Swatch() {
    val teal = MaterialTheme.knitToolsColors.tealAccent
    val orange = MaterialTheme.colorScheme.primary
    val rowHeight = measuredLineHeight(MaterialTheme.typography.bodyLarge)
    val numbers = exampleNumbers()
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(rowHeight * 4)) {
            val width = size.width / 9
            val height = size.height / 4
            repeat(4) { row ->
                repeat(9) { col ->
                    val x = width * (col + 0.5f)
                    val y = height * row
                    val tint = (if (row < 2) orange else teal).copy(alpha = if (row % 2 == 0) 1f else 0.72f)
                    for (sign in listOf(-1, 1)) {
                        drawLine(
                            tint,
                            Offset(x + width * 0.32f * sign, y + height * 0.18f),
                            Offset(x, y + height * 0.84f),
                            width * 0.28f,
                            StrokeCap.Round,
                        )
                    }
                }
            }
        }
        Column {
            for (row in 4 downTo 1) {
                Text(
                    numbers.format(row),
                    Modifier.height(rowHeight),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        Text(
            stringResource(R.string.manual_swatch),
            Modifier.weight(1.25f),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun Stripes() {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = CounterDimens.ExtraCounterCardMinHeight)
            .clip(RoundedCornerShape(CounterDimens.ExtraCounterCardCornerRadius))
            .background(MaterialTheme.knitToolsColors.cardContainer)
            .padding(
                horizontal = CounterDimens.ExtraCounterCardHorizontalPadding,
                vertical = CounterDimens.ExtraCounterCardVerticalPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(CounterDimens.ExtraCounterContentSpacing),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.manual_stripes),
                Modifier.weight(1f),
                style = MaterialTheme.typography.counterExtraName,
            )
            Box(Modifier.size(CounterDimens.ExtraCounterOverflowTouchSize), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MoreVert, null, Modifier.size(CounterDimens.ExtraCounterOverflowIconSize))
            }
        }
        Text(
            stringResource(R.string.repeating_counter_value_format, 2, 4),
            Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.counterExtraValue,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(CounterStepSymbol.Minus, CounterStepSymbol.Plus).forEach { symbol ->
                Box(Modifier.size(CounterDimens.ExtraCounterStepperTouchSize), contentAlignment = Alignment.Center) {
                    ExtraCounterStepFace(symbol, isIncrement = symbol == CounterStepSymbol.Plus)
                }
            }
        }
    }
    Text(stringResource(R.string.manual_change))
    Column {
        Caption(stringResource(R.string.manual_row), stringResource(R.string.manual_reading))
        for (row in 1..4) {
            val color = stringResource(if (row <= 2) R.string.manual_green else R.string.manual_orange)
            Caption(
                "${exampleNumbers().format((row - 1) % 2 + 1)}. $color",
                stringResource(R.string.repeating_counter_value_format, row, 4),
            )
        }
        Caption(stringResource(R.string.manual_row_one), stringResource(R.string.repeating_counter_value_format, 1, 4))
    }
}

@Composable
private fun Caption(
    label: String,
    detail: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(label, Modifier.weight(1.2f), style = MaterialTheme.typography.bodyLarge)
        Text(detail, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
    }
    GuideDivider()
}

@Composable
private fun SamplePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(
                MaterialTheme.knitToolsColors.cardContainer,
                MaterialTheme.shapes.medium,
            ).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun ExamplePaper(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.knitToolsColors
    CompositionLocalProvider(LocalContentColor provides colors.paperText) {
        Column(Modifier.fillMaxWidth().background(colors.paperSurface).padding(10.dp), content = content)
    }
}

@Composable
private fun ReadingLine() {
    val accent = MaterialTheme.colorScheme.primary
    SamplePanel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null)
            Text(stringResource(R.string.manual_sample_socks), Modifier.weight(1f))
            Icon(
                painterResource(R.drawable.ic_reading_line),
                null,
                Modifier.border(2.dp, accent, MaterialTheme.shapes.small).padding(5.dp),
                tint = accent,
            )
            Text(stringResource(R.string.pattern_mark_up))
            Icon(Icons.Default.MoreVert, null)
        }
        ExamplePaper {
            listOf(
                R.string.manual_sample_knit,
                R.string.manual_sample_purl,
                R.string.manual_sample_knit,
            ).forEachIndexed { index, text ->
                Text("${exampleNumbers().format(index + 1)}. ${stringResource(text)}")
                if (index == 1) {
                    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                        drawLine(accent, Offset(0f, center.y), Offset(size.width, center.y), 2.dp.toPx())
                        drawCircle(accent, 6.dp.toPx(), Offset(size.width, center.y))
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawChartGrid(
    w: Float,
    h: Float,
    teal: Color,
    grid: Color,
) {
    repeat(9) { y ->
        repeat(16) { x ->
            val distance = kotlin.math.abs(y - 4) + kotlin.math.abs(x % 8 - 4)
            val corner = Offset(w * x, h * y)
            if (distance in 3..4 || distance == 0) drawRect(teal, corner, Size(w, h))
            drawRect(grid, corner, Size(w, h), style = Stroke(0.5.dp.toPx()))
        }
    }
}

@Composable
private fun Chart(calibration: Boolean) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    val teal = MaterialTheme.knitToolsColors.tealAccent
    val grid = MaterialTheme.knitToolsColors.paperInk
    val style = MaterialTheme.typography.labelMedium
    val rowHeight = measuredLineHeight(style).coerceAtLeast(20.dp)
    val numbers = exampleNumbers()
    ExamplePaper {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Canvas(Modifier.weight(1f).height(rowHeight * 9)) {
                val w = size.width / 16
                val h = size.height / 9
                drawChartGrid(w, h, teal, grid)
                if (!calibration) {
                    drawRect(accent, style = Stroke(2.dp.toPx()))
                    for (x in listOf(0f, size.width)) {
                        drawCircle(accent, 4.dp.toPx(), Offset(x, 0f))
                        drawCircle(accent, 4.dp.toPx(), Offset(x, size.height))
                    }
                }
                for (row in if (calibration) listOf(8, 0) else listOf(5)) {
                    val y = h * row
                    drawRect(accent.copy(alpha = 0.28f), Offset(0f, y), Size(size.width, h))
                    if (calibration) {
                        drawLine(accent, Offset(0f, y + h / 2), Offset(size.width, y + h / 2), 2.dp.toPx())
                        drawCircle(accent, 5.dp.toPx(), Offset(size.width, y + h / 2))
                    } else {
                        drawRect(accent, Offset(0f, y), Size(size.width, h), style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Column {
                for (row in 9 downTo 1) {
                    Row(Modifier.height(rowHeight), verticalAlignment = Alignment.CenterVertically) {
                        Text(numbers.format(if (calibration) row + 9 else row), style = style)
                        if (calibration && (row == 1 || row == 9)) {
                            Text(
                                "${numbers.format(if (row == 1) 1 else 2)}.",
                                Modifier.padding(start = 10.dp),
                                style = MaterialTheme.typography.titleSmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Yarn() {
    val teal = MaterialTheme.knitToolsColors.tealAccent
    val used = MaterialTheme.colorScheme.primary
    val thread = MaterialTheme.colorScheme.surface
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(5) { ball ->
            Canvas(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape)) {
                drawCircle(teal)
                clipRect(right = size.width * (3.5f - ball).coerceIn(0f, 1f)) { drawCircle(used) }
                for (i in -4..4) {
                    val y = center.y + size.height * i / 10f
                    rotate(45f) {
                        drawLine(thread.copy(alpha = 0.7f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                    rotate(-45f) {
                        drawLine(thread, Offset(0f, y), Offset(size.width * 0.32f, y), 1.dp.toPx())
                    }
                }
            }
        }
    }
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        fun bracket(
            start: Float,
            end: Float,
            tint: Color,
        ) {
            val width = 1.dp.toPx()
            drawLine(tint, Offset(start, 0f), Offset(start, size.height), width)
            drawLine(tint, Offset(start, size.height), Offset(end, size.height), width)
            drawLine(tint, Offset(end, size.height), Offset(end, 0f), width)
        }
        val split = size.width * 0.7f + 8.dp.toPx() * 0.2f
        bracket(0f, split - 3.dp.toPx(), used)
        bracket(split + 3.dp.toPx(), size.width, teal)
    }
    val numbers = exampleNumbers()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val amounts =
            listOf(R.string.project_overview_yarn_used to 350, R.string.project_overview_yarn_remaining to 150)
        amounts.forEach { (label, grams) ->
            Column(
                Modifier
                    .weight(
                        1f,
                    ).background(MaterialTheme.knitToolsColors.cardContainer, MaterialTheme.shapes.small)
                    .padding(8.dp),
            ) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                Text(
                    stringResource(R.string.yarn_usage_grams_format, numbers.format(grams)),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
        }
    }
    Caption(
        pluralStringResource(R.plurals.yarn_usage_skeins_format, 2, numbers.format(1.5)),
        stringResource(R.string.yarn_usage_meters_format, numbers.format(300)),
    )
}

@Composable
private fun Timeline() {
    val color = MaterialTheme.knitToolsColors.tealAccent
    val time = rememberLocaleDateFormat("", includeTime = true)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(R.string.work_session_start to 0, R.string.work_session_stop to 45).forEach { (label, minute) ->
            Column(Modifier.weight(1f), horizontalAlignment = if (minute == 0) Alignment.Start else Alignment.End) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                Text(
                    time.format(GregorianCalendar(2026, 11, 20, 18, minute).time),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        HorizontalDivider(color = color)
        Text(
            pluralStringResource(R.plurals.insights_duration_minutes, 45, 45),
            Modifier.background(MaterialTheme.knitToolsColors.cardContainer, CircleShape).padding(12.dp),
            style = MaterialTheme.typography.titleMedium,
        )
    }
    Column {
        Caption(stringResource(R.string.work_session_save), stringResource(R.string.manual_time_saved))
        Caption(stringResource(R.string.work_session_discard), stringResource(R.string.manual_time_discarded))
        Caption(stringResource(R.string.work_session_keep_running), stringResource(R.string.manual_time_continue))
    }
}

@Composable
private fun Highlight() {
    val ink = Color(PatternAnnotationTokens.HIGHLIGHTER_DEFAULT_ARGB)
    val numbers = exampleNumbers()
    val cm = stringResource(R.string.unit_cm)
    SamplePanel {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.pattern_annotation_tool_highlighter),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Box(Modifier.size(20.dp).background(ink.copy(alpha = 1f), CircleShape))
            Text(
                stringResource(R.string.pattern_annotation_axis_vertical),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        ExamplePaper {
            listOf(
                stringResource(R.string.manual_example) to stringArrayResource(R.array.manual_example_sizes).toList(),
                stringResource(R.string.manual_stitches) to listOf(40, 44, 48, 52).map { numbers.format(it) },
                stringResource(R.string.manual_length) to listOf(5, 6, 6, 7).map { "${numbers.format(it)} $cm" },
            ).forEach { (label, values) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1.6f), style = MaterialTheme.typography.bodyMedium)
                    values.forEachIndexed { index, text ->
                        Text(
                            text,
                            Modifier.weight(1f).background(if (index == 1) ink else Color.Transparent),
                            style =
                                if (index ==
                                    1
                                ) {
                                    MaterialTheme.typography.titleSmall
                                } else {
                                    MaterialTheme.typography.bodyMedium
                                },
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackupPreview() {
    SamplePanel {
        Text(stringResource(R.string.manual_preview), style = MaterialTheme.typography.titleMedium)
        val date =
            rememberLocaleDateFormat(
                "yMMMd",
                includeTime = true,
            ).format(GregorianCalendar(2026, 11, 20, 14, 30).time)
        Text(stringResource(R.string.backup_preview_date, date))
        listOf(
            stringResource(R.string.backup_preview_projects, 6),
            stringResource(R.string.backup_preview_patterns, 9),
            stringResource(R.string.backup_preview_yarn, 14),
            stringResource(R.string.backup_preview_files, 23),
        ).chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { label ->
                    Text(
                        label,
                        Modifier
                            .weight(
                                1f,
                            ).background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.small)
                            .padding(8.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}
