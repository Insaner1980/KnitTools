package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.theme.ComponentDimens
import java.text.NumberFormat
import kotlin.math.*

@Composable
internal fun GarmentDialog(library: ChartLibraryModel, base: Design, close: () -> Unit) {
    var whole by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(false) }
    val record = library.session?.writer?.record
    val instructions = record?.let { library.details[it.id]?.notes }.orEmpty()
    if (notes && instructions.isNotBlank()) {
        Form(stringResource(R.string.chart_notes), { notes = false }, { notes = false }, R.string.back) {
            androidx.compose.foundation.text.selection.SelectionContainer { Text(instructions) }
        }
        return
    }
    if (whole) {
        PatternDialog(library, base, { whole = false }, close)
        return
    }
    val labels = listOf(R.string.chart_hat, R.string.chart_sleeve, R.string.chart_mitten, R.string.chart_scarf,
        R.string.chart_body, R.string.chart_yoke, R.string.chart_sock).map { stringResource(it) }
    var piece by rememberSaveable { mutableStateOf(Piece.Hat) }
    var expanded by remember { mutableStateOf(false) }
    val unit = remember(base) { base.unitDesign() }
    val count = base.available?.takeIf { it <= 300 } ?: maxOf(unit.motif.width, 60 / unit.motif.width * unit.motif.width)
    var bottom by rememberSaveable(piece) { mutableStateOf(count.toString()) }
    var top by rememberSaveable(piece) { mutableStateOf(when (piece) {
        Piece.Yoke -> maxOf(1, count / 3)
        Piece.Hat, Piece.Mitten, Piece.Sock -> minOf(8, count)
        Piece.Sleeve -> minOf(300, count * 2)
        Piece.Body -> maxOf(1, count * 3 / 4)
        Piece.Scarf -> count
    }.toString()) }
    var rows by rememberSaveable(piece) { mutableStateOf(maxOf(32, unit.motif.height).toString()) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var mirrored by rememberSaveable { mutableStateOf(false) }
    var flat by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var shaping by rememberSaveable { mutableStateOf(true) }
    var centred by rememberSaveable { mutableStateOf(false) }
    var measured by rememberSaveable(piece) { mutableStateOf(false) }
    var add by rememberSaveable(piece) { mutableStateOf(false) }
    var points by rememberSaveable(piece, stateSaver = listSaver<List<ShapingPoint>, Int>(
        save = { list -> list.flatMap { listOf(it.row, it.count) } },
        restore = { list -> list.chunked(2).map { ShapingPoint(it[0], it[1]) } },
    )) { mutableStateOf(emptyList()) }
    val g = unit.gauge
    if (measured) {
        PieceMeasurements(g, piece == Piece.Scarf, { measured = false }) { a, b, h ->
            bottom = a.toString()
            top = b.toString()
            rows = h.toString()
            measured = false
        }
        return
    }
    if (add) {
        var at by rememberSaveable { mutableStateOf("") }
        var amount by rememberSaveable { mutableStateOf("") }
        val r = at.toIntOrNull() ?: 0
        val n = amount.toIntOrNull() ?: 0
        val valid = r >= 2 && r < (rows.toIntOrNull() ?: 0) && n in 1..300
        Form(stringResource(R.string.chart_add_point), { add = false }, if (!valid) null else ({
            points = (points.filter { it.row != r } + ShapingPoint(r, n)).sortedBy { it.row }
            add = false
        })) {
            Text(stringResource(R.string.chart_point_help))
            Field(R.string.chart_row_bottom, at) { at = it }
            Field(R.string.chart_stitches, amount) { amount = it }
            if (at.isNotEmpty() && amount.isNotEmpty() && !valid)
                Text(stringResource(R.string.chart_point_range, (rows.toIntOrNull() ?: 0) - 1), color = MaterialTheme.colorScheme.error)
        }
        return
    }
    val placement = remember(unit, piece, bottom, top, rows, offset, mirrored, points, centred) {
        try {
            Placement(unit, piece, bottom.toInt(), top.toInt(), rows.toInt(), offset, mirrored, points, centred)
        } catch (_: IllegalArgumentException) { null }
    }
    val draft = remember(placement, shaping) {
        if (shaping && placement?.invalidRow != null) null else placement?.template(shaping)
    }
    Form(stringResource(R.string.chart_garment), close, if (draft == null || name.isBlank()) null else ({
        library.saveMotif(name.trim(), draft)
        close()
    }), R.string.chart_duplicate) {
        Button({ whole = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.chart_make_whole)) }
        if (instructions.isNotBlank()) Action(R.string.chart_notes) { notes = true }
        Box {
            OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) { Text(labels[piece.ordinal] + "   ▾") }
            DropdownMenu(expanded, { expanded = false }) {
                Piece.entries.forEach { p -> DropdownMenuItem({ Text(labels[p.ordinal]) }, { expanded = false; piece = p }) }
            }
        }
        if (placement != null) {
            var row by rememberSaveable(piece) { mutableIntStateOf(1) }
            val r = row.coerceIn(1, placement.height)
            PiecePreview(placement, flat || piece == Piece.Scarf, r)
            if (piece != Piece.Scarf) Option(R.string.chart_unwrap, flat) { flat = !flat }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TextButton({ offset = (offset - 1).mod(unit.motif.width) }) { Text("←") }
                TextButton({ offset = 0 }) { Text("↔  $offset") }
                TextButton({ offset = (offset + 1).mod(unit.motif.width) }) { Text("→") }
            }
            Option(R.string.chart_lr, mirrored) { mirrored = !mirrored }
            Option(R.string.chart_centred, centred) { centred = !centred }
            val f = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 1 }
            fun measure(mm: Double?) = mm?.let { f.format(it / if (g.inches) 25.4 else 10.0) } ?: "–"
            if (g.stitchesPerMm != null || g.rowsPerMm != null) {
                Text(measure(g.widthMm(placement.first)) + " → " + measure(g.widthMm(placement.last)) +
                    "   ×   " + measure(g.heightMm(placement.height)) + " " +
                    stringResource(if (g.inches) R.string.chart_inch else R.string.chart_cm))
            } else Text(stringResource(R.string.chart_approx))
            val uneven = placement.counts.count { it % unit.motif.width != 0 }
            if (uneven > 0) Text(stringResource(R.string.chart_partial, uneven), color = MaterialTheme.colorScheme.error)
            Row {
                TextButton({ row = r - 1 }, enabled = r > 1) { Text("−1") }
                TextButton({ row = 1 }, Modifier.weight(1f)) {
                    Text(stringResource(R.string.chart_reading, r) + "  ·  " + placement.counts[r - 1])
                }
                TextButton({ row = r + 1 }, enabled = r < placement.height) { Text("+1") }
            }
            FitText(unit.motif.width, placement.counts[r - 1])
            if (placement.changes.isNotEmpty()) {
                Option(R.string.chart_shape_ops, shaping) { shaping = !shaping }
                val bad = placement.invalidRow
                if (shaping && bad != null) {
                    Text(stringResource(R.string.chart_shape_error, bad), color = MaterialTheme.colorScheme.error)
                } else {
                    val changes = placement.changes
                    TextButton({ row = (changes.firstOrNull { it >= r } ?: changes.first()) + 1 }) {
                        Text(stringResource(R.string.chart_next_change, changes.size))
                    }
                    if (shaping && draft != null) {
                        val cmd = draft.commands(r)
                        Text("${cmd.input} → ${cmd.output}    ${cmd.directions}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        } else Text(stringResource(R.string.chart_limits), color = MaterialTheme.colorScheme.error)
        if (g.ratio != null) Action(R.string.chart_use_sizes) { measured = true }
        Field(R.string.chart_lower_edge, bottom) { bottom = it }
        Field(R.string.chart_upper_edge, top) { top = it }
        Field(R.string.chart_height, rows) { rows = it }
        for (point in points) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.chart_reading, point.row) + "  ·  " + point.count,
                    Modifier.weight(1f), color = if (point.row >= (rows.toIntOrNull() ?: 0))
                        MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Action(R.string.chart_remove_line) { points = points - point }
            }
        }
        if ((rows.toIntOrNull() ?: 0) in 3..400) Action(R.string.chart_add_point) { add = true }
        Text(stringResource(R.string.chart_piece_help))
        Field(R.string.chart_name, name, KeyboardType.Text) { name = it }
    }
}

@Composable
private fun PieceMeasurements(gauge: ChartGauge, scarf: Boolean, close: () -> Unit, apply: (Int, Int, Int) -> Unit) {
    var first by rememberSaveable { mutableStateOf("") }
    var last by rememberSaveable { mutableStateOf("") }
    var height by rememberSaveable { mutableStateOf("") }
    val a = measuredCount(first, gauge.stitchesPerMm, gauge.inches) ?: 0
    val b = measuredCount(last, gauge.stitchesPerMm, gauge.inches) ?: 0
    val h = measuredCount(height, gauge.rowsPerMm, gauge.inches) ?: 0
    val valid = a in 1..300 && b in 1..300 && h in 2..400
    Form(stringResource(R.string.chart_use_sizes), close, if (!valid) null else ({ apply(a, b, h) })) {
        Text(stringResource(if (gauge.inches) R.string.measurement_unit_inch else R.string.measurement_unit_cm))
        Text(stringResource(if (scarf) R.string.chart_flat_widths else R.string.chart_circumferences))
        Field(R.string.chart_first_measure, first, KeyboardType.Decimal) { first = it }
        Field(R.string.chart_last_measure, last, KeyboardType.Decimal) { last = it }
        Field(R.string.measured_height, height, KeyboardType.Decimal) { height = it }
        if (valid) Text("${a} → ${b}   ×   ${h}")
        else if (first.isNotEmpty() && last.isNotEmpty() && height.isNotEmpty())
            Text(stringResource(R.string.chart_limits), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun PiecePreview(p: Placement, flat: Boolean, selected: Int) {
    var angle by rememberSaveable { mutableFloatStateOf(.5f) }
    val source = p.source
    val marker = MaterialTheme.colorScheme.primary
    val palette = remember(source.palette) { source.palette.map { Color(it) } }
    Canvas(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 5)
        .pointerInput(flat) {
            if (!flat) detectHorizontalDragGestures { change, dx ->
                change.consume()
                angle = (angle - dx / size.width.coerceAtLeast(1)).mod(1f)
            }
        }) {
        val ratio = source.gauge.ratio?.toFloat() ?: .75f
        val arc = p.piece == Piece.Yoke && !flat
        val projected = if (flat) p.width.toFloat() else p.width / PI.toFloat()
        val unit = minOf(size.width / projected, size.height / (ratio * p.height)) * .94f
        val rise = unit * ratio
        val inner = minOf(p.first, p.last).toFloat() / (2 * PI.toFloat())
        val ring = size.minDimension * .46f / (inner + ratio * p.height)
        for (r in p.counts.indices) {
            val count = p.counts[r]
            val radius = unit * count / (2 * PI.toFloat())
            val y = center.y + (p.height * .5f - 1 - r) * rise
            val outer = maxOf(p.first, p.last) == p.first
            val radial = ring * (inner + (if (outer) p.height - 1 - r else r) * ratio + ratio / 2)
            fun colour(i: Int) = palette[source.ids.indexOf(p.colour(r, i.mod(count)))]
            if (arc) {
                var j = 0
                while (j < count) {
                    val shade = colour(j)
                    var next = j + 1
                    while (next < count && colour(next) == shade) next++
                    drawArc(shade, -90f + 360f * (j.toFloat() / count - angle), 360f * (next - j) / count + .08f,
                        false, center - Offset(radial, radial), Size(radial * 2, radial * 2), style = Stroke(ring * ratio + .55f))
                    j = next
                }
                if (r + 1 == selected) {
                    drawCircle(Color.White, radial, style = Stroke(4f))
                    drawCircle(marker, radial, style = Stroke(2f))
                }
                val startAngle = -PI / 2 - 2 * PI * angle
                val seam = center + Offset(cos(startAngle).toFloat(), sin(startAngle).toFloat()) * radial
                drawCircle(marker, maxOf(1.5f, ring * ratio / 2), seam)
                if (r + 1 == selected) {
                    val front = center + (center - seam)
                    drawCircle(Color.White, 7f, front)
                    drawCircle(marker, 5f, front)
                }
                continue
            }
            val mid = count * angle
            val first = if (flat) 0 else floor(mid - count * .25f).toInt()
            val end = if (flat) count else ceil(mid + count * .25f).toInt()
            fun pos(j: Int) = center.x + if (flat) (j - count * .5f) * unit else
                radius * sin(((j - mid) / count).coerceIn(-.25f, .25f) * (2 * PI).toFloat())
            for (j in first until end) {
                val x = pos(j)
                val width = pos(j + 1) - x
                val shade = colour(j)
                drawRect(shade, Offset(x, y), Size(width + .6f, rise + .55f))
                if (!flat) {
                    val depth = ((x + width / 2 - center.x) / radius).coerceIn(-1f,1f)
                    drawRect(Color.Black.copy(alpha = depth * depth * .42f), Offset(x, y), Size(width, rise))
                }
                if (width >= 4f && rise >= 3f) {
                    val bottom = Offset(x + width * .5f, y + rise)
                    drawLine(Color.Black.copy(alpha = .24f), Offset(x, y), bottom, width * .15f)
                    drawLine(Color.White.copy(alpha = .28f), Offset(x + width, y), bottom, width * .15f)
                }
            }
            if (r + 1 == selected) {
                val a = Offset(pos(first), y + rise / 2)
                val b = Offset(pos(end), a.y)
                drawLine(Color.White, a, b, 4f)
                drawLine(marker, a, b, 2f)
                if (flat || abs(mid - count * .5f) <= count * .25f) {
                    val front = if (flat) center.x else center.x +
                        radius * sin((.5f - angle) * (2 * PI).toFloat())
                    drawCircle(Color.White, 7f, Offset(front, a.y))
                    drawCircle(marker, 5f, Offset(front, a.y))
                }
            }
            if (!flat && (first <= 0 || end >= count)) {
                val seam = pos(if (first <= 0) 0 else count)
                drawLine(marker, Offset(seam, y), Offset(seam, y + rise), 3f)
            }
        }
    }
}
