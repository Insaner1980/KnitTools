package com.finnvek.knittools.ui.screens.chart

import androidx.activity.compose.BackHandler
import com.finnvek.knittools.domain.calculator.commands
import com.finnvek.knittools.domain.calculator.indexAt
import com.finnvek.knittools.domain.calculator.stitchCue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.Designer
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.data.local.WorkingChart
import com.finnvek.knittools.domain.calculator.ChartFit
import com.finnvek.knittools.domain.calculator.unitDesign
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.calculator.runs
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import com.finnvek.knittools.ui.screens.counter.ReminderAlertCard
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.ui.theme.ComponentDimens

@Composable
internal fun ProjectChart(id: Long, counter: CounterViewModel, close: () -> Unit) {
    val model = hiltViewModel<ChartLibraryModel>(key = "chart/$id")
    val projects by model.projects.collectAsStateWithLifecycle(emptyList())
    val project = projects.find { it.id == id }
    LaunchedEffect(id) { model.loadProject(id) }
    val session = model.session
    Dialog(onDismissRequest = { if (session == null && !model.busy) close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = ComponentDimens.ContentPadding)) {
                when {
                    model.busy || project == null -> CircularProgressIndicator()
                    model.error && session == null -> {
                        Text(stringResource(R.string.chart_error))
                        Action(R.string.chart_retry, model::refresh)
                        Action(R.string.back, close)
                    }
                    session != null -> key(session) { Designer(model, session) }
                    else -> ReaderBody(model, project, counter, close)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ReaderBody(model: ChartLibraryModel, project: CounterProject, counter: CounterViewModel, close: () -> Unit) {
    val sections = model.sections
    var pinned by rememberSaveable(project.id) { mutableStateOf<Long?>(null) }
    val selectedSection = sections.find { it.summary.id == pinned }
    val automatic = sections.firstOrNull {
        val range = checkNotNull(it.section)
        range.mapping == it.design.mapping(project) && range.position(project.count, it.design) != null
    } ?: sections.firstOrNull { it.section?.manualOnly == false && it.section.first > project.count }
        ?: sections.lastOrNull { it.section?.manualOnly == false } ?: sections.firstOrNull()
    val chart = selectedSection ?: automatic
    val instructions = chart?.let { model.details[it.summary.id]?.notes }.orEmpty()
    var menu by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(0) }
    var source by rememberSaveable { mutableStateOf<Long?>(null) }
    val picker = chart == null || dialog == R.string.chart_new_copy
    val back = { if (chart != null && picker) dialog = 0 else close() }
    BackHandler(onBack = back)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        Text(if (picker) stringResource(R.string.chart_choose_chart) else chart.summary.name,
            Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
        if (!picker) Box {
            IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more_options)) }
            DropdownMenu(menu, { menu = false }) {
                val actions = buildList {
                    if (instructions.isNotBlank()) add(R.string.chart_notes)
                    add(R.string.chart_colour_counts)
                    if (!project.isCompleted) {
                        add(R.string.chart_tracking)
                        add(R.string.add_reminder)
                        add(R.string.chart_edit_copy)
                        add(R.string.chart_new_copy)
                        add(R.string.chart_unlink)
                    }
                }
                for (action in actions) DropdownMenuItem({ Text(stringResource(action)) }, {
                    menu = false
                    when (action) {
                        R.string.chart_edit_copy -> model.open(chart.summary.id)
                        R.string.chart_tracking -> source = chart.summary.id
                        else -> dialog = action
                    }
                })
            }
        }
    }
    if (!picker && sections.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ pinned = null }, enabled = selectedSection != null) {
                Text(stringResource(R.string.chart_auto))
            }
            for (item in sections) {
                val range = checkNotNull(item.section)
                val label = if (range.manualOnly) "✋" else "${range.first}–${range.last(item.design.motif.height)}"
                TextButton({ pinned = item.summary.id }) {
                    Text((if (item == chart) "✓ " else "") + item.summary.name + "  " + label)
                }
            }
        }
    }
    if (picker) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing)) {
            Text(project.name, style = MaterialTheme.typography.titleMedium)
            if (project.isCompleted) Text(stringResource(R.string.chart_project_empty))
            else {
                Button({ dialog = R.string.chart_create }) { Text(stringResource(R.string.chart_create)) }
                for (row in model.items) ChartRow(row, model, choose = { source = row.id }) { }
            }
        }
    } else {
        key(chart.summary.id, chart.summary.revision) {
            Reading(chart, project, counter) { source = chart.summary.id }
        }
    }
    val dismiss = { dialog = 0 }
    val selected = model.items.find { it.id == source } ?: chart?.summary?.takeIf { it.id == source }
    if (selected != null) AttachDialog(model, selected, project) {
        source = null
        if (model.busy) {
            pinned = null
            dialog = 0
        }
    }
    when (dialog) {
        R.string.chart_create -> SizeDialog(null, stringResource(dialog), dismiss) { name, design ->
            dismiss()
            model.create(name, design)
        }
        R.string.chart_unlink -> if (chart != null) {
            var keep by rememberSaveable { mutableStateOf(true) }
            Form(stringResource(dialog), dismiss, { dismiss(); model.detach(chart.summary, keep) }, dialog) {
                Text(stringResource(R.string.chart_unlink_hint))
                Option(R.string.chart_keep_copy, keep) { keep = !keep }
            }
        }
        R.string.add_reminder -> if (!project.isCompleted) {
            com.finnvek.knittools.ui.screens.counter.ReminderFormSheet(
                onSave = { target, interval, text ->
                    if (counter.addReminder(target, interval, text)) dismiss()
                },
                onDismiss = dismiss,
                label = MainCounterLabelSlot(project.mainCounterLabelType, project.mainCounterCustomLabel),
            )
        }
        R.string.chart_notes -> if (chart != null) {
            Form(chart.summary.name, dismiss, dismiss, R.string.back) {
                androidx.compose.foundation.text.selection.SelectionContainer { Text(instructions) }
            }
        }
        R.string.chart_colour_counts -> if (chart != null) ColourCounts(chart, dismiss)
    }
}

@Composable
private fun ColourCounts(chart: WorkingChart, dismiss: () -> Unit) {
    val design = remember(chart.design) {
        if (chart.design.available == null) chart.design else chart.design.unitDesign()
    }
    val fit = design.available?.let { ChartFit(design.motif.width, it) }
    Form(stringResource(R.string.chart_colour_counts), dismiss, dismiss, R.string.back) {
        design.available?.let { RepeatFit(chart.design, it, summary = true) }
        design.ids.forEachIndexed { i, id ->
            val n = design.cells.count { it == id }
            val label = "$id  ${design.labels[i]}"
            if (n > 0) Text(if (fit == null) stringResource(R.string.chart_total_single, label, n)
                else stringResource(R.string.chart_colour_total, label, n, n.toLong() * fit.count * checkNotNull(chart.section).repeats))
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Reading(
    chart: WorkingChart, project: CounterProject, counter: CounterViewModel, configure: () -> Unit,
) {
    val state by counter.uiState.collectAsStateWithLifecycle()
    val section = checkNotNull(chart.section)
    val design = remember(chart.design) {
        if (chart.design.available == null) chart.design else chart.design.unitDesign()
    }
    val reviewed = section.mapping == chart.design.mapping(project) && section.fits(design.motif.height)
    val position = if (reviewed) section.position(project.count, design) else null
    val height = design.motif.height
    var manual by rememberSaveable { mutableStateOf<Int?>(if (section.manualOnly) 1 else null) }
    val end = (height.toLong() * section.repeats).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    val current = position?.let { (it.pass - 1) * height + it.row }
    val line = manual ?: current
    val row = line?.let { (it - 1) % height + 1 }
    val pass = ((line ?: 1) - 1) / height
    val haptic = LocalHapticFeedback.current
    fun vibrate() {
        if (state.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
    Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.chart_complete_count, project.count))
    if (section.manualOnly) Text(stringResource(R.string.chart_manual_only))
    else if (reviewed) Text(positionText(project, section, design), style = MaterialTheme.typography.titleMedium)
    else {
        Text(stringResource(R.string.chart_check_mapping), color = MaterialTheme.colorScheme.error)
        if (!project.isCompleted) Action(R.string.chart_tracking, configure)
    }
    state.activeAlert?.takeIf { state.counter.count == project.count }?.let { reminder ->
        ReminderAlertCard(reminder, project.count, counter::dismissReminder,
            label = MainCounterLabelSlot(project.mainCounterLabelType, project.mainCounterCustomLabel))
    }
    val finished = project.count >= section.last(height)
    ReadingGrid(design, line, end, finished, Modifier.weight(1f).fillMaxWidth()) { manual = it }
    if (line != null && row != null) {
        val left = design.startsLeft(line)
        val runs = remember(design, row, left) { design.runs(row, left) }
        val runScroll = rememberScrollState()
        LaunchedEffect(line) { runScroll.scrollTo(0) }
        Row(Modifier.horizontalScroll(runScroll), verticalAlignment = Alignment.CenterVertically) {
            Text(if (left) "→  " else "←  ", style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.chart_reading, row), style = MaterialTheme.typography.titleMedium)
            for ((id, amount) in runs) {
                val shade = Color(design.palette[design.ids.indexOf(id)])
                val shape = MaterialTheme.shapes.small
                Text("$amount$id", Modifier.padding(start = ComponentDimens.CompactSpacing)
                    .background(shade, shape)
                    .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .35f), shape)
                    .padding(horizontal = ComponentDimens.StandardSpacing, vertical = ComponentDimens.CompactSpacing),
                    color = shade.ink(), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (design.stitches.isNotEmpty()) Text(design.commands(row, left).directions, Modifier.horizontalScroll(rememberScrollState()))
        val points = if (design.catches.isEmpty()) emptyList() else (0 until runs.sumOf { it.second }).mapNotNull { i ->
            design.catches[design.indexAt(row, i, left)]?.let { "$it · ${i + 1}" }
        }
        if (points.isNotEmpty()) Text("⌁ " + points.joinToString("   "), Modifier.horizontalScroll(rememberScrollState()))
        val cue = if (design.stitches.isEmpty() && manual == null && state.stitchTrackingEnabled && !project.isCompleted &&
            !state.showSessionRecoveryPrompt && state.projectId == project.id && state.counter.count == project.count)
            design.stitchCue(row, left, state.currentStitch, state.stitchCount) else null
        if (cue != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ vibrate(); counter.decrementStitch() }, enabled = state.currentStitch > 0) { Text("−1") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.chart_stitches) + "  ${state.currentStitch}/${state.stitchCount}")
                    if (cue.yarn != null) {
                        val shade = Color(design.palette[design.ids.indexOf(cue.yarn)])
                        Text(stringResource(R.string.chart_cue, cue.repeat, cue.repeats, cue.remaining, cue.yarn.toString()),
                            Modifier.background(shade, MaterialTheme.shapes.small)
                                .padding(horizontal = ComponentDimens.CompactSpacing), color = shade.ink())
                    }
                }
                TextButton({ vibrate(); counter.incrementStitch() }, enabled = cue.yarn != null) { Text("+1") }
            }
        } else design.available?.let { stitches ->
            RepeatFit(chart.design, stitches, summary = true)
        }
    }
    if (manual != null) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            val previous = stringResource(R.string.chart_previous_row)
            val next = stringResource(R.string.chart_next_manual)
            TextButton({ manual = (line ?: 1) - 1 }, Modifier.semantics { contentDescription = previous },
                enabled = (line ?: 1) > 1) { Text("−1") }
            Text(stringResource(R.string.chart_manual_pass, pass + 1, section.repeats))
            TextButton({ manual = (line ?: 1) + 1 }, Modifier.semantics { contentDescription = next },
                enabled = (line ?: 1) < end) { Text("+1") }
            if (section.manualOnly) {
                if (!project.isCompleted) Action(R.string.chart_tracking, configure)
            } else Action(R.string.chart_return_row) { manual = null }
        }
    } else Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        val writable = !project.isCompleted && state.projectId == project.id && state.counter.count == project.count &&
            !state.showSessionRecoveryPrompt
        Action(R.string.chart_browse) { manual = current ?: if (finished) end else 1 }
        if (!project.isCompleted) {
            IconButton({ vibrate(); counter.undo() }, enabled = writable && state.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.pattern_annotation_undo))
            }
            Button({ vibrate(); counter.increment() }, Modifier.weight(1f),
                enabled = writable && position != null && project.count.toLong() + project.stepSize <= section.last(height)) {
                Text(if (project.stepSize == 1) stringResource(R.string.chart_row_done)
                    else stringResource(R.string.chart_step, project.stepSize))
            }
        }
    }
}
