package com.finnvek.knittools.ui.components

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.calculator.MainCounterTargetSlot
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import kotlin.math.absoluteValue

sealed interface MainCounterTargetStatus {
    data class Remaining(
        val countSlot: MainCounterCountSlot,
    ) : MainCounterTargetStatus

    data object Reached : MainCounterTargetStatus

    data class Past(
        val countSlot: MainCounterCountSlot,
    ) : MainCounterTargetStatus
}

fun mainCounterTargetStatus(targetLine: MainCounterTargetSlot?): MainCounterTargetStatus? {
    val slot = targetLine?.takeIf { it.target > 0 } ?: return null
    val remaining = slot.target - slot.count
    val countSlot =
        MainCounterCountSlot(
            count = remaining.absoluteValue,
            labelType = slot.labelType,
            customLabel = slot.customLabel,
        )
    return when {
        remaining > 0 -> MainCounterTargetStatus.Remaining(countSlot)
        remaining == 0 -> MainCounterTargetStatus.Reached
        else -> MainCounterTargetStatus.Past(countSlot)
    }
}

fun mainCounterTargetFraction(targetLine: MainCounterTargetSlot?): Float? =
    targetLine
        ?.takeIf { it.target > 0 }
        ?.let { slot -> (slot.count.toFloat() / slot.target).coerceIn(0f, 1f) }

@Composable
fun craftTypeLabel(craftType: CraftType): String =
    when (craftType) {
        CraftType.KNITTING -> stringResource(R.string.craft_type_knitting)
        CraftType.CROCHET -> stringResource(R.string.craft_type_crochet)
    }

@Composable
fun mainCounterLabelText(
    labelType: MainCounterLabelType,
    customLabel: String?,
): String = customLabel.takeIf { labelType == MainCounterLabelType.CUSTOM } ?: stringResource(labelType.labelRes)

@Composable
internal fun mainCounterLabelText(
    labelType: MainCounterLabelType,
    customLabel: String?,
    @StringRes rows: Int,
    @StringRes rounds: Int,
    @StringRes repeats: Int,
    @StringRes custom: Int,
): String =
    when (labelType) {
        MainCounterLabelType.ROWS -> {
            stringResource(rows)
        }

        MainCounterLabelType.ROUNDS -> {
            stringResource(rounds)
        }

        MainCounterLabelType.REPEATS -> {
            stringResource(repeats)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(custom, mainCounterLabelText(labelType, customLabel))
        }
    }

/** Yksikön nimike resurssina, jotta Compose-näkymät ja Glance-widget käyttävät samaa tekstiä. */
@get:StringRes
val MainCounterLabelType.labelRes: Int
    get() =
        when (this) {
            MainCounterLabelType.ROWS -> R.string.main_counter_rows
            MainCounterLabelType.ROUNDS -> R.string.main_counter_rounds
            MainCounterLabelType.REPEATS -> R.string.main_counter_repeats
            MainCounterLabelType.CUSTOM -> R.string.main_counter_custom
        }

@Composable
fun mainCounterCountText(slot: MainCounterCountSlot): String =
    when (slot.labelType) {
        MainCounterLabelType.ROWS -> {
            stringResource(R.string.current_row_short, slot.count)
        }

        MainCounterLabelType.ROUNDS -> {
            stringResource(R.string.current_round_short, slot.count)
        }

        MainCounterLabelType.REPEATS -> {
            stringResource(R.string.current_repeat_short, slot.count)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(
                R.string.main_counter_custom_current_format,
                slot.customLabel ?: stringResource(R.string.main_counter_custom),
                slot.count,
            )
        }
    }

internal fun Resources.mainCounterDeltaText(
    label: MainCounterLabelSlot?,
    count: Long,
): String {
    if (label == null) return getString(R.string.counter_step_delta, count)
    val quantity =
        if (count in -Int.MAX_VALUE.toLong()..Int.MAX_VALUE.toLong()) {
            count.toInt().absoluteValue
        } else {
            1_000_000 + (count % 1_000_000L).toInt().absoluteValue
        }
    return when (label.labelType) {
        MainCounterLabelType.ROWS -> {
            getQuantityString(R.plurals.delta_rows, quantity, count)
        }

        MainCounterLabelType.ROUNDS -> {
            getQuantityString(R.plurals.delta_rounds, quantity, count)
        }

        MainCounterLabelType.REPEATS -> {
            getQuantityString(R.plurals.delta_repeats, quantity, count)
        }

        MainCounterLabelType.CUSTOM -> {
            getString(R.string.delta_custom, count, label.customLabel ?: getString(R.string.main_counter_custom))
        }
    }
}

@Composable
internal fun mainCounterRecoveryText(
    label: MainCounterLabelSlot?,
    count: Int,
): String =
    if (label == null) {
        stringResource(R.string.session_away_count_unknown_unit, count)
    } else {
        stringResource(R.string.session_away_count, mainCounterLabelText(label.labelType, label.customLabel), count)
    }

@Composable
fun mainCounterCountTextInline(slot: MainCounterCountSlot): String =
    when (slot.labelType) {
        MainCounterLabelType.ROWS -> stringResource(R.string.current_row_inline, slot.count)
        MainCounterLabelType.ROUNDS -> stringResource(R.string.current_round_inline, slot.count)
        MainCounterLabelType.REPEATS -> stringResource(R.string.current_repeat_inline, slot.count)
        MainCounterLabelType.CUSTOM -> mainCounterCountText(slot)
    }

@Composable
fun mainCounterTargetText(slot: MainCounterTargetSlot): String =
    when (slot.labelType) {
        MainCounterLabelType.ROWS -> {
            stringResource(R.string.counter_value_of_target_format, slot.count, slot.target)
        }

        MainCounterLabelType.ROUNDS -> {
            stringResource(R.string.counter_round_value_of_target_format, slot.count, slot.target)
        }

        MainCounterLabelType.REPEATS -> {
            stringResource(R.string.counter_repeat_value_of_target_format, slot.count, slot.target)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(
                R.string.counter_custom_value_of_target_format,
                slot.customLabel ?: stringResource(R.string.main_counter_custom),
                slot.count,
                slot.target,
            )
        }
    }

@Composable
fun mainCounterProjectCardCountText(slot: MainCounterCountSlot): String =
    when (slot.labelType) {
        MainCounterLabelType.ROWS -> {
            pluralStringResource(R.plurals.rows_format, slot.count, slot.count)
        }

        MainCounterLabelType.ROUNDS -> {
            pluralStringResource(R.plurals.rounds_format, slot.count, slot.count)
        }

        MainCounterLabelType.REPEATS -> {
            pluralStringResource(R.plurals.repeats_format, slot.count, slot.count)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(
                R.string.main_counter_custom_count_format,
                slot.count,
                slot.customLabel ?: stringResource(R.string.main_counter_custom),
            )
        }
    }

@Composable
fun mainCounterIncreaseContentDescription(
    slot: MainCounterLabelSlot,
    stepSize: Int = 1,
): String =
    if (stepSize > 1) {
        stringResource(R.string.counter_step_increase, stepSize, mainCounterLabelText(slot.labelType, slot.customLabel))
    } else {
        when (slot.labelType) {
            MainCounterLabelType.ROWS -> {
                stringResource(R.string.counter_add_row)
            }

            MainCounterLabelType.ROUNDS -> {
                stringResource(R.string.counter_add_round)
            }

            MainCounterLabelType.REPEATS -> {
                stringResource(R.string.counter_add_repeat)
            }

            MainCounterLabelType.CUSTOM -> {
                stringResource(
                    R.string.counter_add_custom,
                    slot.customLabel ?: stringResource(R.string.main_counter_custom),
                )
            }
        }
    }

@Composable
fun mainCounterDecreaseContentDescription(
    slot: MainCounterLabelSlot,
    stepSize: Int = 1,
): String =
    if (stepSize > 1) {
        stringResource(R.string.counter_step_decrease, stepSize, mainCounterLabelText(slot.labelType, slot.customLabel))
    } else {
        when (slot.labelType) {
            MainCounterLabelType.ROWS -> {
                stringResource(R.string.counter_decrease_row)
            }

            MainCounterLabelType.ROUNDS -> {
                stringResource(R.string.counter_decrease_round)
            }

            MainCounterLabelType.REPEATS -> {
                stringResource(R.string.counter_decrease_repeat)
            }

            MainCounterLabelType.CUSTOM -> {
                stringResource(
                    R.string.counter_decrease_custom,
                    slot.customLabel ?: stringResource(R.string.main_counter_custom),
                )
            }
        }
    }

@Composable
fun mainCounterStepTitle(
    labelType: MainCounterLabelType,
    customLabel: String?,
): String =
    when (labelType) {
        MainCounterLabelType.ROWS -> {
            stringResource(R.string.counter_step_rows_title)
        }

        MainCounterLabelType.ROUNDS -> {
            stringResource(R.string.counter_step_rounds_title)
        }

        MainCounterLabelType.REPEATS -> {
            stringResource(R.string.counter_step_repeats_title)
        }

        MainCounterLabelType.CUSTOM -> {
            stringResource(
                R.string.counter_step_custom_title,
                mainCounterLabelText(labelType, customLabel),
            )
        }
    }
