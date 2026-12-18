package com.finnvek.knittools.ui.screens.counterhistory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.parseCountCorrection
import com.finnvek.knittools.domain.model.CountCorrectionSource
import com.finnvek.knittools.ui.components.FormSheet
import com.finnvek.knittools.ui.components.FormSheetConfirm
import com.finnvek.knittools.ui.components.LabelWithInfo
import com.finnvek.knittools.ui.components.NumberInputField
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.mainCounterLabelText
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.text.NumberFormat
import java.util.Locale

@Composable
internal fun CountCorrectionSheet(
    source: CountCorrectionSource,
    locale: Locale,
    busy: Boolean,
    feedback: CorrectionFeedback?,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(correctionFieldValue(source.count))
    }
    val target = remember(draft.text, locale) { parseCountCorrection(draft.text, locale) }
    val format =
        remember(locale) {
            NumberFormat.getIntegerInstance(locale).let { numbers ->
                { count: Int -> numbers.format(count) }
            }
        }
    val current = format(source.count)
    val description =
        if (source.photoReading > 0) {
            stringResource(R.string.count_correction_comparison, format(source.photoReading), current)
        } else {
            stringResource(R.string.count_correction_current, current)
        }
    FormSheet(
        title = stringResource(R.string.count_correction_title),
        description = description,
        onDismiss = onDismiss,
        cancelEnabled = !busy,
        compactActionGap = ComponentDimens.CompactSpacing,
        confirm =
            FormSheetConfirm(
                text = stringResource(R.string.save),
                enabled = target != null && target != source.count && !busy,
                busy = busy,
                onClick = { target?.let(onSave) },
            ),
    ) {
        CorrectionInput(draft, target, !busy) { draft = it }
        if (target != null) CorrectionPreview(source, target, format)
        feedback?.let { CorrectionError(stringResource(it.labelRes())) }
    }
}

private fun correctionFieldValue(count: Int): TextFieldValue {
    val text = count.toString()
    return TextFieldValue(text, TextRange(text.length))
}

@Composable
private fun CorrectionInput(
    draft: TextFieldValue,
    target: Int?,
    enabled: Boolean,
    onChange: (TextFieldValue) -> Unit,
) {
    val label = stringResource(R.string.count_correction_new_reading)
    val error = if (target == null) stringResource(R.string.count_correction_invalid) else null
    val haptic = LocalHapticFeedback.current
    LabelWithInfo(label = label, info = null)
    Row(
        horizontalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CorrectionStep(Icons.Filled.Remove, R.string.count_correction_minus, enabled && target != null && target > 0) {
            target?.let {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onChange(correctionFieldValue(it - 1))
            }
        }
        NumberInputField(
            value = draft,
            onValueChange = onChange,
            semanticLabel = label,
            enabled = enabled,
            errorMessage = error,
            modifier = Modifier.weight(1f),
        )
        CorrectionStep(
            Icons.Filled.Add,
            R.string.count_correction_plus,
            enabled && target != null && target < Int.MAX_VALUE,
        ) {
            target?.let {
                haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onChange(correctionFieldValue(it + 1))
            }
        }
    }
    error?.let { CorrectionError(it) }
}

@Composable
private fun CorrectionStep(
    icon: ImageVector,
    label: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = accent),
        border = BorderStroke(1.dp, if (enabled) accent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Icon(icon, contentDescription = stringResource(label))
    }
}

@Composable
private fun CorrectionPreview(
    source: CountCorrectionSource,
    target: Int,
    format: (Int) -> String,
) {
    Column(
        modifier = Modifier.padding(vertical = ComponentDimens.FormSheetItemSpacing),
        verticalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
    ) {
        SectionLabel(stringResource(R.string.count_correction_main))
        CorrectionPreviewRow(
            mainCounterLabelText(source.labelType, source.customLabel),
            format(source.count),
            format(target),
        )
        if (source.linked.isNotEmpty()) {
            SectionLabel(
                stringResource(R.string.count_correction_linked),
                modifier = Modifier.padding(top = ComponentDimens.FormSheetItemSpacing),
            )
            val next = remember(source, target) { source.linkedPreview(target) }
            source.linked.forEachIndexed { index, counter ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                CorrectionPreviewRow(counter.name, format(counter.count), format(next[index]))
            }
        }
        if (source.stitchToReset > 0 && source.count != target) {
            Text(
                stringResource(R.string.count_correction_stitches),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CorrectionPreviewRow(
    label: String,
    before: String,
    after: String,
) {
    val transition = stringResource(R.string.counter_history_transition, before, after)
    val style = MaterialTheme.typography.titleMedium
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val valueWidth =
            with(LocalDensity.current) {
                measurer
                    .measure(transition, style)
                    .size.width
                    .toDp()
            }
        if (maxWidth - valueWidth >= 96.dp) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(transition, style = style, softWrap = false)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text(transition, style = style, softWrap = false)
            }
        }
    }
}

@Composable
private fun CorrectionError(message: String) {
    Text(
        message,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.error,
    )
}

internal fun CorrectionFeedback.labelRes(): Int =
    when (this) {
        CorrectionFeedback.Changed -> R.string.count_correction_changed
        CorrectionFeedback.SaveFailed -> R.string.count_correction_save_failed
        CorrectionFeedback.UndoFailed -> R.string.count_correction_undo_failed
    }
