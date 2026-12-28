package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SegmentedToggleSurface
import com.finnvek.knittools.ui.theme.ComponentDimens

private val brushes = listOf(R.string.chart_free, R.string.chart_line, R.string.chart_box,
    R.string.chart_oval, R.string.chart_diamond)
private val mirrors = listOf(R.string.chart_none, R.string.chart_lr, R.string.chart_ud)

@Composable
internal fun DrawingLabel(editor: Editor): String {
    val symmetry = mirrors.getOrNull(editor.symmetry.ordinal)?.let { stringResource(it) }
        ?: when (editor.symmetry) {
            Symmetry.Six -> "6×"
            Symmetry.Eight -> "8×"
            else -> "4×"
        }
    return stringResource(brushes[editor.brush.ordinal]) + if (editor.symmetry == Symmetry.None) "" else " · $symmetry"
}

@Composable
private fun Choices(labels: List<String>, index: Int, select: (Int) -> Unit) {
    SegmentedToggle(labels, index, select, surface = SegmentedToggleSurface.Dialog)
}

@Composable
internal fun DrawingDialog(model: ChartModel, editor: Editor, close: () -> Unit) {
    var brush by rememberSaveable { mutableStateOf(editor.brush) }
    var symmetry by rememberSaveable { mutableStateOf(editor.symmetry) }
    var stylusOnly by rememberSaveable { mutableStateOf(editor.stylusOnly) }
    var loupe by rememberSaveable { mutableStateOf(editor.loupe) }
    val square = editor.motif.width == editor.motif.height
    Form(stringResource(R.string.chart_drawing), close, { model.drawing(brush, symmetry, stylusOnly, loupe); close() }) {
        Choices(brushes.map { stringResource(it) }, brush.ordinal) { brush = Brush.entries[it] }
        Text(stringResource(R.string.chart_symmetry), style = MaterialTheme.typography.titleMedium)
        Choices(mirrors.map { stringResource(it) } + if (square) listOf("4×", "6×", "8×") else listOf("4×"),
            symmetry.ordinal) { symmetry = Symmetry.entries[it] }
        if (!square || symmetry == Symmetry.Six) Text(stringResource(R.string.chart_square_hint))
        Option(R.string.chart_loupe, loupe) { loupe = !loupe }
        Option(R.string.chart_stylus, stylusOnly) { stylusOnly = !stylusOnly }
        val sample = remember(brush, symmetry, editor.design, editor.yarn) {
            val size = Motif(21, 21)
            val cells = CharArray(441) { 'A' }
            val id = editor.design.ids[editor.yarn]
            fun draw(i: Int) = size.stroke(cells, i, id, symmetry)
            if (brush == Brush.Free) {
                size.shape(45, 152, Brush.Line, ::draw)
                size.shape(152, 132, Brush.Line, ::draw)
            } else size.shape(45, 133, brush, ::draw)
            editor.design.copy(motif = size, cells = cells.concatToString())
        }
        MiniChart(sample, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
    }
}

@Composable
internal fun GridDialog(change: (Design) -> Unit, design: Design, close: () -> Unit) {
    var operation by rememberSaveable { mutableIntStateOf(0) }
    var column by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("1") }
    var dx by rememberSaveable { mutableIntStateOf(0) }
    var dy by rememberSaveable { mutableIntStateOf(0) }
    val w = design.motif.width
    val h = design.motif.height
    val insert = operation == 2
    val last = if (column) w else h
    val max = if (column) 300 else 400
    val position = input.toIntOrNull()?.takeIf { it in 1..(if (insert) last + 1 else last) }
    val result = remember(operation, column, position, dx, dy, design) {
        try {
            when (operation) {
            4 -> EditResult(design.mirroredPiece(), 0)
            0 -> EditResult(design.shift(dx, dy), 0)
            1 -> if (h <= 300) EditResult(design.turn(), 0) else null
            else -> if (position == null || (insert && last == max) || (!insert && last == 1)) null
                else design.splice(column, position - 1, insert)
            }
        } catch (_: IllegalArgumentException) { null }
    }
    var confirmed by remember(result) { mutableStateOf(false) }
    Form(stringResource(R.string.chart_grid_tools), close,
        if (result == null || result.design == design || (result.lost > 0 && !confirmed)) null
        else ({ change(result.design); close() })) {
        Choices(listOf(stringResource(R.string.chart_shift), "90° ↻", stringResource(R.string.chart_insert),
            stringResource(R.string.chart_remove_line), stringResource(R.string.chart_lr)), operation) { operation = it }
        when (operation) {
            0 -> {
                FlowRow {
                    Action(R.string.chart_left) { dx = (dx - 1) % w }
                    Action(R.string.chart_right) { dx = (dx + 1) % w }
                    Action(R.string.chart_up) { dy = (dy + 1) % h }
                    Action(R.string.chart_down) { dy = (dy - 1) % h }
                }
                Text("↔ $dx   ↕ $dy")
            }
            2, 3 -> {
                Option(R.string.chart_column, column) { column = !column }
                Field(if (column) R.string.chart_col_left else R.string.chart_row_bottom, input) { input = it }
            }
        }
        if (result == null) Text(stringResource(if (design.stitches.isEmpty()) R.string.chart_limits else R.string.chart_span_error), color = MaterialTheme.colorScheme.error)
        else {
            Text(stringResource(R.string.chart_area_size, result.design.motif.width, result.design.motif.height))
            MiniChart(result.design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
            ChangeNotice(design, result.design)
            if (result.lost > 0) {
                Text(stringResource(R.string.chart_crop, result.lost))
                Option(R.string.chart_accept_crop, confirmed) { confirmed = !confirmed }
            }
        }
    }
}

@Composable
internal fun BandDialog(change: (Design) -> Unit, design: Design, close: () -> Unit) {
    val unit = remember(design) { design.unitDesign() }
    var input by rememberSaveable { mutableStateOf((design.available ?: design.motif.width).toString()) }
    val width = input.toIntOrNull()?.takeIf { it in 1..1000000 }
    var placement by rememberSaveable { mutableIntStateOf(0) }
    val preview = remember(unit, width, placement) {
        when {
            width == null -> null
            placement == 0 -> unit.copy(available = width)
            !unit.canFitBand(width) -> null
            else -> unit.fitBand(width, Spacing.entries[placement - 1])
        }
    }
    Form(stringResource(R.string.chart_fit_band), close,
        if (preview == null || preview == design) null else ({ change(preview); close() })) {
        Field(R.string.chart_available, input) { input = it }
        if (width == null) Text(stringResource(R.string.chart_bad_count), color = MaterialTheme.colorScheme.error)
        else {
            Text(stringResource(R.string.chart_shortest, unit.motif.width))
            FitText(unit.motif.width, width)
            Choices(listOf(R.string.chart_single, R.string.chart_at_end, R.string.chart_centred, R.string.chart_even)
                .map { stringResource(it) }, placement) { placement = it }
            if (preview == null) Text(stringResource(R.string.chart_outside), color = MaterialTheme.colorScheme.error)
            else {
                Text(stringResource(R.string.chart_area_size, preview.motif.width, preview.motif.height))
                MiniChart(preview, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
                if (!design.flat && width >= 4 && unit.canFitBand(width) && (placement != 0 || width % unit.motif.width == 0)) {
                    val band = remember(preview, width) { if (placement == 0) unit.fitBand(width, Spacing.End) else preview }
                    BandPreview(band)
                }
                if (placement != 0 && width % unit.motif.width != 0) Text(stringResource(R.string.chart_fill_extra))
            }
        }
    }
}

@Composable
private fun BandPreview(band: Design) {
    var angle by rememberSaveable { mutableFloatStateOf(.5f) }
    val fabric = remember(band.palette) { KnittedFabric(band.palette.map { Color(it) }) }
    Text(stringResource(R.string.chart_tube), style = MaterialTheme.typography.bodyMedium)
    Canvas(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 4)
        .pointerInput(Unit) {
            detectHorizontalDragGestures { change, dx ->
                change.consume()
                angle = (angle - dx / size.width.coerceAtLeast(1) * .5f).mod(1f)
            }
        }) { fabric.drawBand(this, band, angle) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton({ angle = 0f }) { Text("0°") }
        TextButton({ angle = .25f }) { Text("90°") }
        TextButton({ angle = .5f }) { Text("180°") }
        TextButton({ angle = .75f }) { Text("270°") }
    }
}

@Composable
internal fun CompareDesigns(library: ChartLibraryModel, design: Design, close: () -> Unit) {
    val others = library.items.filter { it.id != library.session?.writer?.record?.id }
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    val current = checkNotNull(library.session).writer.record
    val saved by produceState<List<com.finnvek.knittools.data.local.ChartRevision>>(emptyList(), current) {
        value = try {
            library.history(current.id)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
    }
    var revision by rememberSaveable { mutableStateOf<Long?>(null) }
    val row = others.find { it.id == selected }
    val previous = saved.firstOrNull { it.id == revision }
    val comparing = selected != null || revision != null
    val source = key(row, previous) {
        val old by produceState<Result<Design>?>(null) {
            if (comparing) value = try {
                Result.success(checkNotNull(if (row != null) library.preview(row)
                    else previous?.let { library.version(current.id, it.id) }))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) { Result.failure(e) }
        }
        old?.getOrNull()
    }
    Form(stringResource(R.string.chart_versions), close,
        if (name.isBlank() || (comparing && source == null) || library.busy) null else ({
            library.saveMotif(name.trim(), source ?: design)
            close()
        }), R.string.chart_duplicate) {
        Text(stringResource(R.string.chart_version_help))
        Field(R.string.chart_name, name, androidx.compose.ui.text.input.KeyboardType.Text) { name = it }
        if (!comparing) {
            if (saved.isNotEmpty()) {
                Text(stringResource(R.string.chart_autosaves), style = MaterialTheme.typography.titleMedium)
                val dates = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,
                    java.text.DateFormat.MEDIUM, androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
                for (item in saved) TextButton({ revision = item.id }) {
                    Text("#${item.number}   " + dates.format(java.util.Date(item.updated)))
                }
            }
            Text(stringResource(R.string.chart_library), style = MaterialTheme.typography.titleMedium)
            MiniChart(design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 2))
            for (item in others) TextButton({ selected = item.id }) { Text(item.name) }
        } else {
            Text(row?.name ?: "#${previous?.number ?: "…"}", style = MaterialTheme.typography.titleMedium)
            if (source != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing)) {
                    for (sample in listOf(design, source)) {
                        Column(Modifier.weight(1f)) {
                            MiniChart(sample, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
                            Text(stringResource(R.string.chart_area_size, sample.motif.width, sample.motif.height))
                        }
                    }
                }
                if (source.motif == design.motif) {
                    val diff = remember(source, design) { design.differences(source) }
                    Text(stringResource(R.string.chart_differences, diff.cells.count { it == 'B' }))
                    MiniChart(diff, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 2))
                }
            } else Text(stringResource(R.string.chart_missing))
            Action(R.string.back) { selected = null; revision = null }
        }
    }
}
