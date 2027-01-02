package com.finnvek.knittools.ui.screens.project

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.domain.calculator.ProjectStartValues
import com.finnvek.knittools.domain.model.ActiveWorkSession
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProjectCompletionSnapshot
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.domain.model.ProjectFolderFilter
import com.finnvek.knittools.domain.model.ProjectFolderMoveDirection
import com.finnvek.knittools.domain.model.ProjectSortOrder
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.repository.ActiveSessionCompletionChoice
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.OnboardingState
import com.finnvek.knittools.repository.OnboardingStateRepository
import com.finnvek.knittools.repository.ProgressPhotoRepository
import com.finnvek.knittools.repository.ProjectCompletionResult
import com.finnvek.knittools.repository.ProjectDeletionResult
import com.finnvek.knittools.repository.ProjectDocumentRepository
import com.finnvek.knittools.repository.ProjectFolderMutationResult
import com.finnvek.knittools.repository.ProjectFolderRepository
import com.finnvek.knittools.repository.ProjectReactivationResult
import com.finnvek.knittools.repository.SavedPatternRepository
import com.finnvek.knittools.repository.isSuccess
import com.finnvek.knittools.repository.retryOnRepositoryReadFailure
import com.finnvek.knittools.repository.shouldShowBackupNotice
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

data class ContinueKnittingProject(
    val projectId: Long,
    val name: String,
    val count: Int,
    val sectionName: String?,
    val targetRows: Int?,
    val craftType: CraftType,
    val mainCounterLabelType: MainCounterLabelType,
    val mainCounterCustomLabel: String?,
    val nextStep: String? = null,
)

data class PendingProjectListSessionAction(
    val session: ActiveWorkSession,
    val projectIds: Set<Long>,
    val celebrateCompletion: Boolean = false,
)

internal data class ProjectFolderEvent(
    val result: ProjectFolderMutationResult,
    val selectionGeneration: Long?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("TooManyFunctions") // Näkymämalli pitää listan käyttäjätoiminnot eksplisiittisinä.
class ProjectListViewModel
    @Inject
    constructor(
        private val repository: CounterRepository,
        private val proManager: ProManager,
        private val photoRepository: ProgressPhotoRepository,
        private val savedPatternRepository: SavedPatternRepository,
        private val projectDocumentRepository: ProjectDocumentRepository,
        private val preferencesManager: PreferencesManager,
        @param:ApplicationContext private val context: Context,
        private val folderRepository: ProjectFolderRepository,
        private val savedStateHandle: SavedStateHandle,
        private val onboardingStateRepository: OnboardingStateRepository,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        private val _selectedFolderFilter =
            MutableStateFlow(restoreFolderFilter(savedStateHandle["project_folder_filter"]))
        val selectedFolderFilter: StateFlow<ProjectFolderFilter> = _selectedFolderFilter.asStateFlow()

        private val _folderState = MutableStateFlow(ProjectFoldersState())
        val folderState: StateFlow<ProjectFoldersState> = _folderState.asStateFlow()
        private var folderObservation: Job? = null
        private var failedFolderMove: Pair<Set<Long>, Long?>? = null

        private val folderEventChannel = Channel<ProjectFolderEvent>(Channel.BUFFERED)
        internal val folderEvents = folderEventChannel.receiveAsFlow()

        internal fun ownsFolderEvent(event: ProjectFolderEvent): Boolean =
            event.selectionGeneration == null || event.selectionGeneration == selectionGeneration

        private val sessionErrorChannel = Channel<Int>(Channel.BUFFERED)
        val sessionErrors = sessionErrorChannel.receiveAsFlow()

        // === Preferences ===

        private val initialSessionRefreshFinished = MutableStateFlow(false)
        private val backupNoticeDay = MutableStateFlow(LocalDate.now().toEpochDay())
        val proState get() = proManager.proState
        val proAccessReady get() = proManager.initialStateReady

        val content: StateFlow<ProjectListContent> =
            observeProjectListContent(
                preferences =
                    preferencesManager.preferences.shareIn(
                        viewModelScope,
                        SharingStarted.WhileSubscribed(),
                        replay = 1,
                    ),
                repository = repository,
                organization = combine(folderState, selectedFolderFilter, ::Pair),
                initialSessionRefreshFinished = initialSessionRefreshFinished,
                onboardingState = onboardingStateRepository.state,
                backupNoticeDay = backupNoticeDay,
            ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProjectListContent())

        internal fun refreshBackupNoticeDay(today: Long = LocalDate.now().toEpochDay()) {
            backupNoticeDay.value = today
        }

        fun dismissBackupNotice() {
            viewModelScope.launch { onboardingStateRepository.dismissBackupNotice() }
        }

        val showPrivacyUpdate get() = preferencesManager.showPrivacyUpdate

        fun dismissPrivacyUpdate() {
            viewModelScope.launch {
                if (!preferencesManager.dismissPrivacyUpdate()) sessionErrorChannel.send(R.string.generic_error_unknown)
            }
        }

        val showCompleted: StateFlow<Boolean> =
            content
                .map { it.preferences.showCompletedProjects }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

        // === Lajittelutietoiset projektilistaukset ===

        val activeProjects: StateFlow<List<CounterProject>> =
            content.map { it.active }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

        val hasHiddenCompletedProjects: StateFlow<Boolean> =
            combine(folderState, selectedFolderFilter, showCompleted) { folders, filter, show ->
                !show &&
                    folders.snapshot
                        ?.memberships
                        .orEmpty()
                        .any { it.isCompleted && filter.includes(it.folderId) }
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

        val activeSession: StateFlow<ActiveWorkSession?> =
            content.map { it.activeSession }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

        val activeSessionDuration: StateFlow<Pair<String, Long>?> =
            activeSession
                .observeSessionDuration(repository)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

        val isPro: Boolean get() = proManager.hasFeature(ProFeature.UNLIMITED_PROJECTS)

        val projectLatestPhotoUris: StateFlow<Map<Long, String>> =
            photoRepository
                .observeLatestPhotoUris()
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

        // === Multi-select ===

        private val _isMultiSelectMode = MutableStateFlow(false)
        val isMultiSelectMode: StateFlow<Boolean> = _isMultiSelectMode.asStateFlow()

        private val _selectedProjectIds = MutableStateFlow<Set<Long>>(emptySet())
        val selectedProjectIds: StateFlow<Set<Long>> = _selectedProjectIds.asStateFlow()

        // CPD-OFF: Laskurin ja projektilistan erilliset valmistumistapahtumat kuitataan samalla eventId-sopimuksella.
        private val _pendingCompletion = MutableStateFlow<ProjectCompletionCelebration?>(null)
        val pendingCompletion: StateFlow<ProjectCompletionCelebration?> = _pendingCompletion.asStateFlow()

        fun consumeCompletion(eventId: Long) {
            _pendingCompletion.update { if (it?.snapshot?.eventId == eventId) null else it }
        }
        // CPD-ON

        private val _pendingCompletionSessionAction = MutableStateFlow<PendingProjectListSessionAction?>(null)
        val pendingCompletionSessionAction: StateFlow<PendingProjectListSessionAction?> =
            _pendingCompletionSessionAction.asStateFlow()

        private val _pendingDeletionSessionAction = MutableStateFlow<PendingProjectListSessionAction?>(null)
        val pendingDeletionSessionAction: StateFlow<PendingProjectListSessionAction?> =
            _pendingDeletionSessionAction.asStateFlow()

        private val _projectPatternNames = MutableStateFlow<Map<Long, String>>(emptyMap())
        val projectPatternNames: StateFlow<Map<Long, String>> = _projectPatternNames.asStateFlow()

        private val navigateToProjectChannel = Channel<Long>(Channel.BUFFERED)
        val navigateToProject = navigateToProjectChannel.receiveAsFlow()

        private val creationActions =
            ProjectCreationActions(
                repository,
                proManager,
                savedStateHandle,
                viewModelScope,
                preferencesManager,
                onboardingStateRepository,
                onCreated = { navigateToProjectChannel.send(it) },
                onFailure = { sessionErrorChannel.trySend(R.string.generic_error_unknown) },
                analytics = analytics,
            )
        val projectCreationError = creationActions.projectCreationError
        val projectCreationPromptCount = creationActions.projectCreationPromptCount
        val projectCreationPrompts = creationActions.projectCreationPrompts
        val showCreateProjectDialog = creationActions.showCreateProjectDialog

        init {
            retryFolderLoading()
            viewModelScope.launch {
                try {
                    repository.refreshActiveSession()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    sessionErrorChannel.send(R.string.generic_error_unknown)
                } finally {
                    initialSessionRefreshFinished.value = true
                }
            }
            viewModelScope.launch {
                content
                    .filterNot { it.isLoading }
                    .map { (it.active + it.completed).map { project -> project.id }.toSet() }
                    .distinctUntilChanged()
                    .collect { visibleIds ->
                        _selectedProjectIds.update { it.intersect(visibleIds) }
                        if (isMultiSelectMode.value) {
                            _pendingCompletionSessionAction.update { it?.withVisibleProjects(visibleIds) }
                            _pendingDeletionSessionAction.update { it?.withVisibleProjects(visibleIds) }
                        }
                    }
            }
            viewModelScope.launch {
                activeProjects
                    .observeProjectPatternNames(projectDocumentRepository, savedPatternRepository)
                    .collect { _projectPatternNames.value = it }
            }
        }

        // === Preferences-toiminnot ===

        fun dismissWelcome() {
            viewModelScope.launch {
                onboardingStateRepository.dismissWelcome()
                analytics.track(UsageEvent.WELCOME_DISMISSED)
            }
        }

        fun chooseWelcomeTools(onNavigate: () -> Unit) {
            viewModelScope.launch {
                onboardingStateRepository.dismissWelcome()
                analytics.track(UsageEvent.WELCOME_TOOLS_CHOSEN)
                onNavigate()
            }
        }

        fun recordWelcomeDemoUsed() {
            if (welcomeDemoTracked.compareAndSet(false, true)) analytics.track(UsageEvent.WELCOME_DEMO_USED)
        }

        private companion object {
            val welcomeDemoTracked = AtomicBoolean(false)
        }

        fun toggleShowCompleted() {
            viewModelScope.launch {
                preferencesManager.toggleShowCompletedProjects()
            }
        }

        fun setSortOrder(order: ProjectSortOrder) {
            viewModelScope.launch {
                preferencesManager.setProjectSortOrder(order)
            }
        }

        // === Multi-select-toiminnot ===

        private var selectionGeneration = 0L

        fun enterMultiSelectMode(initialProjectId: Long? = null) {
            if (initialProjectId != null && !isVisibleProject(initialProjectId)) return
            selectionGeneration++
            failedFolderMove = null
            _isMultiSelectMode.value = true
            _selectedProjectIds.value = if (initialProjectId != null) setOf(initialProjectId) else emptySet()
        }

        fun exitMultiSelectMode() {
            selectionGeneration++
            failedFolderMove = null
            _isMultiSelectMode.value = false
            _selectedProjectIds.value = emptySet()
            _pendingCompletionSessionAction.value = null
            _pendingDeletionSessionAction.value = null
        }

        fun toggleProjectSelection(id: Long) {
            if (!isMultiSelectMode.value || !isVisibleProject(id)) return
            _selectedProjectIds.update { current ->
                if (id in current) current - id else current + id
            }
        }

        private fun isVisibleProject(id: Long): Boolean {
            val visible = content.value
            return !visible.isLoading && (visible.active.any { it.id == id } || visible.completed.any { it.id == id })
        }

        fun selectAllProjects() {
            val visible = content.value
            if (visible.isLoading) return
            _selectedProjectIds.value = (visible.active + visible.completed).map { it.id }.toSet()
        }

        fun completeSelectedProjects() {
            launchSelectedProjectAction { selectedIds, active, generation ->
                val activeIds =
                    content.value.active
                        .map { it.id }
                        .toSet()
                val ids = selectedIds.intersect(_selectedProjectIds.value).intersect(activeIds)
                val celebrate = selectedIds.size == 1 && ids.size == 1
                if (active != null && active.projectId in ids) {
                    _pendingCompletionSessionAction.value =
                        PendingProjectListSessionAction(active, ids, celebrate)
                    return@launchSelectedProjectAction
                }
                if (ids.isEmpty()) return@launchSelectedProjectAction
                val completed =
                    completeProjects(ids, null, generation, selectedOnly = true, celebrateCompletion = celebrate)
                if (completed && selectionGeneration == generation) exitMultiSelectMode()
            }
        }

        fun deleteSelectedProjects() {
            launchSelectedProjectAction { selectedIds, active, generation ->
                val visible = content.value
                val visibleIds = (visible.active + visible.completed).map { it.id }.toSet()
                val ids = selectedIds.intersect(_selectedProjectIds.value).intersect(visibleIds)
                if (active != null && active.projectId in ids) {
                    _pendingDeletionSessionAction.value = PendingProjectListSessionAction(active, ids)
                    return@launchSelectedProjectAction
                }
                val deleted = deleteProjects(ids, null, generation, selectedOnly = true)
                if (deleted && selectionGeneration == generation) exitMultiSelectMode()
            }
        }

        private fun launchSelectedProjectAction(action: suspend (Set<Long>, ActiveWorkSession?, Long) -> Unit) {
            val generation = selectionGeneration
            val selectedIds = _selectedProjectIds.value
            viewModelScope.launch {
                val active =
                    try {
                        repository.refreshActiveSession()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        sessionErrorChannel.send(R.string.generic_error_unknown)
                        return@launch
                    }
                if (generation == selectionGeneration) action(selectedIds, active, generation)
            }
        }

        // === Projektitoiminnot ===

        fun requestProjectCreation() = creationActions.requestProjectCreation()

        fun projectCreationDismissed() {
            creationActions.dismissPendingProjectCreation()
            creationActions.clearProjectCreationError()
            analytics.track(UsageEvent.PROJECT_CREATION_CANCELLED)
        }

        fun dismissPendingProjectCreation() = creationActions.dismissPendingProjectCreation()

        fun createProject() {
            viewModelScope.launch {
                val count = repository.getProjectCount()
                val craftType = preferencesManager.preferences.first().lastProjectCraftType
                createProject(
                    name = context.getString(R.string.new_project_name_format, count + 1),
                    craftType = craftType,
                    mainCounterLabelType = craftType.defaultMainCounterLabelType(),
                    mainCounterCustomLabel = null,
                )
            }
        }

        fun createProject(
            name: String,
            craftType: CraftType,
            mainCounterLabelType: MainCounterLabelType,
            mainCounterCustomLabel: String?,
            targetFolderId: Long? = (selectedFolderFilter.value as? ProjectFolderFilter.Folder)?.folderId,
            startValues: ProjectStartValues = ProjectStartValues(),
            attemptId: String = UUID.randomUUID().toString(),
        ) = creationActions.create(
            PendingProjectCreation(
                name = name,
                craftType = craftType,
                mainCounterLabelType = mainCounterLabelType,
                mainCounterCustomLabel = mainCounterCustomLabel,
                targetFolderId = targetFolderId,
                initialCount = startValues.initialCount,
                targetRows = startValues.targetRows,
                attemptId = attemptId,
            ),
        )

        fun retryPendingProjectCreation() = creationActions.retryPendingProjectCreation()

        fun archiveProject(id: Long) {
            viewModelScope.launch {
                val result = repository.completeProjectWithSessionChoice(projectId = id, choice = null)
                if (result is ProjectCompletionResult.CompletedNow) analytics.track(UsageEvent.PROJECT_COMPLETED)
                if (result != ProjectCompletionResult.ProjectUnavailable) {
                    handleProjectCompletionResult(result, setOf(id), id, celebrateCompletion = false)
                }
            }
        }

        fun deleteProject(id: Long) {
            viewModelScope.launch {
                when (val result = repository.deleteProjectResolvingActiveSession(id, false)) {
                    is ProjectDeletionResult.NeedsActiveSessionDiscard -> {
                        _pendingDeletionSessionAction.value =
                            PendingProjectListSessionAction(result.session, setOf(id))
                    }

                    ProjectDeletionResult.Deleted, ProjectDeletionResult.ProjectUnavailable -> {}

                    ProjectDeletionResult.PersistenceFailure -> {
                        sessionErrorChannel.trySend(R.string.generic_error_unknown)
                    }
                }
            }
        }

        fun resolvePendingCompletion(
            saveSession: Boolean,
            expectedSession: ActiveWorkSession,
        ) {
            val pending = _pendingCompletionSessionAction.value?.takeIf { it.session == expectedSession } ?: return
            val selectedOnly = isMultiSelectMode.value
            val generation = selectionGeneration
            viewModelScope.launch {
                if (generation != selectionGeneration || _pendingCompletionSessionAction.value != pending) return@launch
                if (saveSession && pending.session.needsRecoveryReview) {
                    _pendingCompletionSessionAction.value = null
                    if (pending.session.projectId !in pending.projectIds ||
                        !canActOnProject(pending.session.projectId, generation, selectedOnly)
                    ) {
                        return@launch
                    }
                    exitMultiSelectMode()
                    navigateToProjectChannel.send(pending.session.projectId)
                    return@launch
                }
                val choice =
                    if (saveSession) ActiveSessionCompletionChoice.SAVE else ActiveSessionCompletionChoice.DISCARD
                val completed =
                    completeProjects(
                        projectIds = pending.projectIds,
                        generation = generation,
                        expectedSession = pending.session,
                        selectedOnly = selectedOnly,
                        celebrateCompletion = pending.celebrateCompletion,
                        choice = choice,
                    )
                if (completed && generation == selectionGeneration) {
                    _pendingCompletionSessionAction.value = null
                    exitMultiSelectMode()
                }
            }
        }

        fun cancelPendingCompletion() {
            _pendingCompletionSessionAction.value = null
        }

        fun resolvePendingDeletion(expectedSession: ActiveWorkSession) {
            val pending = _pendingDeletionSessionAction.value?.takeIf { it.session == expectedSession } ?: return
            val selectedOnly = isMultiSelectMode.value
            val generation = selectionGeneration
            viewModelScope.launch {
                if (generation != selectionGeneration || _pendingDeletionSessionAction.value != pending) return@launch
                if (deleteProjects(pending.projectIds, pending.session, generation, selectedOnly) &&
                    generation == selectionGeneration
                ) {
                    _pendingDeletionSessionAction.value = null
                    exitMultiSelectMode()
                }
            }
        }

        fun cancelPendingDeletion() {
            _pendingDeletionSessionAction.value = null
        }

        private fun canActOnProject(
            id: Long,
            generation: Long,
            selectedOnly: Boolean,
        ): Boolean =
            generation == selectionGeneration &&
                (!selectedOnly || (id in selectedProjectIds.value && isVisibleProject(id)))

        private suspend fun completeProjects(
            projectIds: Set<Long>,
            choice: ActiveSessionCompletionChoice?,
            generation: Long,
            expectedSession: ActiveWorkSession? = null,
            selectedOnly: Boolean = false,
            celebrateCompletion: Boolean = false,
        ): Boolean {
            projectIds.forEach { id ->
                if (generation != selectionGeneration) return false
                if (!canActOnProject(id, generation, selectedOnly)) return@forEach
                val result =
                    repository.completeProjectWithSessionChoice(
                        projectId = id,
                        choice = choice.takeIf { expectedSession?.projectId == id },
                        expectedSession = expectedSession?.takeIf { it.projectId == id },
                    )
                result.onNewCompletion(analytics) { snapshot ->
                    if (celebrateCompletion) {
                        val photoUri = projectLatestPhotoUris.value[id]
                        _pendingCompletion.value = ProjectCompletionCelebration(snapshot, photoUri)
                    }
                }
                if (generation != selectionGeneration) return false
                val successful =
                    result == ProjectCompletionResult.Completed || result is ProjectCompletionResult.CompletedNow
                if (!successful && !canActOnProject(id, generation, selectedOnly)) return@forEach
                handleProjectCompletionResult(result, projectIds, id, celebrateCompletion)
                if (!successful) return false
                _selectedProjectIds.update { it - id }
                _pendingCompletionSessionAction.update { it?.copy(projectIds = it.projectIds - id) }
            }
            return true
        }

        private fun handleProjectCompletionResult(
            result: ProjectCompletionResult,
            projectIds: Set<Long>,
            id: Long,
            celebrateCompletion: Boolean,
        ) {
            val session =
                when (result) {
                    is ProjectCompletionResult.NeedsActiveSessionChoice -> {
                        result.session
                    }

                    is ProjectCompletionResult.NeedsRecoveryReview -> {
                        result.session
                    }

                    ProjectCompletionResult.HistoryLimitReached -> {
                        sessionErrorChannel.trySend(R.string.work_session_history_full)
                        return
                    }

                    ProjectCompletionResult.PersistenceFailure,
                    ProjectCompletionResult.ProjectUnavailable,
                    -> {
                        sessionErrorChannel.trySend(R.string.generic_error_unknown)
                        return
                    }

                    else -> {
                        return
                    }
                }
            _pendingCompletionSessionAction.value =
                PendingProjectListSessionAction(
                    session,
                    projectIds.intersect(selectedProjectIds.value) + id,
                    celebrateCompletion,
                )
        }

        private suspend fun deleteProjects(
            projectIds: Set<Long>,
            expectedSession: ActiveWorkSession?,
            generation: Long,
            selectedOnly: Boolean = false,
        ): Boolean {
            projectIds.forEach { id ->
                if (generation != selectionGeneration) return false
                if (!canActOnProject(id, generation, selectedOnly)) return@forEach
                val result =
                    repository.deleteProjectResolvingActiveSession(
                        id = id,
                        discardActiveSession = id == expectedSession?.projectId,
                        expectedSession = expectedSession,
                    )
                if (generation != selectionGeneration) return false
                if (selectedOnly && id !in selectedProjectIds.value && result != ProjectDeletionResult.Deleted) {
                    return@forEach
                }
                if (result is ProjectDeletionResult.NeedsActiveSessionDiscard) {
                    _pendingDeletionSessionAction.value =
                        PendingProjectListSessionAction(
                            result.session,
                            projectIds.intersect(selectedProjectIds.value) + id,
                        )
                }
                if (result == ProjectDeletionResult.PersistenceFailure) {
                    sessionErrorChannel.trySend(R.string.generic_error_unknown)
                }
                if (result != ProjectDeletionResult.Deleted) return false
                _selectedProjectIds.update { it - id }
                _pendingDeletionSessionAction.update { it?.copy(projectIds = it.projectIds - id) }
            }
            return true
        }

        fun reactivateProject(id: Long) {
            viewModelScope.launch {
                val project = repository.getProject(id) ?: return@launch
                if (repository.reactivateProject(id, project.completedAt, isPro) ==
                    ProjectReactivationResult.Reactivated
                ) {
                    analytics.track(UsageEvent.PROJECT_REOPENED)
                }
            }
        }

        fun selectFolder(filter: ProjectFolderFilter) {
            if (filter == selectedFolderFilter.value) return
            val folders = folderState.value.snapshot?.folders
            if (filter is ProjectFolderFilter.Folder && folders?.none { it.id == filter.folderId } == true) return
            _selectedFolderFilter.value = filter
            savedStateHandle["project_folder_filter"] = filter.savedFolderFilter()
            exitMultiSelectMode()
        }

        fun retryFolderLoading() {
            folderObservation?.cancel()
            folderObservation =
                viewModelScope.launch {
                    folderRepository
                        .observeOrganization {
                            _folderState.update { it.copy(readFailed = true) }
                        }.collect { snapshot ->
                            _folderState.update { it.copy(snapshot = snapshot, isLoading = false, readFailed = false) }
                            val filter = selectedFolderFilter.value
                            if (filter is ProjectFolderFilter.Folder &&
                                snapshot.folders.none { it.id == filter.folderId }
                            ) {
                                selectFolder(ProjectFolderFilter.AllProjects)
                            }
                        }
                }
        }

        fun clearFolderError(isNameEdit: Boolean = false) {
            if (!isNameEdit) failedFolderMove = null
            _folderState.update { it.withMutationError(null, isNameEdit) }
        }

        fun createFolder(name: String) =
            mutateFolder(isNameEdit = true) {
                folderRepository.createFolder(name).also {
                    if (it.isSuccess) analytics.track(UsageEvent.FOLDER_CREATED)
                }
            }

        fun renameFolder(
            id: Long,
            name: String,
        ) = mutateFolder(isNameEdit = true) { folderRepository.renameFolder(id, name) }

        fun moveFolder(
            id: Long,
            direction: ProjectFolderMoveDirection,
        ) = mutateFolder {
            folderRepository.moveFolder(id, direction)
        }

        fun deleteFolder(id: Long) = mutateFolder { folderRepository.deleteFolder(id) }

        fun moveSelectedProjects(folderId: Long?) {
            val ids = selectedProjectIds.value.toSet()
            val generation = selectionGeneration
            mutateFolder(moveGeneration = generation) {
                folderRepository.moveProjects(ids, folderId).also { result ->
                    if (generation == selectionGeneration) {
                        failedFolderMove = if (result.isSuccess) null else ids to folderId
                    }
                    if (result.isSuccess) {
                        analytics.track(UsageEvent.PROJECTS_MOVED)
                    }
                }
            }
        }

        fun retryFolderMove() {
            val failed = failedFolderMove
            if (folderState.value.readFailed || failed == null) {
                retryFolderLoading()
            } else if (failed.first == selectedProjectIds.value && failed.first.all(::isVisibleProject)) {
                moveSelectedProjects(failed.second)
            } else {
                clearFolderError()
            }
        }

        private fun mutateFolder(
            isNameEdit: Boolean = false,
            moveGeneration: Long? = null,
            operation: suspend () -> ProjectFolderMutationResult,
        ) {
            if (folderState.value.isMutating) return
            _folderState.update { it.withMutationError(null, isNameEdit).copy(isMutating = true) }
            viewModelScope.launch {
                try {
                    val result = operation()
                    if (moveGeneration != null && moveGeneration != selectionGeneration) return@launch
                    if (result.isSuccess) {
                        if (moveGeneration != null) exitMultiSelectMode()
                        val completedMoveGeneration = if (moveGeneration != null) selectionGeneration else null
                        folderEventChannel.send(ProjectFolderEvent(result, completedMoveGeneration))
                    } else {
                        _folderState.update { it.withMutationError(result, isNameEdit) }
                    }
                } finally {
                    _folderState.update { it.copy(isMutating = false) }
                }
            }
        }
    }

private fun ProjectCompletionResult.onNewCompletion(
    analytics: UsageAnalytics,
    onCompleted: (ProjectCompletionSnapshot) -> Unit,
) {
    if (this !is ProjectCompletionResult.CompletedNow) return
    analytics.track(UsageEvent.PROJECT_COMPLETED)
    onCompleted(snapshot)
}

private const val SECONDS_PER_MINUTE = 60L

@OptIn(ExperimentalCoroutinesApi::class)
private fun Flow<ActiveWorkSession?>.observeSessionDuration(repository: CounterRepository): Flow<Pair<String, Long>?> =
    flatMapLatest { session ->
        if (session == null || session.needsRecoveryReview) {
            flowOf(null)
        } else {
            flow {
                while (true) {
                    val seconds = repository.activeSessionDurationSeconds(session)
                    emit(session.sessionToken to seconds)
                    delay((SECONDS_PER_MINUTE - seconds % SECONDS_PER_MINUTE).seconds)
                }
            }
        }
    }

@OptIn(ExperimentalCoroutinesApi::class)
private fun Flow<List<CounterProject>>.observeProjectPatternNames(
    projectDocumentRepository: ProjectDocumentRepository,
    savedPatternRepository: SavedPatternRepository,
): Flow<Map<Long, String>> =
    map { projects ->
        projects.associate { it.id to ProjectPatternSource(it.patternName, it.linkedPatternId) }
    }.distinctUntilChanged()
        .flatMapLatest { projects ->
            projectDocumentRepository.observeDocuments(projects.keys.toList()).map { documents ->
                resolveProjectPatternNames(projects, documents, savedPatternRepository)
            }
        }.retryOnRepositoryReadFailure()

private data class ProjectPatternSource(
    val patternName: String?,
    val linkedPatternId: Long?,
)

private suspend fun resolveProjectPatternNames(
    projects: Map<Long, ProjectPatternSource>,
    documentsByProject: Map<Long, List<ProjectDocument>>,
    savedPatternRepository: SavedPatternRepository,
): Map<Long, String> {
    val nameMap = mutableMapOf<Long, String>()
    val linkedPatternIds =
        projects
            .filter { (id, project) ->
                documentsByProject[id].isNullOrEmpty() && project.patternName.isNullOrBlank()
            }.values
            .mapNotNull { it.linkedPatternId }
            .distinct()
    val patternsById =
        if (linkedPatternIds.isEmpty()) {
            emptyMap()
        } else {
            savedPatternRepository.getByIds(linkedPatternIds).associateBy { it.id }
        }
    projects.forEach { (id, p) ->
        documentsByProject[id]
            ?.firstOrNull { it.isPrimary }
            ?.let { primary ->
                nameMap[id] = primary.label
                return@forEach
            }
        p.patternName?.takeIf { it.isNotBlank() }?.let {
            nameMap[id] = it
            return@forEach
        }
        val patternId = p.linkedPatternId ?: return@forEach
        patternsById[patternId]?.let { nameMap[id] = it.name }
    }
    return nameMap
}

private fun PendingProjectListSessionAction.withVisibleProjects(
    visibleIds: Set<Long>,
): PendingProjectListSessionAction = copy(projectIds = projectIds.intersect(visibleIds))

private fun ProjectFolderFilter.savedFolderFilter(): String =
    when (this) {
        ProjectFolderFilter.AllProjects -> "all"
        ProjectFolderFilter.Unfiled -> "unfiled"
        is ProjectFolderFilter.Folder -> "folder:$folderId"
    }

private fun restoreFolderFilter(value: String?): ProjectFolderFilter =
    when {
        value == "unfiled" -> {
            ProjectFolderFilter.Unfiled
        }

        value?.startsWith("folder:") == true -> {
            value
                .removePrefix("folder:")
                .toLongOrNull()
                ?.takeIf { it > 0 }
                ?.let(ProjectFolderFilter::Folder)
                ?: ProjectFolderFilter.AllProjects
        }

        else -> {
            ProjectFolderFilter.AllProjects
        }
    }

private fun AppPreferences.sameProjectQuery(other: AppPreferences): Boolean =
    projectSortOrder == other.projectSortOrder && showCompletedProjects == other.showCompletedProjects

@OptIn(ExperimentalCoroutinesApi::class)
private fun observeProjectListContent(
    preferences: SharedFlow<AppPreferences>,
    repository: CounterRepository,
    organization: Flow<Pair<ProjectFoldersState, ProjectFolderFilter>>,
    initialSessionRefreshFinished: Flow<Boolean>,
    onboardingState: Flow<OnboardingState>,
    backupNoticeDay: Flow<Long>,
): Flow<ProjectListContent> =
    preferences
        .distinctUntilChanged(AppPreferences::sameProjectQuery)
        .flatMapLatest { prefs ->
            combine(
                repository.getActiveProjects(prefs.projectSortOrder),
                if (prefs.showCompletedProjects) {
                    repository.getCompletedProjects(prefs.projectSortOrder)
                } else {
                    flowOf(emptyList())
                },
                repository.observeActiveSession(),
                organization,
                combine(
                    initialSessionRefreshFinished,
                    repository.observeHasAnyProject(),
                    onboardingState,
                    backupNoticeDay,
                ) { refreshed, hasAny, onboarding, day ->
                    val backupNotice = onboarding.shouldShowBackupNotice(hasAny, day)
                    Triple(refreshed, hasAny, onboarding.welcomeDismissed to backupNotice)
                },
            ) { active, completed, session, organization, readiness ->
                val (folders, filter) = organization
                val (sessionRefreshed, hasAnyProject, onboarding) = readiness
                val (welcomeDismissed, showBackupNotice) = onboarding
                val showAll = filter == ProjectFolderFilter.AllProjects
                val waitingForFolders = folders.isLoading && !showAll
                val assignments =
                    if (showAll) null else folders.snapshot?.memberships?.associate { it.projectId to it.folderId }

                fun filterProjects(projects: List<CounterProject>): List<CounterProject> {
                    if (showAll) return projects
                    if (assignments == null) return emptyList()
                    return projects.filter { assignments.containsKey(it.id) && filter.includes(assignments[it.id]) }
                }

                val completedIds = buildSet(completed.size) { completed.forEach { add(it.id) } }
                val currentActive = active.filterNot { it.id in completedIds }.distinctBy { it.id }
                ProjectListContent(
                    isLoading = waitingForFolders || !sessionRefreshed,
                    hasAnyProject = hasAnyProject,
                    activeProjectCount = currentActive.size,
                    welcomeDismissed = welcomeDismissed,
                    showBackupNotice = showBackupNotice,
                    preferences = prefs,
                    active = filterProjects(currentActive),
                    completed = filterProjects(completed),
                    activeSession = session,
                )
            }.combineTransform(preferences) { content, current ->
                // Keep the previous snapshot until both lists match the new sort and visibility.
                if (prefs.sameProjectQuery(current)) emit(content.copy(preferences = current))
            }
        }
