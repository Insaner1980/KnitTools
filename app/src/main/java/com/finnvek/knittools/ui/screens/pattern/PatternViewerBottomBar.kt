package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.ui.components.ReadingLineNotice
import com.finnvek.knittools.ui.components.mainCounterCountText
import com.finnvek.knittools.ui.layout.LocalAdaptiveContentSize
import com.finnvek.knittools.ui.navigation.LocalEntryActionsBlocked
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import com.finnvek.knittools.ui.theme.PatternViewerDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

@Composable
internal fun ProjectReadingLineNotice(
    document: ProjectDocument?,
    blocked: Boolean,
    counterViewModel: CounterViewModel,
    documentSelectionVersion: Long,
) {
    val onboarding by counterViewModel.onboardingState.collectAsStateWithLifecycle(initialValue = null)
    ReadingLineNotice(
        hasMainCounter = document != null,
        following = document?.readingLineFollowCurrentRow == true,
        dismissed = onboarding?.readingLineNoticeDismissed != false,
        blocked = blocked || LocalEntryActionsBlocked.current,
        onDismiss = counterViewModel::dismissReadingLineNotice,
        onEnable = {
            document?.let {
                counterViewModel.setReadingLineFollowCurrentRow(
                    true,
                    it.id,
                    fromNotice = true,
                    documentSelectionVersion = documentSelectionVersion,
                )
            }
        },
    )
}

internal data class PatternViewerBottomBarState(
    val countSlot: MainCounterCountSlot,
    val currentPage: Int,
    val totalPages: Int,
    val countEnabled: Boolean = true,
)

internal data class PatternViewerBottomBarActions(
    val onPreviousRow: () -> Unit,
    val onNextRow: () -> Unit,
    val onPreviousPage: () -> Unit,
    val onNextPage: () -> Unit,
    val onOpenBookmarks: () -> Unit,
)

@Composable
internal fun PatternViewerBottomBar(
    state: PatternViewerBottomBarState,
    actions: PatternViewerBottomBarActions,
) {
    Surface(
        tonalElevation = 3.dp,
        color = MaterialTheme.knitToolsColors.cardContainer,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = PatternViewerDimens.BottomBarHorizontalPadding,
                        vertical =
                            PatternViewerDimens.bottomBarVerticalPadding(
                                LocalAdaptiveContentSize.current.isCompactHeight,
                                library = false,
                            ),
                    ),
        ) {
            val textMeasurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.bodyLarge
            val countLabel = mainCounterCountText(state.countSlot)
            val pageLabel =
                if (state.totalPages > 0) {
                    stringResource(R.string.pattern_page_indicator_compact, state.currentPage + 1, state.totalPages)
                } else {
                    ""
                }
            val countSample = mainCounterCountText(state.countSlot.copy(count = 99_999))
            val largestPage = maxOf(999, state.totalPages)
            val pageSample = stringResource(R.string.pattern_page_indicator_compact, largestPage, largestPage)

            fun labelWidth(label: String) = textMeasurer.measure(label, style, maxLines = 1).size.width

            val controlsWidth =
                with(LocalDensity.current) {
                    PatternViewerDimens.BottomBarButtonSize.roundToPx() * 5 +
                        PatternViewerDimens.BottomBarCountSpacing.roundToPx()
                }
            val minimumWidth =
                maxOf(labelWidth(countLabel), labelWidth(countSample)) +
                    maxOf(labelWidth(pageLabel), labelWidth(pageSample)) + controlsWidth
            if (constraints.maxWidth >= minimumWidth) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BottomBarCountControls(countLabel, state.countEnabled, actions, Modifier.weight(1f))
                    BottomBarPageControls(state = state, label = pageLabel, actions = actions)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(PatternViewerDimens.BottomBarRowSpacing)) {
                    BottomBarCountControls(countLabel, state.countEnabled, actions)
                    BottomBarPageControls(state = state, label = pageLabel, actions = actions)
                }
            }
        }
    }
}

@Composable
private fun BottomBarCountControls(
    label: String,
    enabled: Boolean,
    actions: PatternViewerBottomBarActions,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(modifier = Modifier.width(PatternViewerDimens.BottomBarCountSpacing))
        IconButton(
            onClick = actions.onPreviousRow,
            enabled = enabled,
            modifier = Modifier.size(PatternViewerDimens.BottomBarButtonSize),
        ) {
            Icon(
                imageVector = Icons.Default.Remove,
                contentDescription = stringResource(R.string.counter_decrease),
            )
        }
        IconButton(
            onClick = actions.onNextRow,
            enabled = enabled,
            modifier = Modifier.size(PatternViewerDimens.BottomBarButtonSize),
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.counter_increase),
            )
        }
    }
}

@Composable
private fun BottomBarPageControls(
    state: PatternViewerBottomBarState,
    label: String,
    actions: PatternViewerBottomBarActions,
) {
    val page = state.currentPage + 1
    val total = state.totalPages
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = actions.onPreviousPage,
            modifier = Modifier.size(PatternViewerDimens.BottomBarButtonSize),
            enabled = total > 0 && state.currentPage > 0,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.pattern_previous_page),
            )
        }
        if (total > 0) {
            val pageDescription = stringResource(R.string.pattern_page_indicator, page, total)
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier =
                    Modifier
                        .weight(1f, fill = false)
                        .clearAndSetSemantics { contentDescription = pageDescription },
            )
        }
        IconButton(
            onClick = actions.onNextPage,
            modifier = Modifier.size(PatternViewerDimens.BottomBarButtonSize),
            enabled = total > 0 && state.currentPage < total - 1,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(R.string.pattern_next_page),
            )
        }
        IconButton(
            onClick = actions.onOpenBookmarks,
            modifier = Modifier.size(PatternViewerDimens.BottomBarButtonSize),
        ) {
            Icon(
                imageVector = Icons.Outlined.BookmarkBorder,
                contentDescription = stringResource(R.string.pattern_bookmarks),
            )
        }
    }
}
