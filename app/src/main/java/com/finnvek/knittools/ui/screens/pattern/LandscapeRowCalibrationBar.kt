package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.InputFieldShape
import com.finnvek.knittools.ui.components.cardTextFieldColors
import com.finnvek.knittools.ui.components.inputFieldBorder
import com.finnvek.knittools.ui.components.mainCounterLabelText
import com.finnvek.knittools.ui.theme.PatternViewerDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

internal data class RowCalibrationActions(
    val onSaveFirst: () -> Unit,
    val onSaveLast: () -> Unit,
    val onCancel: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LandscapeRowCalibrationBar(
    state: RowCalibrationState,
    countSlot: MainCounterCountSlot,
    samePosition: Boolean,
    actions: RowCalibrationActions,
    requestInputFocus: Boolean,
    onInputFocusRequested: () -> Unit,
    onEnterNumber: () -> Unit,
) {
    val recoveringPosition = state.showPositionError
    val parsedRow = state.parsedRow
    val invalidRetainedRow =
        recoveringPosition && (parsedRow == state.firstMarker?.row || (parsedRow == null && !state.enteringNumber))
    val errorRes =
        when {
            state.showInvalidRowError || invalidRetainedRow -> R.string.pattern_calibration_invalid_row
            recoveringPosition && samePosition -> countSlot.labelType.calibrationPositionErrorRes
            else -> null
        }
    val stepRes =
        if (state.isSecondStep) {
            R.string.pattern_calibration_landscape_second
        } else {
            R.string.pattern_calibration_landscape_first
        }
    val canSave = parsedRow != null && (!recoveringPosition || (!samePosition && !invalidRetainedRow))
    val buttons: @Composable RowScope.() -> Unit = {
        CancelButton(onClick = actions.onCancel)
        if (!state.enteringNumber && recoveringPosition) {
            TextButton(
                onClick = onEnterNumber,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.knitToolsColors.primaryReadable),
            ) {
                CalibrationEditIcon()
                Text(stringResource(R.string.pattern_calibration_edit_number))
            }
        }
        if (state.enteringNumber || recoveringPosition) {
            CalibrationOutlinedButton(
                labelRes = if (state.isSecondStep) R.string.save else R.string.pattern_calibration_next,
                onClick = if (state.isSecondStep) actions.onSaveLast else actions.onSaveFirst,
                enabled = canSave,
            )
        } else {
            CalibrationOutlinedButton(
                labelRes = R.string.pattern_calibration_enter_number,
                showEditIcon = true,
                onClick = onEnterNumber,
            )
        }
    }
    Surface(color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .padding(horizontal = PatternViewerDimens.CalibrationToolbarPadding),
        ) {
            val stacked = maxWidth < PatternViewerDimens.CalibrationToolbarInlineWidth
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = PatternViewerDimens.CompactTopBarHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PatternViewerDimens.CalibrationActionGap),
                ) {
                    Text(
                        text = stringResource(stepRes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier =
                            Modifier.padding(
                                end = PatternViewerDimens.CalibrationStepGap - PatternViewerDimens.CalibrationActionGap,
                            ),
                    )
                    if (state.enteringNumber) {
                        val label = state.rowLabel(countSlot)
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(PatternViewerDimens.CalibrationActionGap),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            CalibrationNumberField(
                                input = state.numberField,
                                label = label,
                                errorMessage = errorRes?.let { stringResource(it) },
                                requestInputFocus = requestInputFocus,
                                onInputFocusRequested = onInputFocusRequested,
                            )
                        }
                    } else {
                        CalibrationPositionInstruction(
                            state = state,
                            countSlot = countSlot,
                            errorRes = errorRes,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!stacked) buttons()
                }
                if (state.enteringNumber && errorRes != null) {
                    CalibrationToolbarError(errorRes)
                }
                if (stacked) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.spacedBy(PatternViewerDimens.CalibrationActionGap, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        content = buttons,
                    )
                }
            }
        }
    }
}

@Composable
private fun CalibrationOutlinedButton(
    labelRes: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    showEditIcon: Boolean = false,
) {
    val actionColor = MaterialTheme.knitToolsColors.primaryReadable
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = if (enabled) BorderStroke(1.dp, actionColor) else ButtonDefaults.outlinedButtonBorder(enabled = false),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = actionColor),
    ) {
        if (showEditIcon) CalibrationEditIcon()
        Text(stringResource(labelRes))
    }
}

@Composable
private fun CalibrationEditIcon() {
    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
}

@Composable
private fun CalibrationPositionInstruction(
    state: RowCalibrationState,
    countSlot: MainCounterCountSlot,
    errorRes: Int?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        if (errorRes != null) {
            CalibrationToolbarError(errorRes)
        }
        if (state.showPositionError && state.parsedRow != null) {
            Text(retainedCalibrationNumber(countSlot, state.rowInput), style = MaterialTheme.typography.bodyLarge)
        } else if (errorRes == null && !state.showPositionError) {
            val instructionRes =
                when (countSlot.labelType) {
                    MainCounterLabelType.ROWS -> {
                        if (state.isSecondStep) {
                            R.string.pattern_calibration_position_other_row
                        } else {
                            R.string.pattern_calibration_position_row
                        }
                    }

                    MainCounterLabelType.ROUNDS -> {
                        if (state.isSecondStep) {
                            R.string.pattern_calibration_position_other_round
                        } else {
                            R.string.pattern_calibration_position_round
                        }
                    }

                    else -> {
                        if (state.isSecondStep) {
                            R.string.pattern_calibration_position_other_point
                        } else {
                            R.string.pattern_calibration_position_point
                        }
                    }
                }
            Text(stringResource(instructionRes), style = MaterialTheme.typography.bodyLarge)
            if (!state.isSecondStep) {
                Text(
                    text = stringResource(R.string.pattern_calibration_counter_unchanged),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun retainedCalibrationNumber(
    slot: MainCounterCountSlot,
    value: String,
): String =
    when (slot.labelType) {
        MainCounterLabelType.ROWS -> {
            stringResource(R.string.pattern_calibration_retained_row, value)
        }

        MainCounterLabelType.ROUNDS -> {
            stringResource(R.string.pattern_calibration_retained_round, value)
        }

        MainCounterLabelType.REPEATS -> {
            stringResource(R.string.pattern_calibration_retained_repeat, value)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(
                R.string.pattern_calibration_retained_custom,
                mainCounterLabelText(slot.labelType, slot.customLabel),
                value,
            )
        }
    }

@Composable
private fun CalibrationToolbarError(errorRes: Int) {
    Text(
        text = stringResource(errorRes),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun CalibrationNumberField(
    input: TextFieldState,
    label: String,
    errorMessage: String?,
    requestInputFocus: Boolean,
    onInputFocusRequested: () -> Unit,
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(requestInputFocus) {
        if (requestInputFocus) {
            input.edit { selection = TextRange(0, length) }
            requester.requestFocus()
            keyboard?.show()
            onInputFocusRequested()
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val colors = cardTextFieldColors()
    val error = errorMessage != null
    val textColor =
        when {
            error -> colors.errorTextColor
            focused -> colors.focusedTextColor
            else -> colors.unfocusedTextColor
        }
    CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
        BasicTextField(
            state = input,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier =
                Modifier
                    .padding(vertical = PatternViewerDimens.CalibrationNumberInset)
                    .width(PatternViewerDimens.CalibrationNumberWidth)
                    .heightIn(min = PatternViewerDimens.CalibrationNumberMinHeight)
                    .focusRequester(requester)
                    .onFocusChanged { focused = it.isFocused }
                    .inputFieldBorder(focused, error)
                    .semantics {
                        contentDescription = label
                        errorMessage?.let { error(it) }
                    },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
            cursorBrush = SolidColor(if (error) colors.errorCursorColor else colors.cursorColor),
            interactionSource = interactionSource,
            decorator =
                TextFieldDefaults.decorator(
                    state = input,
                    enabled = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    outputTransformation = null,
                    interactionSource = interactionSource,
                    isError = error,
                    colors = colors,
                    contentPadding =
                        TextFieldDefaults.contentPaddingWithoutLabel(
                            top = PatternViewerDimens.CalibrationNumberContentPadding,
                            bottom = PatternViewerDimens.CalibrationNumberContentPadding,
                        ),
                    container = {
                        TextFieldDefaults.Container(
                            enabled = true,
                            isError = error,
                            interactionSource = interactionSource,
                            colors = colors,
                            shape = InputFieldShape,
                        )
                    },
                ),
        )
    }
}
