package com.finnvek.knittools.ui.screens.project

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.ProjectStartValues
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.ProjectFolder
import com.finnvek.knittools.domain.model.ProjectFolderFilter
import com.finnvek.knittools.domain.model.ProjectFolderMoveDirection
import com.finnvek.knittools.domain.model.ProjectSortOrder
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.proActionAccess
import com.finnvek.knittools.repository.ProjectCreationResult
import com.finnvek.knittools.repository.ProjectFolderMutationResult
import com.finnvek.knittools.ui.components.CollectWithLifecycleEffect
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.ContextualNotice
import com.finnvek.knittools.ui.components.ContinueProjectCard
import com.finnvek.knittools.ui.components.LabeledCounterImageButton
import com.finnvek.knittools.ui.components.ProMarker
import com.finnvek.knittools.ui.components.ProPromptRequest
import com.finnvek.knittools.ui.components.ProPromptSheet
import com.finnvek.knittools.ui.components.ProPromptSource
import com.finnvek.knittools.ui.components.ProjectCard
import com.finnvek.knittools.ui.components.ProjectDetailsMode
import com.finnvek.knittools.ui.components.ProjectDetailsSheet
import com.finnvek.knittools.ui.components.ProjectDetailsValues
import com.finnvek.knittools.ui.components.SectionLabel
import com.finnvek.knittools.ui.components.SelectionAction
import com.finnvek.knittools.ui.components.SelectionActionBar
import com.finnvek.knittools.ui.components.proMarkerDescription
import com.finnvek.knittools.ui.components.workSessionHeroStatusText
import com.finnvek.knittools.ui.components.workSessionStatusText
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.layout.LocalAdaptiveContentSize
import com.finnvek.knittools.ui.layout.contentWidth
import com.finnvek.knittools.ui.navigation.LocalEntryActionsBlocked
import com.finnvek.knittools.ui.screens.counter.ActiveSessionCompletionDialog
import com.finnvek.knittools.ui.screens.counter.ActiveSessionDeletionDialog
import com.finnvek.knittools.ui.theme.ProjectListDimens
import com.finnvek.knittools.ui.theme.actionTextButtonColors
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
@Suppress("kotlin:S3776") // Reitti omistaa listan sheetit, valinnat ja navigointipyynnöt.
fun ProjectListScreen(
    onOpenCounter: (Long) -> Unit,
    onOpenOverview: (Long) -> Unit,
    onUpgradeToPro: () -> Unit = {},
    viewModelProvider: @Composable () -> ProjectListViewModel = { hiltViewModel() },
    onStartupReady: (Boolean) -> Unit = {},
    onOpenTools: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    counterCompletion: ProjectCompletionCelebration? = null,
    onConsumeCounterCompletion: (Long) -> Unit = {},
    createProjectRequestId: String? = null,
    onCreateProjectRequestHandled: (String) -> Unit = {},
) {
    val viewModel = viewModelProvider()
    val content by viewModel.content.collectAsStateWithLifecycle()
    val privacyUpdate by viewModel.showPrivacyUpdate.collectAsStateWithLifecycle(initialValue = false)
    val proState by viewModel.proState.collectAsStateWithLifecycle()
    val proAccessReady by viewModel.proAccessReady.collectAsStateWithLifecycle()
    val listCompletion by viewModel.pendingCompletion.collectAsStateWithLifecycle()
    val completion = counterCompletion ?: listCompletion
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow
        .collectAsState()
    LaunchedEffect(lifecycle) {
        if (lifecycle == Lifecycle.State.RESUMED) viewModel.refreshBackupNoticeDay()
    }
    var handledCreateProjectRequestId by rememberSaveable { mutableStateOf<String?>(null) }
    val createProjectAccess =
        proActionAccess(
            proState = proState,
            ready = proAccessReady && !content.isLoading,
            feature = ProFeature.UNLIMITED_PROJECTS,
            needsEntitlement = content.activeProjectCount >= 1,
        )
    val newProjectLabel = stringResource(R.string.new_project)
    val createProjectDescription = proMarkerDescription(createProjectAccess)
    val active = content.active
    val completed = content.completed
    val activeSession = content.activeSession
    val activeSessionDuration by viewModel.activeSessionDuration.collectAsStateWithLifecycle()
    val pendingCompletionSessionAction by viewModel.pendingCompletionSessionAction.collectAsStateWithLifecycle()
    val pendingDeletionSessionAction by viewModel.pendingDeletionSessionAction.collectAsStateWithLifecycle()
    val continueKnitting = content.continueKnitting
    val latestPhotoUris by viewModel.projectLatestPhotoUris.collectAsStateWithLifecycle()
    val patternNames by viewModel.projectPatternNames.collectAsStateWithLifecycle()
    val showCompleted = content.preferences.showCompletedProjects
    val isMultiSelectMode by viewModel.isMultiSelectMode.collectAsStateWithLifecycle()
    val showFullWelcome =
        !content.isLoading && !content.hasAnyProject && !content.welcomeDismissed && !isMultiSelectMode
    val selectedProjectIds by viewModel.selectedProjectIds.collectAsStateWithLifecycle()
    val sortOrder = content.preferences.projectSortOrder
    val folderState by viewModel.folderState.collectAsStateWithLifecycle()
    val selectedFolderFilter by viewModel.selectedFolderFilter.collectAsStateWithLifecycle()
    val folderLoadingFailed =
        folderState.snapshot == null && folderState.readFailed &&
            selectedFolderFilter != ProjectFolderFilter.AllProjects
    SideEffect { onStartupReady(!content.isLoading || folderLoadingFailed) }
    val hasHiddenCompletedProjects by viewModel.hasHiddenCompletedProjects.collectAsStateWithLifecycle()
    val projectCreationError by viewModel.projectCreationError.collectAsStateWithLifecycle()
    val folders = folderState.snapshot?.folders.orEmpty()
    val memberships = folderState.snapshot?.memberships.orEmpty()
    val selectedActiveCount = active.count { it.id in selectedProjectIds }
    val resources = LocalResources.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val folderSelectorFocus = remember { FocusRequester() }
    var showFoldersSheet by rememberSaveable { mutableStateOf(false) }
    var showFolderNameDialog by rememberSaveable { mutableStateOf(false) }
    var editingFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingFolderName by rememberSaveable { mutableStateOf("") }
    var deletingFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deletionSnapshot = folderState.snapshot
    LaunchedEffect(deletionSnapshot, deletingFolderId, folderState.isLoading) {
        val target = deletingFolderId ?: return@LaunchedEffect
        if (!folderState.isLoading && deletionSnapshot != null && deletionSnapshot.folders.none { it.id == target }) {
            deletingFolderId = null
        }
    }
    var showMoveSheet by rememberSaveable { mutableStateOf(false) }
    var focusFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var focusCreateFolder by rememberSaveable { mutableStateOf(false) }
    var restoreSelectorFocus by rememberSaveable { mutableStateOf(false) }
    var creationFolderId by rememberSaveable { mutableStateOf<Long?>(null) }
    var creationFolderName by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreateProjectDialog by rememberSaveable { mutableStateOf(false) }
    val requestProjectCreation = {
        creationFolderId = (selectedFolderFilter as? ProjectFolderFilter.Folder)?.folderId
        creationFolderName = folders.firstOrNull { it.id == creationFolderId }?.name
        viewModel.requestProjectCreation()
    }
    completion?.let { celebration ->
        val consumeCompletion = {
            if (counterCompletion != null) {
                onConsumeCounterCompletion(celebration.snapshot.eventId)
            } else {
                viewModel.consumeCompletion(celebration.snapshot.eventId)
            }
        }
        ProjectCompletedSheet(
            celebration = celebration,
            onClose = consumeCompletion,
            onNextProject = {
                consumeCompletion()
                requestProjectCreation()
            },
        )
    }
    val projectPromptCount by viewModel.projectCreationPromptCount.collectAsStateWithLifecycle()
    // Kansiovalitsin on yläpalkin otsikko, jota monivalinnassa ei näytetä: fokus palautetaan vasta sen jälkeen.
    LaunchedEffect(restoreSelectorFocus, showMoveSheet, showFoldersSheet, isMultiSelectMode) {
        if (restoreSelectorFocus && !showMoveSheet && !showFoldersSheet && !isMultiSelectMode) {
            withFrameNanos { }
            folderSelectorFocus.requestFocus()
            restoreSelectorFocus = false
        }
    }
    CollectWithLifecycleEffect({ viewModel.folderEvents }) { event ->
        if (!viewModel.ownsFolderEvent(event)) return@CollectWithLifecycleEffect
        when (val result = event.result) {
            is ProjectFolderMutationResult.Created, is ProjectFolderMutationResult.Renamed -> {
                showFolderNameDialog = false
            }

            is ProjectFolderMutationResult.Deleted -> {
                deletingFolderId = null
                val remaining = folders.filterNot { it.id == result.folder.id }
                focusFolderId =
                    remaining.firstOrNull { it.sortOrder >= result.folder.sortOrder }?.id
                        ?: remaining.lastOrNull()?.id
                focusCreateFolder = remaining.isEmpty()
                coroutineScope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.folder_deleted)) }
            }

            is ProjectFolderMutationResult.Assigned,
            is ProjectFolderMutationResult.Unassigned,
            is ProjectFolderMutationResult.ProjectsMoved,
            is ProjectFolderMutationResult.AlreadyAssigned,
            -> {
                val count =
                    when (result) {
                        is ProjectFolderMutationResult.ProjectsMoved -> result.projectIds.size
                        is ProjectFolderMutationResult.AlreadyAssigned -> result.projectIds.size
                        else -> 1
                    }
                showMoveSheet = false
                restoreSelectorFocus = true
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        resources.getQuantityString(R.plurals.folder_moved_projects, count, count),
                    )
                }
            }

            else -> {}
        }
    }
    CollectWithLifecycleEffect({ viewModel.sessionErrors }) { error ->
        coroutineScope.launch { snackbarHostState.showSnackbar(resources.getString(error)) }
    }
    // Luonnin jälkeen navigoi uuteen projektiin
    CollectWithLifecycleEffect({ viewModel.navigateToProject }) { projectId ->
        showCreateProjectDialog = false
        onOpenCounter(projectId)
    }

    CollectWithLifecycleEffect({ viewModel.showCreateProjectDialog }) {
        showCreateProjectDialog = true
    }

    projectPromptCount?.let { count ->
        ProPromptSheet(
            request =
                ProPromptRequest(
                    source = ProPromptSource.Projects,
                    existingProjectCount = count,
                ),
            onDismiss = viewModel::dismissPendingProjectCreation,
            onTrialStarted = viewModel::retryPendingProjectCreation,
            onSeePro = onUpgradeToPro,
        )
    }

    // Multi-select back handler
    BackHandler(enabled = isMultiSelectMode || selectedFolderFilter != ProjectFolderFilter.AllProjects) {
        if (isMultiSelectMode) {
            viewModel.exitMultiSelectMode()
        } else {
            viewModel.selectFolder(ProjectFolderFilter.AllProjects)
        }
    }

    // Dialogi-tilat
    var menuProjectId by rememberSaveable { mutableLongStateOf(0L) }
    var menuProjectName by rememberSaveable { mutableStateOf("") }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showOverflowMenu by rememberSaveable { mutableStateOf(false) }
    var showSortMenu by rememberSaveable { mutableStateOf(false) }
    var showMultiCompleteDialog by rememberSaveable { mutableStateOf(false) }
    var showMultiDeleteDialog by key(selectedProjectIds) { rememberSaveable { mutableStateOf(false) } }
    val hasSelection = selectedProjectIds.isNotEmpty()
    LaunchedEffect(hasSelection) {
        if (!hasSelection) {
            showMultiCompleteDialog = false
            showMoveSheet = false
        }
    }
    ProjectListDialogs(
        state =
            ProjectListDialogState(
                showDeleteDialog = showDeleteDialog,
                deleteProjectName = menuProjectName,
                showMultiCompleteDialog = showMultiCompleteDialog && hasSelection,
                selectedCount = selectedProjectIds.size,
                selectedActiveCount = selectedActiveCount,
                showMultiDeleteDialog = showMultiDeleteDialog && hasSelection,
            ),
        actions =
            ProjectListDialogActions(
                onDeleteConfirm = {
                    viewModel.deleteProject(menuProjectId)
                    showDeleteDialog = false
                },
                onDeleteDismiss = { showDeleteDialog = false },
                onMultiCompleteConfirm = {
                    viewModel.completeSelectedProjects()
                    showMultiCompleteDialog = false
                },
                onMultiCompleteDismiss = { showMultiCompleteDialog = false },
                onMultiDeleteConfirm = {
                    viewModel.deleteSelectedProjects()
                    showMultiDeleteDialog = false
                },
                onMultiDeleteDismiss = { showMultiDeleteDialog = false },
            ),
    )

    pendingCompletionSessionAction?.let { pending ->
        ActiveSessionCompletionDialog(
            onSave = { viewModel.resolvePendingCompletion(saveSession = true, expectedSession = pending.session) },
            onDiscard = { viewModel.resolvePendingCompletion(saveSession = false, expectedSession = pending.session) },
            onCancel = viewModel::cancelPendingCompletion,
        )
    }

    pendingDeletionSessionAction?.let { pending ->
        ActiveSessionDeletionDialog(
            onDiscardAndDelete = { viewModel.resolvePendingDeletion(pending.session) },
            onCancel = viewModel::cancelPendingDeletion,
        )
    }

    val attemptId = rememberSaveable(showCreateProjectDialog) { UUID.randomUUID().toString() }
    if (showCreateProjectDialog && !content.isLoading) {
        val destinationMissing = projectCreationError == ProjectCreationResult.FolderMissing
        LaunchedEffect(destinationMissing) {
            if (destinationMissing) {
                creationFolderId = null
                creationFolderName = null
            }
        }
        ProjectDetailsSheet(
            title = stringResource(R.string.new_project_details_title),
            confirmText = stringResource(R.string.create_project),
            initialValues =
                ProjectDetailsValues(
                    name = "",
                    craftType = content.preferences.lastProjectCraftType,
                    mainCounterLabelType = content.preferences.lastProjectCraftType.defaultMainCounterLabelType(),
                    mainCounterCustomLabel = null,
                ),
            mode = ProjectDetailsMode.Create,
            showPreview = !content.hasAnyProject,
            onConfirm = { values ->
                viewModel.createProject(
                    values.name,
                    values.craftType,
                    values.mainCounterLabelType,
                    values.mainCounterCustomLabel,
                    targetFolderId = creationFolderId,
                    startValues = ProjectStartValues(values.initialCount, values.targetRows),
                    attemptId = attemptId,
                )
            },
            onDismiss = {
                viewModel.projectCreationDismissed()
                showCreateProjectDialog = false
            },
            // Kohdekansio kerrotaan vain, kun kansioita on; ilman niitä "Unfiled" hämmensi uutta käyttäjää.
            destinationText =
                if (folders.isNotEmpty() || destinationMissing) {
                    stringResource(
                        R.string.folder_project_creation_destination,
                        creationFolderName ?: stringResource(R.string.folder_unfiled),
                    )
                } else {
                    null
                },
            errorMessage =
                if (destinationMissing) {
                    stringResource(R.string.folder_missing)
                } else {
                    null
                },
        )
    }

    if (showFoldersSheet) {
        ProjectFoldersSheet(
            folders = folders,
            selectedFilter = selectedFolderFilter,
            isLoading = folderState.isLoading,
            errorMessage =
                if (folderState.readFailed) {
                    stringResource(R.string.folder_load_error)
                } else {
                    folderState.mutationError?.let { stringResource(it.errorResource(R.string.folder_reorder_error)) }
                },
            isMutating = folderState.isMutating,
            onSelectFilter = {
                viewModel.selectFolder(it)
                showFoldersSheet = false
                restoreSelectorFocus = true
            },
            onCreateFolder = {
                viewModel.clearFolderError(isNameEdit = true)
                editingFolderId = null
                editingFolderName = ""
                showFolderNameDialog = true
            },
            onRenameFolder = { id ->
                viewModel.clearFolderError(isNameEdit = true)
                editingFolderId = id
                editingFolderName = folders.firstOrNull { it.id == id }?.name.orEmpty()
                showFolderNameDialog = true
            },
            onMoveEarlier = { viewModel.moveFolder(it, ProjectFolderMoveDirection.EARLIER) },
            onMoveLater = { viewModel.moveFolder(it, ProjectFolderMoveDirection.LATER) },
            onDeleteFolder = {
                viewModel.clearFolderError()
                focusFolderId = null
                focusCreateFolder = false
                deletingFolderId = it
            },
            onRetry = if (folderState.readFailed) viewModel::retryFolderLoading else null,
            onDismiss = {
                showFoldersSheet = false
                restoreSelectorFocus = true
            },
            focusFolderId = focusFolderId,
            focusCreateFolder = focusCreateFolder,
        )
    }
    if (showFolderNameDialog) {
        ProjectFolderNameDialog(
            folderId = editingFolderId,
            initialName = editingFolderName,
            canRetryError = folderState.nameError == ProjectFolderMutationResult.PersistenceFailure,
            errorMessage =
                folderState.nameError?.let {
                    stringResource(
                        it.errorResource(
                            if (editingFolderId == null) {
                                R.string.folder_create_error
                            } else {
                                R.string.folder_rename_error
                            },
                        ),
                    )
                },
            isSaving = folderState.isMutating,
            onConfirm = { name ->
                val id = editingFolderId
                if (id == null) viewModel.createFolder(name) else viewModel.renameFolder(id, name)
            },
            onDismiss = {
                viewModel.clearFolderError(isNameEdit = true)
                showFolderNameDialog = false
            },
            onClearError = { viewModel.clearFolderError(isNameEdit = true) },
        )
    }
    deletingFolderId?.let { id ->
        folders.firstOrNull { it.id == id }?.let { folder ->
            DeleteProjectFolderDialog(
                folder = folder,
                assignedProjectCount = memberships.count { it.folderId == id },
                isDeleting = folderState.isMutating,
                errorMessage =
                    folderState.mutationError?.let {
                        stringResource(
                            it.errorResource(R.string.folder_delete_error),
                        )
                    },
                onConfirm = { viewModel.deleteFolder(id) },
                onDismiss = { deletingFolderId = null },
            )
        }
    }
    if (showMoveSheet && hasSelection) {
        val selectedMemberships = memberships.filter { it.projectId in selectedProjectIds }
        val destinations = selectedMemberships.map { it.folderId }.toSet()
        MoveToFolderSheet(
            projectCount = selectedProjectIds.size,
            currentFolderId = destinations.singleOrNull(),
            hasCommonDestination = destinations.size == 1 && selectedMemberships.size == selectedProjectIds.size,
            folders = folders,
            isLoading = folderState.isLoading,
            errorMessage =
                when {
                    folderState.readFailed -> {
                        stringResource(R.string.folder_load_error)
                    }

                    folderState.mutationError == ProjectFolderMutationResult.PersistenceFailure -> {
                        pluralStringResource(
                            R.plurals.folder_move_projects_error,
                            selectedProjectIds.size,
                            selectedProjectIds.size,
                        )
                    }

                    else -> {
                        folderState.mutationError?.let {
                            stringResource(
                                it.errorResource(R.string.folder_move_error),
                            )
                        }
                    }
                },
            isMoving = folderState.isMutating,
            onMoveToFolder = viewModel::moveSelectedProjects,
            onRetry = viewModel::retryFolderMove,
            onDismiss = {
                showMoveSheet = false
                restoreSelectorFocus = true
            },
        )
    }

    val modalOpen =
        listOf(
            isMultiSelectMode,
            showFoldersSheet,
            showFolderNameDialog,
            deletingFolderId != null,
            showMoveSheet,
            showCreateProjectDialog,
            projectPromptCount != null,
            projectCreationError != null,
            pendingCompletionSessionAction != null,
            pendingDeletionSessionAction != null,
            activeSession?.needsRecoveryReview == true,
            showDeleteDialog,
            showOverflowMenu,
            showSortMenu,
            showMultiCompleteDialog,
            showMultiDeleteDialog,
            completion != null,
            snackbarHostState.currentSnackbarData != null,
        ).any { it }
    val creationDataReady =
        !content.isLoading &&
            (
                selectedFolderFilter !is ProjectFolderFilter.Folder ||
                    (!folderState.isLoading && folderState.snapshot != null)
            )
    val creationReady = lifecycle == Lifecycle.State.RESUMED && creationDataReady && proAccessReady
    val creationBlocked = modalOpen || LocalEntryActionsBlocked.current || folderState.isMutating
    LaunchedEffect(createProjectRequestId, creationReady, creationBlocked) {
        val requestId = createProjectRequestId
        if (requestId == null || requestId == handledCreateProjectRequestId || !creationReady || creationBlocked) {
            return@LaunchedEffect
        }
        handledCreateProjectRequestId = requestId
        onCreateProjectRequestHandled(requestId)
        requestProjectCreation()
    }
    val newProjectButton: @Composable (Dp, Modifier) -> Unit = { visualSize, buttonModifier ->
        LabeledCounterImageButton(
            imageRes = R.drawable.counter_plus_button,
            label = newProjectLabel,
            visualSize = visualSize,
            onClick = requestProjectCreation,
            enabled = creationDataReady,
            badgeContentDescription = createProjectDescription,
            badge = createProjectDescription?.let { { ProMarker(createProjectAccess) } },
            modifier = buttonModifier,
        )
    }
    // Matalassa ikkunassa luontipainike on yläpalkissa; kelluvana se peitti listan ainoan näkyvän rivin.
    val createButtonInTopBar = LocalAdaptiveContentSize.current.isCompactHeight
    val showCreateButton = !isMultiSelectMode && !showFullWelcome
    val showBackupNotice = content.showBackupNotice && !modalOpen
    val showPrivacyUpdate =
        privacyUpdate && lifecycle == Lifecycle.State.RESUMED && !creationBlocked && createProjectRequestId == null
    val createButtonInFooter = showCreateButton && !createButtonInTopBar && (showBackupNotice || showPrivacyUpdate)
    val showFloatingCreateButton = showCreateButton && !createButtonInTopBar && !createButtonInFooter
    Scaffold(
        modifier = Modifier.fillMaxSize().wrapContentWidth().contentWidth(ContentWidthPolicy.ListDetail),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProjectListTopBar(
                state =
                    ProjectListTopBarState(
                        isMultiSelectMode = isMultiSelectMode,
                        selectedCount = selectedProjectIds.size,
                        canSelectAll =
                            active.any { it.id !in selectedProjectIds } ||
                                (showCompleted && completed.any { it.id !in selectedProjectIds }),
                        showCompleted = showCompleted,
                        sortOrder = sortOrder,
                        showOverflowMenu = showOverflowMenu,
                        showSortMenu = showSortMenu,
                    ),
                actions =
                    ProjectListTopBarActions(
                        onExitMultiSelect = { viewModel.exitMultiSelectMode() },
                        onSelectAll = { viewModel.selectAllProjects() },
                        onShowOverflowMenu = { showOverflowMenu = true },
                        onDismissOverflowMenu = { showOverflowMenu = false },
                        onEnterMultiSelect = {
                            showOverflowMenu = false
                            viewModel.enterMultiSelectMode()
                        },
                        onShowSortMenu = {
                            showOverflowMenu = false
                            showSortMenu = true
                        },
                        onDismissSortMenu = { showSortMenu = false },
                        onToggleShowCompleted = { viewModel.toggleShowCompleted() },
                        onSortOrderChange = { order ->
                            viewModel.setSortOrder(order)
                            showSortMenu = false
                        },
                    ),
                // Valittu kansio on näytön otsikko kuten Insightsin aikaväli: alanavigaatio kertoo jo
                // että ollaan Projectsissa, ja erillinen linkki otsikon alla kellui irrallaan.
                folderTitle = {
                    ProjectFolderSelector(
                        selectedFilter = selectedFolderFilter,
                        folders = folders,
                        onClick = {
                            viewModel.clearFolderError()
                            focusFolderId = null
                            focusCreateFolder = false
                            showFoldersSheet = true
                        },
                        enabled = !folderState.isMutating,
                        focusRequester = folderSelectorFocus,
                    )
                },
                createAction =
                    if (showCreateButton && createButtonInTopBar) {
                        {
                            newProjectButton(
                                ProjectListDimens.CreateButtonTopBarVisualSize,
                                Modifier.padding(end = ProjectListDimens.CreateButtonTopBarEndPadding),
                            )
                        }
                    } else {
                        null
                    },
            )
        },
        bottomBar = {
            if (createButtonInFooter) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomEnd) {
                    newProjectButton(
                        ProjectListDimens.CreateButtonVisualSize,
                        Modifier.padding(ProjectListDimens.CreateButtonMargin),
                    )
                }
            } else {
                MultiSelectBottomBar(
                    isMultiSelectMode = isMultiSelectMode,
                    hasSelection = selectedProjectIds.isNotEmpty(),
                    hasActiveSelection = selectedActiveCount > 0,
                    onMove = {
                        viewModel.clearFolderError()
                        showMoveSheet = true
                    },
                    onComplete = { showMultiCompleteDialog = true },
                    onDelete = { showMultiDeleteDialog = true },
                )
            }
        },
    ) { padding ->
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            ProjectListContent(
                showFloatingCreateButton = showFloatingCreateButton,
                state =
                    ProjectListContentState(
                        active = active,
                        completed = completed,
                        continueKnitting = continueKnitting,
                        latestPhotoUris = latestPhotoUris,
                        patternNames = patternNames,
                        showCompleted = showCompleted,
                        isMultiSelectMode = isMultiSelectMode,
                        selectedProjectIds = selectedProjectIds,
                        activeSessionProjectId = activeSession?.projectId,
                        activeSessionNeedsReview = activeSession?.needsRecoveryReview == true,
                        activeSessionDurationSeconds =
                            activeSessionDuration?.takeIf { it.first == activeSession?.sessionToken }?.second ?: 0L,
                        selectedFolderFilter = selectedFolderFilter,
                        folders = folders,
                        hasHiddenCompletedProjects = hasHiddenCompletedProjects,
                        isLoading = content.isLoading,
                        folderLoadingFailed = folderLoadingFailed,
                        hasAnyProject = content.hasAnyProject,
                        showBackupNotice = showBackupNotice,
                        showPrivacyUpdate = showPrivacyUpdate,
                        welcomeDismissed = content.welcomeDismissed,
                        lastCraftType = content.preferences.lastProjectCraftType,
                        proState = proState,
                        proAccessReady = proAccessReady && !content.isLoading,
                    ),
                actions =
                    ProjectListContentActions(
                        onOpenCounter = onOpenCounter,
                        onOpenOverview = onOpenOverview,
                        onToggleSelection = { viewModel.toggleProjectSelection(it) },
                        onEnterMultiSelect = { viewModel.enterMultiSelectMode(it) },
                        onShowCompleted = viewModel::toggleShowCompleted,
                        onRetryFolderLoading = viewModel::retryFolderLoading,
                        onCreateProject = requestProjectCreation,
                        onDismissWelcome = viewModel::dismissWelcome,
                        onOpenTools = { viewModel.chooseWelcomeTools(onOpenTools) },
                        onDemoUsed = viewModel::recordWelcomeDemoUsed,
                        onOpenPro = onUpgradeToPro,
                        onOpenBackup = onOpenBackup,
                        onDismissBackupNotice = viewModel::dismissBackupNotice,
                        onDismissPrivacyUpdate = viewModel::dismissPrivacyUpdate,
                        onPrivacySettings = {
                            viewModel.dismissPrivacyUpdate()
                            onOpenSettings()
                        },
                        onDeleteSwipe = { id, name ->
                            menuProjectId = id
                            menuProjectName = name
                            showDeleteDialog = true
                        },
                    ),
            )

            // Täysi aloitusnäkymä sisältää saman luontipainikkeen listan sisällä.
            if (showFloatingCreateButton) {
                newProjectButton(
                    ProjectListDimens.CreateButtonVisualSize,
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(ProjectListDimens.CreateButtonMargin),
                )
            }
        }
    }
}

// Data-luokat ProjectListDialogs-parametrien ryhmittelyyn (S107)
data class ProjectListDialogState(
    val showDeleteDialog: Boolean,
    val deleteProjectName: String,
    val showMultiCompleteDialog: Boolean,
    val selectedCount: Int,
    val showMultiDeleteDialog: Boolean,
    val selectedActiveCount: Int = selectedCount,
)

data class ProjectListDialogActions(
    val onDeleteConfirm: () -> Unit,
    val onDeleteDismiss: () -> Unit,
    val onMultiCompleteConfirm: () -> Unit,
    val onMultiCompleteDismiss: () -> Unit,
    val onMultiDeleteConfirm: () -> Unit,
    val onMultiDeleteDismiss: () -> Unit,
)

@Composable
private fun ProjectListDialogs(
    state: ProjectListDialogState,
    actions: ProjectListDialogActions,
) {
    if (state.showDeleteDialog) {
        DeleteProjectDialog(
            projectName = state.deleteProjectName,
            onConfirm = actions.onDeleteConfirm,
            onDismiss = actions.onDeleteDismiss,
        )
    }

    if (state.showMultiCompleteDialog) {
        MultiCompleteDialog(
            selectedCount = state.selectedActiveCount,
            onConfirm = actions.onMultiCompleteConfirm,
            onDismiss = actions.onMultiCompleteDismiss,
        )
    }

    if (state.showMultiDeleteDialog) {
        MultiDeleteDialog(
            selectedCount = state.selectedCount,
            onConfirm = actions.onMultiDeleteConfirm,
            onDismiss = actions.onMultiDeleteDismiss,
        )
    }
}

@Composable
private fun MultiCompleteDialog(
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
                    R.string.complete_project_title
                } else {
                    R.string.complete_projects_title
                },
            ),
        message = pluralStringResource(R.plurals.complete_n_projects, selectedCount, selectedCount),
        confirmText = stringResource(R.string.complete_project),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@Composable
private fun MultiDeleteDialog(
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
                    R.string.delete_project_title
                } else {
                    R.string.delete_projects_title
                },
            ),
        message = pluralStringResource(R.plurals.delete_n_projects, selectedCount, selectedCount),
        confirmText = stringResource(R.string.delete_project),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

// Data-luokat ProjectListTopBar-parametrien ryhmittelyyn (S107)
data class ProjectListTopBarState(
    val isMultiSelectMode: Boolean,
    val selectedCount: Int,
    val canSelectAll: Boolean,
    val showCompleted: Boolean,
    val sortOrder: ProjectSortOrder,
    val showOverflowMenu: Boolean,
    val showSortMenu: Boolean,
)

data class ProjectListTopBarActions(
    val onExitMultiSelect: () -> Unit,
    val onSelectAll: () -> Unit,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    val onShowOverflowMenu: () -> Unit,
    val onDismissOverflowMenu: () -> Unit,
    val onEnterMultiSelect: () -> Unit,
    val onShowSortMenu: () -> Unit,
    val onDismissSortMenu: () -> Unit,
    val onToggleShowCompleted: () -> Unit,
    val onSortOrderChange: (ProjectSortOrder) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
// CPD-ON
@Composable
private fun ProjectListTopBar(
    state: ProjectListTopBarState,
    actions: ProjectListTopBarActions,
    folderTitle: @Composable () -> Unit,
    createAction: (@Composable () -> Unit)? = null,
) {
    TopAppBar(
        title = {
            if (state.isMultiSelectMode) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.n_selected, state.selectedCount),
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    TextButton(
                        colors = actionTextButtonColors(),
                        onClick = actions.onSelectAll,
                        enabled = state.canSelectAll,
                    ) {
                        Text(stringResource(R.string.select_all))
                    }
                }
            } else {
                folderTitle()
            }
        },
        navigationIcon = {
            if (state.isMultiSelectMode) {
                IconButton(onClick = actions.onExitMultiSelect) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cancel),
                    )
                }
            }
        },
        actions = {
            createAction?.invoke()
            if (!state.isMultiSelectMode) {
                OverflowMenuWithSort(
                    state =
                        OverflowMenuState(
                            showOverflowMenu = state.showOverflowMenu,
                            showSortMenu = state.showSortMenu,
                            showCompleted = state.showCompleted,
                            sortOrder = state.sortOrder,
                        ),
                    actions =
                        OverflowMenuActions(
                            onShowOverflowMenu = actions.onShowOverflowMenu,
                            onDismissOverflowMenu = actions.onDismissOverflowMenu,
                            onEnterMultiSelect = actions.onEnterMultiSelect,
                            onShowSortMenu = actions.onShowSortMenu,
                            onDismissSortMenu = actions.onDismissSortMenu,
                            onToggleShowCompleted = actions.onToggleShowCompleted,
                            onSortOrderChange = actions.onSortOrderChange,
                        ),
                )
            }
        },
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
            ),
    )
}

// Data-luokat OverflowMenuWithSort-parametrien ryhmittelyyn (S107)
data class OverflowMenuState(
    val showOverflowMenu: Boolean,
    val showSortMenu: Boolean,
    val showCompleted: Boolean,
    val sortOrder: ProjectSortOrder,
)

data class OverflowMenuActions(
    val onShowOverflowMenu: () -> Unit,
    val onDismissOverflowMenu: () -> Unit,
    val onEnterMultiSelect: () -> Unit,
    val onShowSortMenu: () -> Unit,
    val onDismissSortMenu: () -> Unit,
    val onToggleShowCompleted: () -> Unit,
    val onSortOrderChange: (ProjectSortOrder) -> Unit,
)

@Composable
private fun OverflowMenuWithSort(
    state: OverflowMenuState,
    actions: OverflowMenuActions,
) {
    Box {
        IconButton(onClick = actions.onShowOverflowMenu) {
            Icon(
                Icons.Filled.MoreVert,
                contentDescription = stringResource(R.string.more_options),
            )
        }
        DropdownMenu(
            expanded = state.showOverflowMenu && !state.showSortMenu,
            onDismissRequest = actions.onDismissOverflowMenu,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.select_projects)) },
                onClick = actions.onEnterMultiSelect,
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.sort_by)) },
                onClick = actions.onShowSortMenu,
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.showCompleted) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        Text(text = stringResource(R.string.show_completed))
                    }
                },
                modifier = Modifier.semantics { selected = state.showCompleted },
                onClick = actions.onToggleShowCompleted,
                contentPadding = PaddingValues(horizontal = 12.dp),
            )
        }
        // Lajittelu-alivalikko
        SortSubMenu(
            expanded = state.showSortMenu,
            sortOrder = state.sortOrder,
            onDismiss = actions.onDismissSortMenu,
            onSortOrderChange = actions.onSortOrderChange,
        )
    }
}

@Composable
private fun SortSubMenu(
    expanded: Boolean,
    sortOrder: ProjectSortOrder,
    onDismiss: () -> Unit,
    onSortOrderChange: (ProjectSortOrder) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        SortMenuItem(
            label = stringResource(R.string.sort_name),
            selected = sortOrder == ProjectSortOrder.NAME,
            onClick = { onSortOrderChange(ProjectSortOrder.NAME) },
        )
        SortMenuItem(
            label = stringResource(R.string.sort_last_updated),
            selected = sortOrder == ProjectSortOrder.UPDATED,
            onClick = { onSortOrderChange(ProjectSortOrder.UPDATED) },
        )
        SortMenuItem(
            label = stringResource(R.string.sort_created_date),
            selected = sortOrder == ProjectSortOrder.CREATED,
            onClick = { onSortOrderChange(ProjectSortOrder.CREATED) },
        )
    }
}

@Composable
private fun SortMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        modifier = Modifier.semantics { this.selected = selected },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                Text(text = label)
            }
        },
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp),
    )
}

@Composable
private fun MultiSelectBottomBar(
    isMultiSelectMode: Boolean,
    hasSelection: Boolean,
    hasActiveSelection: Boolean,
    onMove: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit,
) {
    SelectionActionBar(
        visible = isMultiSelectMode && hasSelection,
        actions =
            listOf(
                SelectionAction(stringResource(R.string.selection_action_move), onMove),
                SelectionAction(
                    stringResource(R.string.selection_action_complete),
                    onComplete,
                    enabled = hasActiveSelection,
                ),
                SelectionAction(stringResource(R.string.delete_project), onDelete, destructive = true),
            ),
    )
}

// Data-luokat ProjectListContent-parametrien ryhmittelyyn (S107)
@Immutable
data class ProjectListContentState(
    val active: List<CounterProject>,
    val completed: List<CounterProject>,
    val continueKnitting: ContinueKnittingProject?,
    val latestPhotoUris: Map<Long, String>,
    val patternNames: Map<Long, String>,
    val showCompleted: Boolean,
    val isMultiSelectMode: Boolean,
    val selectedProjectIds: Set<Long>,
    val activeSessionProjectId: Long?,
    val activeSessionNeedsReview: Boolean,
    val activeSessionDurationSeconds: Long,
    val selectedFolderFilter: ProjectFolderFilter = ProjectFolderFilter.AllProjects,
    val folders: List<ProjectFolder> = emptyList(),
    val hasHiddenCompletedProjects: Boolean = false,
    val isLoading: Boolean = false,
    val folderLoadingFailed: Boolean = false,
    val hasAnyProject: Boolean = true,
    val showBackupNotice: Boolean = false,
    val showPrivacyUpdate: Boolean = false,
    val welcomeDismissed: Boolean = false,
    val lastCraftType: CraftType = CraftType.KNITTING,
    val proState: ProState = ProState(),
    val proAccessReady: Boolean = false,
)

// CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
data class ProjectListContentActions(
    val onOpenCounter: (Long) -> Unit,
    val onOpenOverview: (Long) -> Unit,
    val onToggleSelection: (Long) -> Unit,
    val onEnterMultiSelect: (Long) -> Unit,
    // CPD-ON
    val onDeleteSwipe: (Long, String) -> Unit,
    val onShowCompleted: () -> Unit = {},
    val onRetryFolderLoading: () -> Unit = {},
    val onCreateProject: () -> Unit = {},
    val onDismissWelcome: () -> Unit = {},
    val onOpenTools: () -> Unit = {},
    val onDemoUsed: () -> Unit = {},
    val onOpenPro: () -> Unit = {},
    val onOpenBackup: () -> Unit = {},
    val onDismissBackupNotice: () -> Unit = {},
    val onDismissPrivacyUpdate: () -> Unit = {},
    val onPrivacySettings: () -> Unit = {},
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("kotlin:S3776") // Lista kokoaa tarkoituksella hero-, active- ja completed-sektiot samaan composableen
private fun ProjectListContent(
    state: ProjectListContentState,
    actions: ProjectListContentActions,
    showFloatingCreateButton: Boolean,
) {
    val isHeroVisible = !state.isMultiSelectMode && state.continueKnitting != null
    val heroProjectId = state.continueKnitting?.projectId
    val visibleActiveProjects =
        if (isHeroVisible) {
            state.active.filterNot { it.id == heroProjectId }
        } else {
            state.active
        }

    // Leveällä näytöllä kortit kahdessa sarakkeessa: yksi 808 dp:n kortti jätti sisällön vasempaan 200 dp:hen.
    BoxWithConstraints {
        val columns = projectListColumns(maxWidth - ProjectListDimens.ScreenHorizontalPadding * 2)
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            horizontalArrangement = Arrangement.spacedBy(ProjectListDimens.CardSpacing),
            contentPadding =
                PaddingValues(
                    start = ProjectListDimens.ScreenHorizontalPadding,
                    top = ProjectListDimens.ListTopPadding,
                    end = ProjectListDimens.ScreenHorizontalPadding,
                    bottom =
                        if (showFloatingCreateButton) {
                            ProjectListDimens.ListBottomPaddingWithCreateButton
                        } else {
                            ProjectListDimens.ListBottomPadding
                        },
                ),
        ) {
            if (state.folderLoadingFailed) {
                fullWidthItem {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FolderError(
                            message = stringResource(R.string.folder_load_error),
                            onRetry = actions.onRetryFolderLoading,
                            enabled = true,
                        )
                    }
                }
                return@LazyVerticalGrid
            }
            if (state.isLoading) {
                fullWidthItem { Text(stringResource(R.string.folder_loading)) }
                return@LazyVerticalGrid
            }
            if (!state.hasAnyProject && !state.isMultiSelectMode) {
                fullWidthItem {
                    ProjectsStartState(
                        compact = state.welcomeDismissed,
                        lastCraftType = state.lastCraftType,
                        onCreateProject = actions.onCreateProject,
                        onDismiss = actions.onDismissWelcome,
                        onTools = actions.onOpenTools,
                        onDemoUsed = actions.onDemoUsed,
                        onOpenPro = actions.onOpenPro,
                        proState = state.proState,
                        proAccessReady = state.proAccessReady,
                    )
                }
                privacyUpdateItem(state, actions)
                return@LazyVerticalGrid
            }
            if (state.selectedFolderFilter != ProjectFolderFilter.AllProjects &&
                state.active.isEmpty() &&
                state.completed.isEmpty()
            ) {
                fullWidthItem {
                    ProjectFolderEmptyState(
                        filter = state.selectedFolderFilter,
                        folders = state.folders,
                        hasHiddenCompletedProjects = state.hasHiddenCompletedProjects,
                        onShowCompleted = actions.onShowCompleted,
                    )
                }
                if (state.showBackupNotice) {
                    fullWidthItem(key = "backup-notice") {
                        BackupNotice(actions.onDismissBackupNotice, actions.onOpenBackup)
                    }
                }
                privacyUpdateItem(state, actions)
                return@LazyVerticalGrid
            }
            // Continue Knitting -herokortti (ei multi-select-tilassa)
            if (!state.isMultiSelectMode) {
                state.continueKnitting?.let { ck ->
                    fullWidthItem {
                        val hasSession = ck.projectId == state.activeSessionProjectId
                        ContinueProjectCard(
                            project =
                                CounterProject(
                                    id = ck.projectId,
                                    name = ck.name,
                                    count = ck.count,
                                    sectionName = ck.sectionName,
                                    targetRows = ck.targetRows,
                                    craftType = ck.craftType,
                                    mainCounterLabelType = ck.mainCounterLabelType,
                                    mainCounterCustomLabel = ck.mainCounterCustomLabel,
                                    nextStep = ck.nextStep,
                                ),
                            sessionStatus =
                                workSessionHeroStatusText(
                                    hasSession,
                                    state.activeSessionNeedsReview,
                                    state.activeSessionDurationSeconds,
                                ),
                            // Heron runko avaa projektinäkymän kuten projektikortit; jatka-nappi avaa laskurin.
                            onClick = { actions.onOpenOverview(ck.projectId) },
                            onClickLabel = stringResource(R.string.project_card_open_overview_action),
                            onOpenCounter = { actions.onOpenCounter(ck.projectId) },
                            showProgressPercent = true,
                            showResumption = true,
                            photoUri = state.latestPhotoUris[ck.projectId],
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }

            if (visibleActiveProjects.isNotEmpty() || !isHeroVisible) {
                fullWidthItem {
                    // Lukumäärä sisältää myös heron projektin: se on aktiivinen, vaikka sillä ei ole omaa korttia.
                    ProjectSectionLabel(
                        text = stringResource(R.string.section_active),
                        count = state.active.size,
                    )
                }

                if (visibleActiveProjects.isEmpty()) {
                    fullWidthItem {
                        Text(
                            text = stringResource(R.string.no_active_projects),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else {
                    itemsIndexed(
                        items = visibleActiveProjects,
                        key = { _, project -> project.id },
                    ) { index, project ->
                        // Ruudukon solu pinoaa lapsensa päällekkäin, joten väli tarvitsee oman sarakkeensa.
                        Column {
                            ProjectListItem(
                                project = project,
                                state = state,
                                actions = actions,
                                patternName = state.patternNames[project.id],
                                statusText =
                                    workSessionStatusText(
                                        project.id == state.activeSessionProjectId,
                                        project.id == state.activeSessionProjectId && state.activeSessionNeedsReview,
                                    ),
                            )
                            if (index / columns < visibleActiveProjects.lastIndex / columns) {
                                Spacer(modifier = Modifier.height(ProjectListDimens.CardSpacing))
                            }
                        }
                    }
                }
            }

            if (state.showBackupNotice) {
                fullWidthItem(key = "backup-notice") {
                    BackupNotice(actions.onDismissBackupNotice, actions.onOpenBackup)
                }
            }

            privacyUpdateItem(state, actions)

            // Completed-osio (näytetään vain kun toggle päällä)
            if (state.showCompleted) {
                fullWidthItem {
                    ProjectSectionLabel(
                        text = stringResource(R.string.section_completed),
                        count = state.completed.size,
                    )
                }

                if (state.completed.isEmpty()) {
                    fullWidthItem {
                        Text(
                            text = stringResource(R.string.no_completed_projects),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                } else {
                    itemsIndexed(
                        items = state.completed,
                        key = { _, project -> project.id },
                    ) { index, project ->
                        val completedDescription = stringResource(R.string.project_status_completed)
                        Column {
                            ProjectListItem(
                                project = project.copy(count = project.totalRows ?: project.count),
                                state = state,
                                actions = actions,
                                patternName = project.patternName,
                                modifier = Modifier.semantics { stateDescription = completedDescription },
                            )
                            if (index / columns < state.completed.lastIndex / columns) {
                                Spacer(modifier = Modifier.height(ProjectListDimens.CardSpacing))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.privacyUpdateItem(
    state: ProjectListContentState,
    actions: ProjectListContentActions,
) {
    if (state.showPrivacyUpdate) {
        fullWidthItem(key = "privacy-update") {
            ContextualNotice(
                message = R.string.projects_privacy_update,
                action = R.string.settings,
                onDismiss = actions.onDismissPrivacyUpdate,
                onAction = actions.onPrivacySettings,
            )
        }
    }
}

@Composable
internal fun BackupNotice(
    onDismiss: () -> Unit,
    onBackup: () -> Unit,
) {
    ContextualNotice(
        message = R.string.projects_backup_notice,
        action = R.string.projects_backup_notice_action,
        onDismiss = onDismiss,
        onAction = onBackup,
    )
}

internal fun projectListColumns(listWidth: Dp): Int = if (listWidth >= ProjectListDimens.TwoColumnMinWidth) 2 else 1

private fun LazyGridScope.fullWidthItem(
    key: Any? = null,
    content: @Composable LazyGridItemScope.() -> Unit,
) = item(key = key, span = { GridItemSpan(maxLineSpan) }, content = content)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectListItem(
    project: CounterProject,
    state: ProjectListContentState,
    actions: ProjectListContentActions,
    patternName: String?,
    modifier: Modifier = Modifier,
    statusText: String? = null,
) {
    ProjectCard(
        project = project,
        photoUri = state.latestPhotoUris[project.id],
        modifier = modifier,
        onClick = {
            if (state.isMultiSelectMode) {
                actions.onToggleSelection(project.id)
            } else {
                actions.onOpenOverview(project.id)
            }
        },
        onLongClick =
            if (state.isMultiSelectMode) {
                null
            } else {
                { actions.onEnterMultiSelect(project.id) }
            },
        patternName = patternName,
        selected = (project.id in state.selectedProjectIds).takeIf { state.isMultiSelectMode },
        onToggleSelection = { actions.onToggleSelection(project.id) },
        statusText = statusText,
    )
}

@Composable
private fun ProjectSectionLabel(
    text: String,
    count: Int,
) {
    SectionLabel(
        text = stringResource(R.string.project_section_count_format, text, count),
        modifier =
            Modifier.padding(
                top = ProjectListDimens.SectionTopSpacing,
                bottom = ProjectListDimens.SectionBottomSpacing,
            ),
    )
}

@Composable
private fun DeleteProjectDialog(
    projectName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = stringResource(R.string.delete_project_title),
        message = stringResource(R.string.delete_project_message, projectName),
        confirmText = stringResource(R.string.delete_project),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
