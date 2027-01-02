package com.finnvek.knittools.ui.screens.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.BodyMeasurement
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.theme.knitToolsColors

@get:StringRes
internal val BodyMeasurement.title: Int
    get() =
        when (this) {
            BodyMeasurement.CHEST -> R.string.measure_card_chest
            BodyMeasurement.WAIST -> R.string.measure_card_waist
            BodyMeasurement.HIP -> R.string.measure_card_hip
            BodyMeasurement.SLEEVE -> R.string.measure_card_sleeve
            BodyMeasurement.HEAD -> R.string.measure_card_head
            BodyMeasurement.FOOT -> R.string.measure_card_foot
        }

@Composable
internal fun unitLabel(inches: Boolean): String =
    stringResource(if (inches) R.string.measurement_unit_inch_short else R.string.unit_cm)

@Composable
internal fun UnitsRow(
    inches: Boolean,
    onInches: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SectionLabel(stringResource(R.string.measure_card_lengths), modifier = Modifier.weight(1f))
        SegmentedToggle(
            options = listOf(stringResource(R.string.unit_cm), stringResource(R.string.measure_card_inches)),
            selectedIndex = if (inches) 1 else 0,
            onSelect = { onInches(it == 1) },
            modifier = Modifier.widthIn(max = 170.dp),
            enabled = enabled,
        )
    }
}

@Composable
private fun sizes(data: CardMeasurements): List<Pair<String, String>> =
    listOfNotNull(
        data.clothing.takeIf(String::isNotEmpty)?.let { stringResource(R.string.measure_card_clothing) to it },
        data.shoe.takeIf(String::isNotEmpty)?.let { stringResource(R.string.measure_card_shoe) to it },
    )

@Composable
private fun standardLengths(data: CardMeasurements): List<Pair<String, Double>> =
    BodyMeasurement.entries.mapNotNull { type ->
        data.lengths[type]?.let { stringResource(type.title) to it }
    }

@Composable
internal fun measurementSummary(data: CardMeasurements): List<String> {
    val sizes = sizes(data).map { (name, value) -> "$name $value" }
    if (sizes.size == 2) return sizes
    val unit = unitLabel(data.inches)
    val locale = rememberCurrentLocale()
    val measures = standardLengths(data) + data.custom.map { it.label to it.millimeters }
    val formatted =
        measures.take(2 - sizes.size).map { (label, mm) ->
            "$label ${mm.displayLength(data.inches, locale)} $unit"
        }
    return sizes + formatted
}

@Composable
internal fun MeasurementContent(
    data: CardMeasurements,
    inches: Boolean,
    onInches: (Boolean) -> Unit,
    failed: Boolean,
    onDelete: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (failed) Text(stringResource(R.string.generic_error_unknown), color = MaterialTheme.colorScheme.error)
        SizeCards(data)
        if (data.lengths.isNotEmpty() || data.custom.isNotEmpty()) {
            UnitsRow(inches, onInches)
            LengthRows(standardLengths(data), inches)
            if (data.custom.isNotEmpty()) {
                SectionLabel(stringResource(R.string.measure_card_custom))
                LengthRows(data.custom.map { it.label to it.millimeters }, inches)
            }
        }
        if (data.notes.isNotBlank()) {
            SectionLabel(stringResource(R.string.notes))
            MeasurementSurface { Text(data.notes, style = MaterialTheme.typography.bodyLarge) }
        }
        TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.End)) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SizeCards(data: CardMeasurements) {
    val sizes = sizes(data)
    if (sizes.isEmpty()) return
    SectionLabel(stringResource(R.string.measure_card_sizes))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        sizes.forEach { (label, value) ->
            MeasurementSurface(Modifier.weight(1f)) {
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun LengthRows(
    measures: List<Pair<String, Double>>,
    inches: Boolean,
) {
    if (measures.isEmpty()) return
    val unit = unitLabel(inches)
    val locale = rememberCurrentLocale()
    MeasurementSurface {
        measures.forEachIndexed { index, (label, mm) ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "${mm.displayLength(inches, locale)} $unit",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun MeasurementSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.knitToolsColors.cardContainer,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), content = content)
    }
}
