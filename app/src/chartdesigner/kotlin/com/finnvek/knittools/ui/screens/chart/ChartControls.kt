package com.finnvek.knittools.ui.screens.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.CounterImageButton
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.OnAccent
import com.finnvek.knittools.ui.theme.OnPrimary
import com.finnvek.knittools.ui.theme.knitToolsColors

@Composable
fun ModeTabs(active: Mode, select: (Mode) -> Unit) {
    val type = MaterialTheme.typography
    MaterialTheme(typography = type.copy(labelMedium = type.labelLarge, bodySmall = type.bodyMedium)) {
        SegmentedToggle(
            options = listOf(
                stringResource(R.string.chart_pencil),
                stringResource(R.string.chart_repeat),
                stringResource(R.string.chart_knit),
            ),
            selectedIndex = active.ordinal,
            onSelect = { select(Mode.entries[it]) },
        )
    }
}

@Composable
fun ChartControls(model: ChartModel, editor: Editor, dimensions: String, cursor: String?, bounds: Size, saveStatus: @Composable () -> Unit, editShade: (Int) -> Unit) {
    val palette = editor.design.palette
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = ComponentDimens.StandardSpacing),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
    ) {
        when (editor.mode) {
            Mode.Draw -> {
                Text(dimensions, style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.chart_palette), style = MaterialTheme.typography.titleMedium)
                    val name = editor.design.labels[if (editor.tool == Tool.Eraser) 0 else editor.yarn]
                    if (name.isNotBlank()) Text(name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(
                        stringResource(if (editor.canAddShade) R.string.chart_edit_selected else R.string.chart_palette_full),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                val scroll = rememberScrollState()
                val selected = if (editor.tool == Tool.Eraser) 0 else editor.yarn
                val density = androidx.compose.ui.platform.LocalDensity.current
                val gap = ComponentDimens.SegmentedContainerPadding
                LaunchedEffect(selected, scroll.maxValue, scroll.viewportSize) {
                    val width = with(density) { ComponentDimens.SegmentedItemMinHeight.roundToPx() }
                    val start = selected * (width + with(density) { gap.roundToPx() })
                    if (start < scroll.value || start + width > scroll.value + scroll.viewportSize) {
                        scroll.scrollTo((start - (scroll.viewportSize - width) / 2).coerceAtLeast(0))
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
                ) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(scroll),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        for ((slot, shade) in palette.withIndex()) {
                            Swatch(shade, selected == slot, editor.design.ids[slot].toString()) {
                                if (slot == selected) editShade(slot) else model.select(slot)
                            }
                        }
                    }
                    CounterImageButton(
                        imageRes = R.drawable.counter_plus_button,
                        contentDescription = stringResource(R.string.chart_add),
                        visualSize = ComponentDimens.SegmentedItemMinHeight,
                        // The visible button is 386 px tall and centred at y = 238 in the 500 px asset.
                        visualOffsetY = ComponentDimens.SegmentedItemMinHeight * (12f / 500f),
                        onClick = { editShade(palette.size) },
                        modifier = Modifier.size(ComponentDimens.SegmentedItemMinHeight).drawWithContent {
                            scale(500f / 386f) { this@drawWithContent.drawContent() }
                        },
                        enabled = editor.canAddShade,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = ComponentDimens.StandardSpacing),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing),
                ) {
                    for (tool in listOf(Tool.Pencil, Tool.Eraser, Tool.Fill, Tool.Pick)) {
                        ToolButton(tool, editor.tool == tool, Modifier.weight(1f)) {
                            if (tool == Tool.Pencil && editor.tool == Tool.Pencil) {
                                model.drawing(com.finnvek.knittools.domain.calculator.Brush.Free,
                                    com.finnvek.knittools.domain.calculator.Symmetry.None)
                            } else model.tool(tool)
                        }
                    }
                }
                if (cursor != null) {
                    Text(cursor)
                    FlowRow(horizontalArrangement = Arrangement.Center) {
                        TextButton({ model.move(-1, 0, bounds) }) { Text(stringResource(R.string.chart_left), color = accent) }
                        TextButton({ model.move(0, -1, bounds) }) { Text(stringResource(R.string.chart_up), color = accent) }
                        TextButton({ model.move(0, 1, bounds) }) { Text(stringResource(R.string.chart_down), color = accent) }
                        TextButton({ model.move(1, 0, bounds) }) { Text(stringResource(R.string.chart_right), color = accent) }
                        TextButton({ model.applyCursor(false) }) { Text(stringResource(R.string.chart_apply), color = accent) }
                        TextButton({ model.applyCursor(true) }) { Text(stringResource(R.string.chart_erase), color = accent) }
                    }
                }
            }
            Mode.Repeat -> {
                Stepper(stringResource(R.string.chart_across), editor.across) { model.repeats(it, editor.down) }
                HorizontalDivider()
                Stepper(stringResource(R.string.chart_downward), editor.down) { model.repeats(editor.across, it) }
                Button({ model.mode(Mode.Knit) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.chart_show_knit)) }
            }
            Mode.Knit -> {
                val finishes = listOf(R.string.chart_smooth, R.string.chart_heather, R.string.chart_marl,
                    R.string.chart_speckled, R.string.chart_tweed, R.string.chart_fuzzy)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    for (type in Texture.entries) TextButton({ model.texture(type) }, enabled = type != editor.texture) {
                        Text((if (type == editor.texture) "✓ " else "") + stringResource(finishes[type.ordinal]))
                    }
                }
                Text(stringResource(R.string.chart_edit_yarns), style = MaterialTheme.typography.titleMedium)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                ) {
                    for (slot in editor.usedSlots) {
                        Swatch(palette[slot], false, editor.design.ids[slot].toString()) { editShade(slot) }
                    }
                }
            }
        }
        if (editor.preview) Measurements(editor, editor.design.gauge)
        Text(stringResource(R.string.chart_zoom_hint), style = MaterialTheme.typography.bodyLarge)
        saveStatus()
    }
}

internal fun swatchInk(color: Color): Color {
    val luminance = color.luminance() + .05f
    // Mid-tones can fall below 4.5:1 with both theme colours.
    return when {
        (OnPrimary.luminance() + .05f) / luminance >= 4.5f -> OnPrimary
        luminance / (OnAccent.luminance() + .05f) >= 4.5f -> OnAccent
        else -> Color.Black
    }
}

@Composable
internal fun Swatch(shade: Int, selected: Boolean, label: String, choose: () -> Unit) {
    val color = Color(shade)
    val ink = swatchInk(color)
    val shape = MaterialTheme.shapes.medium
    val name = stringArrayResource(R.array.chart_colors).getOrNull(shades.indexOf(shade)) ?: colorCode(shade)
    val description = if (label.isEmpty()) name else stringResource(R.string.chart_shade, label) + " " + name
    Box(
        Modifier.size(ComponentDimens.SegmentedItemMinHeight)
            .clip(shape).background(color)
            .border(
                if (selected) ComponentDimens.CompactSpacing else ComponentDimens.ResultCardBorderWidth,
                if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                shape,
            ).selectable(selected, role = Role.Button, onClick = choose)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, null, tint = ink)
        else Text(label, color = ink, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun ToolButton(tool: Tool, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    val (label, icon) = when (tool) {
        Tool.Pencil -> R.string.chart_pencil to Icons.Filled.Edit
        Tool.Eraser -> R.string.chart_erase to null
        Tool.Fill -> R.string.chart_fill to Icons.Filled.FormatColorFill
        Tool.Pick -> R.string.chart_pick to Icons.Filled.Colorize
        Tool.Pan, Tool.Select -> return
    }
    val ink = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier.clip(MaterialTheme.shapes.medium)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .selectable(selected, role = Role.Button, onClick = choose)
            .padding(vertical = ComponentDimens.StandardSpacing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val iconSize = Modifier.size(ComponentDimens.TitleSelectorIndicatorSize)
        if (icon != null) {
            Icon(icon, null, iconSize, tint = ink)
        } else {
            Canvas(iconSize) {
                val u = size.width / 24
                rotate(-45f) {
                    drawRect(ink, Offset(3 * u, 7 * u), Size(18 * u, 10 * u), style = Stroke(1.7f * u))
                    drawLine(ink, Offset(10 * u, 7 * u), Offset(10 * u, 17 * u), 1.7f * u)
                }
            }
        }
        Text(
            stringResource(label),
            modifier = Modifier.fillMaxWidth(),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = ink,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
private fun Stepper(label: String, value: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        IconButton({ change(value - 1) }, enabled = value > 1) {
            Icon(Icons.Filled.Remove, stringResource(R.string.chart_decrease, label))
        }
        Text(value.toString(), style = MaterialTheme.typography.titleLarge)
        IconButton({ change(value + 1) }, enabled = value < 8) {
            Icon(Icons.Filled.Add, stringResource(R.string.chart_increase, label))
        }
    }
}
