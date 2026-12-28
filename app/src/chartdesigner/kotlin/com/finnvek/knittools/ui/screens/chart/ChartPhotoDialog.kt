package com.finnvek.knittools.ui.screens.chart

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.theme.ComponentDimens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt

@Composable
internal fun PhotoDialog(uri: Uri, model: ChartLibraryModel, close: () -> Unit) {
    var source by remember(uri) { mutableStateOf<ChartPixels?>(null) }
    var error by remember(uri) { mutableStateOf(false) }
    LaunchedEffect(uri) {
        try {
            source = model.photo(uri)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        }
    }
    val photo = source
    if (photo == null) {
        Form(stringResource(R.string.chart_photo), close, close, R.string.back) {
            if (error) Text(stringResource(R.string.chart_error)) else CircularProgressIndicator()
        }
        return
    }
    var name by rememberSaveable { mutableStateOf("") }
    var width by rememberSaveable { mutableStateOf("40") }
    var height by rememberSaveable { mutableStateOf("") }
    var colours by rememberSaveable { mutableIntStateOf(4) }
    var fabric by rememberSaveable { mutableStateOf(false) }
    var points by rememberSaveable { mutableStateOf(listOf(0.0, 0.0, 1.0, 0.0, 1.0, 1.0, 0.0, 1.0)) }
    var bowX by rememberSaveable { mutableDoubleStateOf(0.0) }
    var bowY by rememberSaveable { mutableDoubleStateOf(0.0) }
    var manual by rememberSaveable { mutableStateOf(false) }
    var grid by rememberSaveable { mutableStateOf(false) }
    var x1 by rememberSaveable { mutableIntStateOf(0) }
    var x2 by rememberSaveable { mutableIntStateOf(100) }
    var y1 by rememberSaveable { mutableIntStateOf(0) }
    var y2 by rememberSaveable { mutableIntStateOf(100) }
    var taper by rememberSaveable { mutableIntStateOf(0) }
    var tilt by rememberSaveable { mutableIntStateOf(0) }
    var adjust by rememberSaveable { mutableStateOf(false) }
    val skewLimit = 40 - kotlin.math.abs(taper) / 2
    val original = Crop(x1, y1, x2, y2, if (adjust) taper else 0, if (adjust) tilt.coerceIn(-skewLimit, skewLimit) else 0)
    val crop = if (manual) original.copy(corners = points, bowX = bowX, bowY = bowY) else original
    val guess = key(crop, fabric) {
        val result by produceState<Motif?>(null) {
            if (fabric) { delay(250); value = model.lattice(photo, crop) }
        }
        result
    }
    val w = width.toIntOrNull()?.takeIf { it in 1..300 }
    var stitchDensity by rememberSaveable { mutableStateOf<Double?>(null) }
    var rowDensity by rememberSaveable { mutableStateOf<Double?>(null) }
    var inches by rememberSaveable { mutableStateOf(false) }
    var measuring by rememberSaveable { mutableStateOf(false) }
    val gauge = ChartGauge(stitchDensity, rowDensity, inches)
    fun rowsFor(value: ChartGauge) = if (height.isBlank() && w != null && !grid)
        photo.proportionalHeight(w, crop, value.ratio ?: .75) else height.toIntOrNull()
    val h = rowsFor(gauge)
    val gridSize = if (w != null && h != null && h in 1..400) Motif(w, h) else null
    var aligning by remember(gridSize, crop, fabric) { mutableStateOf(false) }
    var before by remember(gridSize, original, manual, fabric) { mutableStateOf<Crop?>(null) }
    var unchanged by remember(gridSize, crop, fabric) { mutableStateOf(false) }
    if (aligning && gridSize != null) {
        LaunchedEffect(crop, gridSize) {
            val next = model.align(photo, gridSize, crop)
            if (next != crop) {
                before = crop
                points = next.corners
                bowX = next.bowX
                bowY = next.bowY
            } else unchanged = true
            aligning = false
        }
    }
    val sample = key(photo, gridSize, crop, colours, fabric) {
        val preview by produceState<FabricSample?>(null) {
            if (gridSize != null && fabric) {
                delay(180)
                value = model.fabric(photo, gridSize, crop, colours)
            }
        }
        preview
    }
    var corrected by rememberSaveable(gridSize, crop, colours, fabric) { mutableStateOf<String?>(null) }
    var review by rememberSaveable(gridSize, crop, colours, fabric) { mutableStateOf(false) }
    var symbols by rememberSaveable(gridSize, crop, colours, fabric) { mutableStateOf("") }
    var solid by rememberSaveable(gridSize, crop, colours, fabric) { mutableStateOf(false) }
    val design = if (fabric) sample?.design?.let { base ->
        val cells = corrected
        base.copy(cells = cells?.takeIf { it.length == base.cells.length && it.all { c -> c in base.ids } } ?: base.cells,
            stitches = symbols.takeIf { it.length == base.cells.length }.orEmpty())
    } else key(photo, gridSize, crop, colours, grid) {
        val preview by produceState<Design?>(null) {
            if (gridSize != null) {
                delay(120)
                value = model.convert(photo, gridSize, crop, colours, grid)
            }
        }
        preview
    }
    val bitmap = remember(photo) {
        Bitmap.createBitmap(photo.pixels, photo.width, photo.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    val title = stringResource(R.string.chart_photo)
    if (measuring) {
        GaugeForm(gauge, { measuring = false }, {
            stitchDensity = it.stitchesPerMm
            rowDensity = it.rowsPerMm
            inches = it.inches
        }) { value ->
            val rows = rowsFor(value)
            if (value.ratio == null) Text(stringResource(R.string.chart_approx))
            if (w != null && rows != null) Text(stringResource(R.string.chart_area_size, w, rows))
        }
        return
    }
    Form(title, close, if (design == null || name.isBlank() || aligning) null else ({
        close()
        val selected = if (solid && fabric) design.copy(cells = design.ids.first().toString().repeat(design.cells.length)) else design
        model.create(name.trim(), selected.copy(gauge = gauge))
    }), R.string.chart_create) {
        Field(R.string.chart_name, name, KeyboardType.Text) { name = it }
        if (review && sample != null && design != null) {
            key(sample) {
                FabricReview(sample, design, solid, { solid = !solid }) {
                    corrected = it.cells
                    symbols = it.stitches
                }
            }
            Action(R.string.chart_reset_crop) { corrected = null; symbols = ""; solid = false; review = false }
            return@Form
        }
        Option(R.string.chart_fabric_photo, fabric) { fabric = !fabric; grid = false }
        if (fabric) {
            Text(stringResource(R.string.chart_detect_help))
            if (guess != null) TextButton({ width = guess.width.toString(); height = guess.height.toString() }) {
                Text(stringResource(R.string.chart_try_grid, guess.width, guess.height))
            }
        }
        Option(R.string.chart_four_corners, manual) {
            manual = !manual
        }
        // A small swatch in a large photo needs the full preview for corner placement.
        val sx = photo.width * x1 / 100
        val sy = photo.height * y1 / 100
        val sw = (photo.width * x2 / 100 - sx).coerceAtLeast(1)
        val sh = (photo.height * y2 / 100 - sy).coerceAtLeast(1)
        fun previewSize(w: Float, h: Float): Size {
            val scale = minOf(w / sw, h / sh)
            return Size(sw * scale, sh * scale)
        }
        Box(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * if (manual) 5 else 3)) {
            if (!manual) Image(bitmap, title, Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize().pointerInput(manual, x1, x2, y1, y2, aligning) {
                if (!manual || aligning) return@pointerInput
                val frame = previewSize(size.width.toFloat(), size.height.toFloat())
                val w = frame.width
                val h = frame.height
                val x = (size.width - w) / 2
                val y = (size.height - h) / 2
                var corner = 0
                detectDragGestures(onDragStart = { start ->
                    corner = listOf(0, 2, 4, 6).minBy { k ->
                        (Offset(x + points[k].toFloat() * w, y + points[k + 1].toFloat() * h) - start).getDistance()
                    }
                }) { change, delta ->
                    change.consume()
                    before = null
                    val next = points.toMutableList()
                    next[corner] = (next[corner] + delta.x / w).coerceIn(0.0, 1.0)
                    next[corner + 1] = (next[corner + 1] + delta.y / h).coerceIn(0.0, 1.0)
                    if (runCatching { original.copy(corners = next) }.isSuccess) points = next
                }
            }) {
                val scale = minOf(this.size.width / photo.width, this.size.height / photo.height)
                val dx = photo.width * scale / 100
                val dy = photo.height * scale / 100
                val bounds = if (manual) previewSize(size.width, size.height) else Size((x2 - x1) * dx, (y2 - y1) * dy)
                val start = if (manual) center - Offset(bounds.width / 2, bounds.height / 2)
                    else center + Offset((x1 - 50) * dx, (y1 - 50) * dy)
                if (manual) drawImage(bitmap, IntOffset(sx, sy), IntSize(sw, sh),
                    IntOffset(start.x.roundToInt(), start.y.roundToInt()),
                    IntSize(bounds.width.roundToInt().coerceAtLeast(1), bounds.height.roundToInt().coerceAtLeast(1)))
                fun at(u: Double, v: Double) = start + Offset(crop.x(u, v).toFloat() * bounds.width,
                    crop.y(u, v).toFloat() * bounds.height)
                val path = androidx.compose.ui.graphics.Path().apply {
                    val first = at(0.0, 0.0)
                    moveTo(first.x, first.y)
                    for (point in listOf(at(1.0, 0.0), at(1.0, 1.0), at(0.0, 1.0))) lineTo(point.x, point.y)
                    close()
                }
                drawPath(path, Color.Black, style = Stroke(6f))
                drawPath(path, Color.White, style = Stroke(3f))
                if (manual) for (i in 0..3) {
                    val p = start + Offset(points[i * 2].toFloat() * bounds.width, points[i * 2 + 1].toFloat() * bounds.height)
                    drawCircle(Color.Black, 14f, p)
                    drawCircle(Color.White, 10f, p)
                }
                if ((grid || fabric) && gridSize != null) {
                    if (manual && minOf(bounds.width / gridSize.width, bounds.height / gridSize.height) >= 20f) {
                        for (row in 0 until gridSize.height) for (col in 0 until gridSize.width) {
                            val p = at((col + .5) / gridSize.width, (row + .5) / gridSize.height)
                            drawCircle(Color.Black.copy(alpha = .7f), 4f, p, style = Stroke(3f))
                            drawCircle(Color.White, 4f, p, style = Stroke(1.5f))
                        }
                    }
                    fun guide(position: Double, column: Boolean) {
                        fun point(t: Double) = if (column) at(position, t) else at(t, position)
                        val segments = if (crop.bowX == 0.0 && crop.bowY == 0.0) 1 else 12
                        var previous = point(0.0)
                        for (step in 1..segments) {
                            val end = point(step.toDouble() / segments)
                            drawLine(Color.White.copy(alpha = .5f), previous, end)
                            previous = end
                        }
                    }
                    for (i in 1 until gridSize.width) guide(i.toDouble() / gridSize.width, true)
                    for (i in 1 until gridSize.height) guide(i.toDouble() / gridSize.height, false)
                }
            }
        }
        if (manual && fabric && gridSize != null) {
            if (aligning) LinearProgressIndicator(Modifier.fillMaxWidth()) else {
                val prior = before
                if (prior == null) Action(R.string.chart_align_grid) { aligning = true }
                else Action(R.string.chart_undo_grid) {
                    points = prior.corners
                    bowX = prior.bowX
                    bowY = prior.bowY
                    before = null
                }
                if (unchanged) Text(stringResource(R.string.chart_alignment_same))
            }
        }
        Text(stringResource(R.string.chart_crop_photo))
        Text("↔  $x1–$x2 %")
        RangeSlider(x1.toFloat()..x2.toFloat(), {
            x1 = it.start.roundToInt().coerceAtMost(99)
            x2 = it.endInclusive.roundToInt().coerceAtLeast(x1 + 1)
        }, valueRange = 0f..100f)
        Text("↕  $y1–$y2 %")
        RangeSlider(y1.toFloat()..y2.toFloat(), {
            y1 = it.start.roundToInt().coerceAtMost(99)
            y2 = it.endInclusive.roundToInt().coerceAtLeast(y1 + 1)
        }, valueRange = 0f..100f)
        if (!manual) Option(R.string.chart_perspective, adjust) { adjust = !adjust }
        if (adjust && !manual) {
            Text("↔  $taper %")
            Slider(taper.toFloat(), { taper = it.roundToInt() }, valueRange = -40f..40f)
            Text(stringResource(R.string.chart_tilt) + "  ${crop.tilt} %")
            Slider(crop.tilt.toFloat(), { tilt = it.roundToInt() }, valueRange = -skewLimit.toFloat()..skewLimit.toFloat())
        }
        if (!fabric) Option(R.string.chart_grid_photo, grid) { grid = !grid }
        Field(R.string.chart_width, width) { width = it }
        Field(R.string.chart_height, height) { height = it }
        Action(R.string.chart_gauge) { measuring = true }
        if (!grid && height.isBlank() && gauge.ratio == null) Text(stringResource(R.string.chart_approx))
        Text(stringResource(R.string.chart_palette) + "   $colours")
        Slider(colours.toFloat(), { colours = it.roundToInt() }, valueRange = 2f..16f, steps = 13)
        when {
            gridSize == null -> Text(stringResource(R.string.chart_limits), color = MaterialTheme.colorScheme.error)
            design == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> {
                Text(stringResource(R.string.chart_area_size, gridSize.width, gridSize.height))
                if (sample != null) {
                    Text(stringResource(R.string.chart_uncertain, sample.uncertain.size))
                    Action(R.string.chart_review_photo) { review = true }
                }
                MiniChart(design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 4),
                    rowRatio = gauge.ratio?.toFloat() ?: if (grid) 1f else .75f)
            }
        }
    }
}

@Composable
private fun FabricReview(sample: FabricSample, draft: Design, solid: Boolean, toggleSolid: () -> Unit, update: (Design) -> Unit) {
    val m = draft.motif
    var slot by remember { mutableIntStateOf(0) }
    val pending = remember { mutableStateListOf<Int>().apply {
        addAll(sample.uncertain.filter { draft.cells[it] == sample.design.cells[it] })
    } }
    val changes = remember { mutableStateListOf<List<Triple<Int, Char, Boolean>>>() }
    var focus by remember { mutableIntStateOf(pending.firstOrNull() ?: 0) }
    var overlay by remember { mutableStateOf(true) }
    val source = remember(sample) { with(sample.reference) {
        Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
    } }
    var structure by rememberSaveable { mutableStateOf(false) }
    Option(R.string.chart_structure, structure) { structure = !structure }
    if (structure) {
        StructureReview(sample, draft, source, focus, update)
        Option(R.string.chart_one_yarn, solid, toggleSolid)
        return
    }
    if (solid) Option(R.string.chart_one_yarn, true, toggleSolid)
    val cols = minOf(m.width, 10)
    val rows = minOf(m.height, 10)
    val x = (focus % m.width - cols / 2).coerceIn(0, m.width - cols)
    val y = (m.height - 1 - focus / m.width - rows / 2).coerceIn(0, m.height - rows)
    val scale = source.width / m.width
    val highlighted = remember(focus, draft, pending.size) { pending.toSet() }
    val fixes = key(draft, highlighted) {
        val suggestions by produceState<Map<Int, Char>>(emptyMap()) {
            if (highlighted.isNotEmpty()) {
                delay(120)
                value = withContext(Dispatchers.Default) { draft.repeatCorrections(highlighted) { ensureActive() } }
            }
        }
        suggestions
    }
    Text(stringResource(R.string.chart_uncertain, pending.size))
    if (fixes.isNotEmpty()) {
        TextButton({
            val cells = draft.cells.toCharArray()
            changes.add(fixes.keys.map { Triple(it, cells[it], true) })
            for ((i, next) in fixes) cells[i] = next
            val left = pending.filterNot { it in fixes }
            pending.clear()
            pending.addAll(left)
            focus = fixes.keys.first()
            update(draft.copy(cells = cells.concatToString()))
        }) { Text(stringResource(R.string.chart_fix_repeat, fixes.size)) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        draft.ids.forEachIndexed { i, id -> Swatch(draft.palette[i], i == slot, id.toString()) { slot = i } }
    }
    Canvas(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 5)
        .pointerInput(draft, slot, x, y) {
            detectTapGestures { p ->
                val col = (p.x * cols / size.width).toInt().coerceIn(0, cols - 1)
                val row = (p.y * rows / size.height).toInt().coerceIn(0, rows - 1)
                val index = m.tileIndex(x + col, y + row)
                changes.add(listOf(Triple(index, draft.cells[index], pending.remove(index))))
                val cells = draft.cells.toCharArray()
                cells[index] = draft.ids[slot]
                update(draft.copy(cells = cells.concatToString()))
            }
        }) {
        drawImage(source, IntOffset(x * scale, y * scale), IntSize(cols * scale, rows * scale),
            IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()))
        val step = Size(size.width / cols, size.height / rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = m.tileIndex(x + c, y + r)
            val start = Offset(c * step.width, r * step.height)
            if (overlay) drawRect(Color(draft.palette[draft.ids.indexOf(draft.cells[i])]).copy(alpha = .48f), start, step)
            drawRect(Color.Black.copy(alpha = .5f), start, step, style = Stroke(1f))
            if (i in highlighted) {
                val p = start + Offset(step.width * .75f, step.height * .25f)
                drawCircle(Color.Black, step.minDimension * .15f, p)
                drawCircle(Color.White, step.minDimension * .09f, p)
            }
            if (focus == i) drawRect(Color.White, start, step, style = Stroke(4f))
        }
    }
    Option(R.string.chart_palette, overlay) { overlay = !overlay }
    FlowRow {
        for ((symbol, dx, dy) in listOf(Triple("←",-5,0), Triple("→",5,0), Triple("↑",0,5), Triple("↓",0,-5))) {
            TextButton({
                focus = (focus / m.width + dy).coerceIn(0, m.height - 1) * m.width +
                    (focus % m.width + dx).coerceIn(0, m.width - 1)
            }) { Text(symbol) }
        }
        if (pending.isNotEmpty()) TextButton({
            focus = pending[(pending.indexOf(focus) + 1) % pending.size]
        }) { Text("● →") }
        if (changes.isNotEmpty()) Action(R.string.pattern_annotation_undo) {
            val batch = changes.removeAt(changes.lastIndex)
            val cells = draft.cells.toCharArray()
            for ((index, id, _) in batch) cells[index] = id
            pending.addAll(batch.filter { it.third }.map { it.first })
            focus = batch.first().first
            update(draft.copy(cells = cells.concatToString()))
        }
    }
}

@Composable
private fun StructureReview(
    sample: FabricSample, design: Design, photo: androidx.compose.ui.graphics.ImageBitmap, initialCell: Int, update: (Design) -> Unit,
) {
    val m = design.motif
    val marks by produceState<List<FabricMark>?>(null, sample) {
        value = withContext(Dispatchers.Default) { sample.structures { ensureActive() } }
    }
    val all = marks
    if (all == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    Text(stringResource(R.string.chart_structure_help))
    var contrast by rememberSaveable { mutableStateOf(false) }
    Option(R.string.chart_enhance_detail, contrast) { contrast = !contrast }
    val overlay = if (contrast) {
        val enhanced by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, sample) {
            value = withContext(Dispatchers.Default) {
                val pixels = sample.structureLight { ensureActive() }
                for (i in pixels.indices) pixels[i] = 0xff000000.toInt() or (pixels[i] * 0x010101)
                Bitmap.createBitmap(pixels, photo.width, photo.height, Bitmap.Config.ARGB_8888).asImageBitmap()
            }
        }
        if (enhanced == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        enhanced ?: photo
    } else photo
    if (all.isEmpty()) Text(stringResource(R.string.chart_no_marks))
    val labels = androidx.compose.ui.res.stringArrayResource(R.array.chart_operations)
    var pos by rememberSaveable { mutableIntStateOf(0) }
    val mark = all.getOrNull(pos)
    var manual by rememberSaveable { mutableStateOf(false) }
    val placing = manual || mark == null
    var focus by rememberSaveable { mutableIntStateOf(mark?.index ?: initialCell) }
    if (mark != null) Option(R.string.chart_place_mark, manual) {
        manual = !manual
        if (!manual) focus = mark.index
    }
    fun move(delta: Int) {
        pos = (pos + delta).mod(all.size)
        focus = all[pos].index
    }
    data class Edit(val suggestion: Int, val cell: Int, val manual: Boolean, val stitches: String)
    val history = remember { mutableStateListOf<Edit>() }
    val span = if (placing) 1 else requireNotNull(mark).symbol.span
    val col = focus % m.width
    val row = m.height - 1 - focus / m.width
    val cols = minOf(m.width, 8)
    val rows = minOf(m.height, 7)
    val x = (col + span / 2 - cols / 2).coerceIn(0, m.width - cols)
    val y = (row - rows / 2).coerceIn(0, m.height - rows)
    val scale = photo.width / m.width
    if (placing) {
        Text(stringResource(R.string.chart_manual_position, focus / m.width + 1, col + 1))
    } else Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        TextButton({ move(-1) }, enabled = all.size > 1) { Text("←") }
        Text(stringResource(R.string.chart_mark_position, pos + 1, all.size, focus / m.width + 1, col + 1),
            Modifier.weight(1f))
        TextButton({ move(1) }, enabled = all.size > 1) { Text("→") }
    }
    Canvas(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 5)
        .pointerInput(x, y, cols, rows) {
            detectTapGestures { point ->
                focus = m.tileIndex(x + (point.x * cols / size.width).toInt().coerceIn(0, cols - 1),
                    y + (point.y * rows / size.height).toInt().coerceIn(0, rows - 1))
            }
        }) {
        drawImage(overlay, IntOffset(x * scale, y * scale), IntSize(cols * scale, rows * scale),
            IntOffset.Zero, IntSize(size.width.toInt(), size.height.toInt()))
        val step = Size(size.width / cols, size.height / rows)
        for (r in 0 until rows) for (c in 0 until cols) {
            val i = m.tileIndex(x + c, y + r)
            val at = Offset(c * step.width, r * step.height)
            drawRect(Color.Black.copy(alpha = .4f), at, step, style = Stroke(1f))
            if (design.stitches.getOrNull(i)?.let { it != 'K' } == true) {
                val centre = at + Offset(step.width * .5f, step.height * .5f)
                drawCircle(Color.Black, step.minDimension * .18f, centre)
                drawCircle(Color.White, step.minDimension * .11f, centre)
            }
        }
        val start = Offset((col-x) * step.width, (row-y) * step.height)
        val frame = Size(step.width * minOf(span, m.width-col), step.height)
        drawRect(Color.Black, start, frame, style = Stroke(4.dp.toPx()))
        drawRect(Color.White, start, frame, style = Stroke(2.dp.toPx()))
    }
    val choices = if (placing) listOf(Operation.Over, Operation.CableFront) else listOf(requireNotNull(mark).symbol)
    for (symbol in choices) for (opposite in listOf(false, true)) {
        val current = FabricMark(focus, symbol, 0)
        val proposal = remember(design, current, opposite) { design.acceptMark(current, opposite) }
        val label = when {
            current.symbol == Operation.Over -> {
                val decrease = if (opposite) Operation.Right else Operation.Left
                if (opposite) "${decrease.label} · YO" else "YO · ${decrease.label}"
            }
            else -> {
                val op = if (opposite) current.symbol.mirror() else current.symbol
                "${op.label} · ${labels[op.ordinal]}"
            }
        }
        OutlinedButton({
            if (proposal != null) {
                if (history.size == 24) history.removeAt(0)
                history.add(Edit(pos, focus, manual, design.stitches))
                update(proposal)
                if (!placing && all.size > 1) move(1)
            }
        }, enabled = proposal != null, modifier = Modifier.fillMaxWidth()) { Text(label) }
    }
    if (history.isNotEmpty()) Action(R.string.pattern_annotation_undo) {
        val previous = history.removeAt(history.lastIndex)
        pos = previous.suggestion
        focus = previous.cell
        manual = previous.manual
        update(design.copy(stitches = previous.stitches))
    }
}
