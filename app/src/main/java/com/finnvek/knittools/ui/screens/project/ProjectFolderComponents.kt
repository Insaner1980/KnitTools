package com.finnvek.knittools.ui.screens.project

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.FolderNameValidationError
import com.finnvek.knittools.domain.model.ProjectFolder
import com.finnvek.knittools.domain.model.ProjectFolderFilter
import com.finnvek.knittools.domain.model.ProjectFolderNameValidationResult
import com.finnvek.knittools.domain.model.validateProjectFolderName
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.ScreenTitleSelector
import com.finnvek.knittools.ui.components.ScrollableFormDialog
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.components.rememberExpandedModalSheetState
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.ProjectListDimens
import com.finnvek.knittools.ui.theme.actionTextButtonColors

private val FolderActionMinHeight = ProjectListDimens.FooterActionTouchSize

@Composable
fun ProjectFolderSelector(
    selectedFilter: ProjectFolderFilter,
    folders: List<ProjectFolder>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
) {
    val description = selectedFilterDescription(selectedFilter, folders, selected = true)
    // Valittu kansio on Projects-näytön otsikko samalla tavalla kuin Insightsin aikaväli.
    ScreenTitleSelector(
        label = selectedFolderLabel(selectedFilter, folders),
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .then(
                    focusRequester?.let {
                        Modifier
                            .focusRequester(it)
                            .focusProperties { canFocus = true }
                    } ?: Modifier,
                ).heightIn(min = FolderActionMinHeight)
                .semantics {
                    contentDescription = description
                    selected = true
                },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("kotlin:S107") // Kansionhallintasheet välittää CRUD- ja järjestystoiminnot eksplisiittisesti.
fun ProjectFoldersSheet(
    folders: List<ProjectFolder>,
    selectedFilter: ProjectFolderFilter,
    isLoading: Boolean,
    errorMessage: String?,
    isMutating: Boolean,
    onSelectFilter: (ProjectFolderFilter) -> Unit,
    onCreateFolder: () -> Unit,
    onRenameFolder: (Long) -> Unit,
    onMoveEarlier: (Long) -> Unit,
    onMoveLater: (Long) -> Unit,
    onDeleteFolder: (Long) -> Unit,
    onRetry: (() -> Unit)?,
    onDismiss: () -> Unit,
    focusFolderId: Long? = null,
    focusCreateFolder: Boolean = false,
) {
    val canDismiss by rememberUpdatedState(!isMutating)
    val sheetState = rememberExpandedModalSheetState { canDismiss || it != SheetValue.Hidden }
    val createFocusRequester = remember { FocusRequester() }
    val folderFocusRequesters = remember { mutableStateMapOf<Long, FocusRequester>() }

    val focusTargetReady = !isLoading && !isMutating && folders.any { it.id == focusFolderId }
    LaunchedEffect(focusFolderId, focusCreateFolder, focusTargetReady, isMutating) {
        withFrameNanos { }
        when {
            focusCreateFolder && !isMutating -> createFocusRequester.requestFocus()
            focusTargetReady && focusFolderId != null -> folderFocusRequesters[focusFolderId]?.requestFocus()
        }
    }

    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = { if (canDismiss) onDismiss() },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = canDismiss),
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SheetTitle(text = stringResource(R.string.folder_sheet_title))
            FolderFilterRow(
                filter = ProjectFolderFilter.AllProjects,
                folders = folders,
                selected = selectedFilter is ProjectFolderFilter.AllProjects,
                enabled = !isMutating,
                onClick = { onSelectFilter(ProjectFolderFilter.AllProjects) },
            )
            FolderFilterRow(
                filter = ProjectFolderFilter.Unfiled,
                folders = folders,
                selected = selectedFilter is ProjectFolderFilter.Unfiled,
                enabled = !isMutating,
                onClick = { onSelectFilter(ProjectFolderFilter.Unfiled) },
            )

            when {
                isLoading -> {
                    Text(stringResource(R.string.folder_loading))
                }

                folders.isEmpty() -> {
                    FolderEmptyNotice()
                }

                else -> {
                    folders.forEachIndexed { index, folder ->
                        key(folder.id) {
                            val focusRequester =
                                remember(folder.id) {
                                    folderFocusRequesters.getOrPut(folder.id) { FocusRequester() }
                                }
                            UserFolderRow(
                                folder = folder,
                                isSelected =
                                    selectedFilter is ProjectFolderFilter.Folder &&
                                        selectedFilter.folderId == folder.id,
                                canMoveEarlier = index > 0,
                                canMoveLater = index < folders.lastIndex,
                                enabled = !isMutating,
                                focusRequester = focusRequester,
                                onSelect = { onSelectFilter(ProjectFolderFilter.Folder(folder.id)) },
                                onRename = { onRenameFolder(folder.id) },
                                onMoveEarlier = { onMoveEarlier(folder.id) },
                                onMoveLater = { onMoveLater(folder.id) },
                                onDelete = { onDeleteFolder(folder.id) },
                            )
                        }
                    }
                }
            }

            errorMessage?.let { message ->
                FolderError(message = message, onRetry = onRetry, enabled = !isMutating)
            }
            if (isLoading || folders.isNotEmpty()) {
                HorizontalDivider()
            }
            TextButton(
                colors = actionTextButtonColors(),
                onClick = onCreateFolder,
                enabled = !isMutating,
                modifier =
                    Modifier
                        .focusRequester(createFocusRequester)
                        .focusProperties { canFocus = true }
                        .heightIn(min = FolderActionMinHeight),
            ) {
                Text(stringResource(R.string.folder_create))
            }
        }
    }
}

@Composable
fun ProjectFolderNameDialog(
    folderId: Long?,
    initialName: String,
    errorMessage: String?,
    isSaving: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    onClearError: () -> Unit = {},
    canRetryError: Boolean = false,
) {
    var name by rememberSaveableText(initialName, folderId)
    var touched by rememberSaveable(folderId) { mutableStateOf(false) }
    val validation = validateProjectFolderName(name)
    val validationMessage = if (touched) validationErrorMessage(validation) else null
    val displayedError = validationMessage ?: errorMessage
    val validName = (validation as? ProjectFolderNameValidationResult.Valid)?.name
    val canConfirm = validName != null && (errorMessage == null || canRetryError) && !isSaving
    val isRename = folderId != null

    ScrollableFormDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text(stringResource(if (isRename) R.string.folder_rename else R.string.folder_create)) },
        text = {
            LabeledTextField(
                value = name,
                onValueChange = {
                    name = it
                    touched = true
                    onClearError()
                },
                label = stringResource(R.string.folder_name),
                supportingText = stringResource(R.string.folder_name_max_length),
                errorMessage = displayedError,
                enabled = !isSaving,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            touched = true
                            validName?.takeIf { canConfirm }?.let(onConfirm)
                        },
                    ),
                onFocusLost = { touched = true },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                colors = actionTextButtonColors(),
                onClick = { validName?.let(onConfirm) },
                enabled = canConfirm,
                modifier = Modifier.heightIn(min = FolderActionMinHeight),
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            CancelButton(
                onClick = onDismiss,
                enabled = !isSaving,
                modifier = Modifier.heightIn(min = FolderActionMinHeight),
            )
        },
    )
}

@Composable
fun DeleteProjectFolderDialog(
    folder: ProjectFolder,
    assignedProjectCount: Int,
    isDeleting: Boolean,
    errorMessage: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val deletion = stringResource(R.string.folder_delete_message, folder.name)
    val impact =
        if (assignedProjectCount == 0) {
            stringResource(R.string.folder_delete_empty_message)
        } else {
            pluralStringResource(R.plurals.folder_affected_projects, assignedProjectCount, assignedProjectCount)
        }
    ConfirmationDialog(
        title = stringResource(R.string.folder_delete_title),
        message = "$deletion\n\n$impact",
        confirmText = stringResource(R.string.delete),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        confirmEnabled = !isDeleting,
        dismissEnabled = !isDeleting,
        errorMessage = errorMessage,
        confirmModifier = Modifier.heightIn(min = FolderActionMinHeight),
        dismissModifier = Modifier.heightIn(min = FolderActionMinHeight),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("kotlin:S107") // Siirtosheet pitää kohdevalinnan ja vahvistustilat erillisinä.
fun MoveToFolderSheet(
    projectCount: Int,
    currentFolderId: Long?,
    hasCommonDestination: Boolean,
    folders: List<ProjectFolder>,
    isLoading: Boolean,
    errorMessage: String?,
    isMoving: Boolean,
    onMoveToFolder: (Long?) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    fallbackFocusRequester: FocusRequester? = null,
    projectName: String? = null,
) {
    val canDismiss by rememberUpdatedState(!isMoving)
    val sheetState = rememberExpandedModalSheetState { canDismiss || it != SheetValue.Hidden }
    LaunchedEffect(isLoading, folders, sheetState) {
        if (!isLoading) {
            // Kohdista ladatun sisällön uusi ankkuri myös ilman järjestelmäanimaatioita.
            withFrameNanos { }
            sheetState.expand()
        }
    }
    val title =
        if (projectCount == 1) {
            stringResource(R.string.folder_move_sheet_title)
        } else {
            pluralStringResource(R.plurals.folder_move_selected_projects_count, projectCount, projectCount)
        }
    // CPD-OFF: Siirtolomakkeen Compose-rakenne pidetaan toiminnon yhteydessa.
    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = { if (canDismiss) onDismiss() },
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = canDismiss),
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SheetTitle(
                text = title,
                modifier =
                    fallbackFocusRequester?.let { Modifier.focusRequester(it).focusable() } ?: Modifier,
            )
            if (projectCount == 1 && projectName != null) {
                Text(
                    text = projectName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DestinationRow(
                label = stringResource(R.string.folder_unfiled),
                description = stringResource(R.string.folder_unfiled_description),
                onClickLabel = stringResource(R.string.folder_remove_from),
                selected = hasCommonDestination && currentFolderId == null,
                enabled = !isMoving,
                onClick = { onMoveToFolder(null) },
            )
            when {
                isLoading -> {
                    Text(stringResource(R.string.folder_loading))
                }

                folders.isEmpty() -> {
                    FolderEmptyNotice()
                }

                else -> {
                    folders.forEach { folder ->
                        DestinationRow(
                            label = folder.name,
                            description = stringResource(R.string.folder_user_description, folder.name),
                            selected = hasCommonDestination && currentFolderId == folder.id,
                            enabled = !isMoving,
                            onClick = { onMoveToFolder(folder.id) },
                        )
                    }
                }
            }
            errorMessage?.let { message ->
                FolderError(message = message, onRetry = onRetry, enabled = !isMoving)
            }
        }
    }
    // CPD-ON
}

@Composable
private fun FolderEmptyNotice() {
    Text(
        text = stringResource(R.string.folder_empty_notice),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ProjectFolderEmptyState(
    filter: ProjectFolderFilter,
    folders: List<ProjectFolder>,
    hasHiddenCompletedProjects: Boolean,
    onShowCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (filter is ProjectFolderFilter.AllProjects) return

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 24.dp),
    ) {
        if (hasHiddenCompletedProjects) {
            Text(stringResource(R.string.folder_hidden_completed))
            TextButton(
                colors = actionTextButtonColors(),
                onClick = onShowCompleted,
                modifier = Modifier.heightIn(min = FolderActionMinHeight),
            ) {
                Text(stringResource(R.string.show_completed))
            }
        } else {
            val message =
                when (filter) {
                    ProjectFolderFilter.Unfiled -> {
                        stringResource(R.string.folder_no_unfiled)
                    }

                    is ProjectFolderFilter.Folder -> {
                        val folder = folders.firstOrNull { it.id == filter.folderId }
                        stringResource(R.string.folder_empty, folder?.name.orEmpty())
                    }

                    ProjectFolderFilter.AllProjects -> {
                        error("Handled above")
                    }
                }
            Text(message)
        }
    }
}

@Composable
private fun FolderFilterRow(
    filter: ProjectFolderFilter,
    folders: List<ProjectFolder>,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = selectedFolderLabel(filter, folders)
    TextButton(
        colors = actionTextButtonColors(),
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = FolderActionMinHeight)
                .folderSelectionSemantics(selectedFilterDescription(filter, folders, selected), selected),
    ) {
        FolderOptionLabel(text = label, selected = selected)
    }
}

@Composable
@Suppress("kotlin:S107") // Kansiorivi näyttää valinta-, järjestys- ja hallintatoiminnot erillisinä.
private fun UserFolderRow(
    folder: ProjectFolder,
    isSelected: Boolean,
    canMoveEarlier: Boolean,
    canMoveLater: Boolean,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val description = selectedFilterDescription(ProjectFolderFilter.Folder(folder.id), listOf(folder), isSelected)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        TextButton(
            colors = actionTextButtonColors(),
            onClick = onSelect,
            enabled = enabled,
            modifier =
                Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .focusProperties { canFocus = true }
                    .heightIn(min = FolderActionMinHeight)
                    .folderSelectionSemantics(description, isSelected),
        ) {
            FolderOptionLabel(text = folder.name, selected = isSelected)
        }
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                enabled = enabled,
                modifier =
                    Modifier
                        .heightIn(min = FolderActionMinHeight)
                        .widthIn(min = FolderActionMinHeight),
            ) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.folder_actions_description, folder.name),
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                FolderMenuItem(
                    label = R.string.folder_rename,
                    folderName = folder.name,
                    enabled = enabled,
                ) {
                    menuExpanded = false
                    onRename()
                }
                FolderMenuItem(
                    label = R.string.folder_move_earlier,
                    folderName = folder.name,
                    enabled = enabled && canMoveEarlier,
                ) {
                    menuExpanded = false
                    onMoveEarlier()
                }
                FolderMenuItem(
                    label = R.string.folder_move_later,
                    folderName = folder.name,
                    enabled = enabled && canMoveLater,
                ) {
                    menuExpanded = false
                    onMoveLater()
                }
                FolderMenuItem(
                    label = R.string.folder_delete,
                    folderName = folder.name,
                    enabled = enabled,
                    isDestructive = true,
                ) {
                    menuExpanded = false
                    onDelete()
                }
            }
        }
    }
}

@Composable
private fun FolderMenuItem(
    label: Int,
    folderName: String,
    enabled: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val labelText = stringResource(label)
    val contentDescriptionText =
        stringResource(
            when (label) {
                R.string.folder_rename -> R.string.folder_rename_description
                R.string.folder_move_earlier -> R.string.folder_move_earlier_description
                R.string.folder_move_later -> R.string.folder_move_later_description
                R.string.folder_delete -> R.string.folder_delete_description
                else -> error("Unsupported folder action")
            },
            folderName,
        )
    DropdownMenuItem(
        text = { Text(labelText) },
        colors =
            if (isDestructive) {
                MenuDefaults.itemColors(textColor = MaterialTheme.colorScheme.error)
            } else {
                MenuDefaults.itemColors()
            },
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = contentDescriptionText },
    )
}

@Composable
private fun DestinationRow(
    label: String,
    description: String,
    onClickLabel: String? = null,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    // CPD-OFF: Kohderivin valintarakenne pidetaan rivin oman semantiikan yhteydessa.
    val selectedDescription =
        if (selected) stringResource(R.string.folder_current_destination, label) else description
    TextButton(
        colors = actionTextButtonColors(),
        onClick = onClick,
        enabled = enabled,
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = FolderActionMinHeight)
                .folderSelectionSemantics(selectedDescription, selected)
                .semantics {
                    onClickLabel?.let { onClick(label = it, action = null) }
                },
    ) {
        FolderOptionLabel(text = label, selected = selected)
    }
    // CPD-ON
}

@Composable
private fun FolderOptionLabel(
    text: String,
    selected: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
            )
        }
    }
}

@Composable
internal fun FolderError(
    message: String,
    onRetry: (() -> Unit)?,
    enabled: Boolean,
) {
    Text(
        text = message,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
    )
    if (onRetry != null) {
        TextButton(
            colors = actionTextButtonColors(),
            onClick = onRetry,
            enabled = enabled,
            modifier = Modifier.heightIn(min = FolderActionMinHeight),
        ) {
            Text(stringResource(R.string.retry))
        }
    }
}

private fun Modifier.folderSelectionSemantics(
    description: String,
    selected: Boolean,
): Modifier =
    semantics {
        contentDescription = description
        this.selected = selected
        role = Role.Button
    }

@Composable
private fun selectedFolderLabel(
    filter: ProjectFolderFilter,
    folders: List<ProjectFolder>,
): String =
    when (filter) {
        ProjectFolderFilter.AllProjects -> stringResource(R.string.all_projects)
        ProjectFolderFilter.Unfiled -> stringResource(R.string.folder_unfiled)
        is ProjectFolderFilter.Folder -> folders.firstOrNull { it.id == filter.folderId }?.name.orEmpty()
    }

@Composable
private fun selectedFilterDescription(
    filter: ProjectFolderFilter,
    folders: List<ProjectFolder>,
    selected: Boolean,
): String {
    val base =
        when (filter) {
            ProjectFolderFilter.AllProjects -> {
                stringResource(R.string.folder_all_projects_description)
            }

            ProjectFolderFilter.Unfiled -> {
                stringResource(R.string.folder_unfiled_description)
            }

            is ProjectFolderFilter.Folder -> {
                stringResource(
                    R.string.folder_user_description,
                    folders.firstOrNull { it.id == filter.folderId }?.name.orEmpty(),
                )
            }
        }
    return if (selected) stringResource(R.string.folder_selected_description, base) else base
}

@Composable
private fun validationErrorMessage(validation: ProjectFolderNameValidationResult): String? =
    when (validation) {
        is ProjectFolderNameValidationResult.Valid -> {
            null
        }

        is ProjectFolderNameValidationResult.Invalid -> {
            when (validation.error) {
                FolderNameValidationError.REQUIRED -> stringResource(R.string.folder_name_required)
                FolderNameValidationError.TOO_LONG -> stringResource(R.string.folder_name_max_length)
                FolderNameValidationError.CONTROL_CHARACTER -> stringResource(R.string.folder_name_invalid)
            }
        }
    }
