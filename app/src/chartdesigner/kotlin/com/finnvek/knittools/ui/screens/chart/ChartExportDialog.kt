package com.finnvek.knittools.ui.screens.chart

import android.net.Uri
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.extract
import com.finnvek.knittools.data.storage.ChartFile
import com.finnvek.knittools.data.storage.ChartMedia
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.ChartFormat
import com.finnvek.knittools.domain.calculator.ChartPrint
import com.finnvek.knittools.ui.components.SegmentedToggle

@Composable
internal fun ChartExportDialog(library: ChartLibraryModel, session: ChartSession, editor: Editor, area: Region? = null, dismiss: () -> Unit) {
    val design = remember(editor.design, area) { area?.let { editor.design.extract(it) } ?: editor.design }
    var appendix by rememberSaveable { mutableStateOf(false) }
    var names by rememberSaveable { mutableStateOf(false) }
    var format by rememberSaveable { mutableIntStateOf(0) }
    var across by rememberSaveable { mutableStateOf(if (editor.preview) editor.across.toString() else "1") }
    var down by rememberSaveable { mutableStateOf(if (editor.preview) editor.down.toString() else "1") }
    var landscape by rememberSaveable { mutableStateOf(false) }
    var numbers by rememberSaveable { mutableStateOf(true) }
    var arrows by rememberSaveable { mutableStateOf(true) }
    var groups by rememberSaveable { mutableStateOf(true) }
    var legend by rememberSaveable { mutableStateOf(true) }
    var first by rememberSaveable { mutableStateOf("1") }
    var gray by rememberSaveable { mutableStateOf(false) }
    var symbols by rememberSaveable { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    val startNumber = first.toIntOrNull()?.takeIf { it in 0..1000000 }
    var editable by rememberSaveable { mutableStateOf(false) }
    var revision by rememberSaveable { mutableLongStateOf(-1L) }
    val status by session.writer.status.collectAsStateWithLifecycle()
    val x = across.toIntOrNull() ?: 0
    val y = down.toIntOrNull() ?: 0
    val file = ChartFile.entries.getOrNull(format - ChartFormat.entries.size)
    var artwork by rememberSaveable { mutableIntStateOf(0) }
    val media = ChartMedia.entries.getOrNull(artwork - 1)
    val options = if (file != null || media != null) ChartPrint(ChartFormat.PNG)
    else if (startNumber != null && x in 1..8 && y in 1..8) ChartPrint(ChartFormat.entries[format], x, y,
        landscape, numbers, arrows, groups, legend, startNumber, gray, symbols, title.trim(), appendix, names) else null
    val pages = remember(options, design) { options?.layout(design) }
    val result: (Uri?) -> Unit = { uri ->
        if (uri != null && pages != null) {
            dismiss()
            library.export(uri, pages, revision, file, area, media)
        }
    }
    val chart = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        if (it != null) {
            dismiss()
            library.saveDesign(it, revision, area)
        }
    }
    val svg = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/svg+xml"), result)
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), result)
    val txt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), result)
    val png = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png"), result)
    val mp4 = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4"), result)
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), result)
    Form(stringResource(R.string.chart_export), dismiss,
        if ((!editable && file == null && media == null && pages?.supported != true) || status != SaveStatus.Saved) null else ({
            revision = session.writer.record.revision
            if (editable) chart.launch("KnitTools.ktcharts")
            else if (media == ChartMedia.Movie) mp4.launch("KnitTools.mp4")
            else if (media != null) png.launch("KnitTools.png")
            else if (file == ChartFile.SVG) svg.launch("KnitTools.svg")
            else if (file == ChartFile.CSV) csv.launch("KnitTools.csv")
            else if (file == ChartFile.TXT) txt.launch("KnitTools.txt")
            else if (pages?.png == true) png.launch("KnitTools.png") else pdf.launch("KnitTools.pdf")
        }), R.string.save) {
        Option(R.string.chart_editable, editable) { editable = !editable }
        if (editable) {
            Text(stringResource(R.string.chart_editable_info))
            return@Form
        }
        SegmentedToggle(listOf(R.string.chart_title, R.string.chart_fabric_photo, R.string.chart_pair)
            .map { stringResource(it) } + "MP4", artwork, { artwork = it })
        if (media != null) {
            Text(stringResource(R.string.chart_media_help))
            Text(when (media) {
                ChartMedia.Fabric -> "PNG   1440 × 1440"
                ChartMedia.Pair -> "PNG   2400 × 1440"
                ChartMedia.Movie -> "MP4   432 × 768"
            })
            return@Form
        }
        SegmentedToggle(listOf(R.string.chart_export_png, R.string.chart_export_a4, R.string.chart_export_letter)
            .map { stringResource(it) } + ChartFile.entries.map { it.name }, format, { format = it })
        if (file != null) {
            Text(stringResource(R.string.chart_area_size, design.motif.width, design.motif.height))
            Text(stringResource(when (file) {
                ChartFile.TXT -> R.string.chart_written
                ChartFile.CSV -> R.string.chart_csv
                ChartFile.SVG -> R.string.chart_svg
            }))
            return@Form
        }
        if (pages?.supported != true) Text(stringResource(R.string.chart_export_limit), color = MaterialTheme.colorScheme.error)
        else Text(if (pages.png) stringResource(R.string.chart_export_size, pages.width, pages.height)
            else stringResource(R.string.chart_export_pages, pages.count, pages.horizontal, pages.vertical),
            style = MaterialTheme.typography.titleMedium)
        if (format != 0) {
            Option(R.string.chart_export_landscape, landscape) { landscape = !landscape }
            Option(R.string.chart_written, appendix) { appendix = !appendix }
            if (appendix) {
                Option(R.string.chart_label_names, names) { names = !names }
                if (names) Text(design.labels.filter { it.isNotBlank() }.joinToString(" · "))
            }
        }
        if (design.glossary.isNotEmpty()) Text(stringResource(R.string.chart_custom_print))
        Field(R.string.chart_export_across, across) { across = it }
        Field(R.string.chart_export_down, down) { down = it }
        Field(R.string.chart_print_title, title, androidx.compose.ui.text.input.KeyboardType.Text) { title = it }
        Field(R.string.chart_first_row, first) { first = it }
        Option(R.string.chart_gray, gray) { gray = !gray; symbols = false }
        Option(R.string.chart_mono, symbols) { symbols = !symbols; gray = false }
        Option(R.string.chart_export_coords, numbers) { numbers = !numbers }
        Option(R.string.chart_export_arrows, arrows) { arrows = !arrows }
        Option(R.string.chart_export_groups, groups) { groups = !groups }
        Option(R.string.chart_export_key, legend) { legend = !legend }
        Text(stringResource(R.string.chart_export_privacy), style = MaterialTheme.typography.bodySmall)
    }
}
