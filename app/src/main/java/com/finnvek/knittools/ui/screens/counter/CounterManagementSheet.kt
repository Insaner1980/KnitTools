package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.CounterValueFormatter
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.calculator.formatIntegerForDisplay
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.pro.ProActionAccess
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.ProjectProgressBar
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.components.mainCounterLabelText
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.components.rememberExpandedModalSheetState
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.knitToolsColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CounterManagementSheet(
    state: CounterUiState,
    editor: CounterEditor?,
    onEditorChange: (CounterEditor?) -> Unit,
    onEditMain: (CounterEditor.Main, CounterSettings) -> Unit,
    onEditExtra: (CounterEditor.Extra, CounterSettings) -> Unit,
    onRename: (Long, String) -> Unit,
    onAdd: () -> Unit,
    onDismiss: () -> Unit,
) {
    val projectId = state.projectId ?: return
    editor?.takeIf { it.projectId == projectId }?.let { open ->
        // Jokaisella avauksella on oma tallennettu tilansa, joten vanha luonnos ei siirry toiseen laskuriin.
        key(open.token) {
            CounterEditorForm(state, open, onEditMain, onEditExtra, onRename, onDismiss = { onEditorChange(null) })
        }
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .verticalScroll(
                        rememberScrollState(),
                    ).padding(horizontal = 20.dp)
                    .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SheetTitle(stringResource(R.string.counters_list_title), Modifier.weight(1f))
                Text(formatIntegerForDisplay(state.projectCounters.size + 1L, rememberCurrentLocale()))
            }
            val unit = mainCounterLabelText(state.mainCounterLabelType, state.mainCounterCustomLabel)
            val settings =
                CounterSettings(
                    state.mainCounterName,
                    state.counter.count,
                    state.targetRows,
                    state.counter.stepSize,
                    state.mainCounterLabelType,
                    state.mainCounterCustomLabel,
                )
            ManagementRow(
                name = settings.name ?: unit,
                details =
                    listOfNotNull(
                        stringResource(R.string.counter_main_role),
                        unit.takeIf { settings.name != null },
                    ),
                value = formatIntegerForDisplay(settings.count.toLong(), rememberCurrentLocale()),
                count = settings.count,
                target = settings.target,
                editable = !state.isCompleted,
                onEdit = { onEditorChange(CounterEditor.Main(projectId, settings)) },
            )
            state.projectCounters.forEach { counter ->
                ManagementRow(
                    name = counter.name,
                    details = counterDetails(counter),
                    value =
                        if (counter.counterType == ProjectCounterType.REPEAT_SECTION) {
                            CounterValueFormatter.forRepeatSection(counter, state.counter.count).asText()
                        } else {
                            CounterValueFormatter.forExtraCounter(counter).asText()
                        },
                    count = counter.count,
                    target = counter.target,
                    editable = true,
                    onEdit = { onEditorChange(CounterEditor.Extra(counter)) },
                )
            }
            if (!state.isCompleted) {
                val access = proActionAccess(state.proState, state.proAccessReady, ProFeature.MULTIPLE_COUNTERS)
                Button(
                    onClick = onAdd,
                    enabled = access != ProActionAccess.Unknown || state.canUseMultipleCounters,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Default.Add, null)
                    Text(stringResource(R.string.add_counter), Modifier.padding(horizontal = 8.dp))
                    ProMarker(access, filled = true)
                }
            }
        }
    }
}

@Composable
private fun CounterEditorForm(
    state: CounterUiState,
    editor: CounterEditor,
    onEditMain: (CounterEditor.Main, CounterSettings) -> Unit,
    onEditExtra: (CounterEditor.Extra, CounterSettings) -> Unit,
    onRename: (Long, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = (editor as? CounterEditor.Extra)?.original
    if (extra != null && (extra.counterType != ProjectCounterType.COUNT_UP || state.isCompleted)) {
        RenameCounterDialog(
            currentName = extra.name,
            onConfirm = { onRename(extra.id, it) },
            onDismiss = onDismiss,
        )
        return
    }
    AddCounterDialog(
        editing =
            when (editor) {
                is CounterEditor.Main -> editor.original
                is CounterEditor.Extra -> editor.original.settings()
            },
        defaultUnit = MainCounterLabelSlot(state.mainCounterLabelType, state.mainCounterCustomLabel),
        main = editor is CounterEditor.Main,
        notice =
            if (editor.changedElsewhere) {
                stringResource(
                    R.string.counter_changed_elsewhere,
                    formatIntegerForDisplay(editor.currentCount.toLong(), rememberCurrentLocale()),
                )
            } else {
                null
            },
        proState = state.proState,
        proAccessReady = state.proAccessReady,
        onProRequired = {},
        onDismiss = onDismiss,
        onSave = { draft ->
            val updated =
                CounterSettings(
                    draft.name,
                    draft.count,
                    draft.target,
                    draft.stepSize,
                    draft.unitType,
                    draft.customUnit,
                    draft.linkedToMainCounter,
                )
            when (editor) {
                is CounterEditor.Main -> onEditMain(editor, updated)
                is CounterEditor.Extra -> onEditExtra(editor, updated)
            }
        },
    )
}

private fun ProjectCounter.settings() =
    CounterSettings(name, count, target, stepSize, unitType, customUnit, linkedToMainCounter)

@Composable
private fun counterDetails(counter: ProjectCounter): List<String> {
    val type =
        when (counter.counterType) {
            ProjectCounterType.COUNT_UP -> R.string.count_up
            ProjectCounterType.REPEATING -> R.string.repeating
            ProjectCounterType.SHAPING -> R.string.shaping
            ProjectCounterType.REPEAT_SECTION -> R.string.repeat_section
        }
    val link =
        when {
            counter.counterType == ProjectCounterType.REPEAT_SECTION -> null
            counter.linkedToMainCounter -> stringResource(R.string.counter_linked_status)
            else -> stringResource(R.string.counter_independent)
        }
    val unit = counter.unitType?.let { mainCounterLabelText(it, counter.customUnit) }
    return listOfNotNull(stringResource(type), unit, link)
}

@Composable
private fun ManagementRow(
    name: String,
    details: List<String>,
    value: String,
    count: Int,
    target: Int?,
    editable: Boolean,
    onEdit: () -> Unit,
) {
    HorizontalDivider()
    val editLabel = stringResource(R.string.edit_counter_named, name)
    val action =
        if (editable) {
            Modifier.clickable(
                role = Role.Button,
                onClickLabel = editLabel,
                onClick = onEdit,
            )
        } else {
            Modifier
        }
    Column(action.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(
                    details.joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val text =
                if (target ==
                    null
                ) {
                    value
                } else {
                    "$value / " + formatIntegerForDisplay(target.toLong(), rememberCurrentLocale())
                }
            Text(
                text,
                Modifier.weight(0.7f),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.End,
            )
            if (editable) Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.knitToolsColors.primaryReadable)
        }
        if (target != null && target > 0) ProjectProgressBar(count.toFloat() / target)
    }
}
