package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

import androidx.compose.ui.platform.LocalConfiguration
import java.text.NumberFormat

@Composable
internal fun FitText(width: Int, available: Int) {
    val fit = ChartFit(width, available)
    Text(when {
        fit.missing > 0 -> stringResource(R.string.chart_fit_missing, fit.missing)
        fit.remainder == 0 -> stringResource(R.string.chart_fit_exact, fit.count)
        else -> stringResource(R.string.chart_fit_extra, fit.count, fit.remainder, fit.lower, fit.upper)
    })
}

@Composable
internal fun Measurements(editor: Editor, gauge: ChartGauge) {
    val unit = stringResource(if (gauge.inches) R.string.chart_inch else R.string.chart_cm)
    val formatter = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 2 }
    fun display(mm: Double?) = if (mm == null) "–" else formatter.format(mm / if (gauge.inches) 25.4 else 10.0)
    fun size(x: Int, y: Int) = display(gauge.widthMm(x * editor.motif.width)) + " × " +
        display(gauge.heightMm(y * editor.motif.height)) + " " + unit
    if (gauge.ratio == null) Text(stringResource(R.string.chart_approx))
    if (gauge.stitchesPerMm != null || gauge.rowsPerMm != null) {
        Text(stringResource(R.string.chart_single) + "  " + size(1, 1))
        Text(stringResource(R.string.chart_band) + "  " + size(editor.across, editor.down))
    }
    editor.design.available?.let { RepeatFit(editor.design, it) }
}

@Composable
internal fun RepeatFit(design: Design, available: Int, summary: Boolean = false) {
    val width = remember(design) { design.repeatWidth() }
    if (width < design.motif.width) Text(stringResource(R.string.chart_shortest, width))
    val fit = ChartFit(width, available)
    if (summary) Text(stringResource(R.string.chart_fit_summary, fit.count, fit.remainder),
        style = MaterialTheme.typography.bodyMedium)
    else FitText(width, available)
}

@Composable
internal fun GaugeDialog(model: ChartModel, editor: Editor, dismiss: () -> Unit) {
    GaugeForm(editor.design.gauge, dismiss,
        { model.change(editor.design.copy(gauge = it)) },
        { Measurements(editor, it) })
}

@Composable
internal fun GaugeForm(
    original: ChartGauge,
    dismiss: () -> Unit,
    save: (ChartGauge) -> Unit,
    preview: @Composable (ChartGauge) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    var inches by rememberSaveable { mutableStateOf(original.inches) }
    val span = if (inches) 101.6 else 100.0
    fun formatted(value: Double?, metric: Double) = value?.let {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 6; isGroupingUsed = false }.format(it * metric)
    }.orEmpty()
    var sx by rememberSaveable { mutableStateOf(formatted(original.stitchesPerMm, span)) }
    var sy by rememberSaveable { mutableStateOf(formatted(original.rowsPerMm, span)) }
    var exactX by rememberSaveable { mutableStateOf(original.stitchesPerMm) }
    var exactY by rememberSaveable { mutableStateOf(original.rowsPerMm) }
    fun parse(raw: String) = parseDensity(raw, span)
    val x = exactX ?: parse(sx)
    val y = exactY ?: parse(sy)
    val valid = (sx.isBlank() || x != null) && (sy.isBlank() || y != null) &&
        (x == null || y == null || x / y in .1..10.0)
    val gauge = ChartGauge(x, y, inches)
    var measuring by rememberSaveable { mutableStateOf(false) }
    if (measuring) {
        var stitches by rememberSaveable { mutableStateOf("") }
        var rows by rememberSaveable { mutableStateOf("") }
        var width by rememberSaveable { mutableStateOf("") }
        var height by rememberSaveable { mutableStateOf("") }
        val horizontal = swatchDensity(stitches, width, inches)
        val vertical = swatchDensity(rows, height, inches)
        val xReady = horizontal != null || (stitches.isBlank() && width.isBlank())
        val yReady = vertical != null || (rows.isBlank() && height.isBlank())
        val gx = horizontal ?: x
        val gy = vertical ?: y
        val ready = xReady && yReady && (horizontal != null || vertical != null) &&
            (gx == null || gy == null || gx / gy in .1..10.0)
        Form(stringResource(R.string.measure_swatch), { measuring = false }, if (!ready) null else ({
            if (horizontal != null) { exactX = horizontal; sx = formatted(horizontal, span) }
            if (vertical != null) { exactY = vertical; sy = formatted(vertical, span) }
            measuring = false
        })) {
            Text(stringResource(R.string.measurement_swatch_hint))
            Text(stringResource(if (inches) R.string.measurement_unit_inch else R.string.measurement_unit_cm))
            Field(R.string.stitch_count_in_swatch, stitches, KeyboardType.Decimal) { stitches = it }
            Field(R.string.measured_width, width, KeyboardType.Decimal) { width = it }
            Field(R.string.row_count_in_swatch, rows, KeyboardType.Decimal) { rows = it }
            Field(R.string.measured_height, height, KeyboardType.Decimal) { height = it }
            if (ready) preview(ChartGauge(gx, gy, inches))
            else if (width.isNotBlank() || height.isNotBlank())
                Text(stringResource(R.string.chart_bad_gauge), color = MaterialTheme.colorScheme.error)
        }
        return
    }
    Form(stringResource(R.string.chart_gauge), dismiss,
        if (!valid) null else ({ save(gauge); dismiss() }),
    ) {
        Option(R.string.chart_inches, inches) {
            if (valid) {
                val newSpan = if (inches) 100.0 else 101.6
                exactX = x
                exactY = y
                sx = formatted(x, newSpan)
                sy = formatted(y, newSpan)
                inches = !inches
            }
        }
        Action(R.string.measure_swatch) { measuring = true }
        Text(stringResource(if (inches) R.string.chart_imperial else R.string.chart_metric))
        Field(R.string.chart_stitches, sx, KeyboardType.Decimal) { sx = it; exactX = null }
        Field(R.string.chart_row_count, sy, KeyboardType.Decimal) { sy = it; exactY = null }
        if (valid) preview(gauge)
        else Text(stringResource(R.string.chart_bad_gauge), color = MaterialTheme.colorScheme.error)
    }
}
