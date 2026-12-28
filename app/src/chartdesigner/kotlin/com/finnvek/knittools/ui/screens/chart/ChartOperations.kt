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
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SegmentedToggleSurface
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.nativeCanvas

internal fun Design.thumbnail(): Bitmap {
    val colours = IntArray(16)
    ids.forEachIndexed { index, id -> colours[id - 'A'] = palette[index] }
    val pixels = IntArray(cells.length)
    val width = motif.width
    for (row in 0 until motif.height) {
        val source = (motif.height - 1 - row) * width
        val target = row * width
        for (col in 0 until width) {
            if (stitches.getOrNull(source + col) != '-') pixels[target + col] = colours[cells[source + col] - 'A']
        }
    }
    return Bitmap.createBitmap(pixels, motif.width, motif.height, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun MiniChart(design: Design, modifier: Modifier, selection: Region? = null, rowRatio: Float = 1f) {
    val image = remember(design) { design.thumbnail() }
    val ink = MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val scale = minOf(size.width / image.width, size.height / (image.height * rowRatio))
        val rise = scale * rowRatio
        val w = image.width * scale
        val h = image.height * rise
        val x = center.x - w / 2
        val y = center.y - h / 2
        if (image.width * image.height <= 4096) {
            for (row in 0 until image.height) {
                for (col in 0 until image.width) {
                    val left = kotlin.math.round(x + col * scale)
                    val top = kotlin.math.round(y + row * rise)
                    val right = kotlin.math.round(x + (col + 1) * scale)
                    val bottom = kotlin.math.round(y + (row + 1) * rise)
                    drawRect(Color(image.getPixel(col, row)), Offset(left, top), Size(right - left, bottom - top))
                }
            }
        } else {
            drawContext.canvas.nativeCanvas.drawBitmap(image, null, RectF(x, y, x + w, y + h), Paint(0).apply { isFilterBitmap = false })
        }
        drawRect(ink, Offset(x, y), Size(w, h), style = Stroke(1f))
        selection?.let {
            val p = Offset(x + it.x * scale, y + h - (it.y + it.height) * rise)
            val bounds = Size(it.width * scale, it.height * rise)
            drawRect(Color.White, p, bounds, style = Stroke(6f))
            drawRect(Color.Black, p, bounds, style = Stroke(3f))
        }
    }
}

@Composable
internal fun Form(
    title: String, dismiss: () -> Unit, confirm: (() -> Unit)?,
    button: Int = R.string.chart_apply, content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                content = content,
            )
        },
        confirmButton = { Button({ confirm?.invoke() }, enabled = confirm != null) { Text(stringResource(button)) } },
        dismissButton = { if (button != R.string.back) CancelButton(onClick = dismiss) },
    )
}

@Composable
internal fun Action(label: Int, click: () -> Unit) {
    TextButton(click) { Text(stringResource(label), color = MaterialTheme.knitToolsColors.primaryReadable) }
}

@Composable
internal fun Option(label: Int, active: Boolean, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = active, onCheckedChange = { click() })
        Text(stringResource(label))
    }
}

@Composable
internal fun Field(label: Int, value: String, type: KeyboardType = KeyboardType.Number, change: (String) -> Unit) {
    LabeledTextField(
        value = value, label = stringResource(label),
        onValueChange = { if (it.length <= if (type == KeyboardType.Text) 80 else 12) change(it) },
        keyboardOptions = KeyboardOptions(keyboardType = type),
    )
}

@Composable
internal fun AreaDialog(library: ChartLibraryModel, model: ChartModel, design: Design, source: Region, dismiss: () -> Unit) {
    if (!design.wholeSymbols(source)) {
        Form(stringResource(R.string.chart_select), dismiss, dismiss, R.string.back) {
            Text(stringResource(R.string.chart_span_error))
        }
        return
    }
    var exporting by rememberSaveable { mutableStateOf(false) }
    if (exporting) {
        val current = checkNotNull(library.session)
        ChartExportDialog(library, current, current.model.editor.value, source, dismiss)
        return
    }
    var save by rememberSaveable { mutableStateOf(false) }
    if (save) {
        var name by rememberSaveable { mutableStateOf("") }
        Form(stringResource(R.string.chart_extract), { save = false }, if (name.isBlank()) null else ({
            library.saveMotif(name.trim(), design.extract(source))
            dismiss()
        }), R.string.save) {
            MiniChart(design.extract(source), Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 2))
            Field(R.string.chart_name, name, KeyboardType.Text) { name = it }
        }
        return
    }
    var action by rememberSaveable { mutableStateOf(EditArea.FlipAcross) }
    var col by rememberSaveable { mutableStateOf((source.x + 1).toString()) }
    var row by rememberSaveable { mutableStateOf((source.y + 1).toString()) }
    var across by rememberSaveable { mutableStateOf("2") }
    var up by rememberSaveable { mutableStateOf("1") }
    val relocate = action == EditArea.Copy || action == EditArea.Move
    val repeat = action == EditArea.Tile
    val x = if (relocate) (col.toIntOrNull()?.takeIf { it in 1..300 } ?: 0) - 1 else source.x
    val y = if (relocate) (row.toIntOrNull()?.takeIf { it in 1..400 } ?: 0) - 1 else source.y
    val nx = if (repeat) across.toIntOrNull()?.takeIf { it in 1..300 } ?: 0 else 1
    val ny = if (repeat) up.toIntOrNull()?.takeIf { it in 1..400 } ?: 0 else 1
    val target = Region(x, y, nx * source.width, ny * source.height)
    val locked = design.layers.any { it.locked }
    val result = remember(design, source, action, target) {
        if (locked || !target.inside(design.motif)) null else try {
            design.transform(source, action, x, y, nx, ny)
        } catch (_: IllegalArgumentException) { null }
    }
    val labels = listOf(R.string.chart_lr, R.string.chart_ud, R.string.chart_copy, R.string.chart_move, R.string.chart_tile, R.string.chart_clear)
    Form(
        stringResource(R.string.chart_area_size, source.width, source.height), dismiss,
        if (result == null || result.design == design) null else ({ model.change(result.design); dismiss() }),
    ) {
        Row {
            Action(R.string.chart_extract) { save = true }
            Action(R.string.chart_export) { exporting = true }
        }
        if (locked) {
            Text(stringResource(R.string.chart_locked))
            return@Form
        }
        SegmentedToggle(labels.map { stringResource(it) }, action.ordinal, { action = EditArea.entries[it] },
            surface = SegmentedToggleSurface.Dialog)
        if (relocate) {
            Field(R.string.chart_col_left, col) { col = it }
            Field(R.string.chart_row_bottom, row) { row = it }
        }
        if (repeat) {
            Text(stringResource(R.string.chart_tile_hint))
            Field(R.string.chart_across, across) { across = it }
            Field(R.string.chart_upward, up) { up = it }
        }
        if (result == null) Text(stringResource(when {
            !target.inside(design.motif) -> R.string.chart_outside
            !design.wholeSymbols(target) -> R.string.chart_span_error
            else -> R.string.chart_catch_limit
        }), color = MaterialTheme.colorScheme.error)
        else {
            MiniChart(result.design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3), target)
            ChangeNotice(design, result.design)
            if (result.lost > 0) Text(stringResource(R.string.chart_overwrite, result.lost))
        }
    }
}

@Composable
internal fun ChangeNotice(before: Design, after: Design) {
    if (before.layers.isNotEmpty()) Text(stringResource(R.string.chart_all_layers))
    val removed = before.catches.size - after.catches.size
    if (removed > 0) Text(stringResource(R.string.chart_removed_catches, removed))
}

@Composable
internal fun SizeDialog(initial: Design?, title: String, dismiss: () -> Unit, apply: (String, Design) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf((initial?.motif?.width ?: 16).toString()) }
    var height by rememberSaveable { mutableStateOf((initial?.motif?.height ?: 16).toString()) }
    var anchorLeft by rememberSaveable { mutableStateOf(false) }
    var left by rememberSaveable { mutableStateOf(initial?.fromLeft ?: false) }
    var flat by rememberSaveable { mutableStateOf(initial?.flat ?: false) }
    var available by rememberSaveable { mutableStateOf(initial?.available?.toString().orEmpty()) }
    val w = width.toIntOrNull() ?: 0
    val h = height.toIntOrNull() ?: 0
    val stitches = available.toIntOrNull()
    val size = if (w in 1..300 && h in 1..400) Motif(w, h) else null
    val valid = available.isBlank() || (stitches != null && stitches in 1..1000000)
    val result = remember(initial, size, anchorLeft) {
        try {
            size?.let { initial?.resize(it, anchorLeft) ?: EditResult(Design("A".repeat(w * h), shades.take(4), it), 0) }
        } catch (_: IllegalArgumentException) { null }
    }
    var confirmed by remember(result) { mutableStateOf(false) }
    Form(
        title, dismiss,
        if (result == null || !valid || (initial == null && name.isBlank()) || (result.lost > 0 && !confirmed)) null
        else ({ apply(name.trim(), result.design.copy(flat = flat, fromLeft = left, available = stitches)) }),
        if (initial == null) R.string.chart_create else R.string.chart_apply,
    ) {
        if (initial == null) Text(stringResource(R.string.chart_history))
        if (initial == null) Field(R.string.chart_name, name, KeyboardType.Text) { name = it }
        Field(R.string.chart_width, width) { width = it }
        Field(R.string.chart_height, height) { height = it }
        if (size == null) Text(stringResource(R.string.chart_limits), color = MaterialTheme.colorScheme.error)
        Option(R.string.chart_flat, flat) { flat = !flat }
        Option(R.string.chart_from_left, left) { left = !left }
        Field(R.string.chart_available, available) { available = it }
        if (!valid) Text(stringResource(R.string.chart_bad_count), color = MaterialTheme.colorScheme.error)
        else if (result != null && stitches != null) RepeatFit(result.design, stitches)
        if (initial != null && size != null && size != initial.motif) {
            Option(R.string.chart_anchor, anchorLeft) { anchorLeft = !anchorLeft }
            if (result == null) {
                Text(stringResource(R.string.chart_span_error), color = MaterialTheme.colorScheme.error)
                return@Form
            }
            ChangeNotice(initial, result.design)
            MiniChart(result.design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 2))
            if (result.lost > 0) {
                Text(stringResource(R.string.chart_crop, result.lost))
                Option(R.string.chart_accept_crop, confirmed) { confirmed = !confirmed }
            }
        }
    }
}

@Composable
internal fun PlaceMotif(library: ChartLibraryModel, model: ChartModel, design: Design, close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var patterns by rememberSaveable { mutableStateOf(false) }
    var stamp by remember { mutableStateOf<Design?>(null) }
    var name by remember { mutableStateOf("") }
    if (patterns) {
        val slot = model.editor.value.yarn
        PatternsDialog({ patterns = false }, design.palette.first(), design.palette[slot.coerceAtLeast(1)], design.available ?: design.motif.width) { title, item ->
            name = title
            stamp = item
            patterns = false
        }
        return
    }
    val rows = library.items.filter { it.id != library.session?.writer?.record?.id }
    val row = rows.find { it.id == selected }
    if (row == null && stamp == null) {
        Form(stringResource(R.string.chart_place), close, close, R.string.back) {
            Action(R.string.chart_patterns) { patterns = true }
            rows.forEach { chart -> ChartRow(chart, library, choose = { selected = chart.id }) {} }
        }
        return
    }
    val source by key(row) { produceState<Design?>(null, row) { value = row?.let { library.preview(it) } } }
    val motif = stamp ?: source
    var col by rememberSaveable(row?.id, name) { mutableStateOf("1") }
    var bottom by rememberSaveable(row?.id, name) { mutableStateOf("1") }
    var transparent by rememberSaveable { mutableStateOf(true) }
    val x = (col.toIntOrNull()?.takeIf { it in 1..300 } ?: 0) - 1
    val y = (bottom.toIntOrNull()?.takeIf { it in 1..400 } ?: 0) - 1
    val area = motif?.let { Region(x, y, it.motif.width, it.motif.height) }
    val fits = area?.inside(design.motif) == true
    val result = remember(motif, design, x, y, transparent) {
        if (motif == null || !fits) null else design.place(motif, x, y, transparent)
    }
    Form(row?.name ?: name, close, if (result == null || result.design == design) null else ({
        model.change(result.design)
        close()
    })) {
        if (motif != null) {
            Text(stringResource(R.string.chart_area_size, motif.motif.width, motif.motif.height))
            if (motif.stitches.isNotEmpty() || motif.catches.isNotEmpty() || motif.layers.isNotEmpty())
                Text(stringResource(R.string.chart_flatten), style = MaterialTheme.typography.bodySmall)
            if (motif.motif.width < design.motif.width) {
                val space = design.motif.width - motif.motif.width
                Row {
                    TextButton({ col = "1" }) { Text("←") }
                    TextButton({ col = (1 + space / 2).toString() }) { Text(stringResource(R.string.chart_centred)) }
                    TextButton({ col = (1 + space).toString() }) { Text("→") }
                }
            }
            Field(R.string.chart_col_left, col) { col = it }
            Field(R.string.chart_row_bottom, bottom) { bottom = it }
            Option(R.string.chart_transparent, transparent) { transparent = !transparent }
            when {
                !fits -> Text(stringResource(R.string.chart_outside), color = MaterialTheme.colorScheme.error)
                result == null -> Text(stringResource(R.string.chart_motif_limit), color = MaterialTheme.colorScheme.error)
                else -> {
                    MiniChart(result.design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3), area)
                    if (result.lost > 0) Text(stringResource(R.string.chart_overwrite, result.lost))
                }
            }
        } else CircularProgressIndicator()
        Action(R.string.chart_choose_chart) { selected = null; stamp = null; name = "" }
    }
}
