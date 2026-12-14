package com.finnvek.knittools.ui.screens.yarncard

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.ui.components.CollectWithLifecycleEffect
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.CounterImageButton
import com.finnvek.knittools.ui.components.FabricKind
import com.finnvek.knittools.ui.components.FabricPhotoPlaceholder
import com.finnvek.knittools.ui.components.MoreOptionsIconButton
import com.finnvek.knittools.ui.components.OverviewEmptyText
import com.finnvek.knittools.ui.components.OverviewHeroPhoto
import com.finnvek.knittools.ui.components.OverviewLinkRow
import com.finnvek.knittools.ui.components.OverviewSectionHeader
import com.finnvek.knittools.ui.components.OverviewTextAction
import com.finnvek.knittools.ui.components.SegmentedToggle
import com.finnvek.knittools.ui.components.SheetOptionRow
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.care.CareSymbol
import com.finnvek.knittools.ui.components.care.CareSymbolIcon
import com.finnvek.knittools.ui.components.care.hasCareSymbol
import com.finnvek.knittools.ui.components.rememberScrollTitleState
import com.finnvek.knittools.ui.components.skeinCountText
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.screens.counter.PhotoViewport
import com.finnvek.knittools.ui.screens.library.ManualYarnCardSheet
import com.finnvek.knittools.ui.screens.library.yarnStatusOptions
import com.finnvek.knittools.ui.screens.library.yarnStatusUi
import com.finnvek.knittools.ui.theme.ProjectOverviewDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import kotlinx.coroutines.launch

data class YarnCardDetailActions(
    val onBack: () -> Unit,
    val onOpenLinkedProject: ((Long) -> Unit)? = null,
    val onDeleteCard: ((Long) -> Unit)? = null,
)

@Composable
// Compose-modal-state ja ruudun orkestrointi tuottavat Sonarille vääriä osumia.
@Suppress("kotlin:S6615", "kotlin:S3776")
fun YarnCardDetailScreen(
    viewModelProvider: @Composable () -> YarnCardViewModel,
    actions: YarnCardDetailActions,
) {
    val viewModel = viewModelProvider()
    val form by viewModel.formState.collectAsStateWithLifecycle()
    val linkedProjectName by viewModel.linkedProjectName.collectAsStateWithLifecycle()
    val availableProjects by viewModel.availableProjects.collectAsStateWithLifecycle()
    var showProjectSheet by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showManualDetailsSheet by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val photoImportError = stringResource(R.string.generic_error_unknown)
    CollectWithLifecycleEffect({ viewModel.mutationErrors }) {
        snackbarHostState.showSnackbar(photoImportError)
    }
    val yarnPhotoPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let {
                viewModel.updatePhotoUri(uri) {
                    coroutineScope.launch { snackbarHostState.showSnackbar(photoImportError) }
                }
            }
        }

    if (showProjectSheet) {
        LinkedProjectSheet(
            projects = availableProjects,
            linkedProjectId = form.linkedProjectId,
            onSelectProject = { projectId ->
                viewModel.setLinkedProject(projectId)
                showProjectSheet = false
            },
            onRemoveLink = {
                viewModel.setLinkedProject(null)
                showProjectSheet = false
            },
            onDismiss = { showProjectSheet = false },
        )
    }

    if (showManualDetailsSheet) {
        ManualYarnCardSheet(
            initialInput = form.toManualYarnCardInput(),
            showQuantity = false,
            titleRes = R.string.edit_yarn_details,
            bodyRes = null,
            onSave = { input ->
                viewModel.updateManualDetails(input)
                showManualDetailsSheet = false
            },
            onDismiss = { showManualDetailsSheet = false },
        )
    }

    if (showDeleteDialog) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_yarn_card_title),
            message = stringResource(R.string.delete_yarn_card_message),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                val cardId = form.editingCardId
                if (cardId != null) {
                    if (actions.onDeleteCard != null) {
                        showDeleteDialog = false
                        actions.onDeleteCard.invoke(cardId)
                    } else {
                        viewModel.deleteCard(cardId) {
                            showDeleteDialog = false
                            actions.onBack()
                        }
                    }
                } else {
                    showDeleteDialog = false
                }
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    // Nimi on jo sisällön otsikkona; yläpalkki näyttää sen vasta kun kuva ja nimi on vieritetty pois.
    val scrollTitle = rememberScrollTitleState()
    val contentActions =
        YarnDetailContentActions(
            onPickPhoto = {
                yarnPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onStatusChange = viewModel::updateStatus,
            onQuantityChange = viewModel::updateQuantity,
            onLinkedProjectClick = {
                val projectId = form.linkedProjectId
                if (projectId != null && linkedProjectName != null && actions.onOpenLinkedProject != null) {
                    actions.onOpenLinkedProject.invoke(projectId)
                } else {
                    showProjectSheet = true
                }
            },
            onChangeProjectClick = { showProjectSheet = true },
            onEditManualDetails = { showManualDetailsSheet = true },
        )
    ToolScreenScaffold(
        contentWidthPolicy = ContentWidthPolicy.ListDetail,
        title = form.yarnName.ifBlank { stringResource(R.string.yarn_card_fallback_name) },
        onBack = actions.onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        showTitle = scrollTitle.showTitle,
        actions = { YarnDetailMenu(onDelete = { showDeleteDialog = true }) },
    ) { padding ->
        YarnCardDetailContent(
            form = form,
            linkedProjectName = linkedProjectName,
            actions = contentActions,
            headerModifier = scrollTitle.headerModifier.padding(top = ProjectOverviewDimens.TopContentGap),
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scrollTitle.scrollState)
                    .padding(
                        start = ProjectOverviewDimens.ScreenHorizontalPadding,
                        end = ProjectOverviewDimens.ScreenHorizontalPadding,
                        bottom = ProjectOverviewDimens.ContentBottomPadding,
                    ),
        )
    }
}

private class YarnDetailContentActions(
    val onPickPhoto: () -> Unit,
    val onStatusChange: (String) -> Unit,
    val onQuantityChange: (Int) -> Unit,
    val onLinkedProjectClick: () -> Unit,
    val onChangeProjectClick: () -> Unit,
    val onEditManualDetails: () -> Unit,
)

/** Poisto on harvinainen ja peruuttamaton, joten se on ylivuotovalikossa kuten projektinäkymässä. */
@Composable
private fun YarnDetailMenu(onDelete: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    MoreOptionsIconButton(onClick = { expanded = true })
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.delete_yarn_card), color = MaterialTheme.colorScheme.error) },
            onClick = {
                expanded = false
                onDelete()
            },
        )
    }
}

/**
 * Langan sivu on rakennettu kuten projektinäkymä: kuva tai neulepintapaikkamerkki, nimi ja
 * hiusviivalla erotetut osiot, joiden toiminto on otsikkorivin oikeassa reunassa.
 */
@Composable
private fun YarnCardDetailContent(
    form: YarnCardFormState,
    linkedProjectName: String?,
    actions: YarnDetailContentActions,
    modifier: Modifier = Modifier,
    headerModifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Column(modifier = headerModifier) {
            YarnPhoto(cardId = form.editingCardId, photoUri = form.photoUri, onPickPhoto = actions.onPickPhoto)
            YarnIdentity(form = form)
        }
        YarnStatusToggle(status = form.status, onStatusChange = actions.onStatusChange)
        YarnQuantitySection(quantity = form.quantityInStash, onQuantityChange = actions.onQuantityChange)
        YarnLinkedProjectSection(
            linkedProjectName = linkedProjectName,
            onLinkedProjectClick = actions.onLinkedProjectClick,
            onChangeProjectClick = actions.onChangeProjectClick,
        )
        YarnDetailsSection(form = form, onEditManualDetails = actions.onEditManualDetails)
        YarnCareSection(careSymbols = form.careSymbols)
    }
}

@Composable
internal fun YarnPhoto(
    cardId: Long?,
    photoUri: String,
    onPickPhoto: () -> Unit,
) {
    if (photoUri.isBlank() || cardId == null) {
        // Langan oikeaa väriä ei tiedetä ilman kuvaa, joten tilkku on neutraalia kerrattua lankaa.
        FabricPhotoPlaceholder(
            kind = FabricKind.YARN,
            color = MaterialTheme.knitToolsColors.yarnSwatchNeutral,
            label = stringResource(R.string.add_yarn_photo),
            onClick = onPickPhoto,
        )
        return
    }

    key(cardId, photoUri) {
        var showPreview by rememberSaveable { mutableStateOf(false) }
        Column(horizontalAlignment = Alignment.End) {
            OverviewHeroPhoto(
                model = photoUri,
                onClickLabel = stringResource(R.string.open_yarn_photo),
                onClick = { showPreview = true },
            )
            OverviewTextAction(
                label = stringResource(R.string.change_yarn_photo),
                onClick = onPickPhoto,
            )
        }
        if (showPreview) {
            YarnPhotoDialog(photoUri, onDismiss = { showPreview = false })
        }
    }
}

@Composable
@Suppress("DEPRECATION")
private fun YarnPhotoDialog(
    photoUri: String,
    onDismiss: () -> Unit,
) {
    var failed by remember { mutableStateOf(false) }
    val scrim = MaterialTheme.colorScheme.scrim
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AdaptiveModalWindow()
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    // Samsung uses the window's navigation bar color when choosing icon contrast.
                    window.navigationBarColor = scrim.toArgb()
                }
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = false
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(scrim)
                    .safeDrawingPadding(),
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.close_yarn_photo),
                    tint = MaterialTheme.knitToolsColors.onPhotoScrim,
                )
            }
            if (failed) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.yarn_photo_unavailable),
                        modifier = Modifier.padding(horizontal = ProjectOverviewDimens.TopContentGap),
                        color = MaterialTheme.knitToolsColors.onPhotoScrim,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                PhotoViewport(
                    uri = photoUri,
                    description = stringResource(R.string.project_content_yarn),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    onLoadError = { failed = true },
                )
            }
        }
    }
}

@Composable
private fun YarnIdentity(form: YarnCardFormState) {
    Column(Modifier.padding(top = ProjectOverviewDimens.HeaderTopGap)) {
        if (form.brand.isNotBlank()) {
            Text(
                text = form.brand,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = form.yarnName.ifBlank { stringResource(R.string.yarn_card_fallback_name) },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Tila on nimen alla segmenttivalitsimena: omana osionaan otsikko ja pilleri veivät tilaa yhden arvon
 * takia, ja sheetin kautta vaihto vaati kaksi napautusta.
 */
@Composable
private fun YarnStatusToggle(
    status: String,
    onStatusChange: (String) -> Unit,
) {
    val options = yarnStatusOptions()
    val selectedKey = yarnStatusUi(status).key
    SegmentedToggle(
        options = options.map { it.label },
        selectedIndex = options.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0),
        onSelect = { index -> onStatusChange(options[index].key) },
        modifier = Modifier.padding(top = ProjectOverviewDimens.HeaderTopGap),
    )
}

/** Määrä on sivun ainoa usein muutettava arvo, joten se saa ison luvun ja laskurin 3D-napit. */
@Composable
private fun YarnQuantitySection(
    quantity: Int,
    onQuantityChange: (Int) -> Unit,
) {
    OverviewSectionHeader(R.string.quantity_label)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.ContentGap),
    ) {
        Text(
            text = skeinCountText(quantity),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.knitToolsColors.primaryReadable,
            modifier = Modifier.weight(1f),
        )
        CounterImageButton(
            imageRes = R.drawable.counter_minus_button,
            contentDescription = stringResource(R.string.counter_decrease),
            visualSize = ProjectOverviewDimens.StepperVisualSize,
            onClick = { onQuantityChange(-1) },
            modifier = Modifier.size(ProjectOverviewDimens.StepperTouchSize),
            enabled = quantity > 0,
        )
        CounterImageButton(
            imageRes = R.drawable.counter_plus_button,
            contentDescription = stringResource(R.string.counter_increase),
            visualSize = ProjectOverviewDimens.StepperVisualSize,
            onClick = { onQuantityChange(1) },
            modifier = Modifier.size(ProjectOverviewDimens.StepperTouchSize),
        )
    }
}

@Composable
private fun YarnLinkedProjectSection(
    linkedProjectName: String?,
    onLinkedProjectClick: () -> Unit,
    onChangeProjectClick: () -> Unit,
) {
    OverviewSectionHeader(
        R.string.linked_project_label,
        if (linkedProjectName == null) R.string.project_overview_add else R.string.project_overview_edit,
        onChangeProjectClick,
    )
    if (linkedProjectName == null) {
        OverviewEmptyText(R.string.yarn_not_linked)
    } else {
        OverviewLinkRow(linkedProjectName, null, null, onLinkedProjectClick)
    }
}

@Composable
private fun YarnDetailsSection(
    form: YarnCardFormState,
    onEditManualDetails: () -> Unit,
) {
    val fiberContentLabel = stringResource(R.string.fiber_content)
    val detailRows =
        listOf(
            fiberContentLabel to form.fiberContent,
            stringResource(R.string.weight_category) to form.weightCategory,
            // Nimikkeessä ei toisteta yksikköä: arvo kertoo sen jo ("50 g").
            stringResource(R.string.weight_per_skein) to formatYarnMeasurement(form.weightGrams, "g"),
            stringResource(R.string.length_per_skein) to formatYarnMeasurement(form.lengthMeters, "m"),
            stringResource(R.string.needle_size_label) to form.needleSize,
            stringResource(R.string.gauge_label) to form.gaugeInfo,
            stringResource(R.string.color_name) to form.colorName,
            stringResource(R.string.color_number) to form.colorNumber,
            stringResource(R.string.dye_lot) to form.dyeLot,
        ).filter { it.second.isNotBlank() }

    OverviewSectionHeader(
        R.string.yarn_details_title,
        if (detailRows.isEmpty()) R.string.project_overview_add else R.string.project_overview_edit,
        onEditManualDetails,
    )
    if (detailRows.isEmpty()) {
        // Valinnaiset tiedot puuttuvat tarkoituksella: kerrotaan että ne voi lisätä, ei virhettä.
        OverviewEmptyText(R.string.yarn_details_empty_body)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.DetailRowGap)) {
        detailRows.forEach { (label, value) ->
            LabeledDetailRow(label = label, value = value, allowStack = label == fiberContentLabel)
        }
    }
}

internal fun formatYarnMeasurement(
    value: String,
    unit: String,
): String {
    val trimmedValue = value.trim()
    if (trimmedValue.isBlank()) return ""

    val normalizedValue = trimmedValue.lowercase()
    val normalizedUnit = unit.lowercase()
    val hasUnitSuffix =
        normalizedValue.endsWith(" $normalizedUnit") ||
            normalizedValue.matches(Regex("""^.*\d\s*$normalizedUnit$"""))

    return if (hasUnitSuffix) trimmedValue else "$trimmedValue $unit"
}

private fun YarnCardFormState.toManualYarnCardInput(): ManualYarnCardInput =
    ManualYarnCardInput(
        yarnName = yarnName,
        brand = brand,
        quantity = quantityInStash,
        weightCategory = weightCategory,
        colorName = colorName,
        colorNumber = colorNumber,
        dyeLot = dyeLot,
    )

@Composable
private fun LabeledDetailRow(
    label: String,
    value: String,
    allowStack: Boolean,
) {
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.knitToolsColors.onSurfaceMuted,
            )
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        },
    ) { (key, detail), constraints ->
        val width = constraints.maxWidth
        val gap = ProjectOverviewDimens.DetailLabelGap.roundToPx().coerceAtMost(width)
        val keyWidth = ((width - gap) / 2.2f).toInt()
        val detailWidth = width - gap - keyWidth
        val stacked = allowStack && detail.maxIntrinsicWidth(Constraints.Infinity) > detailWidth
        val keyText = key.measure(Constraints(maxWidth = if (stacked) width else keyWidth))
        val valueText = detail.measure(Constraints(maxWidth = if (stacked) width else detailWidth))
        val valueY = if (stacked) keyText.height else 0
        layout(width, maxOf(keyText.height, valueY + valueText.height)) {
            keyText.placeRelative(0, 0)
            valueText.placeRelative(if (stacked) 0 else keyWidth + gap, valueY)
        }
    }
}

@Composable
private fun YarnCareSection(careSymbols: Long) {
    val selectedSymbols = CareSymbol.entries.filter { careSymbols.hasCareSymbol(it) }
    if (selectedSymbols.isEmpty()) return

    OverviewSectionHeader(R.string.care_symbols)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.ContentGap),
    ) {
        selectedSymbols.forEach { symbol ->
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.knitToolsColors.cardContainer,
            ) {
                Column(
                    modifier = Modifier.width(144.dp).padding(ProjectOverviewDimens.ContentGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CareSymbolIcon(symbol = symbol, tint = MaterialTheme.colorScheme.onSurface)
                    Text(text = stringResource(symbol.labelRes), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkedProjectSheet(
    projects: List<CounterProject>,
    linkedProjectId: Long?,
    onSelectProject: (Long) -> Unit,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    onRemoveLink: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 32.dp),
            // CPD-ON
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetTitle(text = stringResource(R.string.select_project))

            projects.forEach { project ->
                val isSelected = project.id == linkedProjectId
                // Valinta näkyy myös merkkinä: pelkkä sävyero ei erottunut tummassa teemassa.
                SheetOptionRow(
                    title = project.name,
                    onClick = { onSelectProject(project.id) },
                    modifier = Modifier.semantics { selected = isSelected },
                    badge =
                        if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        } else {
                            null
                        },
                )
            }

            if (linkedProjectId != null) {
                TextButton(
                    onClick = onRemoveLink,
                    modifier = Modifier.align(Alignment.Start),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.remove_project_link))
                }
            }
        }
    }
}
