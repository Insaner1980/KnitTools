package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.CounterValueDisplay
import com.finnvek.knittools.domain.calculator.CounterValueFormatter
import com.finnvek.knittools.domain.calculator.MAX_MAIN_COUNTER_STEP_SIZE
import com.finnvek.knittools.domain.calculator.MAX_TARGET_ROWS
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.calculator.MainCounterTargetSlot
import com.finnvek.knittools.domain.calculator.MeasurementNumberParser
import com.finnvek.knittools.domain.calculator.ProjectCounterLogic
import com.finnvek.knittools.domain.calculator.RepeatSectionLogic
import com.finnvek.knittools.domain.calculator.formatIntegerForDisplay
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.MAIN_COUNTER_CUSTOM_LABEL_MAX_LENGTH
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterDraft
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.pro.ProActionAccess
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.CounterImageButton
import com.finnvek.knittools.ui.components.CounterStepSymbol
import com.finnvek.knittools.ui.components.CounterStepperButton
import com.finnvek.knittools.ui.components.FormSheet
import com.finnvek.knittools.ui.components.FormSheetConfirm
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.MainCounterTargetStatus
import com.finnvek.knittools.ui.components.NumberInputField
import com.finnvek.knittools.ui.components.NumberInputOptions
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.ProjectProgressBar
import com.finnvek.knittools.ui.components.ScrollableFormDialog
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.StatusMessage
import com.finnvek.knittools.ui.components.mainCounterLabelText
import com.finnvek.knittools.ui.components.mainCounterProjectCardCountText
import com.finnvek.knittools.ui.components.mainCounterTargetFraction
import com.finnvek.knittools.ui.components.mainCounterTargetStatus
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.theme.CounterDimens
import com.finnvek.knittools.ui.theme.FontScaleThresholds
import com.finnvek.knittools.ui.theme.counterExtraName
import com.finnvek.knittools.ui.theme.counterExtraValue
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.util.Locale

private const val DISABLED_CONTENT_ALPHA = 0.38f

@Composable
private fun CounterOverlayBlocker(
    blocked: Boolean,
    onBlockingSurfaceChanged: (Boolean) -> Unit,
) {
    val currentCallback by rememberUpdatedState(onBlockingSurfaceChanged)
    DisposableEffect(blocked) {
        currentCallback(blocked)
        onDispose { currentCallback(false) }
    }
}

data class CounterItemActions(
    val onIncrement: () -> Unit,
    val onDecrement: () -> Unit,
    val onRename: (String, () -> Unit) -> Unit,
    val onReset: () -> Unit,
    val onDelete: () -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CounterListItem(
    counter: ProjectCounter,
    actions: CounterItemActions,
    modifier: Modifier = Modifier,
    onBlockingSurfaceChanged: (Boolean) -> Unit = {},
) {
    val onIncrement = actions.onIncrement
    val onDecrement = actions.onDecrement
    val onRename = actions.onRename
    val onReset = actions.onReset
    val onDelete = actions.onDelete
    var showContextMenu by rememberSaveable(counter.id) { mutableStateOf(false) }
    var renameForm by rememberSaveableText("", counter.id)
    var showResetDialog by rememberSaveable(counter.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(counter.id) { mutableStateOf(false) }
    CounterOverlayBlocker(
        showContextMenu || renameForm.isNotEmpty() || showResetDialog || showDeleteDialog,
        onBlockingSurfaceChanged,
    )
    val canDecrement = counter.count > 0
    val incrementProminent = extraCounterIncrementIsProminent(counter)
    val displayText = CounterValueFormatter.forExtraCounter(counter).asText()

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = CounterDimens.ExtraCounterCardMinHeight)
                .clip(RoundedCornerShape(CounterDimens.ExtraCounterCardCornerRadius))
                .background(MaterialTheme.knitToolsColors.cardContainer)
                .combinedClickable(
                    onClick = { showContextMenu = true },
                    onLongClick = { showContextMenu = true },
                    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
                ).padding(
                    horizontal = CounterDimens.ExtraCounterCardHorizontalPadding,
                    vertical =
                        if (counter.counterType == ProjectCounterType.COUNT_UP) {
                            6.dp
                        } else {
                            CounterDimens.ExtraCounterCardVerticalPadding
                        },
                ),
        verticalArrangement = Arrangement.spacedBy(CounterDimens.ExtraCounterContentSpacing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = counter.name,
                // CPD-ON
                style = MaterialTheme.typography.counterExtraName,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )

            if (counter.linkedToMainCounter) {
                Text(
                    stringResource(R.string.counter_linked_status),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(0.65f, fill = false),
                )
            }
            CounterOverflowMenu(
                counterName = counter.name,
                expanded = showContextMenu,
                onExpandedChange = { showContextMenu = it },
                onRename = { renameForm = newFormToken() },
                onReset = { showResetDialog = true },
                onDelete = { showDeleteDialog = true },
            )
        }

        if (counter.counterType == ProjectCounterType.COUNT_UP) {
            CountUpControls(counter, actions, displayText)
        } else {
            Text(
                text = displayText.replace(Regex("(?<=\\d) (?=\\d)"), "\u00a0"),
                style = MaterialTheme.typography.counterExtraValue,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            CounterValueFormatter.shapingStitches(counter)?.let { stitches ->
                Text(
                    text =
                        stringResource(
                            R.string.shaping_stitch_count,
                            formatIntegerForDisplay(stitches, rememberCurrentLocale()),
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                CounterStepperButton(
                    symbol = CounterStepSymbol.Minus,
                    isIncrement = false,
                    contentDescription = stringResource(R.string.counter_decrease_named, counter.name),
                    onClick = onDecrement,
                    enabled = canDecrement,
                )

                CounterStepperButton(
                    symbol = CounterStepSymbol.Plus,
                    isIncrement = true,
                    contentDescription = stringResource(R.string.counter_increase_named, counter.name),
                    onClick = onIncrement,
                    prominent = incrementProminent,
                )
            }
        }
    }

    val openRename = renameForm
    if (openRename.isNotEmpty()) {
        RenameCounterDialog(
            currentName = counter.name,
            onConfirm = { name -> onRename(name) { if (renameForm == openRename) renameForm = "" } },
            onDismiss = { renameForm = "" },
        )
    }

    if (showResetDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.reset_counter_title),
            message = stringResource(R.string.reset_counter_message),
            confirmText = stringResource(R.string.reset_counter_name),
            isDestructive = true,
            onConfirm = {
                showResetDialog = false
                onReset()
            },
            onDismiss = { showResetDialog = false },
            // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
        )
    }

    if (showDeleteDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_counter_title),
            message = stringResource(R.string.delete_counter_message, counter.name),
            confirmText = stringResource(R.string.delete_counter),
            isDestructive = true,
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }
    // CPD-ON
}

@Composable
private fun CountUpControls(
    counter: ProjectCounter,
    actions: CounterItemActions,
    displayText: String,
) {
    val type = counter.unitType
    val target = counter.target
    val value =
        if (type != null && target == null) {
            mainCounterProjectCardCountText(MainCounterCountSlot(counter.count, type, counter.customUnit))
        } else {
            displayText
        }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val size = if (maxWidth < 280.dp) 66.dp else 82.dp
        val separate = value.length > 4 || LocalDensity.current.fontScale >= FontScaleThresholds.COMPACT
        val number: @Composable (Modifier) -> Unit = { modifier ->
            Text(
                text = value,
                style =
                    if (separate) {
                        MaterialTheme.typography.counterExtraValue
                    } else {
                        MaterialTheme.typography.displayMedium
                    },
                textAlign = TextAlign.Center,
                modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column {
            if (separate) number(Modifier.fillMaxWidth())
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CounterImageButton(
                    imageRes = R.drawable.counter_minus_button,
                    contentDescription = stringResource(R.string.counter_decrease_named, counter.name),
                    visualSize = size,
                    onClick = actions.onDecrement,
                    enabled = counter.count > 0,
                    modifier = Modifier.size(size),
                )
                if (!separate) number(Modifier.weight(1f))
                CounterImageButton(
                    imageRes = R.drawable.counter_plus_button,
                    contentDescription = stringResource(R.string.counter_increase_named, counter.name),
                    visualSize = size,
                    onClick = actions.onIncrement,
                    modifier = Modifier.size(size),
                )
            }
        }
    }
    if (target != null && type != null) {
        val line = MainCounterTargetSlot(counter.count, target, type, counter.customUnit)
        val status = mainCounterTargetStatus(line) ?: return
        ProjectProgressBar(mainCounterTargetFraction(line) ?: return)
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val label = stringResource(R.string.counter_target_of_format, target)
            Text(
                if (status is MainCounterTargetStatus.Remaining) {
                    label
                } else {
                    mainCounterLabelText(type, counter.customUnit) +
                        " " +
                        label
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                counterTargetStatusText(status),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.End,
            )
        }
    }
}

internal fun extraCounterIncrementIsProminent(counter: ProjectCounter): Boolean {
    val display = CounterValueFormatter.forExtraCounter(counter)
    return when (display) {
        is CounterValueDisplay.Cycle -> display.current < display.length
        else -> true
    }
}

@Composable
internal fun CounterValueDisplay.asText(): String =
    when (this) {
        is CounterValueDisplay.Plain -> {
            formatIntegerForDisplay(count.toLong(), rememberCurrentLocale())
        }

        is CounterValueDisplay.Cycle -> {
            stringResource(R.string.repeating_counter_value_format, current, length)
        }

        is CounterValueDisplay.Section -> {
            stringResource(
                R.string.repeat_section_progress_format,
                repeat,
                totalRepeats,
                rowInRepeat,
                rowsInRepeat,
            )
        }

        CounterValueDisplay.SectionComplete -> {
            stringResource(R.string.repeat_section_complete)
        }
    }

@Composable
private fun CounterOverflowMenu(
    counterName: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onRename: (() -> Unit)?,
    onReset: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    Box {
        IconButton(
            onClick = { onExpandedChange(true) },
            modifier = Modifier.size(CounterDimens.ExtraCounterOverflowTouchSize),
        ) {
            Icon(
                imageVector = Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.counter_actions, counterName),
                modifier = Modifier.size(CounterDimens.ExtraCounterOverflowIconSize),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            onRename?.let { rename ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename_counter)) },
                    onClick = {
                        onExpandedChange(false)
                        rename()
                    },
                )
            }
            onReset?.let { reset ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.reset_counter_name)) },
                    onClick = {
                        onExpandedChange(false)
                        reset()
                    },
                )
            }
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.delete_counter),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    onExpandedChange(false)
                    onDelete()
                },
            )
        }
    }
}

@Composable
internal fun RenameCounterDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(currentName) }

    ScrollableFormDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_counter_title)) },
        text = {
            LabeledTextField(
                value = name,
                onValueChange = { if (it.length <= ProjectCounterLogic.MAX_NAME_LENGTH) name = it },
                label = stringResource(R.string.counter_name),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            CancelButton(onClick = onDismiss)
        },
    )
}

@Composable
fun AddCounterDialog(
    onSave: (ProjectCounterDraft) -> Unit,
    onDismiss: () -> Unit,
    proState: ProState,
    proAccessReady: Boolean,
    onProRequired: () -> Unit,
    initialCounterType: ProjectCounterType = ProjectCounterType.COUNT_UP,
    defaultUnit: MainCounterLabelSlot = MainCounterLabelSlot(MainCounterLabelType.ROWS),
    editing: CounterSettings? = null,
    main: Boolean = false,
    notice: String? = null,
) {
    var name by rememberSaveable { mutableStateOf(editing?.name.orEmpty()) }
    var countText by rememberSaveableText((editing?.count ?: 0).toString())
    var targetText by rememberSaveableText(editing?.target?.toString().orEmpty())
    var unit by rememberSaveable { mutableStateOf(if (editing == null) defaultUnit.labelType else editing.unitType) }
    val selectedUnit = unit ?: defaultUnit.labelType.takeIf { targetText.isNotBlank() }
    var custom by rememberSaveableText(
        (
            if (editing?.unitType ==
                null
            ) {
                defaultUnit.customLabel
            } else {
                editing.customUnit
            }
        ).orEmpty(),
    )
    var selectedType by rememberSaveable {
        mutableIntStateOf(ProjectCounterType.entries.indexOf(initialCounterType))
    } // 0 = tavallinen, 1 = toistuva, 2 = muotoilu, 3 = kerrosjakso
    var repeatAtText by rememberSaveableText()
    var stepSizeText by rememberSaveableText((editing?.stepSize ?: 1).toString())
    var startingStitchesText by rememberSaveableText()
    var stitchChangeText by rememberSaveableText()
    var shapeEveryNText by rememberSaveableText()
    var repeatStartRowText by rememberSaveableText()
    var repeatEndRowText by rememberSaveableText()
    var totalRepeatsText by rememberSaveableText()
    var linkedToMainCounter by rememberSaveable { mutableStateOf(editing?.linked == true) }

    val isRepeating = selectedType == 1
    val isShaping = selectedType == 2
    val isRepeatSection = selectedType == 3
    val canLinkToMainCounter = !isRepeatSection
    val repeatAt = parseCounterInput(repeatAtText)
    val stepSize = if (isRepeatSection) 1 else parseCounterInput(stepSizeText) ?: 0
    val startingStitches = parseCounterInput(startingStitchesText)
    val stitchChange = parseCounterInput(stitchChangeText, allowNegative = true)
    val shapeEveryN = parseCounterInput(shapeEveryNText)
    val repeatStartRow = parseCounterInput(repeatStartRowText)
    val repeatEndRow = parseCounterInput(repeatEndRowText)
    val totalRepeats = parseCounterInput(totalRepeatsText)
    val formParams =
        AddCounterFormParams(
            name = name,
            stepSize = stepSize,
            isRepeating = isRepeating,
            repeatAt = repeatAt,
            isShaping = isShaping,
            startingStitches = startingStitches,
            stitchChange = stitchChange,
            shapeEveryN = shapeEveryN,
            isRepeatSection = isRepeatSection,
            repeatStartRow = repeatStartRow,
            repeatEndRow = repeatEndRow,
            totalRepeats = totalRepeats,
            linkedToMainCounter = linkedToMainCounter && canLinkToMainCounter,
        )
    val selectedFeature =
        when (selectedType) {
            2 -> ProFeature.SHAPING_COUNTER
            3 -> ProFeature.REPEAT_SECTION
            else -> ProFeature.MULTIPLE_COUNTERS
        }
    val selectedAccess = proActionAccess(proState, proAccessReady, selectedFeature)
    val canUseSelectedType =
        selectedAccess == ProActionAccess.Allowed ||
            selectedAccess == ProActionAccess.Trial ||
            proState.hasFeature(selectedFeature)
    val count = parseCounterInput(countText)
    val target = parseCounterInput(targetText)
    val invalidMainTarget = main && targetText.isNotBlank() && (target == null || target !in 1..MAX_TARGET_ROWS)
    val invalidStep = main && stepSize > MAX_MAIN_COUNTER_STEP_SIZE && stepSize != editing?.stepSize
    val valuesValid =
        selectedType != 0 ||
            (
                count != null && count >= 0 && (targetText.isBlank() || (target != null && target > 0)) &&
                    (selectedUnit != MainCounterLabelType.CUSTOM || custom.isNotBlank())
            )
    val canSave =
        (if (main) stepSize > 0 else isAddCounterFormValid(formParams)) &&
            // Lukittu tallennus avaa Pro-kehotteen, joka säilyttää luonnoksen.
            (editing != null || canUseSelectedType || selectedAccess == ProActionAccess.Locked) &&
            valuesValid && !invalidStep && !invalidMainTarget
    val title =
        when {
            main -> R.string.edit_main_counter
            editing != null -> R.string.edit_count_up
            else -> R.string.add_counter
        }

    // Sama lomakesheet kuin muissa lisäyslomakkeissa: dialogissa tyyppivalinta kellui ilman taustaa.
    FormSheet(
        title = stringResource(title),
        confirm =
            FormSheetConfirm(
                text = stringResource(R.string.save),
                enabled = canSave,
                onClick = {
                    val draft = createProjectCounterDraft(formParams, selectedType)
                    onSave(
                        if (selectedType == 0) {
                            draft.copy(
                                count = checkNotNull(count),
                                target = target,
                                unitType = selectedUnit,
                                customUnit = custom.takeIf { selectedUnit == MainCounterLabelType.CUSTOM },
                            )
                        } else {
                            draft
                        },
                    )
                },
            ),
        onDismiss = onDismiss,
    ) {
        notice?.let { FormNotice(it) }
        AddCounterDialogContent(
            editing = editing != null,
            main = main,
            invalidStep = invalidStep,
            valueFields = {
                CounterUnitField(selectedUnit, { unit = it }, custom, { custom = it })
                val fields: @Composable (Modifier) -> Unit = { modifier ->
                    NumberInputField(
                        value = countText,
                        onValueChange = { countText = it },
                        label =
                            stringResource(
                                if (editing ==
                                    null
                                ) {
                                    R.string.counter_start_value
                                } else {
                                    R.string.counter_current_value
                                },
                            ),
                        errorMessage =
                            if (countText.trimStart().startsWith(
                                    '-',
                                )
                            ) {
                                stringResource(R.string.yarn_usage_nonnegative)
                            } else {
                                null
                            },
                        modifier = modifier,
                    )
                    NumberInputField(
                        value = targetText,
                        onValueChange = { targetText = it },
                        label = stringResource(R.string.counter_optional_target),
                        errorMessage =
                            if (invalidMainTarget) {
                                stringResource(
                                    R.string.project_target_error,
                                    formatIntegerForDisplay(MAX_TARGET_ROWS.toLong(), rememberCurrentLocale()),
                                )
                            } else {
                                null
                            },
                        options = NumberInputOptions(allowZero = false),
                        modifier = modifier,
                    )
                }
                if (LocalDensity.current.fontScale >= FontScaleThresholds.COMPACT) {
                    fields(Modifier.fillMaxWidth())
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { fields(Modifier.weight(1f)) }
                }
            },
            state =
                AddCounterDialogContentState(
                    name = name,
                    selectedType = selectedType,
                    isRepeating = isRepeating,
                    repeatAtText = repeatAtText,
                    isShaping = isShaping,
                    startingStitchesText = startingStitchesText,
                    stitchChangeText = stitchChangeText,
                    shapeEveryNText = shapeEveryNText,
                    isRepeatSection = isRepeatSection,
                    repeatStartRowText = repeatStartRowText,
                    repeatEndRowText = repeatEndRowText,
                    totalRepeatsText = totalRepeatsText,
                    stepSizeText = stepSizeText,
                    linkedToMainCounter = linkedToMainCounter && canLinkToMainCounter,
                    proState = proState,
                    proAccessReady = proAccessReady,
                ),
            actions =
                AddCounterDialogContentActions(
                    onNameChange = { if (it.length <= ProjectCounterLogic.MAX_NAME_LENGTH) name = it },
                    onProRequired = onProRequired,
                    onTypeChange = { selectedType = it },
                    onRepeatAtChange = { repeatAtText = it },
                    onStartingStitchesChange = { startingStitchesText = it },
                    onStitchChangeChange = { stitchChangeText = it },
                    onShapeEveryNChange = { shapeEveryNText = it },
                    onRepeatStartRowChange = { repeatStartRowText = it },
                    onRepeatEndRowChange = { repeatEndRowText = it },
                    onTotalRepeatsChange = { totalRepeatsText = it },
                    onStepSizeChange = { stepSizeText = it },
                    onLinkedToMainCounterChange = { linkedToMainCounter = it && canLinkToMainCounter },
                ),
        )
    }
}

/** Tuo ilmoituksen näkyviin, vaikka lomake olisi vieritetty tallennuspainikkeen luo. */
@Composable
private fun FormNotice(message: String) {
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(message) { requester.bringIntoView() }
    StatusMessage(message, Modifier.bringIntoViewRequester(requester))
}

internal fun parseCounterInput(
    text: String,
    allowNegative: Boolean = false,
): Int? =
    MeasurementNumberParser
        .parse(
            text = text,
            locale = Locale.ROOT,
            integer = true,
            allowZero = true,
            allowNegative = allowNegative,
        ).value
        ?.toInt()

private fun createProjectCounterDraft(
    params: AddCounterFormParams,
    selectedType: Int,
): ProjectCounterDraft =
    ProjectCounterDraft(
        name = params.name.trim(),
        repeatAt = if (params.isRepeating) params.repeatAt else null,
        stepSize = params.stepSize,
        counterType = counterTypeForDraft(selectedType, params.isRepeatSection),
        startingStitches = if (params.isShaping) params.startingStitches else null,
        stitchChange = if (params.isShaping) params.stitchChange else null,
        shapeEveryN = if (params.isShaping) params.shapeEveryN else null,
        repeatStartRow = if (params.isRepeatSection) params.repeatStartRow else null,
        repeatEndRow = if (params.isRepeatSection) params.repeatEndRow else null,
        totalRepeats = if (params.isRepeatSection) params.totalRepeats else null,
        currentRepeat = if (params.isRepeatSection) 1 else null,
        linkedToMainCounter = params.linkedToMainCounter && !params.isRepeatSection,
    )

// Data-luokka lomakkeen validointiparametrien ryhmittelyyn (S107)
data class AddCounterFormParams(
    val name: String,
    val stepSize: Int,
    val isRepeating: Boolean,
    val repeatAt: Int?,
    val isShaping: Boolean,
    val startingStitches: Int?,
    val stitchChange: Int?,
    val shapeEveryN: Int?,
    val isRepeatSection: Boolean,
    val repeatStartRow: Int?,
    val repeatEndRow: Int?,
    val totalRepeats: Int?,
    val linkedToMainCounter: Boolean = false,
)

private fun isAddCounterFormValid(params: AddCounterFormParams): Boolean =
    params.name.isNotBlank() &&
        params.stepSize > 0 &&
        (!params.isRepeating || (params.repeatAt != null && params.repeatAt > 0)) &&
        (
            !params.isShaping ||
                (
                    params.startingStitches != null &&
                        params.stitchChange != null &&
                        params.shapeEveryN != null &&
                        params.shapeEveryN > 0
                )
        ) &&
        (!params.isRepeatSection || hasValidRepeatSection(params))

private fun hasValidRepeatSection(params: AddCounterFormParams): Boolean {
    val startRow = params.repeatStartRow ?: return false
    val endRow = params.repeatEndRow ?: return false
    val repeats = params.totalRepeats ?: return false
    return startRow > 0 && startRow <= endRow && repeats > 0
}

private fun counterTypeFromIndex(index: Int): ProjectCounterType =
    when (index) {
        1 -> ProjectCounterType.REPEATING
        2 -> ProjectCounterType.SHAPING
        3 -> ProjectCounterType.REPEAT_SECTION
        else -> ProjectCounterType.COUNT_UP
    }

internal fun counterTypeForDraft(
    selectedType: Int,
    isRepeatSection: Boolean,
): ProjectCounterType =
    when {
        selectedType == 3 && isRepeatSection -> ProjectCounterType.REPEAT_SECTION
        selectedType == 3 -> ProjectCounterType.COUNT_UP
        else -> counterTypeFromIndex(selectedType)
    }

// Data-luokka AddCounterDialogContent-parametrien ryhmittelyyn (S107)
data class AddCounterDialogContentState(
    val name: String,
    val selectedType: Int,
    val isRepeating: Boolean,
    val repeatAtText: String,
    val isShaping: Boolean,
    val startingStitchesText: String,
    val stitchChangeText: String,
    val shapeEveryNText: String,
    val isRepeatSection: Boolean,
    val repeatStartRowText: String,
    val repeatEndRowText: String,
    val totalRepeatsText: String,
    val stepSizeText: String,
    val linkedToMainCounter: Boolean,
    val proState: ProState,
    val proAccessReady: Boolean,
)

data class AddCounterDialogContentActions(
    val onNameChange: (String) -> Unit,
    val onTypeChange: (Int) -> Unit,
    val onProRequired: () -> Unit,
    val onRepeatAtChange: (String) -> Unit,
    val onStartingStitchesChange: (String) -> Unit,
    val onStitchChangeChange: (String) -> Unit,
    val onShapeEveryNChange: (String) -> Unit,
    val onRepeatStartRowChange: (String) -> Unit,
    val onRepeatEndRowChange: (String) -> Unit,
    val onTotalRepeatsChange: (String) -> Unit,
    val onStepSizeChange: (String) -> Unit,
    val onLinkedToMainCounterChange: (Boolean) -> Unit,
)

@Composable
private fun AddCounterDialogContent(
    state: AddCounterDialogContentState,
    actions: AddCounterDialogContentActions,
    editing: Boolean,
    main: Boolean,
    invalidStep: Boolean,
    valueFields: @Composable () -> Unit,
) {
    val counterAccess = proActionAccess(state.proState, state.proAccessReady, ProFeature.MULTIPLE_COUNTERS)
    val shapingAccess = proActionAccess(state.proState, state.proAccessReady, ProFeature.SHAPING_COUNTER)
    val repeatAccess = proActionAccess(state.proState, state.proAccessReady, ProFeature.REPEAT_SECTION)
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LabeledTextField(
            value = state.name,
            onValueChange = actions.onNameChange,
            label = stringResource(R.string.counter_name),
            placeholder = stringResource(R.string.counter_name_hint),
        )
        if (!editing) {
            SegmentedToggle(
                options =
                    buildList {
                        add(stringResource(R.string.count_up))
                        add(stringResource(R.string.repeating))
                        add(stringResource(R.string.shaping))
                        add(stringResource(R.string.repeat_section))
                    },
                selectedIndex = state.selectedType,
                onSelect = { index ->
                    val access =
                        when (index) {
                            2 -> shapingAccess
                            3 -> repeatAccess
                            else -> ProActionAccess.Allowed
                        }
                    val alreadyAllowed =
                        when (index) {
                            2 -> state.proState.hasFeature(ProFeature.SHAPING_COUNTER)
                            3 -> state.proState.hasFeature(ProFeature.REPEAT_SECTION)
                            else -> true
                        }
                    if (access != ProActionAccess.Unknown || alreadyAllowed) {
                        actions.onTypeChange(index)
                        if (access == ProActionAccess.Locked) actions.onProRequired()
                    }
                },
                optionTrailingContent = { index ->
                    when (index) {
                        2 -> ProMarker(shapingAccess, filled = true)
                        3 -> ProMarker(repeatAccess, filled = true)
                        else -> ProMarker(counterAccess, filled = true)
                    }
                },
            )
        }
        if (state.selectedType == 0) valueFields()
        if (state.isRepeating) {
            NumberInputField(
                value = state.repeatAtText,
                onValueChange = actions.onRepeatAtChange,
                label = stringResource(R.string.repeat_every),
            )
        }
        if (state.isShaping) {
            ShapingFields(
                startingStitchesText = state.startingStitchesText,
                onStartingStitchesChange = actions.onStartingStitchesChange,
                stitchChangeText = state.stitchChangeText,
                onStitchChangeChange = actions.onStitchChangeChange,
                shapeEveryNText = state.shapeEveryNText,
                onShapeEveryNChange = actions.onShapeEveryNChange,
            )
        }
        if (state.isRepeatSection) {
            RepeatSectionFields(
                repeatStartRowText = state.repeatStartRowText,
                onRepeatStartRowChange = actions.onRepeatStartRowChange,
                repeatEndRowText = state.repeatEndRowText,
                onRepeatEndRowChange = actions.onRepeatEndRowChange,
                totalRepeatsText = state.totalRepeatsText,
                onTotalRepeatsChange = actions.onTotalRepeatsChange,
            )
        } else {
            NumberInputField(
                value = state.stepSizeText,
                onValueChange = actions.onStepSizeChange,
                label = stringResource(R.string.step_size),
                options = NumberInputOptions(isLast = true, allowZero = false),
                errorMessage =
                    if (invalidStep) {
                        stringResource(
                            R.string.counter_step_invalid,
                            MAX_MAIN_COUNTER_STEP_SIZE,
                        )
                    } else {
                        null
                    },
            )
        }
        if (!main) {
            LinkedCounterSetting(
                checked = state.linkedToMainCounter,
                enabled = !state.isRepeatSection,
                onCheckedChange = actions.onLinkedToMainCounterChange,
            )
        }
    }
}

@Composable
private fun CounterUnitField(
    unit: MainCounterLabelType?,
    onSelect: (MainCounterLabelType) -> Unit,
    custom: String,
    onCustomChange: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.counter_counting_unit), style = MaterialTheme.typography.titleMedium)
        Box {
            Surface(
                onClick = { expanded = true },
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.knitToolsColors.inputFieldContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        unit?.let { mainCounterLabelText(it, null) } ?: stringResource(R.string.counter_no_unit),
                        Modifier.weight(1f),
                    )
                    Icon(Icons.Default.ArrowDropDown, stringResource(R.string.counter_counting_unit))
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                MainCounterLabelType.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(mainCounterLabelText(option, null)) },
                        onClick = {
                            onSelect(option)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
    if (unit == MainCounterLabelType.CUSTOM) {
        LabeledTextField(
            value = custom,
            onValueChange = { if (it.length <= MAIN_COUNTER_CUSTOM_LABEL_MAX_LENGTH) onCustomChange(it) },
            label = stringResource(R.string.main_counter_custom_label),
            errorMessage = if (custom.isBlank()) stringResource(R.string.main_counter_custom_label_error) else null,
        )
    }
}

@Composable
private fun LinkedCounterSetting(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.linked_counter),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color =
                    if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
                    },
            )
            Text(
                text = stringResource(R.string.linked_counter_description),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_CONTENT_ALPHA)
                    },
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}

@Composable
private fun ShapingFields(
    startingStitchesText: String,
    onStartingStitchesChange: (String) -> Unit,
    stitchChangeText: String,
    onStitchChangeChange: (String) -> Unit,
    shapeEveryNText: String,
    onShapeEveryNChange: (String) -> Unit,
) {
    NumberInputField(
        value = startingStitchesText,
        onValueChange = onStartingStitchesChange,
        label = stringResource(R.string.starting_stitches),
    )
    NumberInputField(
        value = stitchChangeText,
        onValueChange = onStitchChangeChange,
        label = stringResource(R.string.stitch_change),
        options = NumberInputOptions(allowNegative = true),
    )
    NumberInputField(
        value = shapeEveryNText,
        onValueChange = onShapeEveryNChange,
        label = stringResource(R.string.shape_every_n),
    )
}

@Composable
private fun RepeatSectionFields(
    repeatStartRowText: String,
    onRepeatStartRowChange: (String) -> Unit,
    repeatEndRowText: String,
    onRepeatEndRowChange: (String) -> Unit,
    totalRepeatsText: String,
    onTotalRepeatsChange: (String) -> Unit,
) {
    NumberInputField(
        value = repeatStartRowText,
        onValueChange = onRepeatStartRowChange,
        label = stringResource(R.string.repeat_section_start_row),
    )
    NumberInputField(
        value = repeatEndRowText,
        onValueChange = onRepeatEndRowChange,
        label = stringResource(R.string.repeat_section_end_row),
    )
    NumberInputField(
        value = totalRepeatsText,
        onValueChange = onTotalRepeatsChange,
        label = stringResource(R.string.total_repeats),
        options = NumberInputOptions(isLast = true, allowZero = false),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RepeatSectionItem(
    counter: ProjectCounter,
    mainRowCount: Int,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onBlockingSurfaceChanged: (Boolean) -> Unit = {},
) {
    if (counter.repeatStartRow == null || counter.repeatEndRow == null || counter.totalRepeats == null) {
        return
    }
    val display = CounterValueFormatter.forRepeatSection(counter, mainRowCount)
    val isComplete = display is CounterValueDisplay.SectionComplete
    var showContextMenu by rememberSaveable(counter.id) { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable(counter.id) { mutableStateOf(false) }
    CounterOverlayBlocker(showContextMenu || showDeleteDialog, onBlockingSurfaceChanged)

    if (showDeleteDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_counter_title),
            message = stringResource(R.string.delete_counter_message, counter.name),
            confirmText = stringResource(R.string.delete_counter),
            isDestructive = true,
            onConfirm = {
                showDeleteDialog = false
                onDelete()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = CounterDimens.ExtraCounterCardMinHeight)
                .clip(RoundedCornerShape(CounterDimens.ExtraCounterCardCornerRadius))
                .combinedClickable(
                    onClick = { showContextMenu = true },
                    onLongClick = { showContextMenu = true },
                ).background(MaterialTheme.knitToolsColors.cardContainer)
                .padding(
                    horizontal = CounterDimens.ExtraCounterCardHorizontalPadding,
                    vertical = CounterDimens.ExtraCounterCardVerticalPadding,
                ),
        verticalArrangement = Arrangement.spacedBy(CounterDimens.ExtraCounterContentSpacing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = counter.name,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isComplete) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            CounterOverflowMenu(
                counterName = counter.name,
                expanded = showContextMenu,
                onExpandedChange = { showContextMenu = it },
                onRename = null,
                onReset = null,
                onDelete = { showDeleteDialog = true },
            )
        }
        Text(
            text = display.asText(),
            style = MaterialTheme.typography.labelMedium,
            color =
                if (isComplete) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.secondary
                },
        )
        LinearProgressIndicator(
            progress = { RepeatSectionLogic.progress(counter, mainRowCount) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = CounterDimens.RepeatSectionProgressHeight),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}
