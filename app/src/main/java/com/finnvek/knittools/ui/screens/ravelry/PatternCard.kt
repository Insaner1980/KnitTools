package com.finnvek.knittools.ui.screens.ravelry

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.PatternAvailability
import com.finnvek.knittools.ui.components.BadgePill
import com.finnvek.knittools.ui.components.RemotePatternImage
import com.finnvek.knittools.ui.theme.TitleAccent
import com.finnvek.knittools.ui.theme.knitToolsColors

data class PatternCardState(
    val name: String,
    val designerName: String?,
    val thumbnailUrl: String?,
    val difficulty: Float?,
    val availability: PatternAvailability,
    // Libraryssa kaavan lähde (Ravelry, PDF); Ravelry-haussa lähde on itsestään selvä.
    val sourceLabel: String? = null,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PatternCard(
    state: PatternCardState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    actionContent: (@Composable () -> Unit)? = null,
    containerColor: Color = MaterialTheme.knitToolsColors.cardContainer,
) {
    val interactionModifier =
        when {
            onClick == null -> Modifier
            onLongClick == null -> Modifier.clickable(onClick = onClick)
            else -> Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
        }
    Surface(
        modifier = modifier.fillMaxWidth().then(interactionModifier),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RemotePatternImage(
                imageUrl = state.thumbnailUrl,
                modifier =
                    Modifier
                        .padding(end = 12.dp)
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
            )
            PatternDetails(
                name = state.name,
                designerName = state.designerName,
                difficulty = state.difficulty,
                availability = state.availability,
                sourceLabel = state.sourceLabel,
                modifier = Modifier.fillMaxWidth(),
            )
            PatternCardActionSlot(actionContent = actionContent)
        }
    }
}

@Composable
private fun PatternCardActionSlot(actionContent: (@Composable () -> Unit)?) {
    if (actionContent == null) return

    Box(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        actionContent()
    }
}

@Composable
private fun PatternDetails(
    name: String,
    designerName: String?,
    difficulty: Float?,
    availability: PatternAvailability,
    sourceLabel: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
        )
        designerName?.takeIf(String::isNotBlank)?.let { designer ->
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = designer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        PatternBadgeRow(difficulty = difficulty, availability = availability, sourceLabel = sourceLabel)
    }
}

@Composable
private fun PatternBadgeRow(
    difficulty: Float?,
    availability: PatternAvailability,
    sourceLabel: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        sourceLabel?.let { BadgePill(text = it) }
        if (difficulty != null) {
            Text(
                text = stringResource(R.string.difficulty_format, difficulty),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.knitToolsColors.titleAccent(TitleAccent.Teal),
            )
        }
        // Listassa vain tiedossa oleva saatavuus: "Availability unknown" jokaisella rivillä oli kohinaa.
        // Kaavan sivu näyttää tuntemattomankin, eikä tuntematonta koskaan esitetä maksullisena.
        if (availability != PatternAvailability.Unknown) {
            PatternAvailabilityBadge(availability = availability)
        }
    }
}

@Composable
internal fun PatternAvailabilityBadge(availability: PatternAvailability) {
    val colors = MaterialTheme.colorScheme
    val (containerColor, contentColor) =
        when (availability) {
            PatternAvailability.Free -> {
                MaterialTheme.knitToolsColors.actionContainer to
                    MaterialTheme.knitToolsColors.primaryReadable
            }

            PatternAvailability.Paid -> {
                colors.tertiaryContainer to colors.onTertiaryContainer
            }

            PatternAvailability.Unknown -> {
                colors.onSurfaceVariant.copy(alpha = 0.15f) to colors.onSurfaceVariant
            }
        }
    val text = stringResource(patternAvailabilityLabelRes(availability))
    Box(
        modifier =
            Modifier
                .background(
                    color = containerColor,
                    shape = RoundedCornerShape(4.dp),
                ).padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
        )
    }
}

internal fun patternAvailabilityLabelRes(availability: PatternAvailability): Int =
    when (availability) {
        PatternAvailability.Free -> R.string.free
        PatternAvailability.Paid -> R.string.paid
        PatternAvailability.Unknown -> R.string.availability_unknown
    }
