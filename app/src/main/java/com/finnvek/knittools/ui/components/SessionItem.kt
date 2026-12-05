package com.finnvek.knittools.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.DurationDisplayFormatter
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.text.SimpleDateFormat
import java.util.Date

@Composable
fun SessionItem(
    startedAt: Long,
    durationMinutes: Int,
    startRow: Int,
    endRow: Int,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    zoneId: String? = null,
    counterUnit: MainCounterLabelSlot? = null,
) {
    val dateFormat = rememberLocaleDateFormat("MMMd", includeTime = true, eventZoneId = zoneId)

    val start =
        counterUnit?.let { mainCounterCountText(MainCounterCountSlot(startRow, it.labelType, it.customLabel)) }
            ?: stringResource(R.string.session_reading_number, startRow)
    // Hiusviivarivi kuten projektinäkymän osiot. Poisto on rivin valikossa: punainen roskakori
    // jokaisella rivillä oli helppo osua vahingossa ja korosti peruuttamatonta toimintoa.
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = ComponentDimens.StandardSpacing),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatSessionDate(startedAt, dateFormat),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    // A single row number is enough when the counter did not change.
                    text =
                        if (endRow != startRow) {
                            stringResource(
                                R.string.counter_history_transition,
                                start,
                                stringResource(R.string.session_reading_number, endRow),
                            )
                        } else {
                            start
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.knitToolsColors.onSurfaceMuted,
                )
            }
            Text(
                text = formatDuration(durationMinutes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            onDelete?.let {
                RowOverflowMenu(
                    listOf(RowMenuAction(stringResource(R.string.delete), isDestructive = true, onClick = it)),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun formatSessionDate(
    timestamp: Long,
    dateFormat: SimpleDateFormat,
): String = dateFormat.format(Date(timestamp))

/**
 * Sama kestomuoto kuin muualla sovelluksessa. Oma apuri näytti alle tunnin istunnot
 * muodossa "36m" ja yli tunnin muodossa "1t 5min" — kaksi eri minuuttilyhennettä
 * peräkkäisillä riveillä samassa listassa.
 */
@Composable
private fun formatDuration(minutes: Int): String = durationText(DurationDisplayFormatter.fromMinutes(minutes))
