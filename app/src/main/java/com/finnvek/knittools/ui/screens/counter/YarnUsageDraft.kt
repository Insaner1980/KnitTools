package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.domain.calculator.MeasurementNumberError
import com.finnvek.knittools.domain.calculator.MeasurementNumberFormatter
import com.finnvek.knittools.domain.calculator.MeasurementNumberParser
import com.finnvek.knittools.domain.calculator.YarnUsageCalculator
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageSource
import com.finnvek.knittools.domain.model.YarnUsageUnit
import java.text.DecimalFormatSymbols
import java.util.Locale

enum class YarnUsageField { PLANNED, ALLOCATED, USED, LENGTH, WEIGHT }

data class YarnUsageInput(
    val text: String = "",
    val value: Double? = null,
    val error: MeasurementNumberError? = null,
    val incomplete: Boolean = false,
    val generated: Boolean = false,
) {
    fun fieldText(locale: Locale): String =
        if (generated && text.isNotEmpty()) {
            MeasurementNumberFormatter.format(text.toDouble(), locale, grouping = false)
        } else {
            text
        }

    fun editingText(locale: Locale): String =
        if (generated) text.replace('.', DecimalFormatSymbols.getInstance(locale).decimalSeparator) else text

    val valid: Boolean get() = text.isBlank() || (value != null && error == null && !incomplete)
}

data class YarnUsageDraft(
    val projectId: Long,
    val source: YarnUsageSource,
    val name: String,
    val usageId: Long? = null,
    val revision: Long = 0,
    val unit: YarnUsageUnit = YarnUsageUnit.METERS,
    val pendingUnit: YarnUsageUnit? = null,
    val planned: YarnUsageInput = YarnUsageInput(),
    val allocated: YarnUsageInput = YarnUsageInput(),
    val used: YarnUsageInput = YarnUsageInput(),
    val conversionEnabled: Boolean = false,
    val length: YarnUsageInput = YarnUsageInput(),
    val weight: YarnUsageInput = YarnUsageInput(),
) {
    val conversionValid: Boolean get() =
        conversionEnabled &&
            length.valid &&
            weight.valid &&
            YarnUsageCalculator.validConversion(length.value, weight.value)
    val amounts: YarnUsageAmounts get() =
        YarnUsageAmounts(
            planned.value,
            allocated.value,
            used.value,
            length.value.takeIf { conversionEnabled },
            weight.value.takeIf { conversionEnabled },
        )
    val canSave: Boolean get() =
        pendingUnit == null &&
            listOf(planned, allocated, used).all { it.valid } &&
            YarnUsageCalculator.validAmounts(amounts) &&
            (!conversionEnabled || conversionValid)
    val canSwitch: Boolean get() = listOf(planned, allocated, used).all { it.valid }
    val remaining: Double? get() =
        if (allocated.valid && used.valid) {
            YarnUsageCalculator.remaining(allocated.value, used.value)
        } else {
            null
        }

    fun input(field: YarnUsageField): YarnUsageInput =
        when (field) {
            YarnUsageField.PLANNED -> planned
            YarnUsageField.ALLOCATED -> allocated
            YarnUsageField.USED -> used
            YarnUsageField.LENGTH -> length
            YarnUsageField.WEIGHT -> weight
        }

    fun edit(
        field: YarnUsageField,
        text: String,
        locale: Locale,
    ): YarnUsageDraft {
        val current = input(field)
        if (current.generated && text == current.editingText(locale)) return this
        val ratio = field == YarnUsageField.LENGTH || field == YarnUsageField.WEIGHT
        val updated = withInput(field, parseInput(text, locale, ratio))
        if (!updated.conversionValid) return updated
        val next = if (ratio && !conversionValid) updated.retryAmounts(locale) else updated
        val pending = next.pendingUnit
        return when {
            pending != null && next.canSwitch -> next.displayIn(pending)
            ratio -> next.displayIn(next.unit).copy(pendingUnit = pending)
            else -> next
        }
    }

    private fun parseInput(
        text: String,
        locale: Locale,
        ratio: Boolean,
    ): YarnUsageInput {
        val parsed = MeasurementNumberParser.parse(text, locale, allowZero = !ratio)
        val canonical =
            parsed.value?.let { value ->
                if (ratio) value else YarnUsageCalculator.toMeters(value, unit, length.value, weight.value)
            }
        return YarnUsageInput(
            text,
            canonical,
            parsed.error ?: MeasurementNumberError.TOO_LARGE.takeIf { parsed.value != null && canonical == null },
            parsed.incomplete && text.isNotBlank(),
        )
    }

    private fun retryAmounts(locale: Locale): YarnUsageDraft {
        var next = this
        for (amount in listOf(YarnUsageField.PLANNED, YarnUsageField.ALLOCATED, YarnUsageField.USED)) {
            val previous = next.input(amount)
            if (previous.value == null && previous.error == MeasurementNumberError.TOO_LARGE) {
                next = next.edit(amount, previous.text, locale)
            }
        }
        return next
    }

    private fun withInput(
        field: YarnUsageField,
        input: YarnUsageInput,
    ): YarnUsageDraft =
        when (field) {
            YarnUsageField.PLANNED -> copy(planned = input)
            YarnUsageField.ALLOCATED -> copy(allocated = input)
            YarnUsageField.USED -> copy(used = input)
            YarnUsageField.LENGTH -> copy(length = input)
            YarnUsageField.WEIGHT -> copy(weight = input)
        }

    fun switchUnit(next: YarnUsageUnit): YarnUsageDraft {
        if (!canSwitch) return this
        if (next in listOf(YarnUsageUnit.GRAMS, YarnUsageUnit.SKEINS) && !conversionValid) {
            return copy(pendingUnit = next, conversionEnabled = true)
        }
        val displayed = displayIn(next)
        return if (pendingUnit != null && length.text.isBlank() && weight.text.isBlank()) {
            displayed.copy(conversionEnabled = false)
        } else {
            displayed
        }
    }

    fun removeConversion(): YarnUsageDraft =
        displayIn(
            if (unit == YarnUsageUnit.GRAMS || unit == YarnUsageUnit.SKEINS) YarnUsageUnit.METERS else unit,
        ).copy(conversionEnabled = false, length = YarnUsageInput(), weight = YarnUsageInput(), pendingUnit = null)

    fun displayIn(next: YarnUsageUnit): YarnUsageDraft {
        fun converted(input: YarnUsageInput): YarnUsageInput {
            if (!input.valid || input.value == null) return input
            val display =
                YarnUsageCalculator.fromMeters(input.value, next, length.value, weight.value)
                    ?: return input.copy(error = MeasurementNumberError.TOO_LARGE)
            return input.copy(text = MeasurementNumberFormatter.formatEditing(display), error = null, generated = true)
        }
        return copy(
            unit = next,
            pendingUnit = null,
            planned = converted(planned),
            allocated = converted(allocated),
            used = converted(used),
        )
    }
}
