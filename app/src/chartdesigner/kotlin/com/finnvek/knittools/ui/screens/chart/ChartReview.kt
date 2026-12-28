package com.finnvek.knittools.ui.screens.chart

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.theme.ComponentDimens
import java.text.NumberFormat

@Composable
internal fun ChartReview(design: Design, model: ChartModel, close: () -> Unit) {
    var marks by remember(design) { mutableStateOf(design.catches) }
    var limit by rememberSaveable { mutableStateOf("5") }
    var join by rememberSaveable { mutableStateOf(!design.flat) }
    var vertical by rememberSaveable { mutableStateOf(false) }
    var method by rememberSaveable { mutableIntStateOf(0) }
    var row by rememberSaveable { mutableIntStateOf(1) }
    val n = limit.toIntOrNull()?.takeIf { it in 1..300 }
    val checkedDesign = remember(design, marks) { design.copy(catches = marks) }
    val checks = remember(checkedDesign, join) {
        (1..design.motif.height).map { r ->
            val yarns = design.workingRow(r)
            RowCheck(r, yarns.toSet().size, checkedDesign.remaining(r, yarns.carries(join, 0)).maxOfOrNull { it.length } ?: 0)
        }
    }
    val seams = remember(checkedDesign, n, vertical) {
        checks.associate { check ->
            check.row to checkedDesign.remaining(check.row, design.nextRound(check.row, n ?: 600, vertical), true)
                .filter { it.length > (n ?: 600) }
        }
    }
    val flagged = remember(checks, n, seams) {
        checks.filter { it.longest > (n ?: 300) || it.colours > 2 || seams.getValue(it.row).isNotEmpty() }
    }
    val selected = row.coerceIn(1, design.motif.height)
    val line = design.workingRow(selected)
    val carries = remember(line, join, selected, checkedDesign) { checkedDesign.remaining(selected, line.carries(join, 0)) }
    val long = carries.filter { it.length > (n ?: 300) }
    val number = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 1 }
    Form(stringResource(R.string.chart_check), close, {
        if (marks != design.catches) model.change(design.copy(catches = marks))
        close()
    }, if (marks == design.catches) R.string.back else R.string.save) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf(R.string.chart_stranded, R.string.chart_intarsia, R.string.chart_duplicate_stitch)
                .forEachIndexed { i, id -> TextButton({ method = i }, enabled = method != i) { Text(stringResource(id)) } }
        }
        if (method != 0) {
            Text(stringResource(if (method == 1) R.string.chart_blocks else R.string.chart_duplicate_help))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ row = selected - 1 }, enabled = selected > 1) { Text("−1") }
                Text(stringResource(R.string.chart_reading, selected), Modifier.weight(1f))
                TextButton({ row = selected + 1 }, enabled = selected < checks.size) { Text("+1") }
            }
            MiniChart(design, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
            if (method == 1) {
                val runs = design.runs(selected, design.startsLeft(selected))
                Text(runs.joinToString("   ") { (id, len) -> "$len$id" })
                Text(runs.groupingBy { it.first }.eachCount().entries.joinToString("   ") { "${it.key} × ${it.value}" })
            } else for (id in design.ids.drop(1)) {
                val positions = line.indices.filter { line[it] == id }
                if (positions.isNotEmpty()) Text("$id   (${positions.size})   " + positions.joinToString { (it + 1).toString() })
            }
            return@Form
        }
        Text(stringResource(R.string.chart_float_help), style = MaterialTheme.typography.bodyMedium)
        Field(R.string.chart_float_limit, limit) { limit = it }
        Option(R.string.chart_join, join) { join = !join }
        if (!design.flat) Option(R.string.chart_vertical_join, vertical) { vertical = !vertical }
        if (!design.flat && design.available?.rem(design.motif.width)?.let { it != 0 } == true)
            Text(stringResource(R.string.chart_unfinished), color = MaterialTheme.colorScheme.error)
        if (n == null) {
            Text("1–300", color = MaterialTheme.colorScheme.error)
            return@Form
        }
        Text(stringResource(R.string.chart_findings, flagged.size, checks.size))
        if (flagged.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (finding in flagged) {
                    TextButton({ row = finding.row }) { Text(finding.row.toString()) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ row = selected - 1 }, enabled = selected > 1) { Text("−1") }
            Text(stringResource(R.string.chart_reading, selected), Modifier.weight(1f))
            TextButton({ row = selected + 1 }, enabled = selected < checks.size) { Text("+1") }
        }
        Text(stringResource(R.string.chart_row_colours, checks[selected - 1].colours))
        Text(stringResource(R.string.chart_reverse), style = MaterialTheme.typography.titleMedium)
        if (line.isEmpty()) {
            Text("Ø")
            return@Form
        }
        key(selected, join) { ReverseRow(design.copy(catches = marks), selected, line, carries, n) }
        val saved = line.indices.filter { design.indexAt(selected, it) in marks }
        for (pos in saved) {
            val index = design.indexAt(selected, pos)
            TextButton({ marks = marks - index }) { Text("✓ ${marks[index]}  ·  ${pos + 1}   ×") }
        }
        val seam = seams.getValue(selected)
        if (long.isEmpty() && seam.isEmpty()) Text(stringResource(R.string.chart_clear_row))
        for (gap in seam) {
            Text(stringResource(R.string.chart_seam) + "  ·  ${gap.yarn}  ·  ${gap.length} " +
                stringResource(R.string.chart_stitches), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                val nextRow = selected % design.motif.height + 1
                for (p in gap.catches(n, line.length + design.workingRow(nextRow).length)) {
                    val target = if (p < line.length) selected else nextRow
                    val pos = if (p < line.length) p else p - line.length
                    val index = design.indexAt(target, pos)
                    val checked = marks[index] == gap.yarn
                    TextButton({
                        marks = if (checked) marks - index else marks + (index to gap.yarn)
                    }, enabled = checked || (marks.size < 4096 && index !in marks)) {
                        Text((if (checked) "✓ " else "⌁ ") + stringResource(R.string.chart_reading, target) + " · " + (pos + 1))
                    }
                }
            }
        }
        for (carry in long) {
            val mm = design.gauge.widthMm(carry.length)
            val length = if (mm == null) "" else " ≈ " +
                number.format(mm / if (design.gauge.inches) 25.4 else 10.0) + " " +
                stringResource(if (design.gauge.inches) R.string.chart_inch else R.string.chart_cm)
            Text(stringResource(R.string.chart_span, carry.yarn.toString(), carry.start + 1,
                carry.end(line.length) + 1, carry.length) + length, style = MaterialTheme.typography.titleMedium)
            val suggestions = carry.catches(n, line.length)
            Text(stringResource(R.string.chart_catch, suggestions.joinToString(", ") { (it + 1).toString() }))
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for (step in 0 until carry.length) {
                    val pos = (carry.start + step) % line.length
                    val index = design.indexAt(selected, pos)
                    val chosen = marks[index] == carry.yarn
                    TextButton({
                        marks = if (chosen) marks - index else marks + (index to carry.yarn)
                    }, enabled = chosen || (marks.size < 4096 && index !in marks)) {
                        Text((if (chosen) "✓ " else if (pos in suggestions) "● " else "") + (pos + 1))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReverseRow(design: Design, row: Int, line: String, carries: List<Carry>, limit: Int) {
    val step = ComponentDimens.SegmentedItemMinHeight
    val active = design.ids.filter { it in line }
    val left = design.startsLeft(row)
    val ink = MaterialTheme.colorScheme.onSurface
    val warning = MaterialTheme.colorScheme.error
    val scroll = rememberScrollState()
    LaunchedEffect(left, scroll.maxValue) { if (left) scroll.scrollTo(scroll.maxValue) }
    Column(Modifier.horizontalScroll(scroll)) {
        Row {
            for (i in line.indices) {
                val pos = if (left) line.lastIndex - i else i
                val colour = Color(design.palette[design.ids.indexOf(line[pos])])
                Column(Modifier.width(step), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((pos + 1).toString(), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.size(step).background(colour), contentAlignment = Alignment.Center) {
                        Text(line[pos].toString() + if (design.indexAt(row, pos) in design.catches) "✓" else "", color = colour.ink())
                    }
                }
            }
        }
        Canvas(Modifier.width(step * line.length).height(step * active.length)) {
            val pitch = size.width / line.length
            for (gap in carries) {
                val y = (active.indexOf(gap.yarn) + .5f) * step.toPx()
                val colour = Color(design.palette[design.ids.indexOf(gap.yarn)])
                val catches = gap.catches(limit, line.length)
                for (j in 0 until gap.length) {
                    val pos = (gap.start + j) % line.length
                    val x = (if (left) line.lastIndex - pos else pos) * pitch
                    drawLine(if (gap.length > limit) warning else ink, Offset(x, y), Offset(x + pitch, y), pitch * .27f)
                    drawLine(colour, Offset(x, y), Offset(x + pitch, y), pitch * .15f)
                    if (pos in catches) drawCircle(warning, pitch * .13f, Offset(x + pitch / 2, y))
                }
            }
        }
    }
}

@Composable
internal fun WrittenChart(design: Design, close: () -> Unit) {
    val rows = remember(design) { design.writtenRows() }
    val context = LocalContext.current
    val title = stringResource(R.string.chart_written)
    val unit = stringResource(if (design.flat) R.string.chart_rows else R.string.chart_dimensions,
        design.motif.width, design.motif.height)
    val key = design.ids.mapIndexed { index, id -> "$id  " + colorCode(design.palette[index]) }.joinToString("   ")
    val text = remember(rows, unit, key, design.glossary) {
        val definitions = design.glossary.filter { it.glyph in design.stitches }.joinToString("") {
            "\n${it.glyph} = ${it.label}   ${it.explanation}"
        }
        unit + "\n" + key + definitions + "\n\n" + rows.joinToString("\n")
    }
    var error by remember { mutableStateOf(false) }
    Form(title, close, {
        error = runCatching {
            checkNotNull(context.getSystemService(ClipboardManager::class.java))
                .setPrimaryClip(ClipData.newPlainText(title, text))
        }.isFailure
        if (!error) close()
    }, R.string.chart_copy) {
        if (error) Text(stringResource(R.string.chart_error), color = MaterialTheme.colorScheme.error)
        SelectionContainer { Text(text) }
    }
}

@Composable
internal fun ContrastDialog(editor: Editor, model: ChartModel, close: () -> Unit) {
    val design = editor.design
    val variants = remember(design) {
        listOf(design) + design.ids.indices.drop(1).map { design.swapGround(it) }
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var simulation by rememberSaveable { mutableIntStateOf(0) }
    val choices = variants[selected]
    val preview = remember(choices, simulation) {
        Vision.entries.getOrNull(simulation - 1)?.preview(choices) ?: choices.grayscale()
    }
    val gaps = remember(choices) { choices.neighbourContrast(!choices.flat) }
    Form(stringResource(R.string.chart_contrast), close, { model.change(choices); close() }) {
        Text(stringResource(R.string.chart_compare))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            variants.forEachIndexed { index, variant ->
                Column(Modifier.width(ComponentDimens.SegmentedItemMinHeight * 2),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    MiniChart(variant, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 2))
                    TextButton({ selected = index }) {
                        Text((if (index == selected) "✓ " else "") + design.ids[index])
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf(R.string.chart_gray, R.string.chart_protan, R.string.chart_deutan, R.string.chart_tritan)
                .forEachIndexed { index, label ->
                    FilterChip(simulation == index, { simulation = index }, { Text(stringResource(label)) })
                    Spacer(Modifier.width(ComponentDimens.SegmentedItemMinHeight / 6))
                }
        }
        Row {
            val size = Modifier.weight(1f).height(ComponentDimens.SegmentedItemMinHeight * 3)
            MiniChart(choices, size)
            MiniChart(preview, size)
        }
        Text(stringResource(R.string.chart_lightness))
        for (pair in gaps) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                for (id in listOf(pair.a, pair.b)) {
                    val colour = Color(choices.palette[choices.ids.indexOf(id)])
                    Box(Modifier.size(ComponentDimens.SegmentedItemMinHeight).background(colour),
                        contentAlignment = Alignment.Center) { Text(id.toString(), color = colour.ink()) }
                }
                Text("   ΔL*  ${pair.difference}", color = if (pair.difference < 15)
                    MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
