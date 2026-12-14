package com.finnvek.knittools.ui.components

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.displayName
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import com.finnvek.knittools.ui.theme.yarnItemName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun YarnCardPickerSheet(
    savedYarnCards: List<YarnCard>,
    onSelect: (YarnCard) -> Unit,
    onDismiss: () -> Unit,
    onAddYarn: (() -> Unit)? = null,
    includeDyeLot: Boolean = false,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberExpandedModalSheetState(),
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
    ) {
        AdaptiveModalWindow()
        LazyColumn(
            modifier =
                Modifier
                    .padding(horizontal = ComponentDimens.FormSheetHorizontalPadding)
                    .padding(bottom = ComponentDimens.FormSheetBottomPadding),
            verticalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
        ) {
            item { SheetTitle(text = stringResource(R.string.select_yarn_card)) }
            if (savedYarnCards.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.no_saved_yarns),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.knitToolsColors.emptyStateText,
                    )
                }
                if (onAddYarn != null) {
                    item {
                        OverviewTextAction(
                            label = stringResource(R.string.yarn_picker_empty_action),
                            onClick = onAddYarn,
                        )
                    }
                }
            } else {
                items(savedYarnCards, key = { it.id }) { card ->
                    val fallback = stringResource(R.string.yarn_card_number_fallback, card.id)
                    SheetOptionRow(
                        title = card.displayName { fallback },
                        body = yarnColorSummary(card, LocalResources.current, includeDyeLot = includeDyeLot),
                        titleStyle = MaterialTheme.typography.yarnItemName,
                        onClick = { onSelect(card) },
                    )
                }
            }
        }
    }
}

internal fun yarnColorSummary(
    card: YarnCard,
    resources: Resources,
    includeDyeLot: Boolean = false,
): String? {
    val number =
        card.colorNumber.trim().takeIf { it.isNotEmpty() }?.let {
            resources.getString(R.string.yarn_color_number_short, it)
        }
    val color = listOfNotNull(card.colorName.trim().ifEmpty { null }, number).joinToString(" ").ifEmpty { null }
    val lot =
        card.dyeLot.trim().takeIf { includeDyeLot && it.isNotEmpty() }?.let {
            resources.getString(R.string.yarn_dye_lot_short, it)
        }
    return listOfNotNull(color, lot).joinToString(", ").ifEmpty { null }
}
