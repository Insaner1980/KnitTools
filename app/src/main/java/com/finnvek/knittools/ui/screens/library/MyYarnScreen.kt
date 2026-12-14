package com.finnvek.knittools.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.YarnCardStatus
import com.finnvek.knittools.domain.model.displayName
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.CrossStitchEmptyState
import com.finnvek.knittools.ui.components.CrossStitchGlyph
import com.finnvek.knittools.ui.components.FormSheet
import com.finnvek.knittools.ui.components.FormSheetConfirm
import com.finnvek.knittools.ui.components.LabeledCounterImageButton
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.ProPromptRequest
import com.finnvek.knittools.ui.components.ProPromptSheet
import com.finnvek.knittools.ui.components.ProPromptSource
import com.finnvek.knittools.ui.components.YarnThumbnail
import com.finnvek.knittools.ui.components.cardContainerColor
import com.finnvek.knittools.ui.components.proMarkerDescription
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.components.skeinCountText
import com.finnvek.knittools.ui.components.yarnColorSummary
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.layout.contentWidth
import com.finnvek.knittools.ui.screens.yarncard.ManualYarnCardInput
import com.finnvek.knittools.ui.screens.yarncard.parseManualYarnQuantity
import com.finnvek.knittools.ui.theme.ProjectListDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import com.finnvek.knittools.ui.theme.yarnItemName

private const val YARN_CARD_SUMMARY_SEPARATOR = ", "
private val yarnCardContentPadding = 14.dp
private val yarnCardLineSpacing = 6.dp
private val yarnCardItemSpacing = 12.dp
private val yarnCardMinInlineDetailsWidth = 144.dp

// Data-luokat MyYarnScreen-parametrien ryhmittelyyn (S107)
data class MyYarnState(
    val cards: List<YarnCard>,
    val activeProjectNames: Map<Long, String>,
    val isSelectMode: Boolean,
    val selectedYarnIds: Set<Long>,
    val canCreateYarnCard: Boolean,
    val proState: ProState,
    val proAccessReady: Boolean,
    val deleteErrorId: Long = 0L,
    val saveErrorId: Long = 0L,
    val saveSuccessId: Long = 0L,
    val isSaving: Boolean = false,
)

@Immutable
data class MyYarnActions(
    val onCardClick: (Long) -> Unit,
    val onCreateYarnCard: (ManualYarnCardInput) -> Boolean,
    val onRetryCreateYarnCard: () -> Boolean,
    val onEnterSelectMode: (Long) -> Unit,
    val onToggleSelection: (Long) -> Unit,
    val onSelectAll: (List<Long>) -> Unit,
    val onDeleteSelected: () -> Unit,
    val onExitSelectMode: () -> Unit,
    val onUpgradeToPro: () -> Unit,
    val onBack: () -> Unit,
    val deliverDeleteError: LibraryErrorDelivery,
    val deliverSaveError: LibraryErrorDelivery,
)

private enum class PendingYarnProAction {
    OpenCreation,
    RetryCreation,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("kotlin:S3776") // Näkymä kokoaa lankakortin dialogit ja sheetit yhden tilan alle.
fun MyYarnScreen(
    state: MyYarnState,
    actions: MyYarnActions,
    openAddOnEntry: Boolean = false,
) {
    val listState = rememberLazyListState()
    var showDeleteConfirmDialog by key(state.selectedYarnIds) { rememberSaveable { mutableStateOf(false) } }
    var showManualYarnSheet by rememberSaveable { mutableStateOf(false) }
    var openAddPending by rememberSaveable { mutableStateOf(openAddOnEntry) }
    var pendingProAction by rememberSaveable { mutableStateOf<PendingYarnProAction?>(null) }
    var actionAwaitingEntitlement by rememberSaveable { mutableStateOf<PendingYarnProAction?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val operationFailedMessage = stringResource(R.string.generic_error_unknown)
    var retryCreationFailed by rememberSaveable { mutableStateOf(false) }
    val requestAddYarn = {
        if (state.canCreateYarnCard) {
            showManualYarnSheet = true
        } else {
            pendingProAction = PendingYarnProAction.OpenCreation
        }
    }

    LaunchedEffect(state.proAccessReady, state.canCreateYarnCard, openAddPending) {
        if (openAddPending && (state.proAccessReady || state.canCreateYarnCard)) {
            openAddPending = false
            requestAddYarn()
        }
    }

    LibraryErrorSnackbarEffect(
        state.deleteErrorId,
        actions.deliverDeleteError,
        snackbarHostState,
        operationFailedMessage,
    )
    if (!showManualYarnSheet) {
        LibraryErrorSnackbarEffect(
            state.saveErrorId,
            actions.deliverSaveError,
            snackbarHostState,
            operationFailedMessage,
        )
    }

    LaunchedEffect(state.canCreateYarnCard, actionAwaitingEntitlement) {
        val action = actionAwaitingEntitlement ?: return@LaunchedEffect
        if (!state.canCreateYarnCard) return@LaunchedEffect
        actionAwaitingEntitlement = null
        when (action) {
            PendingYarnProAction.OpenCreation -> {
                showManualYarnSheet = true
            }

            PendingYarnProAction.RetryCreation -> {
                if (showManualYarnSheet) retryCreationFailed = !actions.onRetryCreateYarnCard()
            }
        }
    }

    BackHandler(enabled = state.isSelectMode) {
        actions.onExitSelectMode()
    }

    if (showDeleteConfirmDialog && state.selectedYarnIds.isNotEmpty()) {
        MyYarnDeleteDialog(
            selectedCount = state.selectedYarnIds.size,
            onConfirm = {
                actions.onDeleteSelected()
                showDeleteConfirmDialog = false
            },
            onDismiss = { showDeleteConfirmDialog = false },
        )
    }

    if (showManualYarnSheet) {
        var submittedAtSuccessId by rememberSaveable { mutableStateOf<Long?>(null) }
        var showSaveError by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(state.saveErrorId) {
            if (state.saveErrorId > 0) {
                actions.deliverSaveError(state.saveErrorId) { onShown ->
                    showSaveError = true
                    withFrameNanos { }
                    onShown()
                }
            }
        }
        LaunchedEffect(state.saveSuccessId) {
            val submittedAt = submittedAtSuccessId ?: return@LaunchedEffect
            if (state.saveSuccessId > submittedAt) showManualYarnSheet = false
        }
        ManualYarnCardSheet(
            saving = state.isSaving,
            errorMessage =
                when {
                    retryCreationFailed -> stringResource(R.string.yarn_card_retry_save)
                    showSaveError -> operationFailedMessage
                    else -> null
                },
            awaitingRetry =
                pendingProAction == PendingYarnProAction.RetryCreation ||
                    actionAwaitingEntitlement == PendingYarnProAction.RetryCreation,
            onSave = { input ->
                submittedAtSuccessId = state.saveSuccessId
                showSaveError = false
                retryCreationFailed = false
                if (!actions.onCreateYarnCard(input)) {
                    pendingProAction = PendingYarnProAction.RetryCreation
                }
            },
            onDismiss = {
                showManualYarnSheet = false
                retryCreationFailed = false
                if (actionAwaitingEntitlement == PendingYarnProAction.RetryCreation) actionAwaitingEntitlement = null
                if (pendingProAction == PendingYarnProAction.RetryCreation) pendingProAction = null
            },
        )
    }

    pendingProAction?.let { action ->
        ProPromptSheet(
            request =
                ProPromptRequest(
                    source = ProPromptSource.YarnCards,
                ),
            onDismiss = { pendingProAction = null },
            onTrialStarted = {
                pendingProAction = null
                actionAwaitingEntitlement = action
            },
            onSeePro = actions.onUpgradeToPro,
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().wrapContentWidth().contentWidth(ContentWidthPolicy.ListDetail),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            MyYarnTopBar(
                state = state,
                onExitSelectMode = actions.onExitSelectMode,
                onSelectAll = { actions.onSelectAll(state.cards.map { it.id }) },
                onBack = actions.onBack,
            )
        },
        snackbarHost = { LibrarySnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            SelectModeDeleteBar(
                visible = state.isSelectMode && state.selectedYarnIds.isNotEmpty(),
                onDeleteClick = { showDeleteConfirmDialog = true },
            )
        },
        floatingActionButton = {
            if (!state.isSelectMode && state.cards.isNotEmpty()) {
                // Sama pilleri kuin Projects-näytön New Project: teksti + kolmiulotteinen plus.
                AddYarnButton(state.proState, state.proAccessReady, requestAddYarn)
            }
        },
    ) { padding ->
        if (state.cards.isEmpty()) {
            MyYarnEmptyState(
                padding = padding,
                proState = state.proState,
                proAccessReady = state.proAccessReady,
                onAddYarn = requestAddYarn,
            )
        } else {
            MyYarnList(
                listState = listState,
                state = state,
                actions = actions,
                padding = padding,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManualYarnCardSheet(
    onSave: (ManualYarnCardInput) -> Unit,
    onDismiss: () -> Unit,
    initialInput: ManualYarnCardInput = ManualYarnCardInput(yarnName = ""),
    showQuantity: Boolean = true,
    saving: Boolean = false,
    awaitingRetry: Boolean = false,
    errorMessage: String? = null,
    @StringRes titleRes: Int = R.string.add_yarn_to_my_yarn,
    // Muokkauksessa ohje jätetään pois: "Aloita nimestä" ei päde, kun nimi on jo annettu.
    @StringRes bodyRes: Int? = R.string.manual_yarn_optional_details,
) {
    var yarnName by rememberSaveableText(initialInput.yarnName)
    var brand by rememberSaveableText(initialInput.brand)
    var quantity by rememberSaveableText(initialInput.quantity.coerceAtLeast(1).toString())
    var weightCategory by rememberSaveable { mutableStateOf(initialInput.weightCategory) }
    var colorName by rememberSaveableText(initialInput.colorName)
    var colorNumber by rememberSaveableText(initialInput.colorNumber)
    var dyeLot by rememberSaveableText(initialInput.dyeLot)

    val validQuantity = if (showQuantity) parseManualYarnQuantity(quantity) else initialInput.quantity
    val readOnly = saving || awaitingRetry
    FormSheet(
        title = stringResource(titleRes),
        description = bodyRes?.let { stringResource(it) },
        onDismiss = onDismiss,
        cancelEnabled = !saving,
        confirm =
            FormSheetConfirm(
                text = stringResource(R.string.save),
                busy = saving,
                enabled = !awaitingRetry && yarnName.isNotBlank() && validQuantity != null,
                onClick = {
                    validQuantity?.let {
                        onSave(
                            ManualYarnCardInput(
                                yarnName = yarnName,
                                brand = brand,
                                quantity = it,
                                weightCategory = weightCategory,
                                colorName = colorName,
                                colorNumber = colorNumber,
                                dyeLot = dyeLot,
                            ),
                        )
                    }
                },
            ),
    ) {
        errorMessage?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        LabeledTextField(
            readOnly = readOnly,
            value = yarnName,
            onValueChange = { yarnName = it },
            label = stringResource(R.string.project_yarn_name),
            singleLine = true,
        )
        LabeledTextField(
            readOnly = readOnly,
            value = brand,
            onValueChange = { brand = it },
            // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
            label = stringResource(R.string.brand_label),
            singleLine = true,
        )
        if (showQuantity) {
            LabeledTextField(
                readOnly = readOnly,
                value = quantity,
                onValueChange = { quantity = it },
                label = stringResource(R.string.quantity_label),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        // CPD-ON
        YarnWeightField(value = weightCategory, onValueChange = { if (!readOnly) weightCategory = it })
        LabeledTextField(
            readOnly = readOnly,
            value = colorName,
            onValueChange = { colorName = it },
            label = stringResource(R.string.color_name),
            singleLine = true,
        )
        LabeledTextField(
            readOnly = readOnly,
            value = colorNumber,
            onValueChange = { colorNumber = it },
            label = stringResource(R.string.color_number),
            singleLine = true,
        )
        LabeledTextField(
            readOnly = readOnly,
            value = dyeLot,
            onValueChange = { dyeLot = it },
            label = stringResource(R.string.dye_lot),
            singleLine = true,
        )
    }
}

@Composable
private fun MyYarnDeleteDialog(
    selectedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title =
            stringResource(
                if (selectedCount ==
                    1
                ) {
                    R.string.delete_yarn_card_title
                } else {
                    R.string.delete_yarn_cards_title
                },
            ),
        message =
            if (selectedCount == 1) {
                stringResource(R.string.delete_yarn_card_message)
            } else {
                pluralStringResource(R.plurals.delete_yarn_cards_confirm, selectedCount, selectedCount)
            },
        confirmText = stringResource(R.string.delete),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun MyYarnTopBar(
    state: MyYarnState,
    onExitSelectMode: () -> Unit,
    onSelectAll: () -> Unit,
    onBack: () -> Unit,
) {
    LibraryTopBar(
        isSelectMode = state.isSelectMode,
        selectedCount = state.selectedYarnIds.size,
        titleRes = R.string.my_yarn_title,
        onExitSelectMode = onExitSelectMode,
        onSelectAll = onSelectAll,
        onBack = onBack,
    )
}

@Composable
private fun MyYarnEmptyState(
    padding: PaddingValues,
    proState: ProState,
    proAccessReady: Boolean,
    onAddYarn: () -> Unit,
) {
    CrossStitchEmptyState(
        glyph = CrossStitchGlyph.YARN,
        title = stringResource(R.string.empty_my_yarn_title),
        message = stringResource(R.string.empty_my_yarn_body),
        modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
        action = { AddYarnButton(proState, proAccessReady, onAddYarn) },
    )
}

@Composable
private fun AddYarnButton(
    proState: ProState,
    proAccessReady: Boolean,
    onAddYarn: () -> Unit,
) {
    val addLabel = stringResource(R.string.add_yarn_to_my_yarn)
    val yarnAccess = proActionAccess(proState, proAccessReady, ProFeature.UNLIMITED_YARN)
    val proDescription = proMarkerDescription(yarnAccess)
    LabeledCounterImageButton(
        imageRes = R.drawable.counter_plus_button,
        label = addLabel,
        visualSize = ProjectListDimens.CreateButtonVisualSize,
        onClick = onAddYarn,
        badgeContentDescription = proDescription,
        badge = proDescription?.let { { ProMarker(yarnAccess) } },
    )
}

@Composable
private fun MyYarnList(
    listState: LazyListState,
    state: MyYarnState,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    actions: MyYarnActions,
    padding: PaddingValues,
) {
    val bottomPadding =
        if (state.isSelectMode) {
            ProjectListDimens.ListBottomPadding
        } else {
            ProjectListDimens.ListBottomPaddingWithCreateButton
        }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        // Alareunan tila pitää viimeisen kortin lisäyspainikkeen yläpuolella.
        contentPadding = PaddingValues(bottom = bottomPadding),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }
        items(state.cards, key = { it.id }) { card ->
            // CPD-ON
            YarnStashCardItem(
                card = card,
                linkedProjectName = card.linkedProjectId?.let(state.activeProjectNames::get),
                isSelectMode = state.isSelectMode,
                isSelected = card.id in state.selectedYarnIds,
                onClick = {
                    if (state.isSelectMode) {
                        actions.onToggleSelection(card.id)
                    } else {
                        actions.onCardClick(card.id)
                    }
                },
                onLongClick = {
                    if (!state.isSelectMode) {
                        actions.onEnterSelectMode(card.id)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun YarnStashCardItem(
    card: YarnCard,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    linkedProjectName: String?,
    isSelectMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val backgroundColor = cardContainerColor(selected = isSelected)

    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                ).then(
                    if (isSelectMode) {
                        Modifier.semantics { selected = isSelected }
                    } else {
                        Modifier
                    },
                ),
    ) {
        // CPD-ON
        Surface(
            modifier = Modifier.fillMaxWidth().padding(start = if (isSelectMode) 48.dp else 0.dp),
            shape = MaterialTheme.shapes.large,
            color = backgroundColor,
        ) {
            YarnCardContent(
                card = card,
                linkedProjectName = linkedProjectName,
                showOpenAffordance = !isSelectMode,
            )
        }

        if (isSelectMode) {
            SelectionIndicator(
                isSelected = isSelected,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun YarnCardContent(
    card: YarnCard,
    linkedProjectName: String?,
    showOpenAffordance: Boolean,
) {
    val fallbackName = stringResource(R.string.yarn_card_number_fallback, card.id)
    val displayName = card.displayName { fallbackName }
    // Projektirivi vain linkitetylle langalle ja nimikkeen kanssa: pelkkä nimi tai "Not linked" ei kertonut,
    // mitä rivi tarkoittaa.
    val projectLine = linkedProjectName?.let { stringResource(R.string.yarn_card_project_format, it) }

    Row(
        modifier = Modifier.padding(yarnCardContentPadding),
        horizontalArrangement = Arrangement.spacedBy(yarnCardItemSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Kuva vain kun sellainen on: neutraali laatta ei kertoisi langasta mitään (kuten projektinäkymässä).
        card.photoUri.takeIf(String::isNotBlank)?.let { photoUri ->
            YarnThumbnail(
                photoUri = photoUri,
                size = ProjectListDimens.ThumbnailSizeCompact,
                modifier = Modifier.align(Alignment.Top),
            )
        }
        YarnCardDetailsLayout(
            modifier = Modifier.weight(1f),
            badge = {
                // The linked project already conveys that this yarn is in use.
                if (card.status != YarnCardStatus.IN_USE || projectLine == null) {
                    YarnStatusPill(status = card.status)
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(yarnCardLineSpacing)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.yarnItemName,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                YarnCardMetaLine(card = card)
                YarnManualColorRow(card = card)
                projectLine?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.knitToolsColors.onSurfaceMuted,
                    )
                }
            }
        }
        if (showOpenAffordance) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.knitToolsColors.onSurfaceMuted,
            )
        }
    }
}

@Composable
private fun YarnCardDetailsLayout(
    badge: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    details: @Composable () -> Unit,
) {
    Layout(
        content = {
            details()
            badge()
        },
        modifier = modifier,
    ) { children, constraints ->
        val available = constraints.copy(minWidth = 0, minHeight = 0)
        val status = children.getOrNull(1)?.measure(available)
        val textWidthWithBadge = available.maxWidth - (status?.width ?: 0) - yarnCardItemSpacing.roundToPx()
        val inline = status != null && textWidthWithBadge >= yarnCardMinInlineDetailsWidth.roundToPx()
        val textWidth = if (inline) textWidthWithBadge else available.maxWidth
        val text = children.first().measure(available.copy(maxWidth = textWidth))
        val statusTop = if (inline) 0 else text.height + yarnCardLineSpacing.roundToPx()
        val height = maxOf(text.height, status?.let { statusTop + it.height } ?: 0)
        layout(available.maxWidth, constraints.constrainHeight(height)) {
            text.placeRelative(0, 0)
            status?.placeRelative(if (inline) available.maxWidth - status.width else 0, statusTop)
        }
    }
}

@Composable
private fun YarnCardMetaLine(card: YarnCard) {
    // Tila on kortin oikeassa reunassa pillerinä, joten sitä ei toisteta tällä rivillä.
    val summary =
        listOfNotNull(
            card.weightCategory.takeIf { it.isNotBlank() },
            skeinCountText(card.quantityInStash),
        ).joinToString(YARN_CARD_SUMMARY_SEPARATOR)

    Text(
        text = summary,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.knitToolsColors.onSurfaceMuted,
    )
}

@Composable
private fun YarnManualColorRow(card: YarnCard) {
    // Lyhyet muodot ("#101", "Lot D24-11"): täydet nimikkeet rivittivät rivin kahdelle riville.
    val colorSummary = yarnColorSummary(card, LocalResources.current, includeDyeLot = true) ?: return

    // Ei väripistettä: sen sävy ei ollut langan väri, joten se johti harhaan.
    Text(
        text = colorSummary,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.knitToolsColors.onSurfaceMuted,
    )
}
