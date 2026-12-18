package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import com.finnvek.knittools.ui.layout.PhotoGridCells
import java.util.Date

@Composable
internal fun ProgressPhotoGrid(
    photos: List<ProgressPhoto>,
    gridState: LazyGridState,
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    showHint: Boolean = true,
    projectName: @Composable (ProgressPhoto) -> String? = { null },
    card: @Composable (ProgressPhoto, @Composable () -> Unit) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val spacing = 8.dp
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val available =
            with(density) {
                constraints.maxWidth - padding.calculateLeftPadding(layoutDirection).roundToPx() -
                    padding.calculateRightPadding(layoutDirection).roundToPx()
            }
        val gap = with(density) { spacing.roundToPx() }
        val widths = with(PhotoGridCells) { density.calculateCrossAxisCellSizes(available, gap) }
        LazyVerticalGrid(
            columns = PhotoGridCells,
            state = gridState,
            contentPadding = padding,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            if (showHint && photos.isNotEmpty()) {
                item(key = "progress-photo-browse-hint", span = { GridItemSpan(maxLineSpan) }) {
                    ProgressPhotoBrowseHint()
                }
            }
            itemsIndexed(photos, key = { _, photo -> photo.id }) { index, photo ->
                val first = index - index % widths.size
                val row = photos.subList(first, minOf(first + widths.size, photos.size))
                card(photo) {
                    PhotoRowDetails(row, index - first, widths, projectName)
                }
            }
        }
    }
}

// Measure just the visible row. Preserve photo keys, scrolling and independent touch targets.
@Composable
private fun PhotoRowDetails(
    row: List<ProgressPhoto>,
    column: Int,
    widths: List<Int>,
    projectName: @Composable (ProgressPhoto) -> String?,
) {
    val measurer = rememberTextMeasurer()
    val dateFormat = rememberLocaleDateFormat("MMMd")
    val title = MaterialTheme.typography.titleMedium
    val body = MaterialTheme.typography.bodyLarge
    val density = LocalDensity.current
    val inset = with(density) { 8.dp.roundToPx() * 2 }
    var maxHeight = 0
    var stack = false
    for (i in row.indices) {
        val photo = row[i]
        val width = widths[i] - inset
        val limits = Constraints(maxWidth = width.coerceAtLeast(0))
        val name = projectName(photo)
        val nameHeight = name?.let { measurer.measure(it, title, constraints = limits).size.height } ?: 0
        val captionHeight =
            photo.caption?.let { measurer.measure(it, body, maxLines = 2, constraints = limits).size.height } ?: 0
        // Square thumbnails can differ by a pixel when the available width is odd.
        maxHeight = maxOf(maxHeight, widths[i] + nameHeight + captionHeight)
        val count = progressPhotoRecordedCount(photo)
        val date = dateFormat.format(Date(photo.createdAt))
        if (count != null && !readingFits(measurer, count, date, width)) stack = true
    }
    val headerHeight = with(density) { (maxHeight - widths[column]).toDp() }
    ProgressPhotoCardDetails(row[column], projectName(row[column]), headerHeight, stack)
}
