package com.finnvek.knittools

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import dagger.hilt.android.AndroidEntryPoint
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.finnvek.knittools.ui.screens.chart.*
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.writable
import com.finnvek.knittools.domain.calculator.Symmetry
import com.finnvek.knittools.domain.calculator.Brush
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.ui.res.stringResource
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.data.datastore.ThemeMode
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.knitToolsColors
import kotlinx.coroutines.launch

@AndroidEntryPoint
class ChartLabActivity : AppCompatActivity() {
    private val library by viewModels<ChartLibraryModel>()

    override fun onPause() {
        library.session?.model?.cancel()
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = PreferencesManager(applicationContext)
        setContent {
            val settings by preferences.preferences.collectAsStateWithLifecycle(initialValue = null)
            val mode = settings?.themeMode ?: return@setContent
            val dark = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            KnitToolsTheme(isDarkTheme = dark) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val session = library.session
                    Column(Modifier.safeDrawingPadding().padding(horizontal = ComponentDimens.ContentPadding)) {
                        if (session == null) {
                            Library(library, mode) { selected -> lifecycleScope.launch { preferences.setThemeMode(selected) } }
                        } else {
                            androidx.compose.runtime.key(session) {
                                Designer(library, session)
                            }
                        }
                    }
                    if (library.busy) {
                        BackHandler { }
                        androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Designer(library: ChartLibraryModel, session: ChartSession) {
    val model = session.model
    val editor by model.editor.collectAsStateWithLifecycle()
    var bounds by remember { mutableStateOf(Size.Zero) }
    var cursor by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    var changeSlot by remember(editor.mode) { mutableStateOf<Int?>(null) }
    val back = {
        when {
            editor.tool == Tool.Select -> model.tool(Tool.Pencil)
            editor.preview -> model.mode(Mode.Draw)
            cursor -> cursor = false
            else -> {
                model.tool(Tool.Pencil)
                library.close()
            }
        }
    }
    BackHandler(onBack = back)
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
        val title = MaterialTheme.typography.titleLarge
        BasicText(
            text = session.writer.record.name,
            modifier = Modifier.weight(1f),
            style = title.copy(color = MaterialTheme.colorScheme.onBackground),
            autoSize = TextAutoSize.StepBased(
                minFontSize = MaterialTheme.typography.titleMedium.fontSize,
                maxFontSize = title.fontSize,
            ),
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        IconButton(model::undo, enabled = editor.undo) {
            Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.pattern_annotation_undo))
        }
        IconButton(model::redo, enabled = editor.redo) {
            Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.pattern_annotation_redo))
        }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.more_options)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                val extras = buildList {
                    if (!editor.preview) add(R.string.chart_drawing)
                    add(R.string.chart_check)
                    add(R.string.chart_contrast)
                    add(R.string.chart_fit_band)
                    add(R.string.chart_garment)
                    add(R.string.chart_written)
                    add(R.string.chart_versions)
                    if (!editor.preview) add(R.string.chart_grid_tools)
                    add(R.string.chart_layers)
                    add(R.string.chart_symbols)
                    add(R.string.chart_yarn_estimate)
                }
                for (id in extras) {
                    DropdownMenuItem({ Text(stringResource(id)) }, { dialog = id; menu = false })
                }
                if (!editor.preview) {
                    DropdownMenuItem({ Text(stringResource(R.string.chart_select)) }, { model.tool(Tool.Select); menu = false })
                    if (editor.design.writable) DropdownMenuItem({ Text(stringResource(R.string.chart_place)) }, { dialog = R.string.chart_place; menu = false })
                    DropdownMenuItem({ Text(stringResource(R.string.chart_whole)) }, { dialog = R.string.chart_whole; menu = false })
                    DropdownMenuItem({ Text(stringResource(R.string.chart_resize)) }, { dialog = R.string.chart_resize; menu = false })
                }
                DropdownMenuItem({ Text(stringResource(R.string.chart_gauge)) }, { dialog = R.string.chart_gauge; menu = false })
                DropdownMenuItem({ Text(stringResource(R.string.chart_export)) }, { dialog = R.string.chart_export; menu = false })
                DropdownMenuItem({ Text(stringResource(R.string.chart_zoom_in)) }, { model.transform(bounds, 1.25f); menu = false })
                DropdownMenuItem({ Text(stringResource(R.string.chart_zoom_out)) }, { model.transform(bounds, .8f); menu = false })
                DropdownMenuItem({ Text(stringResource(R.string.chart_fit)) }, { model.fit(); menu = false })
                if (!editor.preview) {
                    DropdownMenuItem({ Text(stringResource(R.string.chart_pan)) }, { model.tool(Tool.Pan); menu = false })
                    DropdownMenuItem({ Text(stringResource(R.string.chart_cursor)) }, { cursor = !cursor; menu = false })
                }
            }
        }
    }
    ModeTabs(editor.mode) {
        cursor = false
        model.mode(it)
    }
    val dimensions = stringResource(
        if (editor.design.flat) R.string.chart_rows else R.string.chart_dimensions,
        editor.motif.width * if (editor.preview) editor.across else 1,
        editor.motif.height * if (editor.preview) editor.down else 1,
    )
    val hint = when {
        editor.mode == Mode.Repeat -> dimensions
        editor.mode == Mode.Knit -> stringResource(R.string.chart_fabric_hint)
        editor.design.layers.getOrNull(editor.design.activeLayer)?.let { !it.visible || it.locked } == true ->
            stringResource(R.string.chart_locked)
        !editor.preview && editor.stylusOnly -> stringResource(R.string.chart_stylus)
        (editor.tool == Tool.Pencil || editor.tool == Tool.Eraser) &&
            (editor.brush != Brush.Free || editor.symmetry != Symmetry.None) ->
            (if (editor.tool == Tool.Eraser) stringResource(R.string.chart_erase) + " · " else "") + DrawingLabel(editor)
        else -> stringResource(
            when (editor.tool) {
                Tool.Eraser -> R.string.chart_erase_hint
                Tool.Pan -> R.string.chart_pan_hint
                Tool.Fill -> R.string.chart_fill_hint
                Tool.Pick -> R.string.chart_pick_hint
                Tool.Pencil -> R.string.chart_draw_hint
                Tool.Select -> if (editor.corner == null) R.string.chart_first else R.string.chart_second
            },
        )
    }
    val info = stringResource(
        if (editor.design.flat) R.string.chart_row_info else R.string.chart_info,
        editor.cursor / editor.motif.width + 1,
        if (editor.design.fromLeft) editor.cursor % editor.motif.width + 1 else editor.motif.width - editor.cursor % editor.motif.width,
        editor.cells[editor.cursor].toString(),
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = ComponentDimens.SelectionBarActionMinHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(hint, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (editor.tool == Tool.Select) Action(R.string.cancel) { model.tool(Tool.Pencil) }
        else if (editor.viewport.zoom > 1f) {
            TextButton(model::fit) {
                Text(stringResource(R.string.chart_show_all), color = MaterialTheme.knitToolsColors.primaryReadable)
            }
        }
    }
    val description = if (editor.preview) hint else "$hint  $info"
    val controls: @Composable () -> Unit = {
        ChartControls(model, editor, dimensions, if (cursor) info else null, bounds, { SaveIndicator(library, session) }) { changeSlot = it }
    }
    val selection = if (dialog == R.string.chart_whole) Region(0, 0, editor.motif.width, editor.motif.height) else editor.region
    if (selection != null) AreaDialog(library, model, editor.design, selection) {
        dialog = 0
        model.tool(Tool.Pencil)
    }
    if (dialog == R.string.chart_place) PlaceMotif(library, model, editor.design) { dialog = 0 }
    var pending by remember(session, editor.design) { mutableStateOf<Design?>(null) }
    fun changeGrid(next: Design) {
        val old = editor.design
        if (session.writer.record.projectId != null &&
            (old.motif != next.motif || old.flat != next.flat || old.fromLeft != next.fromLeft)) {
            pending = next
        } else model.change(next)
    }
    pending?.let { next ->
        Form(stringResource(R.string.chart_tracking), { pending = null }, {
            pending = null
            model.change(next)
        }) {
            Text(stringResource(R.string.chart_change_mapping))
            Text(stringResource(R.string.chart_area_size, next.motif.width, next.motif.height))
        }
    }
    if (dialog == R.string.chart_resize) {
        SizeDialog(editor.design, stringResource(dialog), { dialog = 0 }) { _, next ->
            changeGrid(next)
            dialog = 0
        }
    }
    val dismissTool = { dialog = 0 }
    when (dialog) {
        R.string.chart_drawing -> DrawingDialog(model, editor, dismissTool)
        R.string.chart_grid_tools -> GridDialog(::changeGrid, editor.design, dismissTool)
        R.string.chart_check -> ChartReview(editor.design, model, dismissTool)
        R.string.chart_layers -> LayerDialog(model, editor.design, dismissTool)
        R.string.chart_symbols -> SymbolDialog(model, editor.design, dismissTool)
        R.string.chart_yarn_estimate -> EstimateDialog(editor.design, library, dismissTool)
        R.string.chart_contrast -> ContrastDialog(editor, model, dismissTool)
        R.string.chart_garment -> GarmentDialog(library, editor.design, dismissTool)
        R.string.chart_fit_band -> BandDialog(::changeGrid, editor.design, dismissTool)
        R.string.chart_versions -> CompareDesigns(library, editor.design, dismissTool)
        R.string.chart_written -> WrittenChart(editor.design, dismissTool)
    }
    if (dialog == R.string.chart_export) ChartExportDialog(library, session, editor) { dialog = 0 }
    if (library.notice != 0 || library.error) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = library::clearNotice,
            text = { Text(stringResource(if (library.error) R.string.chart_error else library.notice)) },
            confirmButton = { Action(android.R.string.ok, library::clearNotice) },
        )
    }
    if (dialog == R.string.chart_gauge) GaugeDialog(model, editor) { dialog = 0 }
    // The keyboard can switch the controls between the two layouts below.
    changeSlot?.let { slot ->
        val cards by library.cards.collectAsStateWithLifecycle(emptyList())
        ShadeDialog(model, editor, slot, cards) { changeSlot = null }
    }
    var split by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            val wide = maxWidth >= 740.dp && !editor.preview
            Row {
                ChartCanvas(model, editor, description, bounds, { bounds = it }, Modifier.weight(1f).fillMaxSize(), cursor)
                if (wide && split) {
                    val fabric = remember(editor.design.palette, editor.texture) {
                        KnittedFabric(editor.design.palette.map { Color(it) }, editor.texture)
                    }
                    val preview = editor.copy(mode = Mode.Knit, across = 1, down = 1, fabric = Viewport())
                    Canvas(Modifier.weight(1f).fillMaxSize()) {
                        if (!size.isEmpty()) fabric.draw(this, preview.grid(size), preview)
                    }
                }
                Column(Modifier.weight(.85f)) {
                    if (wide) Option(R.string.chart_split, split) { split = !split }
                    controls()
                }
            }
        } else {
            Column {
                ChartCanvas(model, editor, description, bounds, { bounds = it }, Modifier.weight(1f).fillMaxWidth(), cursor)
                controls()
            }
        }
    }
}
