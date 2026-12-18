package com.finnvek.knittools.ui.screens.counterhistory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CounterHistoryAction
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.ProjectNameLabel
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.screens.counter.PhotoViewer
import com.finnvek.knittools.ui.screens.counter.caption
import com.finnvek.knittools.ui.screens.counter.progressPhotoRecordedCount
import com.finnvek.knittools.ui.theme.CounterDimens
import com.finnvek.knittools.ui.theme.FontScaleThresholds
import com.finnvek.knittools.ui.theme.knitToolsColors
import kotlinx.coroutines.flow.first
import java.text.NumberFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun CountRecoveryScreen(
    onBack: () -> Unit,
    onProjectMissing: () -> Unit,
    isCurrentEntry: Boolean,
) {
    val viewModel: CountRecoveryViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val format = rememberCounterHistoryFormat()
    LaunchedEffect(viewModel, format) { viewModel.setFormat(format) }
    val onMissing by rememberUpdatedState(onProjectMissing)
    val projectMissing = state == CountRecoveryUiState.ProjectMissing
    LaunchedEffect(projectMissing, isCurrentEntry) {
        if (projectMissing && isCurrentEntry) onMissing()
    }
    CountRecoveryContent(state, onBack, viewModel, format.locale)
}

@Composable
internal fun CountRecoveryButton(onClick: () -> Unit) {
    RecoveryAction(R.string.count_recovery_title, onClick) {
        Icon(
            painterResource(R.drawable.ic_count_recovery),
            contentDescription = null,
            modifier = Modifier.size(CounterDimens.CountRecoveryIcon),
        )
    }
}

@Composable
private fun RecoveryAction(
    label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: @Composable () -> Unit,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        enabled = enabled,
        border = BorderStroke(1.dp, if (enabled) accent else MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
    ) {
        icon()
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun CountRecoveryContent(
    state: CountRecoveryUiState,
    onBack: () -> Unit,
    viewModel: CountRecoveryViewModel,
    locale: Locale,
) {
    val ready = state as? CountRecoveryUiState.Ready
    val latestPhoto = ready?.latestPhoto
    val source = ready?.correctionSource
    val sourceKey = remember(source) { source?.editorKey() }
    val editorKey by viewModel.editorSource.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var previewStatus by rememberSaveable(latestPhoto?.id, latestPhoto?.photoUri) {
        mutableStateOf(PreviewStatus.Loading)
    }
    val usable = previewStatus == PreviewStatus.Ready
    val undoId = ready?.undoCorrectionId.takeIf { usable }
    var confirmUndo by remember(undoId, source) { mutableStateOf(false) }
    val list = rememberLazyListState()

    LaunchedEffect(ready, sourceKey, editorKey, busy, previewStatus) {
        val opened = editorKey ?: return@LaunchedEffect
        if (!busy && ready != null && (opened != sourceKey || previewStatus == PreviewStatus.Unavailable)) {
            viewModel.discardStaleDraft(opened)
        }
    }

    LaunchedEffect(undoId) {
        if (undoId != null && source?.latestHistoryId == undoId) {
            withFrameNanos {}
            val layout = snapshotFlow { list.layoutInfo }.first { it.totalItemsCount > 0 }
            val last = layout.totalItemsCount - 1
            val action = layout.visibleItemsInfo.firstOrNull { it.key == "undo-correction" }
            if (action == null || action.offset + action.size > layout.viewportEndOffset) {
                list.animateScrollToItem(last)
            }
        }
    }
    ToolScreenScaffold(
        contentWidthPolicy = ContentWidthPolicy.ListDetail,
        title = stringResource(R.string.count_recovery_title),
        onBack = onBack,
        wrapTitle = true,
    ) { padding ->
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(CounterDimens.WorkspaceGroupSpacing),
            verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing),
        ) {
            when (state) {
                CountRecoveryUiState.Loading -> {
                    item { CircularProgressIndicator() }
                }

                CountRecoveryUiState.ProjectMissing -> {
                    Unit
                }

                is CountRecoveryUiState.Ready -> {
                    item(key = "project") { ProjectNameLabel(state.projectName) }
                    item(key = "current") { CurrentCount(state.currentCount, state.recordedIncrease, undoId != null) }
                    item(key = "photo") {
                        LatestPhoto(state.latestPhoto, previewStatus, { previewStatus = it }, viewModel::selectPhoto)
                    }
                    if (state.latestPhoto != null) {
                        item(key = "after") { RecoverySection(R.string.count_recovery_after) }
                        if (state.days.isEmpty()) {
                            item(key = "no-events") { RecoveryBody(stringResource(R.string.count_recovery_no_events)) }
                        }
                        state.days.forEach { day ->
                            if (state.showDates) {
                                item(key = "date:${day.key}") {
                                    Text(day.date, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            items(day.rows, key = { it.event.id }) { row ->
                                RecoveryEvent(
                                    row,
                                    separator =
                                        row.event.id !=
                                            day.rows
                                                .first()
                                                .event.id,
                                )
                            }
                        }
                        if (usable) {
                            if (undoId != null && source != null) {
                                item(key = "undo-correction") {
                                    RecoveryAction(
                                        R.string.count_correction_undo,
                                        onClick = {
                                            if (source.stitchToReset > 0) {
                                                confirmUndo = true
                                            } else {
                                                viewModel.undoCorrection(source, undoId)
                                            }
                                        },
                                        enabled = !busy,
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Undo,
                                            contentDescription = null,
                                            modifier = Modifier.size(CounterDimens.CountRecoveryIcon),
                                        )
                                    }
                                }
                            } else {
                                item(key = "compare") { RecoveryQuestion(state.comparisonCraft) }
                                if (source != null) {
                                    item(key = "correct-count") {
                                        RecoveryAction(
                                            R.string.count_correction_title,
                                            onClick = { viewModel.openCorrection(source) },
                                            enabled = !busy,
                                        ) {
                                            Icon(
                                                Icons.Outlined.Edit,
                                                contentDescription = null,
                                                modifier = Modifier.size(CounterDimens.CountRecoveryIcon),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (feedback != null && editorKey == null) {
                        item(key = "correction-feedback") {
                            Text(
                                stringResource(checkNotNull(feedback).labelRes()),
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmUndo && source != null && undoId != null) {
        ConfirmationDialog(
            title = stringResource(R.string.count_correction_undo),
            message =
                stringResource(
                    R.string.count_correction_undo_stitches,
                    NumberFormat.getIntegerInstance(locale).format(source.stitchToReset),
                ),
            onDismiss = { confirmUndo = false },
            onConfirm = {
                confirmUndo = false
                viewModel.undoCorrection(source, undoId)
            },
        )
    }

    if (editorKey != null && editorKey == sourceKey && source != null && usable) {
        key(editorKey) {
            CountCorrectionSheet(
                source = source,
                locale = locale,
                busy = busy,
                feedback = feedback,
                onDismiss = viewModel::dismissCorrection,
                onSave = { viewModel.saveCorrection(source, it) },
            )
        }
    }

    if (state is CountRecoveryUiState.Ready) {
        state.openedPhoto?.let { photo ->
            key(photo.id) {
                PhotoViewer(photo = photo, onDismiss = { viewModel.selectPhoto(null) })
            }
        }
    }
}

@Composable
private fun CurrentCount(
    count: String,
    increase: String?,
    corrected: Boolean,
) {
    val style = MaterialTheme.typography.displaySmall
    val measurer = rememberTextMeasurer()
    val reading: @Composable () -> Unit = {
        Text(count, style = style, color = MaterialTheme.knitToolsColors.primaryReadable)
    }
    val label: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceSectionActionIconSpacing)) {
            Text(stringResource(R.string.count_recovery_current), style = MaterialTheme.typography.titleLarge)
            if (corrected) {
                Text(
                    stringResource(R.string.count_correction_saved),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (increase != null) {
                RecoveryBody(stringResource(R.string.count_recovery_increase, increase))
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val readingWidth =
            with(LocalDensity.current) {
                measurer
                    .measure(count, style, softWrap = false)
                    .size.width
                    .toDp()
            }
        if (maxWidth - readingWidth >= CounterDimens.CountRecoverySummarySpace) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { label() }
                reading()
            }
        } else {
            Column {
                label()
                reading()
            }
        }
    }
}

@Composable
private fun LatestPhoto(
    photo: ProgressPhoto?,
    status: PreviewStatus,
    onStatus: (PreviewStatus) -> Unit,
    onPhotoSelection: (Long?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing)) {
        RecoverySection(R.string.count_recovery_latest_photo)
        if (photo == null) {
            RecoveryBody(stringResource(R.string.count_recovery_no_photo))
        } else {
            key(photo.id, photo.photoUri) { RecoveryPhotoPreview(photo, status, onStatus, onPhotoSelection) }
        }
    }
}

private enum class PreviewStatus { Loading, Ready, Unavailable }

@Composable
private fun RecoveryPhotoPreview(
    photo: ProgressPhoto,
    status: PreviewStatus,
    onStatus: (PreviewStatus) -> Unit,
    onPhotoSelection: (Long?) -> Unit,
) {
    val imageReady = status == PreviewStatus.Ready
    val openLabel = stringResource(R.string.count_recovery_open_photo)
    val preview: @Composable (Modifier) -> Unit = { modifier ->
        Box(
            modifier
                .clip(RoundedCornerShape(CounterDimens.CountRecoveryPhotoCorners))
                .background(MaterialTheme.knitToolsColors.cardContainer)
                .then(
                    if (imageReady) {
                        Modifier
                            .clickable(role = Role.Button, onClick = { onPhotoSelection(photo.id) })
                            .semantics { contentDescription = openLabel }
                    } else {
                        Modifier
                    },
                ),
        ) {
            AsyncImage(
                model = photo.photoUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { onStatus(PreviewStatus.Ready) },
                onError = { onStatus(PreviewStatus.Unavailable) },
            )
            if (imageReady) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(CounterDimens.CountRecoveryMagnifier)
                        .background(MaterialTheme.colorScheme.scrim, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_count_recovery_zoom),
                        contentDescription = null,
                        modifier = Modifier.size(CounterDimens.CountRecoveryIcon),
                        tint = MaterialTheme.knitToolsColors.onPhotoScrim,
                    )
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val photoModifier =
            Modifier
                .width(
                    CounterDimens.CountRecoveryPhotoWidth,
                ).height(CounterDimens.CountRecoveryPhotoHeight)
        if (maxWidth < CounterDimens.CountRecoveryTwoColumnWidth ||
            LocalDensity.current.fontScale >= FontScaleThresholds.LARGE
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing)) {
                preview(photoModifier)
                RecoveryPhotoDetails(photo)
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                preview(photoModifier)
                Box(Modifier.weight(1f)) { RecoveryPhotoDetails(photo) }
            }
        }
    }
    if (imageReady) RecoveryBody(stringResource(R.string.count_recovery_photo_hint))
    if (status == PreviewStatus.Unavailable) RecoveryBody(stringResource(R.string.count_recovery_image_unavailable))
}

@Composable
private fun RecoveryPhotoDetails(photo: ProgressPhoto) {
    val dateFormat = rememberLocaleDateFormat("MMMd", includeTime = true)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        photo.caption?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        RecoveryBody(dateFormat.format(Date(photo.createdAt)))
        progressPhotoRecordedCount(photo)?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun RecoveryQuestion(craft: CraftType?) {
    val text =
        when (craft) {
            CraftType.KNITTING -> R.string.count_recovery_compare_knitting
            CraftType.CROCHET -> R.string.count_recovery_compare_crochet
            null -> R.string.count_recovery_compare
        }
    Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RecoveryBody(stringResource(text))
    }
}

@Composable
private fun RecoverySection(labelRes: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SectionLabel(stringResource(labelRes))
    }
}

@Composable
private fun RecoveryBody(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RecoveryEvent(
    row: CounterHistoryRow,
    separator: Boolean,
) {
    val action = stringResource(row.event.action.labelRes())
    val transition = stringResource(R.string.counter_history_transition, row.previousValue, row.newValue)
    val description =
        stringResource(
            R.string.counter_history_event_description,
            action,
            row.previousValue,
            row.newValue,
            row.date,
            row.time,
        )
    val transitionStyle = MaterialTheme.typography.titleMedium
    val actionStyle = MaterialTheme.typography.bodyLarge
    val measurer = rememberTextMeasurer()
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceGroupSpacing),
    ) {
        if (separator) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val timeWidth = CounterDimens.CountRecoveryTimeColumn * LocalDensity.current.fontScale
            val gap = CounterDimens.WorkspaceGroupSpacing
            val valuesWidth =
                with(LocalDensity.current) {
                    measurer
                        .measure(transition, transitionStyle)
                        .size.width
                        .toDp()
                }
            val actionWidth =
                with(LocalDensity.current) {
                    measurer
                        .measure(action, actionStyle)
                        .size.width
                        .toDp()
                }
            if (timeWidth + valuesWidth + actionWidth + gap * 2 <= maxWidth) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(timeWidth)) { RecoveryBody(row.time) }
                    Text(action, Modifier.weight(1f), style = actionStyle)
                    Text(transition, style = transitionStyle, softWrap = false)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(CounterDimens.WorkspaceSectionActionIconSpacing)) {
                    RecoveryBody(row.time)
                    Text(action, style = actionStyle)
                    Text(transition, style = transitionStyle)
                }
            }
        }
    }
}

internal fun CounterHistoryAction.labelRes(): Int =
    when (this) {
        CounterHistoryAction.INCREASE -> R.string.counter_history_increase
        CounterHistoryAction.DECREASE -> R.string.counter_history_decrease
        CounterHistoryAction.CORRECTION -> R.string.count_correction_event
        CounterHistoryAction.RESET -> R.string.counter_history_reset
        CounterHistoryAction.CHANGED -> R.string.counter_history_changed
    }
