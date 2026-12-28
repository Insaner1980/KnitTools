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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.data.local.ChartDetails
import com.finnvek.knittools.ui.components.SegmentedToggle
import androidx.compose.ui.platform.LocalConfiguration
import java.text.DateFormat
import java.util.Date

@Composable
internal fun Library(
    model: ChartLibraryModel,
    theme: ThemeMode,
    setTheme: (ThemeMode) -> Unit,
) {
    var dialog by rememberSaveable { mutableStateOf(0) }
    var target by rememberSaveable { mutableStateOf(0L) }
    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        it?.let(model::backup)
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::restore) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photo = uri
    }
    photo?.let { uri -> PhotoDialog(uri, model) { photo = null } }
    val charts = model.items
    var search by rememberSaveable { mutableStateOf("") }
    var favourites by rememberSaveable { mutableStateOf(false) }
    val filtered = charts.filter { row ->
        val details = model.details[row.id] ?: ChartDetails()
        (!favourites || details.favourite) && listOf(row.name, details.collection, details.notes)
            .any { it.contains(search.trim(), ignoreCase = true) }
    }
    val enabled = !model.busy
    val star = stringResource(R.string.chart_star)
    val socks = stringResource(R.string.chart_sock_band)
    val examples: @Composable () -> Unit = {
        Action(R.string.chart_example) { if (enabled) model.create(star, Design(northStar, shades.take(4), Motif())) }
        Action(R.string.chart_sock_example) { if (enabled) model.create(socks, sockBand()) }
    }
    val dismiss = { dialog = 0 }
    val row = charts.find { it.id == target }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = ComponentDimens.ContentPadding),
        verticalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
    ) {
        item {
            Text(stringResource(R.string.chart_library), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.chart_local), style = MaterialTheme.typography.bodyMedium)
        }
        item {
            Button({ dialog = R.string.chart_create }, Modifier.fillMaxWidth(), enabled = enabled) {
                Text(stringResource(R.string.chart_create))
            }
            FlowRow {
                Action(R.string.chart_photo) {
                    if (enabled) picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (model.profiles.isNotEmpty()) Action(R.string.chart_profiles) {
                    if (enabled) dialog = R.string.chart_profiles
                }
                Action(R.string.chart_patterns) { if (enabled) dialog = R.string.chart_patterns }
                if (charts.isEmpty()) examples()
            }
            if (!enabled) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (model.error) {
                Text(stringResource(R.string.chart_error), color = MaterialTheme.colorScheme.error)
                Action(R.string.chart_retry, model::refresh)
            }
            if (model.notice != 0) Text(stringResource(model.notice))
        }
        if (charts.isNotEmpty()) item {
            Field(R.string.chart_search, search, KeyboardType.Text) { search = it }
            Option(R.string.chart_favourites, favourites) { favourites = !favourites }
            if (filtered.isEmpty()) Text(stringResource(R.string.chart_empty_search))
        }
        items(filtered, key = { it.id }) { summary ->
            ChartRow(summary, model) {
                target = summary.id
                dialog = it
            }
        }
        item {
            HorizontalDivider()
            FlowRow {
                if (charts.isNotEmpty()) Action(R.string.chart_backup) {
                    if (enabled) backup.launch("KnitTools-Charts-Lab.ktcharts")
                }
                Action(R.string.chart_restore) { if (enabled) dialog = R.string.chart_restore }
                if (charts.isNotEmpty()) examples()
            }
        }
        item {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
            val modes = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM)
            SegmentedToggle(
                options = listOf(stringResource(R.string.theme_light), stringResource(R.string.theme_dark), stringResource(R.string.theme_system)),
                selectedIndex = modes.indexOf(theme),
                onSelect = { setTheme(modes[it]) },
            )
        }
    }
    when (dialog) {
        R.string.chart_profiles -> PatternDialog(model, null, dismiss, dismiss)
        R.string.chart_patterns -> PatternsDialog(dismiss) { name, design ->
            dismiss()
            model.create(name, design)
        }
        R.string.chart_use -> if (row != null) AttachDialog(model, row, null, dismiss)
        R.string.chart_create -> SizeDialog(null, stringResource(dialog), dismiss) { name, design ->
            dismiss()
            model.create(name, design)
        }
        R.string.chart_restore -> Form(stringResource(dialog), dismiss, {
            dismiss()
            restore.launch(arrayOf("*/*"))
        }, R.string.chart_choose_file) { Text(stringResource(R.string.chart_restore_hint)) }
        R.string.chart_details -> if (row != null) {
            val initial = remember(row) { model.details[row.id] ?: ChartDetails() }
            var favourite by rememberSaveable { mutableStateOf(initial.favourite) }
            var collection by rememberSaveable { mutableStateOf(initial.collection) }
            var notes by rememberSaveable { mutableStateOf(initial.notes) }
            Form(row.name, dismiss, {
                model.describe(row, initial, ChartDetails(favourite, collection.trim(), notes))
                dismiss()
            }, R.string.save) {
                Option(R.string.chart_favourites, favourite) { favourite = !favourite }
                Field(R.string.chart_collection, collection, KeyboardType.Text) { collection = it.filterNot(Char::isISOControl) }
                LabeledTextField(value = notes, label = stringResource(R.string.chart_notes),
                    onValueChange = { if (it.length <= 2000) notes = it }, singleLine = false)
            }
        }
        R.string.chart_delete -> if (row != null) {
            Form(stringResource(dialog), dismiss, { dismiss(); model.delete(row) }, dialog) {
                Text(stringResource(R.string.chart_delete_hint, row.name))
            }
        }
        R.string.chart_duplicate, R.string.chart_rename -> if (row != null) {
            val duplicate = dialog == R.string.chart_duplicate
            val copy = stringResource(R.string.chart_copy_name, row.name).take(80)
            var name by rememberSaveable { mutableStateOf(if (duplicate) copy else row.name) }
            Form(stringResource(dialog), dismiss, if (name.isBlank()) null else ({
                dismiss()
                if (duplicate) model.duplicate(row, name.trim()) else model.rename(row, name.trim())
            }), dialog) { Field(R.string.chart_name, name, KeyboardType.Text) { name = it } }
        }
    }
}

@Composable
internal fun ChartRow(summary: ChartSummary, model: ChartLibraryModel, choose: (() -> Unit)? = null, action: (Int) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val preview by produceState<Design?>(null, summary) { value = model.preview(summary) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = !model.busy) { if (choose == null) model.open(summary.id) else choose() }
            .padding(vertical = ComponentDimens.StandardSpacing),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
    ) {
        val size = Modifier.size(ComponentDimens.SegmentedItemMinHeight * 1.4f)
        val design = preview
        if (design != null) MiniChart(design, size) else Spacer(size)
        Column(Modifier.weight(1f)) {
            val info = model.details[summary.id]
            if (info != null && (info.favourite || info.collection.isNotEmpty())) {
                Text((if (info.favourite) "★ " else "") + info.collection, style = MaterialTheme.typography.labelLarge)
            }
            Text(summary.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (design != null) Text(
                stringResource(if (design.flat) R.string.chart_rows else R.string.chart_dimensions, design.motif.width, design.motif.height),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, LocalConfiguration.current.locales[0]).format(Date(summary.updated)),
                style = MaterialTheme.typography.bodyMedium)
        }
        if (choose == null) Box {
            IconButton({ menu = true }, enabled = !model.busy) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.more_options))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                for (id in listOf(R.string.chart_use, R.string.chart_details, R.string.chart_rename, R.string.chart_duplicate, R.string.chart_delete)) {
                    DropdownMenuItem({ Text(stringResource(id)) }, { menu = false; action(id) })
                }
            }
        }
    }
}

@Composable
internal fun SaveIndicator(library: ChartLibraryModel, session: ChartSession) {
    val status by session.writer.status.collectAsStateWithLifecycle()
    var discard by rememberSaveable { mutableStateOf(false) }
    var copy by rememberSaveable { mutableStateOf(false) }
    when (status) {
        SaveStatus.Saved -> Text(stringResource(R.string.chart_saved), style = MaterialTheme.typography.bodyMedium)
        SaveStatus.Saving -> Text(stringResource(R.string.chart_saving))
        SaveStatus.Failed -> {
            Text(stringResource(R.string.chart_failed), color = MaterialTheme.colorScheme.error)
            FlowRow {
                Action(R.string.chart_retry, session.writer::flush)
                Action(R.string.chart_duplicate) { copy = true }
                Action(R.string.chart_discard) { discard = true }
            }
            if (discard) Form(stringResource(R.string.chart_discard), { discard = false }, {
                discard = false
                library.close(discard = true)
            }, R.string.chart_discard) { Text(stringResource(R.string.chart_discard_hint)) }
            if (copy) {
                val defaultName = stringResource(R.string.chart_copy_name, session.writer.record.name).take(80)
                var name by rememberSaveable { mutableStateOf(defaultName) }
                Form(stringResource(R.string.chart_duplicate), { copy = false }, if (name.isBlank()) null else ({
                    copy = false
                    session.model.cancel()
                    library.create(name.trim(), session.model.editor.value.design)
                })) {
                    Field(R.string.chart_name, name, KeyboardType.Text) { name = it }
                }
            }
        }
    }
}
