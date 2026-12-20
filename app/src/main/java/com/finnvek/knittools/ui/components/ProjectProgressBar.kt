package com.finnvek.knittools.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import com.finnvek.knittools.domain.calculator.formatPercentForDisplay
import com.finnvek.knittools.ui.theme.ProjectListDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

internal const val PROJECT_PROGRESS_TRACK_ALPHA = 0.1f

@Composable
internal fun ProjectProgressBarWithPercent(
    fraction: Float,
    status: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ProjectListDimens.ProgressLabelGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatPercentForDisplay(fraction.toDouble(), rememberCurrentLocale()),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            softWrap = false,
        )
        ProjectProgressBar(fraction, Modifier.weight(1f).testTag("project-progress-track"))
        status?.let {
            Text(
                text = it,
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ProjectProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = ProjectListDimens.ProgressTrackHeight,
) {
    // Pohja piirretään onSurfacen alfalla eikä taustavärillä: taustan päällä taustaväri oli näkymätön.
    val shape = RoundedCornerShape(height / 2)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = PROJECT_PROGRESS_TRACK_ALPHA)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height)
                .clip(shape)
                .background(MaterialTheme.knitToolsColors.primaryReadable),
        )
    }
}
