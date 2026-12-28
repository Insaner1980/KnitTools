package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.lettering
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Family
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SegmentedToggleSurface
import com.finnvek.knittools.ui.theme.ComponentDimens

@Composable
internal fun PatternsDialog(
    close: () -> Unit, ground: Int = shades[0], yarn: Int = shades[1], target: Int? = null,
    choose: (String, Design) -> Unit,
) {
    var group by rememberSaveable { mutableStateOf(Family.Stars) }
    var colourCount by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf(false) }
    var width by rememberSaveable { mutableStateOf(target?.toString().orEmpty()) }
    val count = width.toIntOrNull()?.takeIf { it in 1..1000000 }
    var spacing by rememberSaveable { mutableStateOf("0") }
    var text by rememberSaveable { mutableStateOf("") }
    var font by rememberSaveable { mutableStateOf("12") }
    var letters by rememberSaveable { mutableStateOf(false) }
    val labels = listOf(R.string.chart_stars, R.string.chart_hearts, R.string.chart_nature, R.string.chart_animals,
        R.string.chart_borders, R.string.chart_geometry, R.string.chart_snow,
        R.string.chart_rosettes, R.string.chart_nordic, R.string.chart_braids, R.string.chart_waves,
        R.string.chart_tiles, R.string.chart_diamonds).map { stringResource(it) }
    val name = labels[group.ordinal]
    val stamp = remember(text, font, spacing, letters, ground, yarn) {
        if (letters) lettering(text.trim(), font.toIntOrNull() ?: 0, ground, yarn, spacing.toIntOrNull() ?: -1) else null
    }
    Form(stringResource(R.string.chart_patterns), close,
        if (!letters) close else if (stamp == null) null else ({ choose(text.trim(), stamp) }),
        if (letters) R.string.chart_apply else R.string.back) {
        Option(R.string.chart_letters, letters) { letters = !letters }
        if (!letters) Option(R.string.chart_exact_filter, filter) { filter = !filter }
        if (filter || letters) {
            Field(R.string.chart_available, width) { width = it }
            if (count == null && (width.isNotBlank() || !letters)) Text(stringResource(R.string.chart_bad_count), color = MaterialTheme.colorScheme.error)
        }
        val height = ComponentDimens.SegmentedItemMinHeight
        if (letters) {
            Field(R.string.chart_letters, text, KeyboardType.Text) { text = it }
            Field(R.string.chart_font, font) { font = it }
            Field(R.string.chart_letter_spacing, spacing) { spacing = it }
            if (stamp != null) {
                if (count != null) FitText(stamp.motif.width, count)
                MiniChart(stamp, Modifier.fillMaxWidth().height(height * 3))
                Text(stringResource(R.string.chart_area_size, stamp.motif.width, stamp.motif.height))
            } else if (text.isNotBlank()) Text(stringResource(R.string.chart_text_limit), color = MaterialTheme.colorScheme.error)
        } else {
            var expanded by remember { mutableStateOf(false) }
            Box {
                OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
                    Text("$name   ·   ${group.patterns.size}   ▾")
                }
                DropdownMenu(expanded, { expanded = false }) {
                    Family.entries.forEach { item ->
                        DropdownMenuItem({ Text(labels[item.ordinal] + "   ·   " + item.patterns.size) },
                            { group = item; expanded = false })
                    }
                }
            }
            SegmentedToggle(listOf(stringResource(R.string.chart_palette), "2", "3"), colourCount,
                { colourCount = it }, surface = SegmentedToggleSurface.Dialog)
            val matches = group.patterns.indices.filter {
                val mask = group.patterns[it]
                (colourCount == 0 || (colourCount == 2) == ('2' in mask)) &&
                    (!filter || count == null || count % mask.substringBefore('/').length == 0)
            }
            if (matches.isEmpty()) Text(stringResource(R.string.chart_no_match))
            for (pair in matches.chunked(2)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing)) {
                    for (index in pair) {
                        val design = remember(group, index, ground, yarn) { group.pattern(index, ground, yarn) }
                        OutlinedButton({ choose("$name ${index + 1}", design) }, Modifier.weight(1f),
                            contentPadding = PaddingValues(ComponentDimens.StandardSpacing), shape = MaterialTheme.shapes.medium) {
                            Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                MiniChart(design, Modifier.fillMaxWidth().height(height * 1.5f))
                                Text("${index + 1}   ·   ${design.motif.width} × ${design.motif.height}")
                                if (filter && count != null) Text("× ${count / design.motif.width}")
                            }
                        }
                    }
                }
            }
        }
    }
}
