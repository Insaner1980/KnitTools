package com.finnvek.knittools.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.BodyMeasurement
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.domain.model.takeWithoutSplittingSurrogatePair
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.theme.actionTextButtonColors

@Composable
internal fun MeasurementEditor(
    draft: MeasurementDraft,
    saving: Boolean,
    failed: Boolean,
    limitReached: Boolean,
    onChange: (MeasurementDraft?) -> Unit,
    onSave: () -> Unit,
    onSeePro: () -> Unit,
) {
    var discard by rememberSaveable { mutableStateOf(false) }
    val back = {
        if (!saving) {
            if (draft.unchanged()) onChange(null) else discard = true
        }
    }
    BackHandler(onBack = back)
    val title = if (draft.original == null) R.string.measure_card_add else R.string.measure_card_edit
    ToolScreenScaffold(
        title = stringResource(title),
        onBack = back,
        actions = {
            TextButton(
                enabled = !saving && draft.complete,
                onClick = onSave,
                colors = actionTextButtonColors(),
            ) {
                Text(stringResource(R.string.save))
            }
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (failed) {
                Text(stringResource(R.string.generic_error_unknown), color = MaterialTheme.colorScheme.error)
            }
            if (limitReached) {
                TextButton(onClick = onSeePro) { Text(stringResource(R.string.measure_card_limit)) }
            }
            MeasurementFields(draft, onChange)
        }
    }
    if (discard) {
        ConfirmationDialog(
            title = stringResource(R.string.measure_card_discard),
            message = stringResource(R.string.measure_card_discard_body),
            confirmText = stringResource(R.string.notes_discard_action),
            onConfirm = { onChange(null) },
            onDismiss = { discard = false },
        )
    }
}

private fun MeasurementDraft.unchanged(): Boolean =
    if (original == null) {
        this == MeasurementDraft(inches = inches)
    } else {
        complete && measurements() == original
    }

@Composable
private fun MeasurementFields(
    draft: MeasurementDraft,
    change: (MeasurementDraft) -> Unit,
) {
    val locale = rememberCurrentLocale()
    LabeledTextField(
        value = draft.name,
        label = stringResource(R.string.sort_name),
        onValueChange = {
            change(draft.copy(name = it.takeWithoutSplittingSurrogatePair(CardMeasurements.NAME_LIMIT)))
        },
        singleLine = true,
    )
    SizeFields(draft, change)
    UnitsRow(
        inches = draft.inches,
        onInches = { change(draft.display(it, locale)) },
        enabled = draft.canChangeUnits,
    )
    BodyMeasurement.entries.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { type ->
                val input = draft.lengths[type.ordinal]
                LengthField(
                    input,
                    stringResource(type.title),
                    draft.inches,
                    onChange = { new ->
                        val updated = draft.lengths.toMutableList()
                        updated[type.ordinal] = new
                        change(draft.copy(lengths = updated))
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
    CustomFields(draft, change)
    LabeledTextField(
        value = draft.notes,
        label = stringResource(R.string.notes),
        onValueChange = {
            change(draft.copy(notes = it.takeWithoutSplittingSurrogatePair(CardMeasurements.NOTES_LIMIT)))
        },
        maxLines = 6,
        minLines = 2,
    )
}

@Composable
private fun SizeFields(
    draft: MeasurementDraft,
    change: (MeasurementDraft) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LabeledTextField(
            modifier = Modifier.weight(1f),
            value = draft.clothing,
            label = stringResource(R.string.measure_card_clothing),
            onValueChange = {
                change(draft.copy(clothing = it.takeWithoutSplittingSurrogatePair(CardMeasurements.SIZE_LIMIT)))
            },
            singleLine = true,
        )
        LabeledTextField(
            modifier = Modifier.weight(1f),
            value = draft.shoe,
            label = stringResource(R.string.measure_card_shoe),
            onValueChange = {
                change(draft.copy(shoe = it.takeWithoutSplittingSurrogatePair(CardMeasurements.SIZE_LIMIT)))
            },
            singleLine = true,
        )
    }
}

@Composable
private fun LengthField(
    input: LengthInput,
    label: String,
    inches: Boolean,
    onChange: (LengthInput) -> Unit,
    modifier: Modifier = Modifier,
) {
    LabeledTextField(
        modifier = modifier,
        value = input.raw,
        label = label,
        onValueChange = { if (it.length <= 16) onChange(input.edit(it, inches)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        trailingIcon = { Text(unitLabel(inches)) },
        singleLine = true,
        errorMessage = if (input.invalid) stringResource(R.string.measure_card_invalid) else null,
    )
}

@Composable
private fun CustomFields(
    draft: MeasurementDraft,
    change: (MeasurementDraft) -> Unit,
) {
    draft.custom.forEachIndexed { index, field ->
        fun update(next: LengthInput?) {
            val values = draft.custom.toMutableList()
            if (next == null) values.removeAt(index) else values[index] = next
            change(draft.copy(custom = values))
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabeledTextField(
                modifier = Modifier.weight(1.2f),
                value = field.label,
                label = stringResource(R.string.measure_card_custom_label),
                onValueChange = {
                    update(field.copy(label = it.takeWithoutSplittingSurrogatePair(CardMeasurements.NAME_LIMIT)))
                },
                singleLine = true,
            )
            LengthField(field, stringResource(R.string.measurement_value), draft.inches, ::update, Modifier.weight(1f))
            IconButton(onClick = { update(null) }) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.project_documents_remove_action))
            }
        }
        if (field.label.isBlank() || field.raw.isBlank()) {
            Text(stringResource(R.string.measure_card_incomplete), style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (draft.custom.size < CardMeasurements.CUSTOM_LIMIT) {
        TextButton(
            onClick = { change(draft.copy(custom = draft.custom + LengthInput())) },
            colors = actionTextButtonColors(),
        ) {
            Icon(Icons.Default.Add, null)
            Text(stringResource(R.string.measure_card_add_custom), Modifier.padding(start = 6.dp))
        }
    }
}
