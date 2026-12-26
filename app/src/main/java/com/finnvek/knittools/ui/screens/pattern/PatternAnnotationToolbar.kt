package com.finnvek.knittools.ui.screens.pattern

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CalloutPayload
import com.finnvek.knittools.domain.model.ChartColumnDirection
import com.finnvek.knittools.domain.model.ChartCorner
import com.finnvek.knittools.domain.model.ChartRowDirection
import com.finnvek.knittools.domain.model.ChartTrackingMode
import com.finnvek.knittools.domain.model.PatternAnnotationLimits
import com.finnvek.knittools.domain.model.TextBoxPayload
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.NumberInputField
import com.finnvek.knittools.ui.components.NumberInputOptions
import com.finnvek.knittools.ui.components.ScrollableFormDialog
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SegmentedToggleSurface
import com.finnvek.knittools.ui.components.cardContainerColor
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.layout.contentWidth
import com.finnvek.knittools.ui.theme.PatternAnnotationTokens
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.util.UUID

internal data class PatternAnnotationToolbarActions(
    val onToolSelected: (PatternAnnotationTool) -> Unit,
    val onPenArgbChange: (Int) -> Unit,
    val onHighlighterArgbChange: (Int) -> Unit,
    val onPenStrokeWidthChange: (Float) -> Unit,
    val onHighlighterStrokeWidthChange: (Float) -> Unit,
    val onPressureEnabledChange: (Boolean) -> Unit,
    val onHighlighterAxisLockChange: (PatternHighlighterAxisLock) -> Unit,
    val onMoveSelected: (Float, Float) -> Unit,
    val onResizeSelected: (Float) -> Unit,
    val onDuplicateSelected: () -> Unit,
    val onDeleteSelected: () -> Unit,
    val onBringSelectedForward: () -> Unit,
    val onSendSelectedBackward: () -> Unit,
    val onAddTextBox: (String, String) -> Unit,
    val onAddCallout: (String, String, String) -> Unit,
    val onCancelPlacement: () -> Unit,
    val onSaveCalloutEdit: (PatternAnnotationTextEdit, String, String) -> Unit,
    val onAddChartTracker: (PatternChartTrackerDraft, String) -> Unit,
    val onEditText: () -> Unit,
    val onCancelTextEdit: (PatternAnnotationTextEdit) -> Unit,
    val onSaveTextEdit: (PatternAnnotationTextEdit, String) -> Unit,
)

@Composable
@Suppress("kotlin:S3776") // Työkalurivi näyttää aktiivisen annotaatiotyökalun ehdolliset säädöt yhdessä.
internal fun PatternAnnotationToolbar(
    state: PatternAnnotationUiState,
    actions: PatternAnnotationToolbarActions,
    modifier: Modifier = Modifier,
) {
    val hapticFeedback = LocalHapticFeedback.current
    var showChartTrackerEditor by rememberSaveable(
        state.owner,
        state.editableLayerId,
        state.currentPage,
        state.editableLayerVisible,
        state.selectedAnnotationId,
        state.chartCounterOptions.map { it.type to it.extraCounterId },
    ) { mutableStateOf(false) }
    var editorDraftId by rememberSaveable(state.owner, state.editableLayerId, state.currentPage) {
        mutableStateOf(UUID.randomUUID().toString())
    }
    LaunchedEffect(state.savedDraftId, editorDraftId) {
        if (state.savedDraftId == editorDraftId) {
            showChartTrackerEditor = false
        }
    }
    val highlighter = state.activeTool == PatternAnnotationTool.HIGHLIGHTER
    val itemSpacing =
        if (highlighter) {
            PatternAnnotationTokens.HIGHLIGHTER_TOOLBAR_SPACING
        } else {
            PatternAnnotationTokens.TOOLBAR_ITEM_SPACING
        }
    val verticalPadding =
        if (highlighter) {
            PatternAnnotationTokens.HIGHLIGHTER_TOOLBAR_SPACING
        } else {
            PatternAnnotationTokens.TOOLBAR_VERTICAL_PADDING
        }
    // Tabletilla paletti rajataan lomakkeen levyiseksi: koko leveydellä paksuuden liukusäädin oli 1250 dp ja
    // painekytkin yli tuhannen dp:n päässä nimikkeestään.
    Column(
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
        modifier =
            modifier
                .fillMaxWidth()
                .wrapContentWidth(Alignment.Start)
                .contentWidth(ContentWidthPolicy.Form)
                .fillMaxWidth()
                .then(
                    if (highlighter) {
                        Modifier
                    } else {
                        Modifier
                            .heightIn(max = PatternAnnotationTokens.TOOLBAR_MAX_HEIGHT)
                            .verticalScroll(rememberScrollState())
                    },
                ).padding(
                    horizontal = PatternAnnotationTokens.TOOLBAR_HORIZONTAL_PADDING,
                    vertical = verticalPadding,
                ),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            TOOL_ITEMS.forEach { item ->
                val needsPage = item.tool == PatternAnnotationTool.TEXT || item.tool == PatternAnnotationTool.CALLOUT
                FilterChip(
                    selected = state.activeTool == item.tool,
                    border =
                        if (state.activeTool == item.tool) {
                            BorderStroke(2.dp, MaterialTheme.knitToolsColors.primaryReadable)
                        } else {
                            null
                        },
                    colors =
                        FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.knitToolsColors.cardContainer,
                            selectedContainerColor = cardContainerColor(selected = true),
                        ),
                    enabled = !needsPage || state.editableLayerVisible,
                    onClick = {
                        actions.onToolSelected(item.tool)
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    label = { Text(stringResource(item.labelRes)) },
                    modifier = Modifier.heightIn(min = PatternAnnotationTokens.TOOL_TOUCH_TARGET),
                )
            }
        }
        when (state.activeTool) {
            PatternAnnotationTool.PEN -> {
                PatternStrokeStyleControls(
                    selectedArgb = state.penArgb,
                    strokeWidth = state.penStrokeWidth,
                    pressureEnabled = state.pressureEnabled,
                    onArgbChange = actions.onPenArgbChange,
                    onStrokeWidthChange = actions.onPenStrokeWidthChange,
                    onPressureEnabledChange = actions.onPressureEnabledChange,
                )
            }

            PatternAnnotationTool.HIGHLIGHTER -> {
                PatternStrokeStyleControls(
                    swatches = PatternAnnotationTokens.HIGHLIGHTER_PALETTE_ARGB,
                    selectedArgb = state.highlighterArgb,
                    strokeWidth = state.highlighterStrokeWidth,
                    pressureEnabled = false,
                    onArgbChange = { actions.onHighlighterArgbChange(it.withHighlighterAlpha()) },
                    onStrokeWidthChange = actions.onHighlighterStrokeWidthChange,
                    onPressureEnabledChange = {},
                    showPressureToggle = false,
                )
                HighlighterAxisControls(
                    selected = state.highlighterAxisLock,
                    onSelected = actions.onHighlighterAxisLockChange,
                )
            }

            else -> {
                Unit
            }
        }
        if (state.editableLayerVisible &&
            state.selectedAnnotationSupportsChartTracker &&
            state.chartCounterOptions.isNotEmpty()
        ) {
            TextButton(onClick = {
                editorDraftId = UUID.randomUUID().toString()
                showChartTrackerEditor = true
            }) {
                Text(stringResource(R.string.pattern_annotation_link_chart))
            }
        }
        if (state.selectedAnnotationIsEditable) {
            if (state.selectedAnnotationIsText) {
                TextButton(onClick = actions.onEditText, enabled = !state.isSaving) {
                    Text(stringResource(R.string.pattern_annotation_edit_text))
                }
            }
            AnnotationSelectionControls(actions)
        }
    }
    state.placement?.let { placement ->
        key(placement.id) {
            if (state.activeTool == PatternAnnotationTool.TEXT) {
                PatternTextEditorDialog(
                    isSaving = state.isSaving,
                    writeFailed = state.writeError == PatternAnnotationWriteError.WRITE_FAILED,
                    writeFailureRes = R.string.pattern_annotation_write_failed,
                    onDismiss = actions.onCancelPlacement,
                    onConfirm = { actions.onAddTextBox(it, placement.id) },
                )
            } else if (state.activeTool == PatternAnnotationTool.CALLOUT) {
                PatternCalloutEditorDialog(
                    isSaving = state.isSaving,
                    writeFailed = state.writeError == PatternAnnotationWriteError.WRITE_FAILED,
                    onDismiss = actions.onCancelPlacement,
                    onConfirm = { title, description -> actions.onAddCallout(title, description, placement.id) },
                )
            }
        }
    }
    state.textEdit?.let { edit ->
        key(edit) {
            when (val payload = edit.annotation.payload) {
                is TextBoxPayload -> {
                    PatternTextEditorDialog(
                        initialText = payload.text,
                        titleRes = R.string.pattern_annotation_edit_text,
                        isSaving = state.isSaving,
                        writeFailed = state.writeError == PatternAnnotationWriteError.WRITE_FAILED,
                        textConflict = state.writeError == PatternAnnotationWriteError.TEXT_CONFLICT,
                        onDismiss = { actions.onCancelTextEdit(edit) },
                        onConfirm = { text -> actions.onSaveTextEdit(edit, text) },
                    )
                }

                is CalloutPayload -> {
                    PatternCalloutEditorDialog(
                        initial = payload,
                        isSaving = state.isSaving,
                        writeFailed = state.writeError == PatternAnnotationWriteError.WRITE_FAILED,
                        textConflict = state.writeError == PatternAnnotationWriteError.TEXT_CONFLICT,
                        onDismiss = { actions.onCancelTextEdit(edit) },
                        onConfirm = { title, description -> actions.onSaveCalloutEdit(edit, title, description) },
                    )
                }

                else -> {
                    Unit
                }
            }
        }
    }
    if (showChartTrackerEditor && state.chartCounterOptions.isNotEmpty()) {
        PatternChartTrackerDialog(
            counterOptions = state.chartCounterOptions,
            isSaving = state.isSaving,
            writeFailed = state.writeError == PatternAnnotationWriteError.WRITE_FAILED,
            onDismiss = { showChartTrackerEditor = false },
            onConfirm = { draft ->
                actions.onAddChartTracker(draft, editorDraftId)
            },
        )
    }
}

@Composable
private fun AnnotationSelectionControls(actions: PatternAnnotationToolbarActions) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        TextButton(onClick = { actions.onMoveSelected(-SELECTION_NUDGE, 0f) }) {
            Text(stringResource(R.string.pattern_annotation_move_left))
        }
        TextButton(onClick = { actions.onMoveSelected(SELECTION_NUDGE, 0f) }) {
            Text(stringResource(R.string.pattern_annotation_move_right))
        }
        TextButton(onClick = { actions.onMoveSelected(0f, -SELECTION_NUDGE) }) {
            Text(stringResource(R.string.pattern_annotation_move_up))
        }
        TextButton(onClick = { actions.onMoveSelected(0f, SELECTION_NUDGE) }) {
            Text(stringResource(R.string.pattern_annotation_move_down))
        }
        TextButton(onClick = { actions.onResizeSelected(SELECTION_SCALE_DOWN) }) {
            Text(stringResource(R.string.pattern_annotation_smaller))
        }
        TextButton(onClick = { actions.onResizeSelected(SELECTION_SCALE_UP) }) {
            Text(stringResource(R.string.pattern_annotation_larger))
        }
        TextButton(onClick = actions.onDuplicateSelected) {
            Text(stringResource(R.string.pattern_annotation_duplicate))
        }
        TextButton(onClick = actions.onBringSelectedForward) {
            Text(stringResource(R.string.pattern_annotation_bring_forward))
        }
        TextButton(onClick = actions.onSendSelectedBackward) {
            Text(stringResource(R.string.pattern_annotation_send_backward))
        }
        TextButton(onClick = actions.onDeleteSelected) {
            Text(stringResource(R.string.pattern_annotation_delete))
        }
    }
}

@Composable
private fun PatternTextEditorDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    initialText: String = "",
    @StringRes titleRes: Int = R.string.pattern_annotation_text_editor_title,
    isSaving: Boolean = false,
    writeFailed: Boolean = false,
    @StringRes writeFailureRes: Int = R.string.generic_error_unknown,
    textConflict: Boolean = false,
) {
    var text by rememberSaveableText(initialText)
    ScrollableFormDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(titleRes)) },
        text = {
            Column {
                LabeledTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = stringResource(R.string.pattern_annotation_text_label),
                    singleLine = false,
                    enabled = !isSaving,
                )
                if (textConflict) {
                    Text(stringResource(R.string.pattern_annotation_text_conflict))
                } else if (writeFailed) {
                    Text(stringResource(writeFailureRes))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank() && !isSaving && !textConflict) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            CancelButton(onClick = onDismiss, enabled = !isSaving)
        },
    )
}

@Composable
private fun PatternCalloutEditorDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
    isSaving: Boolean,
    writeFailed: Boolean,
    initial: CalloutPayload? = null,
    textConflict: Boolean = false,
) {
    var title by rememberSaveableText(initial?.title.orEmpty())
    var description by rememberSaveableText(initial?.description.orEmpty())
    ScrollableFormDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (initial ==
                        null
                    ) {
                        R.string.pattern_annotation_callout_editor_title
                    } else {
                        R.string.pattern_annotation_edit_text
                    },
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LabeledTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = stringResource(R.string.pattern_annotation_callout_title_label),
                    singleLine = false,
                    enabled = !isSaving,
                )
                LabeledTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.pattern_annotation_callout_description_label),
                    singleLine = false,
                    enabled = !isSaving,
                )
                if (textConflict) {
                    Text(stringResource(R.string.pattern_annotation_text_conflict))
                } else if (writeFailed) {
                    Text(stringResource(R.string.pattern_annotation_write_failed))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title, description) },
                enabled = (title.isNotBlank() || description.isNotBlank()) && !isSaving && !textConflict,
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            CancelButton(onClick = onDismiss, enabled = !isSaving)
        },
    )
}

private fun ChartTrackingMode.firstIndex(): Int =
    if (this == ChartTrackingMode.ACTIVE_ROW || this == ChartTrackingMode.ACTIVE_COLUMN) 1 else 0

private fun ChartTrackingMode.indexCount(
    rows: Int?,
    columns: Int?,
): Int {
    if (rows == null || columns == null || !PatternAnnotationLimits.isValidChartDimensions(rows, columns)) return 0
    return when (this) {
        ChartTrackingMode.ACTIVE_ROW -> rows
        ChartTrackingMode.ACTIVE_COLUMN -> columns
        else -> rows * columns
    }
}

@StringRes
private fun ChartTrackingMode.indexLabel(): Int =
    when (this) {
        ChartTrackingMode.ACTIVE_ROW -> R.string.pattern_annotation_chart_active_row
        ChartTrackingMode.ACTIVE_COLUMN -> R.string.pattern_annotation_chart_active_column
        else -> R.string.pattern_annotation_chart_grid_start
    }

@Composable
private fun PatternChartTrackerDialog(
    counterOptions: List<PatternChartCounterOption>,
    onDismiss: () -> Unit,
    onConfirm: (PatternChartTrackerDraft) -> Unit,
    isSaving: Boolean,
    writeFailed: Boolean,
) {
    var rows by rememberSaveableText(DEFAULT_CHART_DIMENSION.toString())
    var columns by rememberSaveableText(DEFAULT_CHART_DIMENSION.toString())
    var gridStartIndex by rememberSaveableText("1")
    var rowDirection by rememberSaveable { mutableStateOf(ChartRowDirection.BOTTOM_TO_TOP) }
    var columnDirection by rememberSaveable { mutableStateOf(ChartColumnDirection.LEFT_TO_RIGHT) }
    var trackingMode by rememberSaveable { mutableStateOf(ChartTrackingMode.ACTIVE_ROW) }
    var selectedCounterIndex by rememberSaveable { mutableIntStateOf(0) }
    var wrapAtEnd by rememberSaveable { mutableStateOf(false) }
    var c2cOrigin by rememberSaveable { mutableStateOf(ChartCorner.BOTTOM_LEFT) }
    val validRows = rows.toIntOrNull()?.takeIf { it in 1..PatternAnnotationLimits.MAX_CHART_DIMENSION }
    val validColumns = columns.toIntOrNull()?.takeIf { it in 1..PatternAnnotationLimits.MAX_CHART_DIMENSION }
    val first = trackingMode.firstIndex()
    val length = trackingMode.indexCount(validRows, validColumns)
    val validDimensions = length > 0
    val startLabel = stringResource(trackingMode.indexLabel())
    val indexLabel =
        if (validDimensions) {
            stringResource(R.string.pattern_chart_index_range, startLabel, first, first + length - 1)
        } else {
            startLabel
        }
    val validGridStart = gridStartIndex.toIntOrNull()?.takeIf { it in first until first + length }?.minus(first)
    val dimensionError = if (validDimensions) null else stringResource(R.string.measurement_invalid_number)
    ScrollableFormDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        pinActions = true,
        title = { Text(stringResource(R.string.pattern_annotation_chart_setup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberInputField(
                        value = rows,
                        enabled = !isSaving,
                        onValueChange = { rows = it },
                        label = stringResource(R.string.pattern_annotation_chart_rows),
                        errorMessage = dimensionError,
                        options = NumberInputOptions(preserveRawInput = true),
                        modifier = Modifier.weight(1f),
                    )
                    NumberInputField(
                        value = columns,
                        enabled = !isSaving,
                        onValueChange = { columns = it },
                        label = stringResource(R.string.pattern_annotation_chart_columns),
                        errorMessage = dimensionError,
                        options = NumberInputOptions(preserveRawInput = true),
                        modifier = Modifier.weight(1f),
                    )
                }
                ChartChoiceRow(
                    choices = ChartRowDirection.entries,
                    selected = rowDirection,
                    label = { direction ->
                        if (direction == ChartRowDirection.BOTTOM_TO_TOP) {
                            stringResource(R.string.pattern_annotation_chart_bottom_to_top)
                        } else {
                            stringResource(R.string.pattern_annotation_chart_top_to_bottom)
                        }
                    },
                    onSelected = { if (!isSaving) rowDirection = it },
                )
                ChartChoiceRow(
                    choices = ChartColumnDirection.entries,
                    selected = columnDirection,
                    label = { direction -> stringResource(direction.columnDirectionLabel()) },
                    onSelected = { if (!isSaving) columnDirection = it },
                )
                ChartChoiceRow(
                    choices = ChartTrackingMode.entries,
                    selected = trackingMode,
                    label = { mode -> stringResource(mode.trackingModeLabel()) },
                    onSelected = {
                        if (!isSaving && trackingMode != it) {
                            trackingMode = it
                            gridStartIndex = it.firstIndex().toString()
                        }
                    },
                )
                ChartChoiceRow(
                    choices = counterOptions.indices.toList(),
                    selected = selectedCounterIndex.coerceIn(counterOptions.indices),
                    label = { index -> counterOptions[index].name },
                    onSelected = { if (!isSaving) selectedCounterIndex = it },
                )
                NumberInputField(
                    value = gridStartIndex,
                    enabled = !isSaving,
                    onValueChange = { gridStartIndex = it },
                    label = indexLabel,
                    errorMessage =
                        if (validGridStart == null) {
                            stringResource(R.string.measurement_invalid_number)
                        } else {
                            null
                        },
                    options = NumberInputOptions(preserveRawInput = true),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val wrapLabel = stringResource(R.string.pattern_annotation_chart_wrap)
                    Text(wrapLabel, modifier = Modifier.weight(1f))
                    Switch(
                        checked = wrapAtEnd,
                        onCheckedChange = { wrapAtEnd = it },
                        enabled = !isSaving,
                        modifier = Modifier.semantics { contentDescription = wrapLabel },
                    )
                }
                if (trackingMode == ChartTrackingMode.C2C_DIAGONAL) {
                    ChartChoiceRow(
                        choices = ChartCorner.entries,
                        selected = c2cOrigin,
                        label = { corner -> stringResource(corner.cornerLabel()) },
                        onSelected = { if (!isSaving) c2cOrigin = it },
                    )
                }
                if (writeFailed) Text(stringResource(R.string.pattern_annotation_write_failed))
            }
        },
        confirmButton = {
            TextButton(
                enabled = validDimensions && validGridStart != null && !isSaving,
                onClick = {
                    onConfirm(
                        PatternChartTrackerDraft(
                            rows = checkNotNull(validRows),
                            columns = checkNotNull(validColumns),
                            rowDirection = rowDirection,
                            columnDirection = columnDirection,
                            trackingMode = trackingMode,
                            counter = counterOptions[selectedCounterIndex.coerceIn(counterOptions.indices)],
                            gridStartIndex = checkNotNull(validGridStart),
                            wrapAtEnd = wrapAtEnd,
                            c2cOrigin = c2cOrigin,
                        ),
                    )
                },
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { CancelButton(onClick = onDismiss, enabled = !isSaving) },
    )
}

@Composable
private fun <T> ChartChoiceRow(
    choices: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelected: (T) -> Unit,
) {
    // Valinnat ovat SegmentedToggle kuten muissakin dialogeissa, eivät FilterChip-rivejä.
    SegmentedToggle(
        surface = SegmentedToggleSurface.Dialog,
        options = choices.map { label(it) },
        selectedIndex = choices.indexOf(selected),
        onSelect = { onSelected(choices[it]) },
        // Kolme pitkää nimeä rinnakkain katkaisi sanat keskeltä kapeassa dialogissa.
        maxPillOptions = 2,
    )
}

@Composable
private fun PatternStrokeStyleControls(
    selectedArgb: Int,
    strokeWidth: Float,
    pressureEnabled: Boolean,
    onArgbChange: (Int) -> Unit,
    onStrokeWidthChange: (Float) -> Unit,
    onPressureEnabledChange: (Boolean) -> Unit,
    swatches: List<Int> = PatternAnnotationTokens.COLOR_PALETTE_ARGB,
    showPressureToggle: Boolean = true,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        swatches.forEach { argb ->
            val selected = selectedArgb.rgbOnly() == argb.rgbOnly()
            val colorDescription =
                stringResource(
                    R.string.pattern_annotation_color_option,
                    stringResource(annotationColorLabel(argb)),
                )
            Box(
                modifier =
                    Modifier
                        .size(PatternAnnotationTokens.TOOL_TOUCH_TARGET)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color =
                                if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.outline
                                },
                            shape = CircleShape,
                        ).background(Color(argb))
                        .selectable(
                            selected = selected,
                            onClick = { onArgbChange(argb) },
                            role = Role.RadioButton,
                        ).semantics { contentDescription = colorDescription },
            )
        }
    }
    val label: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.pattern_annotation_stroke_width, strokeWidth),
            style = MaterialTheme.typography.labelMedium,
        )
    }
    val slider: @Composable (Modifier) -> Unit = { modifier ->
        val sliderState =
            remember {
                SliderState(
                    value = strokeWidth,
                    trackRange = PatternAnnotationLimits.MIN_STROKE_WIDTH..PatternAnnotationLimits.MAX_STROKE_WIDTH,
                )
            }
        sliderState.value = strokeWidth
        Slider(
            modifier = modifier,
            state = sliderState,
            onValueChange = onStrokeWidthChange,
            colors =
                SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.knitToolsColors.sliderInactiveTrack,
                ),
        )
    }
    if (showPressureToggle) {
        label()
        slider(Modifier)
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(PatternAnnotationTokens.TOOLBAR_ITEM_SPACING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            label()
            slider(Modifier.weight(1f))
        }
    }
    if (showPressureToggle) {
        val pressureLabel = stringResource(R.string.pattern_annotation_pressure)
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = pressureLabel,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = pressureEnabled,
                onCheckedChange = onPressureEnabledChange,
                modifier = Modifier.semantics { contentDescription = pressureLabel },
            )
        }
    }
}

@StringRes
private fun annotationColorLabel(argb: Int): Int =
    when (argb.rgbOnly()) {
        0x001F1F1F -> R.string.pattern_annotation_color_black
        0x00D32F2F -> R.string.pattern_annotation_color_red
        0x001976D2 -> R.string.pattern_annotation_color_blue
        0x00388E3C -> R.string.pattern_annotation_color_green
        PatternAnnotationTokens.HIGHLIGHTER_DEFAULT_ARGB.rgbOnly() -> R.string.pattern_annotation_color_light_yellow
        0x00FFC107 -> R.string.pattern_annotation_color_yellow
        else -> R.string.pattern_annotation_color_custom
    }

@Composable
private fun HighlighterAxisControls(
    selected: PatternHighlighterAxisLock,
    onSelected: (PatternHighlighterAxisLock) -> Unit,
) {
    SegmentedToggle(
        options = AXIS_ITEMS.map { stringResource(it.labelRes) },
        selectedIndex = AXIS_ITEMS.indexOfFirst { it.axisLock == selected },
        onSelect = { onSelected(AXIS_ITEMS[it].axisLock) },
    )
}

private data class ToolItem(
    val tool: PatternAnnotationTool,
    val labelRes: Int,
)

private data class AxisItem(
    val axisLock: PatternHighlighterAxisLock,
    val labelRes: Int,
)

private val TOOL_ITEMS =
    listOf(
        ToolItem(PatternAnnotationTool.PEN, R.string.pattern_annotation_tool_pen),
        ToolItem(PatternAnnotationTool.HIGHLIGHTER, R.string.pattern_annotation_tool_highlighter),
        ToolItem(PatternAnnotationTool.ERASER, R.string.pattern_annotation_tool_eraser),
        ToolItem(PatternAnnotationTool.SELECT, R.string.pattern_annotation_tool_select),
        ToolItem(PatternAnnotationTool.LINE, R.string.pattern_annotation_tool_line),
        ToolItem(PatternAnnotationTool.ARROW, R.string.pattern_annotation_tool_arrow),
        ToolItem(PatternAnnotationTool.RECTANGLE, R.string.pattern_annotation_tool_rectangle),
        ToolItem(PatternAnnotationTool.ELLIPSE, R.string.pattern_annotation_tool_ellipse),
        ToolItem(PatternAnnotationTool.TEXT, R.string.pattern_annotation_tool_text),
        ToolItem(PatternAnnotationTool.CALLOUT, R.string.pattern_annotation_tool_callout),
        ToolItem(PatternAnnotationTool.CHART, R.string.pattern_annotation_tool_chart),
    )

private val AXIS_ITEMS =
    listOf(
        AxisItem(PatternHighlighterAxisLock.FREE, R.string.pattern_annotation_axis_free),
        AxisItem(PatternHighlighterAxisLock.HORIZONTAL, R.string.pattern_annotation_axis_horizontal),
        AxisItem(PatternHighlighterAxisLock.VERTICAL, R.string.pattern_annotation_axis_vertical),
        AxisItem(PatternHighlighterAxisLock.DOMINANT_AXIS, R.string.pattern_annotation_axis_auto),
    )

private fun Int.rgbOnly(): Int = this and 0x00FFFFFF

private fun Int.withHighlighterAlpha(): Int = rgbOnly() or PatternAnnotationTokens.HIGHLIGHTER_DEFAULT_ALPHA.shl(24)

private fun ChartColumnDirection.columnDirectionLabel(): Int =
    when (this) {
        ChartColumnDirection.LEFT_TO_RIGHT -> R.string.pattern_annotation_chart_left_to_right
        ChartColumnDirection.RIGHT_TO_LEFT -> R.string.pattern_annotation_chart_right_to_left
        ChartColumnDirection.ALTERNATING -> R.string.pattern_annotation_chart_alternating
    }

private fun ChartTrackingMode.trackingModeLabel(): Int =
    when (this) {
        ChartTrackingMode.ACTIVE_ROW -> R.string.pattern_annotation_chart_active_row
        ChartTrackingMode.ACTIVE_COLUMN -> R.string.pattern_annotation_chart_active_column
        ChartTrackingMode.CROSSHAIR -> R.string.pattern_annotation_chart_crosshair
        ChartTrackingMode.COMPLETED_CELLS -> R.string.pattern_annotation_chart_completed
        ChartTrackingMode.C2C_DIAGONAL -> R.string.pattern_annotation_chart_c2c
    }

private fun ChartCorner.cornerLabel(): Int =
    when (this) {
        ChartCorner.TOP_LEFT -> R.string.pattern_annotation_chart_top_left
        ChartCorner.TOP_RIGHT -> R.string.pattern_annotation_chart_top_right
        ChartCorner.BOTTOM_LEFT -> R.string.pattern_annotation_chart_bottom_left
        ChartCorner.BOTTOM_RIGHT -> R.string.pattern_annotation_chart_bottom_right
    }

private const val SELECTION_NUDGE = 0.01f
private const val SELECTION_SCALE_DOWN = 0.9f
private const val SELECTION_SCALE_UP = 1.1f
private const val DEFAULT_CHART_DIMENSION = 10
