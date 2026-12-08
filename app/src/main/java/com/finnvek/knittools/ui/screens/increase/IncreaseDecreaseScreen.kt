package com.finnvek.knittools.ui.screens.increase

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.domain.calculator.IncreaseDecreaseCalculator
import com.finnvek.knittools.domain.calculator.MeasurementNumberParser
import com.finnvek.knittools.domain.calculator.ParsedInstruction
import com.finnvek.knittools.domain.model.IncreaseDecreaseMessage
import com.finnvek.knittools.domain.model.IncreaseDecreaseMode
import com.finnvek.knittools.domain.model.IncreaseDecreaseResult
import com.finnvek.knittools.domain.model.KnittingStyle
import com.finnvek.knittools.ui.TrackCalculatorResult
import com.finnvek.knittools.ui.components.AnimatedResultNumber
import com.finnvek.knittools.ui.components.BadgePill
import com.finnvek.knittools.ui.components.InfoTipText
import com.finnvek.knittools.ui.components.LabelWithInfo
import com.finnvek.knittools.ui.components.NumberInputField
import com.finnvek.knittools.ui.components.NumberInputOptions
import com.finnvek.knittools.ui.components.PasteInstructionButton
import com.finnvek.knittools.ui.components.ResultCard
import com.finnvek.knittools.ui.components.ResultNumberInset
import com.finnvek.knittools.ui.components.ResultPlaceholder
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.ToolInputCard
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.screens.home.HomeViewModel

@Composable
fun IncreaseDecreaseScreen(
    onBack: () -> Unit,
    onSeePro: () -> Unit = {},
    homeViewModel: HomeViewModel = hiltViewModel(),
) {
    val proState by homeViewModel.proState.collectAsStateWithLifecycle()
    val proAccessReady by homeViewModel.proAccessReady.collectAsStateWithLifecycle()
    var currentStitches by rememberSaveableText()
    var changeBy by rememberSaveableText()
    var mode by rememberSaveable { mutableStateOf(IncreaseDecreaseMode.INCREASE) }
    var style by rememberSaveable { mutableStateOf(KnittingStyle.FLAT) }
    val locale = rememberCurrentLocale()

    val modeOptions = listOf(stringResource(R.string.mode_increase), stringResource(R.string.mode_decrease))
    val styleOptions = listOf(stringResource(R.string.style_flat), stringResource(R.string.style_circular))

    val result by remember(currentStitches, changeBy, mode, style, locale) {
        derivedStateOf {
            val current =
                MeasurementNumberParser.parse(currentStitches, locale, integer = true).value?.toInt()
                    ?: return@derivedStateOf null
            val change =
                MeasurementNumberParser.parse(changeBy, locale, integer = true, allowZero = true).value?.toInt()
                    ?: return@derivedStateOf null
            IncreaseDecreaseCalculator.calculate(current, change, mode, style)
        }
    }

    TrackCalculatorResult(UsageDetail.TOOL_INCREASE_DECREASE, result?.isValid == true)

    ToolScreenScaffold(
        title = stringResource(R.string.tool_increase_decrease),
        onBack = onBack,
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PasteInstructionButton(
                proState = proState,
                proAccessReady = proAccessReady,
                onSeePro = onSeePro,
                hintText = stringResource(R.string.instruction_hint_increase),
                onResult = { parsed ->
                    applyIncDecInstruction(parsed, style)?.let { (st, ch, m) ->
                        currentStitches = st
                        changeBy = ch
                        mode = m
                        true
                    } ?: false
                },
            )

            ToolInputCard {
                SegmentedToggle(
                    options = modeOptions,
                    selectedIndex = mode.ordinal,
                    onSelect = { mode = IncreaseDecreaseMode.entries[it] },
                )
                // Info nimikkeen vieressä: valitsimen päässä se kavensi valitsinta toista kapeammaksi.
                LabelWithInfo(
                    label = stringResource(R.string.tip_flat_vs_circular_title),
                    info =
                        InfoTipText(
                            stringResource(R.string.tip_flat_vs_circular_title),
                            stringResource(R.string.tip_flat_vs_circular_desc),
                        ),
                )
                SegmentedToggle(
                    options = styleOptions,
                    selectedIndex = style.ordinal,
                    onSelect = { style = KnittingStyle.entries[it] },
                )

                NumberInputField(
                    value = currentStitches,
                    onValueChange = { currentStitches = it },
                    label = stringResource(R.string.current_stitches),
                    modifier = Modifier.fillMaxWidth(),
                    options =
                        NumberInputOptions(
                            suffix = stringResource(R.string.unit_st),
                            placeholder = EXAMPLE_CURRENT_STITCHES,
                        ),
                )
                NumberInputField(
                    value = changeBy,
                    onValueChange = { changeBy = it },
                    label = stringResource(mode.labelRes()),
                    modifier = Modifier.fillMaxWidth(),
                    options =
                        NumberInputOptions(
                            suffix = stringResource(R.string.unit_st),
                            isLast = true,
                            placeholder = EXAMPLE_CHANGE_BY,
                        ),
                )
            }

            val currentResult = result
            if (currentResult == null) {
                ResultPlaceholder(text = stringResource(mode.resultPlaceholderRes()))
            } else {
                IncreaseDecreaseResultSection(currentResult)
            }
        }
    }
}

@Composable
private fun IncreaseDecreaseResultSection(result: IncreaseDecreaseResult) {
    if (!result.isValid) {
        Text(
            text = result.message?.localizedMessage() ?: stringResource(R.string.invalid_input),
            color = MaterialTheme.colorScheme.error,
        )
    } else {
        result.message?.let {
            Text(
                text = it.localizedMessage(),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        BadgePill(
            text =
                stringResource(R.string.unit_st).let { unit ->
                    stringResource(R.string.total_stitches_format, result.totalStitches, unit)
                },
        )

        Spacer(modifier = Modifier.height(8.dp))

        PatternResultCard(title = stringResource(R.string.easy_to_remember), pattern = result.easyPattern)
        PatternResultCard(title = stringResource(R.string.balanced), pattern = result.balancedPattern)
    }
}

@Composable
private fun PatternResultCard(
    title: String,
    pattern: String,
) {
    ResultCard(title = title) {
        AnimatedResultNumber(targetValue = pattern) { value ->
            ResultNumberInset {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private fun applyIncDecInstruction(
    parsed: ParsedInstruction,
    style: KnittingStyle,
): Triple<String, String, IncreaseDecreaseMode>? {
    if (parsed !is ParsedInstruction.IncreaseDecrease) return null
    val mode = if (parsed.isIncrease) IncreaseDecreaseMode.INCREASE else IncreaseDecreaseMode.DECREASE
    if (!IncreaseDecreaseCalculator.calculate(parsed.currentStitches, parsed.changeBy, mode, style).isValid) return null
    return Triple(parsed.currentStitches.toString(), parsed.changeBy.toString(), mode)
}

private fun IncreaseDecreaseMode.labelRes(): Int =
    when (this) {
        IncreaseDecreaseMode.INCREASE -> R.string.increase_by
        IncreaseDecreaseMode.DECREASE -> R.string.decrease_by
    }

@Composable
private fun IncreaseDecreaseMessage.localizedMessage(): String =
    when (this) {
        IncreaseDecreaseMessage.CurrentStitchesMustBePositive -> {
            stringResource(R.string.increase_decrease_error_current_positive)
        }

        IncreaseDecreaseMessage.ChangeMustBePositive -> {
            stringResource(R.string.increase_decrease_error_change_positive)
        }

        is IncreaseDecreaseMessage.CannotDecreaseBy -> {
            stringResource(R.string.increase_decrease_error_cannot_decrease, changeBy, currentStitches)
        }

        is IncreaseDecreaseMessage.NotEnoughStitchesForDecrease -> {
            stringResource(R.string.increase_decrease_error_not_enough_decrease, requiredStitches, changeBy)
        }

        IncreaseDecreaseMessage.TotalStitchesOutOfRange -> {
            stringResource(R.string.increase_decrease_error_total_out_of_range)
        }

        IncreaseDecreaseMessage.NotEnoughBarsForIncrease -> {
            stringResource(R.string.increase_decrease_error_not_enough_bars)
        }
    }

private fun IncreaseDecreaseMode.resultPlaceholderRes(): Int =
    when (this) {
        IncreaseDecreaseMode.INCREASE -> R.string.increase_result_placeholder
        IncreaseDecreaseMode.DECREASE -> R.string.decrease_result_placeholder
    }

// Esimerkkiarvot tyhjiin kenttiin: tavallinen sukan tai hihan silmukkamäärä ja sen kahdeksasosa.
private const val EXAMPLE_CURRENT_STITCHES = "96"
private const val EXAMPLE_CHANGE_BY = "12"
