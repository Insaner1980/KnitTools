package com.finnvek.knittools.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

private const val NEXT_STEP_PREVIEW_LINES = 3
private const val COUNTER_PREVIEW_LINES = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NextStepPreview(
    text: String,
    inCounter: Boolean = false,
) {
    var overflows by remember(text) { mutableStateOf(false) }
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val showMore = stringResource(R.string.show_more)
    val preview =
        if (inCounter && overflows) {
            Modifier
                .heightIn(min = ComponentDimens.FormSheetActionMinHeight)
                .clickable(role = Role.Button, onClickLabel = showMore) { expanded = true }
        } else {
            Modifier
        }
    Column(modifier = preview) {
        if (inCounter) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(stringResource(R.string.next_step_title), Modifier.weight(1f))
                if (overflows) {
                    Text(
                        text = showMore,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.knitToolsColors.primaryReadable,
                    )
                }
            }
        }
        Text(
            text = text,
            modifier = if (inCounter) Modifier.padding(top = ComponentDimens.CompactSpacing) else Modifier,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = if (inCounter) COUNTER_PREVIEW_LINES else NEXT_STEP_PREVIEW_LINES,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { overflows = it.hasVisualOverflow },
        )
        if (overflows && !inCounter) {
            OverviewTextAction(
                label = showMore,
                onClick = { expanded = true },
                startAligned = true,
            )
        }
    }
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            sheetState = rememberExpandedModalSheetState(),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            FormSheetContentColumn {
                SheetTitle(text = stringResource(R.string.next_step_title))
                Text(text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
