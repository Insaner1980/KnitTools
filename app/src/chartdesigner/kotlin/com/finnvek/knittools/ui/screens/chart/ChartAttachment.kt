package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.data.local.WorkingChart
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.calculator.standardUnit
import com.finnvek.knittools.domain.model.CounterProject
import kotlinx.coroutines.CancellationException

@Composable
internal fun positionText(project: CounterProject, section: ChartSection, design: Design): String {
    val pos = section.position(project.count, design)
    return when {
        pos != null -> stringResource(R.string.chart_next_row, project.count + 1, pos.row, pos.pass, section.repeats)
        project.count < section.first -> stringResource(R.string.chart_waiting, section.first)
        else -> stringResource(R.string.chart_finished)
    }
}

@Composable
internal fun AttachDialog(model: ChartLibraryModel, source: ChartSummary, fixed: CounterProject?, close: () -> Unit) {
    val projects by model.projects.collectAsStateWithLifecycle(emptyList())
    var selected by rememberSaveable { mutableStateOf(fixed?.id) }
    val project = fixed ?: projects.find { it.id == selected && !it.isCompleted }
    if (project == null) {
        Form(stringResource(R.string.chart_choose_project), close, close, R.string.back) {
            Text(source.name)
            if (projects.none { !it.isCompleted }) Text(stringResource(R.string.chart_no_project))
            projects.filterNot { it.isCompleted }.forEach {
                TextButton({ selected = it.id }) { Text(it.name) }
            }
        }
        return
    }
    val loaded by produceState<Result<Pair<Design, List<WorkingChart>>>?>(null, source, project.id) {
        value = try {
            Result.success(checkNotNull(model.preview(source)) to model.existing(project.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val data = loaded?.getOrNull()
    if (data == null) {
        Form(source.name, close, close, R.string.back) {
            if (loaded == null) CircularProgressIndicator() else Text(stringResource(R.string.chart_error))
        }
    } else key(source.id, project.id) {
        ChartSetup(source, project, data.first, data.second, close) { section, width, previous, keep, parallel ->
            model.attach(source, project, section, width, previous, keep, parallel)
            close()
        }
    }
}

@Composable
private fun ChartSetup(source: ChartSummary, project: CounterProject, design: Design, sections: List<WorkingChart>,
                       dismiss: () -> Unit, save: (ChartSection, Int?, ChartSummary?, Boolean, Boolean) -> Unit) {
    val editing = source.projectId != null
    val old = sections.firstOrNull { it.summary.id == source.id }?.section
    var replace by rememberSaveable { mutableStateOf<Long?>(null) }
    val previous = sections.firstOrNull { it.summary.id == replace }
    val next = maxOf(project.count.toLong(), sections.filter { it.section?.manualOnly == false }
        .maxOfOrNull { checkNotNull(it.section).last(it.design.motif.height) } ?: 0L) + 1
    var first by rememberSaveable { mutableStateOf(old?.first?.toString() ?: next.toString()) }
    var times by rememberSaveable { mutableStateOf((old?.repeats ?: 1).toString()) }
    var width by rememberSaveable { mutableStateOf((design.available ?: project.stitchCount?.takeIf { !editing && it > 0 })?.toString().orEmpty()) }
    var keep by rememberSaveable { mutableStateOf(true) }
    var confirmed by rememberSaveable(project.mainCounterLabelType, project.mainCounterCustomLabel) {
        mutableStateOf(editing && old?.mapping == design.mapping(project))
    }
    val manual = !project.standardUnit && !confirmed
    val start = if (manual) old?.first ?: 1 else first.toIntOrNull() ?: 0
    val section = ChartSection(start, times.toIntOrNull() ?: 0, design.mapping(project, manual))
    val stitches = width.toIntOrNull()?.takeIf { it in 1..1000000 }
    val valid = section.fits(design.motif.height) && (width.isEmpty() || stitches != null)
    val collisions = sections.filter { chart ->
        val range = checkNotNull(chart.section)
        valid && !manual && !range.manualOnly && chart.summary.id != source.id && chart.summary.id != replace &&
            range.last(chart.design.motif.height) >= start && section.last(design.motif.height) >= range.first
    }
    var parallel by rememberSaveable(first, times, replace, confirmed) { mutableStateOf(false) }
    val allowed = valid && !project.isCompleted && (collisions.isEmpty() || parallel)
    Form(stringResource(if (editing) R.string.chart_tracking else R.string.chart_use), dismiss,
        if (!allowed) null else ({ save(section, stitches, previous?.summary, keep, parallel && collisions.isNotEmpty()) }), R.string.save) {
        Text(project.name, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.chart_complete_count, project.count))
        Text(source.name)
        MiniChart(design, Modifier.fillMaxWidth().height(100.dp))
        if (editing && old != null) Text(stringResource(R.string.chart_old_range, old.first, old.repeats))
        else Text(stringResource(R.string.chart_copy_note))
        if (!project.standardUnit) Option(R.string.chart_confirm_unit, confirmed) { confirmed = !confirmed }
        if (!manual) Field(R.string.chart_first_row, first) { first = it }
        Field(R.string.chart_passes, times) { times = it }
        Field(R.string.chart_available, width) { width = it }
        if (stitches != null) {
            RepeatFit(design, stitches, summary = true)
        }
        if (valid && manual) Text(stringResource(R.string.chart_manual_only))
        else if (valid) {
            Text(stringResource(R.string.chart_range, section.first, section.last(design.motif.height)))
            Text(positionText(project, section, design), style = MaterialTheme.typography.titleMedium)
        } else Text(stringResource(R.string.chart_range_error), color = MaterialTheme.colorScheme.error)
        for (chart in sections) {
            if (chart.summary.id == source.id) continue
            val range = checkNotNull(chart.section)
            Text(chart.summary.name, style = MaterialTheme.typography.titleMedium)
            Text(if (range.manualOnly) stringResource(R.string.chart_manual_only)
                else stringResource(R.string.chart_range, range.first, range.last(chart.design.motif.height)))
            if (!editing) Option(R.string.chart_replace_section, replace == chart.summary.id) {
                replace = if (replace == chart.summary.id) null else chart.summary.id
                first = if (replace == null) next.toString() else range.first.toString()
            }
        }
        if (collisions.isNotEmpty()) {
            Text(collisions.joinToString { it.summary.name }, color = MaterialTheme.colorScheme.error)
            Option(R.string.chart_parallel, parallel) { parallel = !parallel }
        }
        if (!editing && previous != null) {
            MiniChart(previous.design, Modifier.fillMaxWidth().height(100.dp))
            Text(stringResource(R.string.chart_replace_copy, previous.summary.name), color = MaterialTheme.colorScheme.error)
            Option(R.string.chart_keep_copy, keep) { keep = !keep }
        }
    }
}
