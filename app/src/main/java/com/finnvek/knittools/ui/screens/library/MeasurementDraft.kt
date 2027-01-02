package com.finnvek.knittools.ui.screens.library

import com.finnvek.knittools.domain.calculator.MeasurementNumberFormatter
import com.finnvek.knittools.domain.calculator.MeasurementNumberParser
import com.finnvek.knittools.domain.model.BodyMeasurement
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.domain.model.CustomMeasurement
import com.finnvek.knittools.domain.model.MeasurementUnit
import kotlinx.serialization.Serializable
import java.util.Locale

internal fun Double.displayLength(
    inches: Boolean,
    locale: Locale,
): String {
    val converted = lengthUnit(inches).fromMillimeters(this)
    return MeasurementNumberFormatter.format(converted, locale, maximumFractionDigits = 2, grouping = false)
}

private fun lengthUnit(inches: Boolean) = if (inches) MeasurementUnit.INCH else MeasurementUnit.CM

@Serializable
internal data class LengthInput(
    val raw: String = "",
    val mm: Double? = null,
    val label: String = "",
) {
    val invalid get() = raw.isNotBlank() && mm == null

    fun edit(
        text: String,
        inches: Boolean,
    ): LengthInput {
        val value = MeasurementNumberParser.parse(text.replace(',', '.').replace('٫', '.'), Locale.ROOT).value
        val mm = value?.let(lengthUnit(inches)::toMillimeters)?.takeIf(CardMeasurements::validLength)
        return copy(raw = text, mm = mm)
    }

    // Only a new keystroke may replace the canonical value with one parsed from the display.
    fun display(
        inches: Boolean,
        locale: Locale,
    ) = if (mm == null) this else copy(raw = mm.displayLength(inches, locale))
}

@Serializable
internal data class MeasurementDraft(
    val original: CardMeasurements? = null,
    val name: String = original?.name.orEmpty(),
    val clothing: String = original?.clothing.orEmpty(),
    val shoe: String = original?.shoe.orEmpty(),
    val notes: String = original?.notes.orEmpty(),
    val inches: Boolean = original?.inches == true,
    val lengths: List<LengthInput> = BodyMeasurement.entries.map { LengthInput(mm = original?.lengths?.get(it)) },
    val custom: List<LengthInput> =
        original?.custom.orEmpty().map { LengthInput(mm = it.millimeters, label = it.label) },
) {
    val canChangeUnits get() = lengths.none { it.invalid } && custom.none { it.invalid }
    val complete
        get() = name.isNotBlank() && canChangeUnits && custom.all { it.label.isNotBlank() && it.mm != null }

    fun display(
        useInches: Boolean,
        locale: Locale,
    ): MeasurementDraft =
        copy(
            inches = useInches,
            lengths = lengths.map { it.display(useInches, locale) },
            custom = custom.map { it.display(useInches, locale) },
        )

    fun measurements(): CardMeasurements {
        require(complete)
        return CardMeasurements(
            name = name.trim(),
            clothing = clothing.trim(),
            shoe = shoe.trim(),
            notes = notes,
            inches = inches,
            lengths = BodyMeasurement.entries.mapNotNull { key -> lengths[key.ordinal].mm?.let { key to it } }.toMap(),
            custom = custom.map { CustomMeasurement(it.label.trim(), requireNotNull(it.mm)) },
        )
    }
}
