package com.finnvek.knittools.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.FontScaleThresholds
import com.finnvek.knittools.ui.theme.knitToolsColors

private val PillContainerShape = RoundedCornerShape(50)
private val PillItemShape = RoundedCornerShape(50)
private val GridContainerShape = RoundedCornerShape(16.dp)
private val GridItemShape = RoundedCornerShape(12.dp)

enum class SegmentedToggleSurface { Default, Dialog }

@Composable
fun SegmentedToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    itemTestTagPrefix: String? = null,
    surface: SegmentedToggleSurface = SegmentedToggleSurface.Default,
    pendingIndex: Int? = null,
    enabled: Boolean = true,
    // Tätä useammat vaihtoehdot näytetään kahden sarakkeen ruudukossa.
    maxPillOptions: Int = 3,
    optionTrailingContent: @Composable (Int) -> Unit = {},
) {
    val trailingItems =
        remember(options.size, optionTrailingContent) {
            List(options.size) { index -> movableContentOf { optionTrailingContent(index) } }
        }
    val expandedLabels = LocalDensity.current.fontScale >= FontScaleThresholds.LARGE
    val inDialog = surface == SegmentedToggleSurface.Dialog
    val trackColor =
        if (inDialog) MaterialTheme.knitToolsColors.segmentedTrackOnDialog else MaterialTheme.colorScheme.surfaceVariant
    val unselectedTextColor =
        if (inDialog) {
            MaterialTheme.knitToolsColors.onSegmentedTrackOnDialog
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }

    val measurer = rememberTextMeasurer()
    val regularStyle = MaterialTheme.typography.bodyLarge
    val selectedStyle = MaterialTheme.typography.titleMedium
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val trackPadding = with(LocalDensity.current) { ComponentDimens.SegmentedContainerPadding.roundToPx() }
        val textInset = with(LocalDensity.current) { ComponentDimens.SegmentedItemTextInset.roundToPx() }
        val gridGap = with(LocalDensity.current) { ComponentDimens.CompactSpacing.roundToPx() }
        val trackWidth = constraints.maxWidth - 2 * trackPadding
        val columns =
            remember(measurer, options, trackWidth, textInset, gridGap, regularStyle, selectedStyle) {
                measurer.segmentColumns(options, trackWidth, textInset, gridGap, listOf(regularStyle, selectedStyle))
            }.coerceAtMost(if (options.size > maxPillOptions) 2 else options.size)
        val isGrid = options.size > maxPillOptions || columns < options.size
        val containerShape = if (isGrid || expandedLabels) GridContainerShape else PillContainerShape
        val itemShape = if (isGrid || expandedLabels) GridItemShape else PillItemShape
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(containerShape)
                    .background(trackColor)
                    .selectableGroup()
                    .padding(ComponentDimens.SegmentedContainerPadding),
        ) {
            CompositionLocalProvider(LocalContentColor provides unselectedTextColor) {
                if (isGrid) {
                    SegmentedToggleGrid(
                        options = options,
                        columns = columns,
                        selectedIndex = selectedIndex,
                        pendingIndex = pendingIndex,
                        onSelect = onSelect,
                        itemShape = itemShape,
                        itemTestTagPrefix = itemTestTagPrefix,
                        enabled = enabled,
                        optionTrailingContent = { trailingItems[it]() },
                    )
                } else {
                    SegmentedTogglePill(
                        options = options,
                        selectedIndex = selectedIndex,
                        pendingIndex = pendingIndex,
                        onSelect = onSelect,
                        itemShape = itemShape,
                        itemTestTagPrefix = itemTestTagPrefix,
                        enabled = enabled,
                        optionTrailingContent = { trailingItems[it]() },
                    )
                }
            }
        }
    }
}

private fun TextMeasurer.segmentColumns(
    options: List<String>,
    trackWidth: Int,
    textInset: Int,
    gridGap: Int,
    styles: List<TextStyle>,
): Int {
    if (options.size <= 1) return 1
    val intrinsicWidths =
        options.map { option ->
            styles.maxOf { measure(option, it).multiParagraph.minIntrinsicWidth }
        }
    val pillLabelWidth = trackWidth / options.size - 2 * textInset
    // Keep the pill for short labels. Taller labels get the grid's flatter corners and more room.
    if (options.size <= 3 && intrinsicWidths.all { it <= pillLabelWidth }) {
        val fitsPill =
            options.all { option ->
                styles.all { style ->
                    !measure(
                        option,
                        style,
                        maxLines = 2,
                        constraints = Constraints(maxWidth = pillLabelWidth),
                    ).multiParagraph.didExceedMaxLines
                }
            }
        if (fitsPill) return options.size
    }
    val gridLabelWidth = (trackWidth - gridGap) / 2 - 2 * textInset
    val pairedWidths = intrinsicWidths.take(intrinsicWidths.size / 2 * 2)
    return if (options.size > 2 && pairedWidths.all { it <= gridLabelWidth }) 2 else 1
}

@Composable
private fun SegmentedToggleGrid(
    options: List<String>,
    columns: Int,
    selectedIndex: Int,
    pendingIndex: Int?,
    onSelect: (Int) -> Unit,
    itemShape: Shape,
    itemTestTagPrefix: String?,
    enabled: Boolean,
    optionTrailingContent: @Composable (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing)) {
        for (rowStart in options.indices step columns) {
            SegmentedToggleGridRow(
                options = options,
                rowStart = rowStart,
                rowEnd = minOf(rowStart + columns, options.size),
                selectedIndex = selectedIndex,
                pendingIndex = pendingIndex,
                onSelect = onSelect,
                itemShape = itemShape,
                itemTestTagPrefix = itemTestTagPrefix,
                enabled = enabled,
                optionTrailingContent = optionTrailingContent,
            )
        }
    }
}

@Composable
private fun SegmentedToggleGridRow(
    options: List<String>,
    rowStart: Int,
    rowEnd: Int,
    selectedIndex: Int,
    pendingIndex: Int?,
    onSelect: (Int) -> Unit,
    itemShape: Shape,
    itemTestTagPrefix: String?,
    enabled: Boolean,
    optionTrailingContent: @Composable (Int) -> Unit,
) {
    // Saman rivin vaihtoehdot ovat yhtä korkeita, vaikka toisessa on merkki nimen alla.
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing),
    ) {
        for (index in rowStart until rowEnd) {
            // CPD-OFF: Jaettu valintaelementti saa samat argumentit ruudukossa ja pillissä; rivien asettelu eroaa.
            SegmentedToggleItem(
                label = options[index],
                isSelected = index == selectedIndex,
                isPending = index == pendingIndex,
                onClick = { onSelect(index) },
                shape = itemShape,
                modifier = Modifier.weight(1f).fillMaxHeight().itemTestTag(itemTestTagPrefix, index),
                enabled = enabled,
                trailingContent = { optionTrailingContent(index) },
                stackTrailing = true,
            )
            // CPD-ON
        }
    }
}

@Composable
private fun SegmentedTogglePill(
    options: List<String>,
    selectedIndex: Int,
    pendingIndex: Int?,
    onSelect: (Int) -> Unit,
    itemShape: Shape,
    itemTestTagPrefix: String?,
    enabled: Boolean,
    optionTrailingContent: @Composable (Int) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        options.forEachIndexed { index, label ->
            SegmentedToggleItem(
                label = label,
                isSelected = index == selectedIndex,
                isPending = index == pendingIndex,
                onClick = { onSelect(index) },
                shape = itemShape,
                modifier = Modifier.weight(1f).fillMaxHeight().itemTestTag(itemTestTagPrefix, index),
                enabled = enabled,
                trailingContent = { optionTrailingContent(index) },
            )
        }
    }
}

@Composable
private fun SegmentedToggleItem(
    label: String,
    isSelected: Boolean,
    isPending: Boolean,
    onClick: () -> Unit,
    shape: Shape,
    modifier: Modifier = Modifier,
    enabled: Boolean,
    trailingContent: @Composable () -> Unit,
    // Ruudukossa merkki (esim. PRO tai TRIAL) on nimen alla: rinnalla se kavensi nimen kahdelle riville.
    stackTrailing: Boolean = false,
) {
    val primary = MaterialTheme.colorScheme.primary
    val selectionAppearance =
        when {
            isSelected -> {
                Modifier.background(primary).border(1.5.dp, MaterialTheme.colorScheme.onSurface, shape)
            }

            isPending -> {
                val description = stringResource(R.string.segmented_option_pending_state)
                Modifier.border(1.5.dp, MaterialTheme.knitToolsColors.primaryReadable, shape).semantics {
                    stateDescription = description
                }
            }

            else -> {
                Modifier
            }
        }
    val itemModifier =
        modifier
            .heightIn(min = ComponentDimens.SegmentedItemMinHeight)
            .clip(shape)
            .then(selectionAppearance)
            .selectable(
                selected = isSelected,
                enabled = enabled,
                onClick = onClick,
                role = Role.RadioButton,
            )
    val trailing = remember(trailingContent) { movableContentOf(trailingContent) }
    if (stackTrailing) {
        Column(
            modifier = itemModifier.padding(vertical = ComponentDimens.CompactSpacing),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing, Alignment.CenterVertically),
        ) {
            SegmentedToggleLabel(label, isSelected, Modifier.fillMaxWidth())
            trailing()
        }
    } else {
        Row(modifier = itemModifier, verticalAlignment = Alignment.CenterVertically) {
            SegmentedToggleLabel(label, isSelected, Modifier.weight(1f))
            trailing()
        }
    }
}

@Composable
private fun SegmentedToggleLabel(
    label: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    val labelStyle =
        if (isSelected) {
            MaterialTheme.typography.titleMedium
        } else {
            MaterialTheme.typography.bodyLarge
        }
    val textColor =
        if (isSelected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            LocalContentColor.current
        }
    BasicText(
        modifier =
            modifier.padding(
                horizontal = ComponentDimens.SegmentedItemTextInset,
                vertical = ComponentDimens.CompactSpacing,
            ),
        text = label,
        style =
            labelStyle.copy(
                textAlign = TextAlign.Center,
                color = textColor,
            ),
    )
}

// Laitetestien tunniste vaihtoehdolle: sama "_option_n"-muoto kuin aiemmissa pudotusvalikoissa.
private fun Modifier.itemTestTag(
    prefix: String?,
    index: Int,
): Modifier = if (prefix == null) this else testTag("${prefix}_option_$index")
