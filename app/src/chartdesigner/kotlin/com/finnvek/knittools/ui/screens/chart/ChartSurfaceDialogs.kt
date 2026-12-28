package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.domain.model.ProjectYarnUsageItem
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageUnit
import com.finnvek.knittools.domain.model.YarnUsageSourceStatus
import java.text.NumberFormat

@Composable
internal fun LayerDialog(model: ChartModel, base: Design, close: () -> Unit) {
    val label = stringResource(R.string.chart_layers)
    val ground = stringResource(R.string.chart_single)
    var draft by remember(base) { mutableStateOf(base) }
    val layers = draft.layers.ifEmpty { listOf(InkLayer(ground, draft.cells)) }
    val selected = draft.activeLayer
    val active = layers[selected]
    fun modify(layer: InkLayer) {
        draft = draft.stack(layers.toMutableList().apply { set(selected, layer) }, selected)
    }
    fun reorder(target: Int) {
        draft = draft.stack(layers.toMutableList().apply { add(target, removeAt(selected)) }, target)
    }
    Form(label, close, { model.change(draft); close() }) {
        MiniChart(draft, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3))
        Text(stringResource(R.string.chart_layer_help))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            layers.forEachIndexed { index, layer ->
                TextButton({ draft = draft.stack(layers, index) }, enabled = index != selected) {
                    Text((if (index == selected) "✓ " else "") + "${index + 1}  " + layer.name)
                }
            }
        }
        Field(R.string.chart_layer_name, active.name, KeyboardType.Text) { modify(active.copy(name = it.filterNot(Char::isISOControl))) }
        Option(R.string.chart_visible, active.visible) { modify(active.copy(visible = !active.visible)) }
        Option(R.string.chart_lock, active.locked) { modify(active.copy(locked = !active.locked)) }
        FlowRow {
            if (layers.size < 6) Action(R.string.chart_new_layer) {
                draft = draft.stack(layers + InkLayer("", "A".repeat(draft.cells.length)), layers.size)
            }
            if (selected > 0) Action(R.string.chart_down) { reorder(selected - 1) }
            if (selected < layers.lastIndex) Action(R.string.chart_up) { reorder(selected + 1) }
            if (layers.size > 1 && !active.locked) Action(R.string.chart_remove_line) {
                draft = draft.stack(layers.toMutableList().apply { removeAt(selected) }, 0)
            }
        }
        if (draft.layers.isNotEmpty() || draft.stitches.isNotEmpty() || draft.catches.isNotEmpty()) {
            Action(R.string.chart_flatten) { draft = draft.visibleCopy() }
            Text(stringResource(R.string.chart_flatten_help), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun SymbolDialog(model: ChartModel, base: Design, close: () -> Unit) {
    var draft by remember(base) { mutableStateOf(if (base.stitches.isEmpty())
        base.copy(stitches = "K".repeat(base.cells.length)) else base) }
    var picked by remember { mutableStateOf('K') }
    val op = draft.symbol(picked)
    var adding by remember { mutableStateOf(false) }
    if (adding) {
        CustomSymbolForm(draft, { adding = false }) {
            draft = draft.copy(glossary = draft.glossary + it)
            picked = it.glyph
            adding = false
        }
        return
    }
    var row by rememberSaveable { mutableIntStateOf(1) }
    var invalid by remember { mutableStateOf(false) }
    val w = draft.motif.width
    val height = draft.motif.height
    val faults = remember(draft.stitches) { draft.unbalanced() }
    val scroll = rememberScrollState()
    val instructions = draft.commands(row)
    Form(stringResource(R.string.chart_symbols), close, { model.change(draft); close() }) {
        Text(stringResource(R.string.chart_symbol_help))
        FlowRow {
            for (choice in draft.symbols) {
                TextButton({ picked = choice.glyph; invalid = false }, enabled = choice != op) {
                    Text((if (choice == op) "✓ " else "") + choice.label)
                }
            }
        }
        val names = stringArrayResource(R.array.chart_operations)
        fun explain(item: StitchSpec) = when (item) {
            is CustomStitch -> item.explanation
            is Operation -> names[item.ordinal]
        }
        if (draft.glossary.size < 8) Action(R.string.chart_custom_symbol) { adding = true }
        Text("${op.glyph} = ${op.label}  ·  ${explain(op)}  ·  ${op.uses} → ${op.makes}")
        if (op is CustomStitch && op.glyph !in draft.stitches) Action(R.string.chart_remove_line) {
            picked = 'K'
            draft = draft.copy(glossary = draft.glossary - op)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton({ row-- }, enabled = row > 1) { Text("−1") }
            Text(stringResource(R.string.chart_reading, row), Modifier.weight(1f))
            TextButton({ row++ }, enabled = row < height) { Text("+1") }
        }
        Column(Modifier.horizontalScroll(scroll)) {
            for (r in minOf(height, row + 2) downTo maxOf(1, row - 2)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (draft.startsLeft(r)) "→ " else "← ") + r, Modifier.width(ComponentDimens.SegmentedItemMinHeight * 1.5f))
                    for (x in 0 until w) {
                        val i = (r - 1) * w + x
                        val symbol = draft.stitches[i]
                        val shade = Color(draft.palette[draft.ids.indexOf(draft.cells[i])])
                        val position = stringResource(R.string.chart_row_info, r,
                            if (draft.startsLeft(r)) x + 1 else w - x, draft.cells[i].toString())
                        val description = if (symbol == '.') position else position + " · " + explain(draft.symbol(symbol))
                        Box(Modifier.size(ComponentDimens.SegmentedItemMinHeight).background(shade)
                            .semantics { contentDescription = description }
                            .border(if (row == r) 2.dp else 1.dp, shade.ink().copy(alpha = if (row == r) .8f else .25f))
                            .clickable {
                                row = r
                                val next = draft.putStitch(i, op)
                                invalid = next == null
                                if (next != null) draft = next
                            }, contentAlignment = Alignment.Center) {
                            Text(if (symbol == '.') "·" else symbol.toString(), color = shade.ink())
                        }
                    }
                }
            }
        }
        if (invalid) Text(stringResource(R.string.chart_span_error), color = MaterialTheme.colorScheme.error)
        Text("${instructions.input} → ${instructions.output}    " + instructions.directions)
        if (draft.commands(1).input != draft.commands(height).output) {
            Text(stringResource(R.string.chart_repeat) + "  $height → 1   ·   " +
                stringResource(R.string.chart_balance) + " 1", color = MaterialTheme.colorScheme.error)
        }
        if (faults.isNotEmpty()) {
            Text(stringResource(R.string.chart_balance) + "  " + faults.joinToString(), color = MaterialTheme.colorScheme.error)
            TextButton({ row = faults.first() }) { Text(stringResource(R.string.chart_reading, faults.first())) }
        }
        Action(R.string.chart_lr) { draft = draft.mirrorStitches() }
        if (base.stitches.isNotEmpty()) Action(R.string.chart_clear) { model.change(base.copy(stitches = "")); close() }
    }
}

@Composable
internal fun EstimateDialog(design: Design, library: ChartLibraryModel, close: () -> Unit) {
    val session = checkNotNull(library.session)
    val row = session.writer.record
    val projectId = row.projectId
    val usage = if (projectId == null) null
        else remember(projectId) { library.allocations(projectId) }.collectAsStateWithLifecycle(null).value
    val passes = library.sections.find { it.summary.id == row.id }?.section?.repeats ?: 1
    var swatch by rememberSaveable { mutableStateOf("") }
    var grams by rememberSaveable { mutableStateOf("") }
    var allowance by rememberSaveable { mutableStateOf("10") }
    var times by rememberSaveable { mutableStateOf(passes.toString()) }
    var chosen by remember { mutableStateOf<Pair<ProjectYarnUsageItem, Double>?>(null) }
    val selected = chosen
    if (selected != null) {
        val status by session.writer.status.collectAsStateWithLifecycle()
        PlanChartYarn(selected.first, selected.second, status == SaveStatus.Saved && !library.busy,
            { chosen = null }) { amounts ->
            library.planYarn(session.writer.record, selected.first, amounts)
            close()
        }
        return
    }
    val estimate = remember(design, swatch, grams, allowance, times) {
        design.estimate(swatch.toIntOrNull() ?: 0, grams.replace(',', '.').toDoubleOrNull() ?: 0.0,
            allowance.replace(',', '.').toDoubleOrNull() ?: -1.0, times.toIntOrNull() ?: 0)
    }
    val f = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 2 }
    Form(stringResource(R.string.chart_yarn_estimate), close, close, R.string.back) {
        Text(stringResource(R.string.chart_estimate_help))
        design.available?.let { RepeatFit(design, it) }
        Field(R.string.chart_sample_total, swatch) { swatch = it }
        Field(R.string.chart_sample_g, grams, KeyboardType.Decimal) { grams = it }
        Field(R.string.chart_passes, times) { times = it }
        Field(R.string.chart_buffer, allowance, KeyboardType.Decimal) { allowance = it }
        if (estimate == null && swatch.isNotBlank() && grams.isNotBlank()) {
            Text(stringResource(R.string.chart_estimate_error), color = MaterialTheme.colorScheme.error)
        } else if (estimate != null) {
            for ((id, result) in estimate) {
                val label = design.labels[design.ids.indexOf(id)]
                Text("$id   $label   ·   ${f.format(result.count)}", style = MaterialTheme.typography.titleMedium)
                Text("${f.format(result.grams)} – ${f.format(result.upper)} g")
            }
            Text("Σ   " + f.format(estimate.values.sumOf { it.grams }) + " – " +
                f.format(estimate.values.sumOf { it.upper }) + " g", style = MaterialTheme.typography.titleMedium)
            for (card in design.yarns.values.distinct()) {
                val item = usage?.singleOrNull { it.source.yarnCardId == card } ?: continue
                if (item.status != YarnUsageSourceStatus.AVAILABLE) continue
                val upper = estimate.filterKeys { design.yarns[it] == card }.values.sumOf { it.upper }
                if (upper <= 0) continue
                TextButton({ chosen = item to upper }) {
                    Text(item.name + "  ·  " + stringResource(R.string.yarn_usage_planned) + "  " + f.format(upper) + " g")
                }
                val amounts = item.usage?.amounts ?: continue
                val left = (amounts.allocatedMeters ?: continue) - (amounts.usedMeters ?: continue)
                val g = amounts.gramsPerSkein?.takeIf { it > 0 } ?: continue
                val m = amounts.metersPerSkein?.takeIf { it > 0 } ?: continue
                val needed = upper * m / g
                if (needed > 0) Text(item.name + "  ·  " +
                    stringResource(R.string.chart_allocation, f.format(needed), f.format(left)),
                    color = if (needed > left) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun CustomSymbolForm(draft: Design, close: () -> Unit, save: (CustomStitch) -> Unit) {
    val symbols = draft.symbols
    val available = CustomStitch.allowed.filter { glyph -> symbols.none { it.glyph == glyph } }
    var glyph by remember { mutableStateOf(available.first()) }
    var label by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("1") }
    var output by rememberSaveable { mutableStateOf("1") }
    var span by rememberSaveable { mutableStateOf("1") }
    val value = remember(glyph, label, note, input, output, span) {
        runCatching {
            CustomStitch(glyph, label.trim(), input.toInt(), output.toInt(), span.toInt(), note.trim())
        }.getOrNull()?.takeIf { symbol -> symbol.span <= draft.motif.width && symbols.none { it.label == symbol.label } }
    }
    Form(stringResource(R.string.chart_custom_symbol), close, value?.let { { save(it) } }) {
        Text(stringResource(R.string.chart_custom_help))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            for (c in available) TextButton({ glyph = c }, enabled = glyph != c) {
                Text((if (glyph == c) "✓ " else "") + c)
            }
        }
        Field(R.string.chart_abbr, label, KeyboardType.Text) { label = it }
        Field(R.string.chart_definition, note, KeyboardType.Text) { note = it }
        Field(R.string.chart_consumed, input) { input = it }
        Field(R.string.chart_produced, output) { output = it }
        Field(R.string.chart_span_size, span) { span = it }
        if (value == null && label.isNotBlank() && note.isNotBlank())
            Text(stringResource(R.string.chart_custom_invalid), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun PlanChartYarn(
    item: ProjectYarnUsageItem, grams: Double, enabled: Boolean, cancel: () -> Unit, save: (YarnUsageAmounts) -> Unit,
) {
    val before = item.usage?.amounts ?: YarnUsageAmounts()
    val known = YarnUsageCalculator.validConversion(before.metersPerSkein, before.gramsPerSkein)
    var length by rememberSaveable { mutableStateOf("") }
    var weight by rememberSaveable { mutableStateOf("") }
    val m = before.metersPerSkein ?: length.replace(',', '.').toDoubleOrNull()
    val g = before.gramsPerSkein ?: weight.replace(',', '.').toDoubleOrNull()
    val planned = YarnUsageCalculator.toMeters(grams, YarnUsageUnit.GRAMS, m, g)
    val formatted = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply { maximumFractionDigits = 3 }
    Form(stringResource(R.string.yarn_usage_planned), cancel, if (planned == null || !enabled) null else ({
        save(before.copy(plannedMeters = planned, metersPerSkein = m, gramsPerSkein = g))
    }), R.string.save) {
        Text(item.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.chart_plan_help))
        if (!known) {
            Field(R.string.chart_per_ball_m, length, KeyboardType.Decimal) { length = it }
            Field(R.string.chart_per_ball_g, weight, KeyboardType.Decimal) { weight = it }
        } else Text("${formatted.format(m)} m / ${formatted.format(g)} g")
        Text("${formatted.format(grams)} g")
        if (planned != null) {
            val original = before.plannedMeters?.let { formatted.format(it) } ?: "–"
            Text("$original m → ${formatted.format(planned)} m", style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(R.string.yarn_usage_scope))
    }
}
