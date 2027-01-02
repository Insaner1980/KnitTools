package com.finnvek.knittools.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.MeasurementCard
import com.finnvek.knittools.pro.ProActionAccess
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.LabeledCounterImageButton
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.proMarkerDescription
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.ProjectListDimens
import com.finnvek.knittools.ui.theme.actionTextButtonColors
import com.finnvek.knittools.ui.theme.knitToolsColors

@Composable
internal fun MeasurementCardsRoute(
    onBack: () -> Unit,
    onSeePro: () -> Unit,
    viewModel: MeasurementCardsViewModel = hiltViewModel(),
) {
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val id by viewModel.selected.collectAsStateWithLifecycle()
    val inches by viewModel.inches.collectAsStateWithLifecycle()
    val locale = rememberCurrentLocale()
    val card = cards?.find { it.id == id }
    val draft = viewModel.draft
    val closeCard = { viewModel.open(null) }
    when {
        draft != null -> {
            MeasurementEditor(
                draft = draft,
                saving = viewModel.saving,
                failed = viewModel.failed,
                limitReached = viewModel.limitReached,
                onChange = viewModel::change,
                onSave = viewModel::save,
                onSeePro = onSeePro,
            )
        }

        cards == null -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }

        card != null -> {
            BackHandler { if (!viewModel.saving) closeCard() }
            key(card.id) {
                MeasurementDetails(
                    card = card,
                    inches = inches,
                    onInches = { viewModel.inches.value = it },
                    onBack = closeCard,
                    onEdit = { viewModel.edit(card, locale) },
                    saving = viewModel.saving,
                    failed = viewModel.failed,
                    onDelete = { viewModel.delete(card) },
                )
            }
        }

        else -> {
            val state by viewModel.proState.collectAsStateWithLifecycle()
            val ready by viewModel.accessReady.collectAsStateWithLifecycle()
            val controls by viewModel.controlsReady.collectAsStateWithLifecycle()
            val items = requireNotNull(cards)
            MeasurementList(
                cards = items,
                state = state,
                ready = ready,
                enabled = controls || items.isEmpty(),
                onBack = onBack,
                onOpen = viewModel::open,
                onAdd = {
                    if (items.isNotEmpty() && !state.hasFeature(ProFeature.UNLIMITED_MEASUREMENT_CARDS)) {
                        onSeePro()
                    } else {
                        viewModel.open(null)
                        viewModel.edit(null, locale)
                    }
                },
            )
        }
    }
}

@Composable
private fun MeasurementList(
    cards: List<MeasurementCard>,
    state: ProState,
    ready: Boolean,
    enabled: Boolean,
    onBack: () -> Unit,
    onOpen: (MeasurementCard) -> Unit,
    onAdd: () -> Unit,
) {
    val access =
        proActionAccess(
            state,
            ready || cards.isEmpty(),
            ProFeature.UNLIMITED_MEASUREMENT_CARDS,
            needsEntitlement = cards.isNotEmpty(),
        )
    ToolScreenScaffold(
        title = stringResource(R.string.measure_card_title),
        onBack = onBack,
        contentWidthPolicy = ContentWidthPolicy.ListDetail,
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.End) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(cards, key = { it.id }) { card ->
                    PersonRow(card) { onOpen(card) }
                }
                if (cards.isEmpty() || access == ProActionAccess.Locked) {
                    item {
                        Text(
                            text =
                                stringResource(
                                    if (cards.isEmpty()) R.string.measure_card_empty else R.string.measure_card_limit,
                                ),
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
            val badge = proMarkerDescription(access)
            LabeledCounterImageButton(
                imageRes = R.drawable.counter_plus_button,
                label = stringResource(R.string.measure_card_add),
                visualSize = ProjectListDimens.CreateButtonVisualSize,
                onClick = onAdd,
                modifier = Modifier.padding(vertical = 16.dp),
                enabled = enabled,
                badgeContentDescription = badge,
                badge = badge?.let { { ProMarker(access) } },
            )
        }
    }
}

@Composable
private fun PersonRow(
    card: MeasurementCard,
    onClick: () -> Unit,
) {
    val data = card.data
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.knitToolsColors.cardContainer,
        onClick = onClick,
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StitchedInitial(data.name)
            Column(Modifier.weight(1f)) {
                Text(
                    data.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                measurementSummary(data).forEach {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.knitToolsColors.onSurfaceMuted,
            )
        }
    }
}

@Composable
private fun MeasurementDetails(
    card: MeasurementCard,
    inches: Boolean,
    onInches: (Boolean) -> Unit,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    saving: Boolean,
    failed: Boolean,
    onDelete: () -> Unit,
) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    ToolScreenScaffold(
        title = card.data.name,
        onBack = { if (!saving) onBack() },
        actions = {
            TextButton(onClick = onEdit, enabled = !saving, colors = actionTextButtonColors()) {
                Icon(Icons.Default.Edit, null, modifier = Modifier.width(20.dp))
                Text(stringResource(R.string.project_overview_edit), modifier = Modifier.padding(start = 6.dp))
            }
        },
    ) {
        MeasurementContent(card.data, inches, onInches, failed) { deleting = true }
    }
    if (deleting) {
        ConfirmationDialog(
            title = stringResource(R.string.measure_card_delete),
            message = stringResource(R.string.measure_card_delete_body, card.data.name),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                deleting = false
                onDelete()
            },
            onDismiss = { deleting = false },
        )
    }
}
