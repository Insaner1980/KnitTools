package com.finnvek.knittools.ui.screens.chart

import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.displayName
import com.finnvek.knittools.ui.components.YarnCardPickerSheet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.window.DialogProperties
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

internal fun colorCode(argb: Int) = "#%06X".format(argb and 0xFFFFFF)

internal fun parseColorCode(text: String): Int? {
    val rgb = text.trim().removePrefix("#")
    if (rgb.length != 6 || !rgb.all { it in "0123456789abcdefABCDEF" }) return null
    return rgb.toInt(16) or 0xFF000000.toInt()
}

private fun toHsv(color: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }

@Composable
internal fun ShadeDialog(model: ChartModel, editor: Editor, slot: Int, cards: List<YarnCard>, dismiss: () -> Unit) {
    val palette = editor.design.palette
    val adding = slot == palette.size
    val original = palette.getOrNull(slot)
    val hsv = remember(original) {
        val start = original ?: shades.first { it !in palette }
        toHsv(start)
    }
    var custom by rememberSaveable { mutableStateOf(false) }
    var hue by rememberSaveable { mutableFloatStateOf(hsv[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(hsv[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(hsv[2]) }
    var typedCode by rememberSaveable { mutableStateOf(original?.let(::colorCode)) }
    var hasSelection by rememberSaveable { mutableStateOf(!adding) }
    fun updateCode(input: String) {
        typedCode = input
        parseColorCode(input)?.let {
            val channels = toHsv(it)
            hue = channels[0]
            saturation = channels[1]
            brightness = channels[2]
        }
    }
    val mixed = Color.hsv(hue, saturation, brightness)
    val code = typedCode ?: colorCode(mixed.toArgb())
    val argb = parseColorCode(code)
    val duplicate = argb != null && argb in palette && argb != original
    val initialLabel = editor.design.labels.getOrNull(slot).orEmpty()
    var label by rememberSaveable { mutableStateOf(initialLabel) }
    var removing by rememberSaveable { mutableStateOf(false) }
    var replacement by rememberSaveable { mutableStateOf(-1) }
    val selected = argb?.takeIf { hasSelection && !duplicate }
    val initialYarn = editor.design.ids.getOrNull(slot)?.let { editor.design.yarns[it] }
    var yarnId by rememberSaveable { mutableStateOf(initialYarn) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val changed = selected != original || initialLabel != label.trim() || yarnId != initialYarn
    if (picking) {
        YarnCardPickerSheet(cards, { card ->
            yarnId = card.id
            label = listOf(card.displayName { "" }, card.colorName, card.colorNumber)
                .filter { it.isNotBlank() }.joinToString(" ").take(80).trimEnd()
            picking = false
        }, { picking = false }, includeDyeLot = true)
        return
    }
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    if (removing) {
        Form(stringResource(R.string.chart_remove), dismiss,
            if (replacement < 0) null else ({ model.change(editor.design.remove(slot, replacement)); dismiss() }),
        ) {
            Text(stringResource(R.string.chart_count, editor.cells.count { it == editor.design.ids[slot] }))
            Text(stringResource(R.string.chart_replace))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing)) {
                for (i in palette.indices) if (i != slot) {
                    Swatch(palette[i], i == replacement, editor.design.ids[i].toString()) { replacement = i }
                }
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.imePadding(),
        properties = DialogProperties(decorFitsSystemWindows = false),
        title = { Text(stringResource(if (adding) R.string.chart_add else R.string.chart_change)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
            ) {
                if (!adding) Text(stringResource(R.string.chart_count, editor.cells.count { it == editor.design.ids[slot] }))
                if (custom) {
                    LabeledTextField(
                        value = code,
                        onValueChange = ::updateCode,
                        label = stringResource(R.string.chart_hex),
                        placeholder = "#5D588F",
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                        ),
                        errorMessage = when {
                            argb == null -> stringResource(R.string.chart_hex_error)
                            duplicate -> stringResource(R.string.chart_used)
                            else -> null
                        },
                        trailingIcon = {
                            Box(
                                Modifier.size(ComponentDimens.LargeContentPadding)
                                    .background(mixed, MaterialTheme.shapes.small)
                                    .border(ComponentDimens.ResultCardBorderWidth, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small),
                            )
                        },
                    )
                    ShadeSlider(R.string.chart_hue, hue / 360f, (0..6).map { Color.hsv(it * 60f, 1f, 1f) }) {
                        typedCode = null
                        hue = it * 360f
                    }
                    ShadeSlider(
                        R.string.chart_saturation, saturation,
                        listOf(Color.hsv(hue, 0f, brightness), Color.hsv(hue, 1f, brightness)),
                    ) {
                        typedCode = null
                        saturation = it
                    }
                    ShadeSlider(
                        R.string.chart_brightness, brightness,
                        listOf(Color.Black, Color.hsv(hue, saturation, 1f)),
                    ) {
                        typedCode = null
                        brightness = it
                    }
                } else {
                    Text(
                        stringResource(if (selected == null) R.string.chart_choose_colour else R.string.chart_presets),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                        verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                    ) {
                        for (shade in (shades + listOfNotNull(original, selected)).distinct()) {
                            if (shade !in palette || original == shade) {
                                Swatch(shade, selected == shade, "") {
                                    updateCode(colorCode(shade))
                                    hasSelection = true
                                }
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        custom = !custom
                        if (custom) hasSelection = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(ComponentDimens.ResultCardBorderWidth, accent),
                ) {
                    Text(stringResource(if (custom) R.string.chart_presets else R.string.chart_custom), color = accent)
                }
                Action(R.string.chart_yarn_choose) { picking = true }
                Text(stringResource(R.string.chart_yarn_note), style = MaterialTheme.typography.bodySmall)
                if (yarnId != null) {
                    val card = cards.find { it.id == yarnId }
                    if (card == null) Text(stringResource(R.string.chart_yarn_missing))
                    else Text(listOf(card.displayName { "" }, card.colorName, card.colorNumber).joinToString(" "))
                    Action(R.string.chart_yarn_unlink) { yarnId = null }
                }
                Field(R.string.chart_yarn_name, label, KeyboardType.Text) { label = it }
                if (!custom && !adding && slot > 0 && !changed) {
                    FlowRow {
                        if (slot > 1) Action(R.string.chart_earlier) { model.change(editor.design.reorder(slot, slot - 1)); dismiss() }
                        if (slot < palette.lastIndex) Action(R.string.chart_later) { model.change(editor.design.reorder(slot, slot + 1)); dismiss() }
                        if (palette.size > 2) Action(R.string.chart_remove) { removing = true }
                    }
                    TextButton({
                        model.swap(slot)
                        dismiss()
                    }) { Text(stringResource(R.string.chart_swap), color = accent) }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    model.shade(slot, selected ?: return@Button, label.trim(), yarnId)
                    dismiss()
                },
                enabled = selected != null && changed,
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { com.finnvek.knittools.ui.components.CancelButton(onClick = dismiss) },
    )
}

@Composable
private fun ShadeSlider(labelId: Int, value: Float, colors: List<Color>, change: (Float) -> Unit) {
    val label = stringResource(labelId)
    Text(label)
    Box(contentAlignment = Alignment.Center) {
        Box(
            Modifier.fillMaxWidth().height(ComponentDimens.ContentPadding)
                .background(Brush.horizontalGradient(colors), MaterialTheme.shapes.small),
        )
        val sliderState = remember { SliderState(value = value, trackRange = 0f..1f) }
        sliderState.value = value
        Slider(
            state = sliderState,
            onValueChange = change,
            modifier = Modifier.semantics { contentDescription = label },
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent,
            ),
        )
    }
}
