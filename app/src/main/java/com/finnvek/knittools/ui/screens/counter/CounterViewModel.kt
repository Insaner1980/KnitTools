package com.finnvek.knittools.ui.screens.counter

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.net.toUri
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.CameraPhase
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.analytics.counterDetail
import com.finnvek.knittools.analytics.markCameraPhase
import com.finnvek.knittools.data.backup.BackupLimits
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.PatternDocumentStorage
import com.finnvek.knittools.data.storage.withPickedPdfReadAccess
import com.finnvek.knittools.di.ApplicationScope
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.calculator.CounterLogic
import com.finnvek.knittools.domain.calculator.CounterState
import com.finnvek.knittools.domain.calculator.MAX_MAIN_COUNTER_STEP_SIZE
import com.finnvek.knittools.domain.calculator.MAX_TARGET_ROWS
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.calculator.RepeatSectionLogic
import com.finnvek.knittools.domain.calculator.RowMarker
import com.finnvek.knittools.domain.calculator.parseMapping
import com.finnvek.knittools.domain.calculator.serializeMapping
import com.finnvek.knittools.domain.model.ActiveWorkSession
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.DEFAULT_READING_GUIDE_FRACTION
import com.finnvek.knittools.domain.model.DEFAULT_READING_LINE_Y_FRACTION
import com.finnvek.knittools.domain.model.MainCounterChange
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.PatternDisplayNames
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterDraft
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.domain.model.ProjectYarnNote
import com.finnvek.knittools.domain.model.RowReminder
import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.displayName
import com.finnvek.knittools.domain.model.isWebPatternCompatible
import com.finnvek.knittools.domain.model.mainSettings
import com.finnvek.knittools.domain.model.parseYarnCardIds
import com.finnvek.knittools.domain.model.sanitizeReadingGuideFraction
import com.finnvek.knittools.domain.model.sanitizeReadingLineYFraction
import com.finnvek.knittools.pro.InAppReviewManager
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.repository.ActiveSessionCompletionChoice
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.OnboardingStateRepository
import com.finnvek.knittools.repository.ProgressPhotoRepository
import com.finnvek.knittools.repository.ProjectCompletionResult
import com.finnvek.knittools.repository.ProjectCounterMutationResult
import com.finnvek.knittools.repository.ProjectCounterRepository
import com.finnvek.knittools.repository.ProjectDeletionResult
import com.finnvek.knittools.repository.ProjectDocumentMutationResult
import com.finnvek.knittools.repository.ProjectDocumentRepository
import com.finnvek.knittools.repository.ProjectNotesSaveResult
import com.finnvek.knittools.repository.ProjectReactivationResult
import com.finnvek.knittools.repository.ProjectYarnNoteEditResult
import com.finnvek.knittools.repository.ProjectYarnNoteRepository
import com.finnvek.knittools.repository.RecoveryResolutionResult
import com.finnvek.knittools.repository.ReminderMutationResult
import com.finnvek.knittools.repository.ReminderRepository
import com.finnvek.knittools.repository.SavedPatternMetadataMutationResult
import com.finnvek.knittools.repository.SavedPatternRepository
import com.finnvek.knittools.repository.StartSessionResult
import com.finnvek.knittools.repository.StopSessionResult
import com.finnvek.knittools.repository.YarnCardRepository
import com.finnvek.knittools.ui.components.yarnColorSummary
import com.finnvek.knittools.ui.screens.project.ProjectCompletionCelebration
import com.finnvek.knittools.ui.screens.project.ProjectSetupVisit
import com.finnvek.knittools.widget.CounterWidgetState
import com.finnvek.knittools.widget.toWidgetData
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject

private data class PendingProjectReactivation(
    val projectId: Long,
    val completedAt: Long?,
)

data class LinkedYarnSummary(
    val id: Long,
    val name: String,
    val colorLine: String? = null,
)

data class CounterUiState(
    val projectName: String = "",
    val counter: CounterState = CounterState(),
    val canUndo: Boolean = false,
    val craftType: CraftType = CraftType.KNITTING,
    val mainCounterLabelType: MainCounterLabelType = MainCounterLabelType.ROWS,
    val mainCounterCustomLabel: String? = null,
    val mainCounterName: String? = null,
    val secondaryCount: Int = 0,
    val secondaryCounterUsed: Boolean = false,
    val notes: String = "",
    val notesCreated: Boolean = false,
    val notesSaveFailed: Boolean = false,
    val nextStep: String? = null,
    val sessionSeconds: Long = 0,
    val activeSession: ActiveWorkSession? = null,
    val sessionStartConflict: SessionStartConflict? = null,
    val pendingProjectCompletionSession: ActiveWorkSession? = null,
    val pendingProjectDeletionSession: ActiveWorkSession? = null,
    val showSessionRecoveryPrompt: Boolean = false,
    val sessionStopSummary: SessionStopSummary? = null,
    val workSessionErrorRes: Int? = null,
    val workSessionErrorCanRetry: Boolean = false,
    val projectId: Long? = null,
    val isCompleted: Boolean = false,
    val completedAt: Long? = null,
    val reactivationPromptCount: Int? = null,
    val hapticFeedback: Boolean = true,
    val keepScreenAwake: Boolean = false,
    val isPro: Boolean = false,
    val proStatus: ProStatus = ProStatus.TRIAL_NOT_STARTED,
    val proState: ProState = ProState(),
    val proAccessReady: Boolean = false,
    val canCreateNotes: Boolean = false,
    val canUseNotes: Boolean = false,
    val canCreateSecondaryCounter: Boolean = false,
    val canUseSecondaryCounter: Boolean = false,
    val canUseMultipleCounters: Boolean = false,
    val canUseRowReminders: Boolean = false,
    val canUseProgressPhotos: Boolean = false,
    val canUsePatternCameraScan: Boolean = false,
    val canUseYarnCards: Boolean = false,
    val projects: List<CounterProject> = emptyList(),
    val projectsLoaded: Boolean = false,
    val preferencesLoaded: Boolean = false,
    val proStateLoaded: Boolean = false,
    val activeSessionLoaded: Boolean = false,
    val initialSessionRefreshFinished: Boolean = false,
    val remindersLoadedProjectId: Long? = null,
    val countersLoadedProjectId: Long? = null,
    val patternLoadedProjectId: Long? = null,
    val documentsLoadedProjectId: Long? = null,
    val sessionsLoadedProjectId: Long? = null,
    val isRestoringProject: Boolean = false,
    val sectionName: String? = null,
    val stitchCount: Int? = null,
    val stitchTrackingEnabled: Boolean = false,
    val currentStitch: Int = 0,
    val linkedYarns: List<LinkedYarnSummary> = emptyList(),
    val projectYarnNotes: List<ProjectYarnNote> = emptyList(),
    val totalSessionMinutes: Int = 0,
    val hasSessions: Boolean = false,
    val reminders: List<RowReminder> = emptyList(),
    val activeAlert: RowReminder? = null,
    val reminderStartRow: Int? = null,
    val dismissedReminderTrigger: DismissedReminderTrigger? = null,
    val projectCounters: List<ProjectCounter> = emptyList(),
    val latestPhotos: List<ProgressPhoto> = emptyList(),
    val showCountRecoveryHint: Boolean = false,
    val linkedPattern: SavedPattern? = null,
    val projectDocuments: List<ProjectDocument> = emptyList(),
    val projectDocumentAvailability: Map<Long, Boolean> = emptyMap(),
    val patternUri: String? = null,
    val patternName: String? = null,
    val currentPatternPage: Int = 0,
    val readingLineEnabled: Boolean = false,
    val readingLineYFraction: Float = DEFAULT_READING_LINE_Y_FRACTION,
    val readingLineFollowCurrentRow: Boolean = true,
    val verticalReadingGuideEnabled: Boolean = false,
    val verticalReadingGuideXFraction: Float = DEFAULT_READING_GUIDE_FRACTION,
    val patternRowMapping: String? = null,
    val totalRows: Int? = null,
    val targetRows: Int? = null,
) {
    val startupReady: Boolean
        get() =
            projectId != null &&
                projectsLoaded &&
                !isRestoringProject &&
                preferencesLoaded &&
                proStateLoaded &&
                activeSessionLoaded &&
                initialSessionRefreshFinished &&
                remindersLoadedProjectId == projectId &&
                countersLoadedProjectId == projectId &&
                documentsLoadedProjectId == projectId &&
                sessionsLoadedProjectId == projectId

    val primaryDocument: ProjectDocument?
        get() = primaryProjectDocument(projectDocuments)
}

private fun primaryProjectDocument(documents: List<ProjectDocument>): ProjectDocument? =
    documents.firstOrNull(ProjectDocument::isPrimary)
        ?: documents.minWithOrNull(compareBy(ProjectDocument::sortOrder, ProjectDocument::id))

data class SessionStartConflict(
    val activeSession: ActiveWorkSession,
    val requestedProjectId: Long,
)

data class SessionStopSummary(
    val sessionToken: String,
    val counterUnit: MainCounterLabelSlot?,
    val projectName: String,
    val durationSeconds: Long,
    val rowsWorked: Int,
    val endRow: Int,
)

data class DismissedReminderTrigger(
    val reminderIds: Set<Long>,
    val row: Int,
    val pendingActionAtDismissal: Long? = null,
)

sealed interface CounterViewerEvent {
    val documentId: Long
    val documentSelectionVersion: Long?

    data class ReadingLineFollowingPaused(
        override val documentId: Long,
        override val documentSelectionVersion: Long,
        val messageRes: Int,
    ) : CounterViewerEvent

    data class ReadingLineCalibrationSaved(
        override val documentId: Long,
        override val documentSelectionVersion: Long,
        val following: Boolean,
        val lineVisible: Boolean,
    ) : CounterViewerEvent

    data class ReadingLineFollowingResumed(
        override val documentId: Long,
        val calibrated: Boolean,
        override val documentSelectionVersion: Long? = null,
    ) : CounterViewerEvent
}

data class MainCounterStepFeedback(
    val projectId: Long,
    val delta: Int,
)

private data class PendingReminderDraft(
    val projectId: Long,
    val targetRow: Int,
    val repeatInterval: Int?,
    val message: String,
)

private data class PendingProjectCounterCreation(
    val projectId: Long,
    val mainRowCount: Int,
    val draft: ProjectCounterDraft,
    val formToken: String?,
)

private class PendingNotesSave(
    val selectionVersion: Long,
    var baseNotes: String,
) {
    var latestRequest: Any? = null
}

@HiltViewModel
class CounterViewModel
    @Inject
    constructor(
        private val repository: CounterRepository,
        private val reminderRepository: ReminderRepository,
        private val projectCounterRepository: ProjectCounterRepository,
        private val photoRepository: ProgressPhotoRepository,
        private val projectYarnNoteRepository: ProjectYarnNoteRepository,
        private val preferencesManager: PreferencesManager,
        private val proManager: ProManager,
        private val yarnCardRepository: YarnCardRepository,
        private val savedPatternRepository: SavedPatternRepository,
        private val projectDocumentRepository: ProjectDocumentRepository,
        private val patternDocumentStorage: PatternDocumentStorage,
        private val inAppReviewManager: InAppReviewManager,
        private val savedStateHandle: SavedStateHandle,
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        @param:ApplicationScope private val applicationScope: CoroutineScope,
        private val onboardingStateRepository: OnboardingStateRepository,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        private val _uiState =
            MutableStateFlow(
                CounterUiState(
                    projectName = context.getString(R.string.default_project_name),
                ),
            )
        val uiState: StateFlow<CounterUiState> = _uiState.asStateFlow()

        private val counterEditorState =
            MutableStateFlow(savedStateHandle.get<String>(KEY_COUNTER_EDITOR)?.let(CounterEditor::decode))
        internal val counterEditor = counterEditorState.asStateFlow()
        private var savingCounterEdit = false

        internal fun setCounterEditor(editor: CounterEditor?) {
            counterEditorState.value = editor
            savedStateHandle[KEY_COUNTER_EDITOR] = editor?.encode()
        }

        private val nextStepEditorState = MutableStateFlow<NextStepEditorState?>(null)
        internal val nextStepEditor = nextStepEditorState.asStateFlow()

        internal fun openNextStepEditor() {
            val project = _uiState.value
            val id = project.projectId ?: return
            if (nextStepEditorState.value?.busy == true) return
            nextStepEditorState.value = NextStepEditorState(id, project.nextStep)
        }

        internal fun changeNextStepDraft(draft: String) {
            nextStepEditorState.update { editor ->
                editor?.let { if (it.busy) it else it.copy(draft = draft, error = null) }
            }
        }

        internal fun dismissNextStepEditor() {
            if (nextStepEditorState.value?.busy != true) nextStepEditorState.value = null
        }

        internal fun submitNextStep(complete: Boolean) {
            val editor = nextStepEditorState.value ?: return
            if (editor.busy || editor.projectId != _uiState.value.projectId) return
            if (complete && editor.original == null) return
            if (!complete && editor.draft.isBlank()) return
            if (!complete && editor.draft.trim().length > BackupLimits.MAX_FIELD_CHARACTERS) {
                nextStepEditorState.value = editor.copy(error = R.string.next_step_too_long)
                return
            }
            val saving = editor.copy(busy = true, error = null)
            nextStepEditorState.value = saving
            viewModelScope.launch {
                val saved = persistNextStep(editor, complete)
                nextStepEditorState.compareAndSet(
                    saving,
                    if (saved) null else editor.copy(error = R.string.next_step_write_failed),
                )
            }
        }

        private suspend fun persistNextStep(
            editor: NextStepEditorState,
            complete: Boolean,
        ): Boolean =
            try {
                if (complete) {
                    repository.completeNextStep(editor.projectId, checkNotNull(editor.original))
                } else {
                    repository.saveNextStep(editor.projectId, editor.original, editor.draft)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                false
            }

        val onboardingState = onboardingStateRepository.state
        private val _projectSetupCelebration = MutableStateFlow<ProjectSetupVisit?>(null)
        val projectSetupCelebration: StateFlow<ProjectSetupVisit?> = _projectSetupCelebration.asStateFlow()
        private val _patternImportInProgress = MutableStateFlow(false)
        val patternImportInProgress: StateFlow<Boolean> = _patternImportInProgress.asStateFlow()
        private var patternImportsInFlight = 0
        private val _viewerEvents = MutableSharedFlow<CounterViewerEvent>(extraBufferCapacity = 1)
        val viewerEvents: SharedFlow<CounterViewerEvent> = _viewerEvents.asSharedFlow()
        private val _stepFeedback = MutableSharedFlow<MainCounterStepFeedback>(extraBufferCapacity = 1)
        val stepFeedback: SharedFlow<MainCounterStepFeedback> = _stepFeedback.asSharedFlow()
        private val stepSizeSaveMutex = Mutex()
        private var stitchActionVersion = 0L

        // Rajat huomioivat askeleet ajetaan napautusjärjestyksessä.
        private var secondaryActionVersion = 0L
        private val secondaryCountSaveMutex = Mutex()
        private var projectSelectionVersion = 0L
        private var counterStateVersion = 0L
        private var projectObservationVersion = 0L
        private var counterActionVersion = 0L
        private val counterWriteMutex = Mutex()
        private val pendingCounterWrites = mutableMapOf<Long, Int>()
        internal val currentProjectSelectionVersion: Long get() = projectSelectionVersion
        private var lastConfirmedCounterProject: CounterProject? = null
        private var sessionTotalRequestVersion = 0L
        private var pendingNotesBase: PendingNotesSave? = null
        private val notesSaveMutex = Mutex()
        private val targetRowsSaveMutex = Mutex()
        private var targetRowsRequestVersion = 0L
        private val projectClosedEventChannel = Channel<Long>(Channel.CONFLATED)
        val projectClosedEvents = projectClosedEventChannel.receiveAsFlow()
        private val _pendingCompletion = MutableStateFlow<ProjectCompletionCelebration?>(null)
        val pendingCompletion: StateFlow<ProjectCompletionCelebration?> = _pendingCompletion.asStateFlow()

        fun consumeCompletion(eventId: Long) {
            _pendingCompletion.update { if (it?.snapshot?.eventId == eventId) null else it }
        }

        @MainThread
        fun consumeProjectClosedEvent(
            selectionVersion: Long,
            onClose: () -> Unit,
        ) {
            if (selectionVersion == projectSelectionVersion) onClose()
        }

        val savedYarnCards: StateFlow<List<YarnCard>> =
            yarnCardRepository.getAllCards().stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList(),
            )

        val savedPatterns: StateFlow<List<SavedPattern>> =
            savedPatternRepository.getAll().stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000),
                emptyList(),
            )

        @OptIn(ExperimentalCoroutinesApi::class)
        val allPhotos: StateFlow<List<ProgressPhoto>?> =
            uiState
                .map { it.projectId }
                .distinctUntilChanged()
                .transformLatest { projectId ->
                    emit(null)
                    if (projectId != null) emitAll(photoRepository.getPhotosForProject(projectId))
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), null)

        private var selectedProjectJob: Job? = null
        private var projectSelectionJob: Job? = null
        private var workSessionActionJob: Job? = null
        private var sessionPresentationJob: Job? = null
        private var sessionStopSummaryJob: Job? = null
        private var pendingWorkSessionRetry: (() -> Unit)? = null
        private var reminderCollectionJob: Job? = null
        private var counterCollectionJob: Job? = null
        private var photoCollectionJob: Job? = null
        private var projectYarnNoteCollectionJob: Job? = null
        private var projectDocumentCollectionJob: Job? = null
        private val selectedLinkedYarnIds = MutableStateFlow("")
        private var pendingSavedPatternAttachment: SavedPattern? = null
        private var pendingProjectCounterCreation: PendingProjectCounterCreation? = null
        var reminderCreationInFlight = false
            private set
        internal var projectCounterCreationInFlight = false
            private set
        private var projectCompletionJob: Job? = null
        private var projectCompletionVersion = 0L
        private var hasProjectCompletionRetry = false
        private var pendingReactivation: PendingProjectReactivation?
            get() =
                savedStateHandle.get<Long>("pending_reactivation_project_id")?.let { projectId ->
                    PendingProjectReactivation(projectId, savedStateHandle["pending_reactivation_completed_at"])
                }
            set(value) {
                savedStateHandle["pending_reactivation_completed_at"] = value?.completedAt
                savedStateHandle["pending_reactivation_project_id"] = value?.projectId
            }
        private var reactivationJob: Job? = null
        private var reactivationRetryRequested = false
        private val reactivationErrorsChannel = Channel<Unit>(Channel.BUFFERED)
        val reactivationErrors = reactivationErrorsChannel.receiveAsFlow()

        private val photoErrorsChannel = Channel<Unit>(Channel.BUFFERED)
        val photoErrors = photoErrorsChannel.receiveAsFlow()

        private val projectContentErrorsChannel = Channel<Unit>(Channel.BUFFERED)
        val projectContentErrors = projectContentErrorsChannel.receiveAsFlow()
        private val projectCounterCreatedChannel = Channel<String>(Channel.BUFFERED)
        internal val projectCounterCreated = projectCounterCreatedChannel.receiveAsFlow()
        private val projectYarnSavedChannel = Channel<Long>(Channel.BUFFERED)
        val projectYarnSaved = projectYarnSavedChannel.receiveAsFlow()
        private val savingProjectYarnNoteIds = mutableSetOf<Long>()
        private var projectDeletionJob: Job? = null
        private var pendingReminderDraft: PendingReminderDraft? = null
        private var pendingProjectYarnNoteId: Long? = null
        private val lifecycleObserver =
            object : DefaultLifecycleObserver {
                override fun onResume(owner: LifecycleOwner) {
                    refreshActiveSession()
                }

                override fun onPause(owner: LifecycleOwner) {
                    applicationScope.launch {
                        runCatching { repository.checkpointActiveSession() }
                    }
                }
            }

        init {
            ProcessLifecycleOwner.get().lifecycle.addObserver(lifecycleObserver)
            restoreSelectedProject()
            observeProjects()
            observeActiveSession()
            observePreferences()
            observeProState()
        }

        private fun observePreferences() {
            viewModelScope.launch {
                preferencesManager.preferences.collect { prefs ->
                    _uiState.update {
                        it.copy(
                            hapticFeedback = prefs.hapticFeedback,
                            preferencesLoaded = true,
                            keepScreenAwake = prefs.keepScreenAwake,
                        )
                    }
                }
            }
        }

        private fun observeProState() {
            viewModelScope.launch {
                combine(
                    proManager.proState,
                    proManager.initialControlsReady,
                    proManager.initialStateReady,
                ) { state, controlsReady, accessReady ->
                    Triple(state, controlsReady, accessReady)
                }.collect { (proState, controlsReady, accessReady) ->
                    _uiState.update {
                        val canCreateNotes = proState.hasFeature(ProFeature.NOTES)
                        val canCreateSecondaryCounter = proState.hasFeature(ProFeature.SECONDARY_COUNTER)
                        it.copy(
                            isPro = proState.isPro,
                            proStateLoaded = controlsReady,
                            proState = proState,
                            proAccessReady = accessReady,
                            proStatus = proState.status,
                            canCreateNotes = canCreateNotes,
                            canUseNotes = it.notesCreated || canCreateNotes,
                            canCreateSecondaryCounter = canCreateSecondaryCounter,
                            canUseSecondaryCounter =
                                it.secondaryCounterUsed || canCreateSecondaryCounter,
                            canUseMultipleCounters = proState.hasFeature(ProFeature.MULTIPLE_COUNTERS),
                            canUseRowReminders = proState.hasFeature(ProFeature.ROW_REMINDERS),
                            canUseProgressPhotos = proState.hasFeature(ProFeature.PROGRESS_PHOTOS),
                            canUsePatternCameraScan = proState.hasFeature(ProFeature.PATTERN_CAMERA_SCAN),
                            canUseYarnCards = proState.hasFeature(ProFeature.UNLIMITED_YARN),
                        )
                    }
                    launchPendingReactivation(checkEligibility = true)
                }
            }
        }

        private fun observeProjects() {
            viewModelScope.launch {
                repository.getActiveProjects().collect { list ->
                    _uiState.update {
                        it.copy(
                            projects = list,
                            projectsLoaded = true,
                        )
                    }
                    if (projectSelectionJob == null) restorePendingReactivation()
                    if (list.isEmpty()) {
                        launchPendingReactivation(checkEligibility = true)
                    }
                    if (selectedProjectJob != null || projectSelectionJob != null) return@collect
                    if (list.isEmpty()) {
                        clearSelectedProject()
                        return@collect
                    }
                    openProjectFromActiveList(list)
                }
            }
        }

        private suspend fun openProjectFromActiveList(projects: List<CounterProject>) {
            val currentId = _uiState.value.projectId ?: savedStateHandle.get<Long>(KEY_SELECTED_PROJECT_ID)
            val target = projects.firstOrNull { it.id == currentId } ?: projects.firstOrNull()
            if (target != null) openProject(target)
        }

        private fun restoreSelectedProject() {
            val projectId = savedStateHandle.get<Long>(KEY_SELECTED_PROJECT_ID) ?: return
            if (pendingReactivation != null) return
            val selectionVersion = projectSelectionVersion
            _uiState.update { it.copy(isRestoringProject = true) }
            projectSelectionJob =
                viewModelScope.launch {
                    val project = repository.observeProject(projectId).first()
                    currentCoroutineContext().ensureActive()
                    if (project == null) {
                        closeSelectedProject(selectionVersion)
                    } else {
                        openProject(project, restoring = true)
                    }
                }
        }

        fun selectProject(project: CounterProject) {
            projectSelectionVersion++
            if (project.id != (_uiState.value.projectId ?: pendingReactivation?.projectId)) dismissPendingReactivation()
            projectSelectionJob?.cancel()
            projectSelectionJob =
                viewModelScope.launch {
                    openProject(project)
                }
        }

        private suspend fun restorePendingReactivation() {
            if (_uiState.value.projectId != null) return
            val request = pendingReactivation ?: return
            if (savedStateHandle.get<Long>(KEY_SELECTED_PROJECT_ID) != request.projectId) {
                clearPendingReactivation()
                return
            }
            val project = repository.getProject(request.projectId)
            if (pendingReactivation != request || _uiState.value.projectId != null) return
            if (project == null || !project.isCompleted || project.completedAt != request.completedAt) {
                clearPendingReactivation()
                return
            }
            openProject(project)
            launchPendingReactivation(checkEligibility = true)
        }

        private fun observeSelectedProject(projectId: Long) {
            val selectionVersion = projectSelectionVersion
            selectedProjectJob?.cancel()
            selectedProjectJob =
                viewModelScope.launch {
                    launch {
                        repository.observeCanUndo(projectId).collect { canUndo ->
                            updateSelectedProjectState(projectId, selectionVersion) {
                                it.copy(canUndo = canUndo)
                            }
                        }
                    }
                    launch {
                        var sessionsObserved = false
                        repository.observeHasSessionsForProject(projectId).collectLatest { hasSessions ->
                            updateSelectedProjectState(projectId, selectionVersion) {
                                it.copy(hasSessions = hasSessions, sessionsLoadedProjectId = projectId)
                            }
                            if (sessionsObserved && selectionVersion == projectSelectionVersion) {
                                loadTotalSessionMinutes(projectId)
                            }
                            sessionsObserved = true
                        }
                    }
                    launch {
                        combine(selectedLinkedYarnIds, savedYarnCards, ::summarizeLinkedYarns).collect { yarns ->
                            updateSelectedProjectState(projectId, selectionVersion) {
                                it.copy(linkedYarns = yarns)
                            }
                        }
                    }
                    var previousObservedProject: CounterProject? = null
                    combine(
                        repository.observeProject(projectId),
                        savedPatternRepository.getAll(),
                    ) { project, patterns ->
                        project to project?.linkedPatternId?.let { id -> patterns.firstOrNull { it.id == id } }
                    }.collect { (project, linkedPattern) ->
                        previousObservedProject =
                            handleSelectedProjectObservation(
                                projectId = projectId,
                                selectionVersion = selectionVersion,
                                project = project,
                                linkedPattern = linkedPattern,
                                previousObservedProject = previousObservedProject,
                            )
                    }
                }
        }

        private fun updateSelectedProjectState(
            projectId: Long,
            selectionVersion: Long,
            transform: (CounterUiState) -> CounterUiState,
        ) {
            _uiState.update { state ->
                if (state.projectId == projectId && selectionVersion == projectSelectionVersion) {
                    transform(state)
                } else {
                    state
                }
            }
        }

        private suspend fun handleSelectedProjectObservation(
            projectId: Long,
            selectionVersion: Long,
            project: CounterProject?,
            linkedPattern: SavedPattern?,
            previousObservedProject: CounterProject?,
        ): CounterProject? {
            if (project == null) {
                handleMissingSelectedProject(projectId, selectionVersion)
                return previousObservedProject
            }

            pendingReactivation?.let { pending ->
                if (pending.projectId != project.id ||
                    !project.isCompleted ||
                    pending.completedAt != project.completedAt
                ) {
                    dismissPendingReactivation()
                }
            }
            val previousState = _uiState.value
            if (previousObservedProject == project) {
                _uiState.update { it.copy(linkedPattern = linkedPattern, patternLoadedProjectId = projectId) }
                return project
            }
            val hasPendingCountWrite = selectionVersion in pendingCounterWrites
            val confirmedCount =
                project.count.takeIf { !hasPendingCountWrite || it != lastConfirmedCounterProject?.count }
            val effectiveProject =
                if (hasPendingCountWrite) {
                    project.copy(count = previousState.counter.count, currentStitch = previousState.currentStitch)
                } else {
                    project
                }
            val countChanged = previousState.counter.count != effectiveProject.count
            lastConfirmedCounterProject = project
            projectObservationVersion++
            counterStateVersion++
            _uiState.update { state ->
                val observed =
                    state
                        .withObservedProject(effectiveProject, confirmedCount, hasPendingCountWrite)
                        .copy(linkedPattern = linkedPattern, patternLoadedProjectId = projectId)
                if (pendingNotesBase?.selectionVersion == selectionVersion) {
                    observed.copy(notes = state.notes)
                } else {
                    observed
                }
            }
            if (countChanged) {
                syncRepeatSectionCounters(effectiveProject.count, _uiState.value.projectCounters, persist = true)
            }
            selectedLinkedYarnIds.value = project.yarnCardIds
            if (previousObservedProject != null && previousObservedProject.toWidgetData() != project.toWidgetData()) {
                syncWidget(project)
            }
            return project
        }

        private fun handleMissingSelectedProject(
            projectId: Long,
            selectionVersion: Long,
        ) {
            if (selectionVersion != projectSelectionVersion) return
            val wasSelected = _uiState.value.projectId == projectId
            _uiState.update { state ->
                if (state.projectId == projectId) state.copy(projectId = null) else state
            }
            if (wasSelected) {
                closeSelectedProject(selectionVersion)
            }
        }

        fun linkYarnCard(cardId: Long) {
            val projectId = _uiState.value.projectId ?: return
            updateYarnCardLink(cardId, projectId)
        }

        fun unlinkYarnCard(cardId: Long) {
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                yarnCardRepository.updateLinkedProjectId(cardId, null, expectedLinkedProjectId = projectId)
            }
        }

        private fun updateYarnCardLink(
            cardId: Long,
            projectId: Long?,
        ) {
            launchProjectContentMutation { yarnCardRepository.updateLinkedProjectId(cardId, projectId) }
        }

        private fun launchProjectContentMutation(
            scope: CoroutineScope = viewModelScope,
            operation: suspend () -> Boolean,
        ) {
            scope.launch {
                try {
                    if (!operation()) {
                        projectContentErrorsChannel.send(Unit)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    projectContentErrorsChannel.send(Unit)
                }
            }
        }

        private fun summarizeLinkedYarns(
            yarnCardIds: String,
            cards: List<YarnCard>,
        ): List<LinkedYarnSummary> {
            val ids = parseYarnCardIds(yarnCardIds)
            if (ids.isEmpty()) return emptyList()
            val cardsById = cards.associateBy { it.id }
            return ids.mapNotNull { id ->
                cardsById[id]?.let { card ->
                    val colorLine = yarnColorSummary(card, context.resources, includeDyeLot = true)
                    LinkedYarnSummary(id, card.displayName(::fallbackYarnCardName), colorLine)
                }
            }
        }

        private fun fallbackYarnCardName(id: Long): String = context.getString(R.string.yarn_card_number_fallback, id)

        private fun observeProjectYarnNotes(projectId: Long) {
            projectYarnNoteCollectionJob?.cancel()
            projectYarnNoteCollectionJob =
                viewModelScope.launch {
                    projectYarnNoteRepository.observeForProject(projectId).collect { notes ->
                        _uiState.update { it.copy(projectYarnNotes = notes) }
                    }
                }
        }

        private var pendingYarnNoteCreation: Pair<Long?, Deferred<ProjectYarnNoteEditResult>>? = null

        fun pendingProjectYarnNoteCreation(): Deferred<ProjectYarnNoteEditResult>? =
            pendingYarnNoteCreation
                ?.takeIf { it.first == _uiState.value.projectId && !it.second.isCancelled }
                ?.second

        fun consumeProjectYarnNoteCreation(request: Deferred<ProjectYarnNoteEditResult>) {
            if (pendingYarnNoteCreation?.second === request && request.isCompleted) {
                pendingYarnNoteCreation = null
            }
        }

        fun saveProjectYarnNote(
            name: String,
            description: String,
            quantity: Int,
            notes: String,
        ): Deferred<ProjectYarnNoteEditResult> {
            pendingProjectYarnNoteCreation()?.let { return it }
            val projectId = _uiState.value.projectId
            val request =
                viewModelScope.async {
                    if (projectId == null) return@async ProjectYarnNoteEditResult.Missing
                    if (name.isBlank()) return@async ProjectYarnNoteEditResult.InvalidName
                    val saved =
                        tryProjectWrite {
                            projectYarnNoteRepository.save(
                                ProjectYarnNote(
                                    projectId = projectId,
                                    name = name,
                                    description = description,
                                    quantity = quantity,
                                    notes = notes,
                                ),
                            ) > 0L
                        }
                    if (!saved) projectContentErrorsChannel.send(Unit)
                    if (saved) ProjectYarnNoteEditResult.Saved else ProjectYarnNoteEditResult.Failed
                }
            pendingYarnNoteCreation = projectId to request
            return request
        }

        fun editProjectYarnNote(
            original: ProjectYarnNote,
            draft: ProjectYarnNote,
        ): Deferred<ProjectYarnNoteEditResult> =
            viewModelScope.async {
                if (_uiState.value.projectId != original.projectId) {
                    return@async ProjectYarnNoteEditResult.Missing
                }
                try {
                    projectYarnNoteRepository.edit(original, draft)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    ProjectYarnNoteEditResult.Failed
                }
            }

        fun deleteProjectYarnNote(noteId: Long) {
            launchProjectContentMutation {
                projectYarnNoteRepository.delete(noteId)
                true
            }
        }

        fun saveProjectYarnNoteToMyYarn(noteId: Long): Boolean {
            pendingProjectYarnNoteId = noteId
            return runProjectYarnNoteSaveIfAllowed(
                noteId = noteId,
                canUseYarnCards = proManager.hasFeature(ProFeature.UNLIMITED_YARN),
                save = { savePendingProjectYarnNoteToMyYarn() },
            )
        }

        fun retrySaveProjectYarnNoteToMyYarn(): Boolean {
            val noteId = pendingProjectYarnNoteId ?: return false
            return runProjectYarnNoteSaveIfAllowed(
                noteId = noteId,
                canUseYarnCards = proManager.hasFeature(ProFeature.UNLIMITED_YARN),
                save = { savePendingProjectYarnNoteToMyYarn() },
            )
        }

        private fun savePendingProjectYarnNoteToMyYarn() {
            val noteId = pendingProjectYarnNoteId ?: return
            pendingProjectYarnNoteId = null
            val projectId = _uiState.value.projectId ?: return
            if (!savingProjectYarnNoteIds.add(noteId)) return
            val selectionVersion = projectSelectionVersion
            launchProjectContentMutation {
                try {
                    val saved = projectYarnNoteRepository.saveToMyYarn(noteId) != null
                    if (saved && selectionVersion == projectSelectionVersion) {
                        projectYarnSavedChannel.send(projectId)
                    }
                    saved
                } finally {
                    savingProjectYarnNoteIds.remove(noteId)
                }
            }
        }

        private suspend fun loadTotalSessionMinutes(projectId: Long) {
            if (_uiState.value.projectId != projectId) return
            val selectionVersion = projectSelectionVersion
            val requestVersion = ++sessionTotalRequestVersion
            val minutes =
                try {
                    repository.getTotalMinutesForProject(projectId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    // A failed display refresh must not interrupt an already committed session action.
                    return
                }
            _uiState.update { state ->
                if (state.projectId == projectId &&
                    selectionVersion == projectSelectionVersion &&
                    requestVersion == sessionTotalRequestVersion
                ) {
                    state.copy(totalSessionMinutes = minutes)
                } else {
                    state
                }
            }
        }

        private suspend fun openProject(
            project: CounterProject,
            restoring: Boolean = false,
        ) {
            projectSelectionVersion++
            if (_uiState.value.projectId != project.id) {
                pendingProjectYarnNoteId = null
                invalidateProjectCompletion()
                nextStepEditorState.value = null
                if (counterEditorState.value?.projectId != project.id) setCounterEditor(null)
                pendingProjectCounterCreation = null
            }
            if (pendingReactivation?.projectId != project.id) dismissPendingReactivation()
            selectedLinkedYarnIds.value = project.yarnCardIds

            saveSelectedProject(project.id)

            lastConfirmedCounterProject = project
            _uiState.update { it.withStartedProject(project) }
            observeSelectedProject(project.id)
            observeReminders(project.id)
            observeProjectCounters(project.id, persistInitialSync = !restoring)
            observeLatestPhotos(project.id)
            observeProjectYarnNotes(project.id)
            observeProjectDocuments(project.id)
            syncWidget(project)
            attachPendingSavedPatternIfReady()
            loadTotalSessionMinutes(project.id)
        }

        private fun saveSelectedProject(projectId: Long) {
            savedStateHandle[KEY_SELECTED_PROJECT_ID] = projectId
        }

        private fun observeProjectDocuments(projectId: Long) {
            projectDocumentCollectionJob?.cancel()
            projectDocumentCollectionJob =
                viewModelScope.launch {
                    combine(
                        projectDocumentRepository.observeDocuments(projectId),
                        projectDocumentRepository.observeActiveDocument(projectId),
                    ) { documents, activeDocument ->
                        documents to activeDocument
                    }.collect { (documents, activeDocument) ->
                        val availability =
                            documents.associate { document ->
                                document.id to
                                    try {
                                        projectDocumentRepository.isAvailable(document)
                                    } catch (cancellation: CancellationException) {
                                        throw cancellation
                                    } catch (_: Exception) {
                                        false
                                    }
                            }
                        val primary = primaryProjectDocument(documents)
                        _uiState.update { state ->
                            state.copy(
                                projectDocuments = documents,
                                documentsLoadedProjectId = projectId,
                                projectDocumentAvailability = availability,
                                patternUri = primary?.localPdfUri,
                                patternName = primary?.label,
                                currentPatternPage = activeDocument?.currentPage ?: 0,
                                readingLineEnabled = activeDocument?.readingLineEnabled ?: false,
                                readingLineYFraction =
                                    activeDocument?.readingLineYFraction ?: DEFAULT_READING_LINE_Y_FRACTION,
                                readingLineFollowCurrentRow = activeDocument?.readingLineFollowCurrentRow ?: true,
                                verticalReadingGuideEnabled = activeDocument?.verticalReadingGuideEnabled ?: false,
                                verticalReadingGuideXFraction =
                                    activeDocument?.verticalReadingGuideXFraction ?: DEFAULT_READING_GUIDE_FRACTION,
                                patternRowMapping = activeDocument?.rowMapping,
                            )
                        }
                    }
                }
        }

        fun selectProjectDocument(
            documentId: Long,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.select(projectId, documentId)
        }

        fun renameProjectDocument(
            documentId: Long,
            label: String,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.rename(projectId, documentId, label)
        }

        fun moveProjectDocumentEarlier(
            documentId: Long,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.moveEarlier(projectId, documentId)
        }

        fun moveProjectDocumentLater(
            documentId: Long,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.moveLater(projectId, documentId)
        }

        fun setPrimaryProjectDocument(
            documentId: Long,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.setPrimary(projectId, documentId)
        }

        fun removeProjectDocument(
            documentId: Long,
            onResult: (ProjectDocumentMutationResult) -> Unit,
        ) = mutateProjectDocument(onResult) { projectId ->
            projectDocumentRepository.remove(projectId, documentId)
        }

        private fun mutateProjectDocument(
            onResult: (ProjectDocumentMutationResult) -> Unit,
            mutation: suspend (Long) -> ProjectDocumentMutationResult,
        ) {
            val projectId = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            viewModelScope.launch {
                val result = mutation(projectId)
                if (selectionVersion == projectSelectionVersion && _uiState.value.projectId == projectId) {
                    onResult(result)
                }
            }
        }

        private fun clearSelectedProject() {
            pendingProjectYarnNoteId = null
            nextStepEditorState.value = null
            setCounterEditor(null)
            pendingProjectCounterCreation = null
            reminderCollectionJob?.cancel()
            photoCollectionJob?.cancel()
            projectSelectionVersion++
            lastConfirmedCounterProject = null
            invalidateProjectCompletion()
            dismissPendingReactivation()
            savedStateHandle.remove<Long>(KEY_SELECTED_PROJECT_ID)
            _uiState.update {
                it.copy(
                    isRestoringProject = false,
                    sessionStartConflict = null,
                    reminders = emptyList(),
                    activeAlert = null,
                    dismissedReminderTrigger = null,
                    showCountRecoveryHint = false,
                )
            }
        }

        private fun closeSelectedProject(selectionVersion: Long) {
            if (selectionVersion != projectSelectionVersion) return
            clearSelectedProject()
            projectClosedEventChannel.trySend(projectSelectionVersion)
        }

        private fun observeActiveSession() {
            viewModelScope.launch {
                repository.observeActiveSession().collectLatest { session ->
                    val sessionSeconds = session?.let { repository.activeSessionDurationSeconds(it) } ?: 0L
                    _uiState.update { state ->
                        state.copy(
                            activeSession = session,
                            activeSessionLoaded = true,
                            sessionSeconds = sessionSeconds,
                            showSessionRecoveryPrompt = state.shouldShowRecoveryPrompt(session),
                        )
                    }
                }
            }
            refreshActiveSession()
        }

        private fun refreshActiveSession() {
            viewModelScope.launch {
                val expectedSession = _uiState.value.activeSession
                val session =
                    try {
                        repository.refreshActiveSession().let { refreshed ->
                            refreshed to (refreshed?.let { repository.activeSessionDurationSeconds(it) } ?: 0L)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        _uiState.update { it.copy(initialSessionRefreshFinished = true) }
                        return@launch
                    }
                val (refreshed, sessionSeconds) = session
                _uiState.update {
                    if (it.activeSession != expectedSession) return@update it.copy(initialSessionRefreshFinished = true)
                    it.copy(
                        initialSessionRefreshFinished = true,
                        activeSession = refreshed,
                        sessionSeconds = sessionSeconds,
                        showSessionRecoveryPrompt = it.shouldShowRecoveryPrompt(refreshed),
                    )
                }
            }
        }

        private fun CounterUiState.shouldShowRecoveryPrompt(session: ActiveWorkSession?): Boolean =
            session?.needsRecoveryReview == true &&
                (
                    !session.recoveryPromptShown ||
                        (
                            showSessionRecoveryPrompt &&
                                activeSession?.sessionToken == session.sessionToken &&
                                activeSession.recoveryIntervalToken == session.recoveryIntervalToken
                        )
                )

        fun refreshSessionPresentationTime() {
            if (sessionPresentationJob?.isActive == true) return
            val session = _uiState.value.activeSession ?: return
            sessionPresentationJob =
                viewModelScope.launch {
                    if (!session.needsRecoveryReview && repository.activeSessionNeedsRecovery(session)) {
                        if (_uiState.value.activeSession == session) refreshActiveSession()
                        return@launch
                    }
                    val sessionSeconds = repository.activeSessionDurationSeconds(session)
                    _uiState.update { state ->
                        if (state.activeSession == session) {
                            state.copy(sessionSeconds = sessionSeconds)
                        } else {
                            state
                        }
                    }
                }
        }

        fun startWorkSession() {
            analytics.track(UsageEvent.WORK_SESSION_START_REQUESTED)
            val projectId = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            launchWorkSessionAction {
                val result = repository.startSession(projectId)
                if (selectionVersion != projectSelectionVersion || _uiState.value.projectId != projectId) {
                    return@launchWorkSessionAction
                }
                when (result) {
                    is StartSessionResult.ProjectConflict -> {
                        _uiState.update {
                            it.copy(
                                sessionStartConflict =
                                    SessionStartConflict(result.activeSession, result.requestedProjectId),
                            )
                        }
                    }

                    is StartSessionResult.AlreadyActive,
                    is StartSessionResult.Started,
                    StartSessionResult.ProjectCompleted,
                    StartSessionResult.ProjectMissing,
                    -> {}

                    StartSessionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_start) {
                            if (selectionVersion == projectSelectionVersion) startWorkSession()
                        }
                    }

                    StartSessionResult.HistoryLimitReached -> {
                        showWorkSessionError(R.string.work_session_history_full)
                    }
                }
            }
        }

        fun cancelSessionStartConflict() {
            _uiState.update { it.copy(sessionStartConflict = null) }
        }

        fun resolveSessionStartConflict(
            saveCurrent: Boolean,
            onSwitchProject: (Long) -> Unit = ::selectProjectById,
        ) {
            val conflict = _uiState.value.sessionStartConflict ?: return
            val selectionVersion = projectSelectionVersion
            if (saveCurrent && conflict.activeSession.needsRecoveryReview) {
                _uiState.update {
                    it.copy(
                        sessionStartConflict = null,
                        showSessionRecoveryPrompt = true,
                    )
                }
                onSwitchProject(conflict.activeSession.projectId)
                return
            }
            launchWorkSessionAction {
                val result =
                    repository.replaceActiveSession(
                        requestedProjectId = conflict.requestedProjectId,
                        expectedSession = conflict.activeSession,
                        saveCurrent = saveCurrent,
                    )
                if (selectionVersion != projectSelectionVersion || _uiState.value.sessionStartConflict != conflict) {
                    return@launchWorkSessionAction
                }
                when {
                    result == StartSessionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_start) {
                            if (selectionVersion == projectSelectionVersion &&
                                _uiState.value.sessionStartConflict == conflict
                            ) {
                                resolveSessionStartConflict(saveCurrent, onSwitchProject)
                            }
                        }
                    }

                    result == StartSessionResult.HistoryLimitReached -> {
                        showWorkSessionError(R.string.work_session_history_full)
                    }

                    result is StartSessionResult.ProjectConflict -> {
                        _uiState.update {
                            it.copy(
                                sessionStartConflict =
                                    SessionStartConflict(result.activeSession, result.requestedProjectId),
                            )
                        }
                    }

                    else -> {
                        _uiState.update { it.copy(sessionStartConflict = null) }
                    }
                }
            }
        }

        fun returnToActiveSessionProject(onSwitchProject: (Long) -> Unit = ::selectProjectById) {
            val activeProjectId =
                _uiState.value.sessionStartConflict
                    ?.activeSession
                    ?.projectId
                    ?: return
            _uiState.update { it.copy(sessionStartConflict = null) }
            onSwitchProject(activeProjectId)
        }

        fun stopWorkSession() {
            val active = _uiState.value.activeSession ?: return
            sessionStopSummaryJob?.cancel()
            val selectionVersion = projectSelectionVersion
            sessionStopSummaryJob =
                viewModelScope.launch {
                    prepareSessionStopSummary(active.sessionToken, selectionVersion)
                }
        }

        private suspend fun prepareSessionStopSummary(
            sessionToken: String,
            selectionVersion: Long,
        ) {
            while (currentCoroutineContext().isActive && selectionVersion == projectSelectionVersion) {
                val current = _uiState.value.activeSession ?: return
                if (current.sessionToken != sessionToken) return
                if (current.needsRecoveryReview) {
                    _uiState.update { it.copy(showSessionRecoveryPrompt = true) }
                    return
                }
                val durationSeconds = repository.activeSessionDurationSeconds(current)
                if (selectionVersion != projectSelectionVersion) return
                val state = _uiState.value
                if (state.activeSession != current) continue
                if (
                    _uiState.compareAndSet(
                        state,
                        state.copy(
                            sessionStopSummary =
                                SessionStopSummary(
                                    sessionToken = current.sessionToken,
                                    counterUnit = current.counterUnit,
                                    projectName = state.projectName,
                                    durationSeconds = durationSeconds,
                                    rowsWorked = current.trustedRowsWorked,
                                    endRow = current.trustedLastObservedRow,
                                ),
                        ),
                    )
                ) {
                    return
                }
            }
        }

        fun saveStoppedWorkSession(summary: SessionStopSummary) {
            val state = _uiState.value
            if (state.sessionStopSummary !== summary) return
            val active = state.activeSession ?: return
            val projectId = active.projectId
            val selectionVersion = projectSelectionVersion
            launchWorkSessionAction {
                when (
                    val result =
                        repository.stopSession(
                            sessionToken = summary.sessionToken,
                            reviewedDurationSeconds = summary.durationSeconds,
                            reviewedRowsWorked = summary.rowsWorked,
                            reviewedEndRow = summary.endRow,
                        )
                ) {
                    is StopSessionResult.Saved -> {
                        if (result.completedSessionId != null) analytics.track(UsageEvent.WORK_SESSION_SAVED)
                        loadTotalSessionMinutes(projectId)
                        clearSessionStopSummary(summary.sessionToken)
                    }

                    is StopSessionResult.NeedsRecoveryReview -> {
                        handleStopRecoveryReview(summary, active, result.session)
                    }

                    StopSessionResult.NoActiveSession -> {
                        clearSessionStopSummary(summary.sessionToken)
                    }

                    StopSessionResult.StaleAction -> {
                        refreshRejectedStopSummary(summary, active, selectionVersion)
                    }

                    StopSessionResult.Discarded -> {}

                    StopSessionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_save) { saveStoppedWorkSession(summary) }
                    }

                    StopSessionResult.HistoryLimitReached -> {
                        showWorkSessionError(R.string.work_session_history_full)
                    }
                }
            }
        }

        private suspend fun refreshRejectedStopSummary(
            summary: SessionStopSummary,
            expectedSession: ActiveWorkSession,
            selectionVersion: Long,
        ) {
            if (_uiState.value.sessionStopSummary !== summary) return
            val refreshed =
                try {
                    repository.refreshActiveSession()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    reportStopSummaryRefreshFailure(summary, selectionVersion)
                    return
                }
            val state = _uiState.value
            if (state.sessionStopSummary !== summary || selectionVersion != projectSelectionVersion) return
            val currentSession = if (state.activeSession == expectedSession) refreshed else state.activeSession
            if (currentSession?.sessionToken != summary.sessionToken) {
                clearSessionStopSummary(summary.sessionToken)
            } else if (currentSession.needsRecoveryReview) {
                handleStopRecoveryReview(summary, expectedSession, currentSession)
            } else {
                _uiState.update { it.copy(activeSession = currentSession) }
                stopWorkSession()
            }
        }

        private fun reportStopSummaryRefreshFailure(
            summary: SessionStopSummary,
            selectionVersion: Long,
        ) {
            if (_uiState.value.sessionStopSummary !== summary || selectionVersion != projectSelectionVersion) return
            clearSessionStopSummary(summary.sessionToken)
            showWorkSessionError(R.string.work_session_could_not_save) {
                if (selectionVersion == projectSelectionVersion &&
                    _uiState.value.activeSession?.sessionToken == summary.sessionToken
                ) {
                    stopWorkSession()
                }
            }
        }

        private fun clearSessionStopSummary(sessionToken: String) {
            _uiState.update {
                if (it.sessionStopSummary?.sessionToken == sessionToken) it.copy(sessionStopSummary = null) else it
            }
        }

        fun discardStoppedWorkSession(summary: SessionStopSummary) {
            if (_uiState.value.sessionStopSummary !== summary) return
            launchWorkSessionAction {
                when (repository.discardActiveSession(summary.sessionToken)) {
                    StopSessionResult.Discarded,
                    StopSessionResult.NoActiveSession,
                    StopSessionResult.StaleAction,
                    -> {
                        _uiState.update {
                            if (it.sessionStopSummary?.sessionToken == summary.sessionToken) {
                                it.copy(sessionStopSummary = null)
                            } else {
                                it
                            }
                        }
                    }

                    is StopSessionResult.NeedsRecoveryReview,
                    is StopSessionResult.Saved,
                    -> {}

                    StopSessionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_discard) {
                            discardStoppedWorkSession(summary)
                        }
                    }

                    StopSessionResult.HistoryLimitReached -> {}
                }
            }
        }

        fun cancelSessionStop() {
            sessionStopSummaryJob?.cancel()
            _uiState.update { it.copy(sessionStopSummary = null) }
        }

        private suspend fun handleStopRecoveryReview(
            summary: SessionStopSummary,
            expectedSession: ActiveWorkSession,
            recovery: ActiveWorkSession,
        ) {
            if (_uiState.value.sessionStopSummary !== summary) return
            val recoverySeconds = repository.activeSessionDurationSeconds(recovery)
            _uiState.update { state ->
                if (state.sessionStopSummary !== summary) return@update state
                val currentSession = if (state.activeSession == expectedSession) recovery else state.activeSession
                state.copy(
                    activeSession = currentSession,
                    sessionSeconds =
                        if (state.activeSession == expectedSession) recoverySeconds else state.sessionSeconds,
                    sessionStopSummary = null,
                    showSessionRecoveryPrompt =
                        state.showSessionRecoveryPrompt ||
                            (
                                currentSession?.sessionToken == recovery.sessionToken &&
                                    currentSession.recoveryIntervalToken == recovery.recoveryIntervalToken
                            ),
                )
            }
        }

        fun dismissRecoveryPrompt(active: ActiveWorkSession? = _uiState.value.activeSession) {
            val intervalToken = active?.recoveryIntervalToken ?: return
            dismissRecoveryPrompt(active, intervalToken)
        }

        private fun dismissRecoveryPrompt(
            active: ActiveWorkSession,
            intervalToken: String,
        ) {
            viewModelScope.launch {
                try {
                    if (!repository.markRecoveryPromptShown(active.sessionToken, intervalToken)) return@launch
                    _uiState.update {
                        if (
                            it.activeSession?.sessionToken == active.sessionToken &&
                            it.activeSession.recoveryIntervalToken == intervalToken
                        ) {
                            it.copy(showSessionRecoveryPrompt = false)
                        } else {
                            it
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    val current = _uiState.value.activeSession
                    if (current?.sessionToken == active.sessionToken &&
                        current.recoveryIntervalToken == intervalToken
                    ) {
                        showWorkSessionError(R.string.work_session_could_not_save) {
                            dismissRecoveryPrompt(active, intervalToken)
                        }
                    }
                }
            }
        }

        fun showRecoveryPrompt() {
            if (_uiState.value.activeSession?.needsRecoveryReview == true) {
                _uiState.update { it.copy(showSessionRecoveryPrompt = true) }
            }
        }

        fun addRecoveryInterval(
            durationSeconds: Long,
            active: ActiveWorkSession? = _uiState.value.activeSession,
        ) {
            val intervalToken = active?.recoveryIntervalToken ?: return
            addRecoveryInterval(active, intervalToken, durationSeconds)
        }

        private fun addRecoveryInterval(
            active: ActiveWorkSession,
            intervalToken: String,
            durationSeconds: Long,
        ) {
            launchWorkSessionAction {
                when (
                    repository.addRecoveryInterval(
                        sessionToken = active.sessionToken,
                        recoveryIntervalToken = intervalToken,
                        durationSeconds = durationSeconds,
                    )
                ) {
                    is RecoveryResolutionResult.Continued -> {
                        closeResolvedRecoveryPrompt(active, intervalToken)
                    }

                    RecoveryResolutionResult.InvalidDuration -> {
                        showWorkSessionError(R.string.work_session_invalid_duration)
                    }

                    RecoveryResolutionResult.StaleAction -> {
                        showWorkSessionError(R.string.work_session_recovery_already_handled)
                    }

                    RecoveryResolutionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_save) {
                            addRecoveryInterval(active, intervalToken, durationSeconds)
                        }
                    }

                    RecoveryResolutionResult.HistoryLimitReached -> {}

                    is RecoveryResolutionResult.DiscardedAndStopped,
                    is RecoveryResolutionResult.EditedAndStopped,
                    -> {}
                }
            }
        }

        fun discardRecoveryInterval(active: ActiveWorkSession? = _uiState.value.activeSession) {
            val intervalToken = active?.recoveryIntervalToken ?: return
            discardRecoveryInterval(active, intervalToken)
        }

        private fun discardRecoveryInterval(
            active: ActiveWorkSession,
            intervalToken: String,
        ) {
            launchWorkSessionAction {
                when (
                    repository.discardRecoveryInterval(
                        active.sessionToken,
                        intervalToken,
                    )
                ) {
                    is RecoveryResolutionResult.DiscardedAndStopped -> {
                        finishRecoveryResolution(active, intervalToken)
                    }

                    RecoveryResolutionResult.StaleAction -> {
                        showWorkSessionError(R.string.work_session_recovery_already_handled)
                    }

                    RecoveryResolutionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_discard) {
                            discardRecoveryInterval(active, intervalToken)
                        }
                    }

                    RecoveryResolutionResult.HistoryLimitReached -> {
                        showWorkSessionError(R.string.work_session_history_full)
                    }

                    is RecoveryResolutionResult.Continued,
                    is RecoveryResolutionResult.EditedAndStopped,
                    RecoveryResolutionResult.InvalidDuration,
                    -> {}
                }
            }
        }

        private suspend fun finishRecoveryResolution(
            active: ActiveWorkSession,
            intervalToken: String,
        ) {
            loadTotalSessionMinutes(active.projectId)
            closeResolvedRecoveryPrompt(active, intervalToken)
        }

        private fun closeResolvedRecoveryPrompt(
            active: ActiveWorkSession,
            intervalToken: String,
        ) {
            _uiState.update {
                if (
                    it.activeSession == null ||
                    (
                        it.activeSession.sessionToken == active.sessionToken &&
                            it.activeSession.recoveryIntervalToken == intervalToken
                    )
                ) {
                    it.copy(showSessionRecoveryPrompt = false)
                } else {
                    it
                }
            }
        }

        fun editRecoveryDurationAndStop(
            totalDurationSeconds: Long,
            active: ActiveWorkSession? = _uiState.value.activeSession,
        ) {
            val intervalToken = active?.recoveryIntervalToken ?: return
            editRecoveryDurationAndStop(active, intervalToken, totalDurationSeconds)
        }

        private fun editRecoveryDurationAndStop(
            active: ActiveWorkSession,
            intervalToken: String,
            totalDurationSeconds: Long,
        ) {
            launchWorkSessionAction {
                when (
                    repository.editRecoveryDurationAndStop(
                        sessionToken = active.sessionToken,
                        recoveryIntervalToken = intervalToken,
                        totalDurationSeconds = totalDurationSeconds,
                    )
                ) {
                    is RecoveryResolutionResult.EditedAndStopped -> {
                        finishRecoveryResolution(active, intervalToken)
                    }

                    RecoveryResolutionResult.InvalidDuration -> {
                        showWorkSessionError(R.string.work_session_invalid_duration)
                    }

                    RecoveryResolutionResult.StaleAction -> {
                        showWorkSessionError(R.string.work_session_recovery_already_handled)
                    }

                    RecoveryResolutionResult.PersistenceFailure -> {
                        showWorkSessionError(R.string.work_session_could_not_save) {
                            editRecoveryDurationAndStop(active, intervalToken, totalDurationSeconds)
                        }
                    }

                    RecoveryResolutionResult.HistoryLimitReached -> {
                        showWorkSessionError(R.string.work_session_history_full)
                    }

                    is RecoveryResolutionResult.Continued,
                    is RecoveryResolutionResult.DiscardedAndStopped,
                    -> {}
                }
            }
        }

        fun completeProject() {
            val projectId = _uiState.value.projectId ?: return
            launchProjectCompletion(projectId, choice = null)
        }

        fun completeProjectWithActiveSession(
            saveSession: Boolean,
            expectedSession: ActiveWorkSession,
        ) {
            val state = _uiState.value
            val projectId = expectedSession.projectId
            if (state.pendingProjectCompletionSession != expectedSession || state.projectId != projectId) return
            launchProjectCompletion(
                projectId,
                expectedSession = expectedSession,
                choice =
                    if (saveSession) {
                        ActiveSessionCompletionChoice.SAVE
                    } else {
                        ActiveSessionCompletionChoice.DISCARD
                    },
            )
        }

        private fun launchProjectCompletion(
            projectId: Long,
            choice: ActiveSessionCompletionChoice?,
            expectedSession: ActiveWorkSession? = null,
        ) {
            if (projectCompletionJob?.isActive == true) return
            invalidateProjectCompletion()
            val requestVersion = projectCompletionVersion
            val selectionVersion = projectSelectionVersion
            projectCompletionJob =
                viewModelScope.launch {
                    try {
                        handleProjectCompletionResult(
                            projectId,
                            requestVersion,
                            selectionVersion,
                            repository.completeProjectWithSessionChoice(
                                projectId,
                                choice,
                                expectedSession = expectedSession,
                            ),
                        )
                    } finally {
                        projectCompletionJob = null
                    }
                }
        }

        fun cancelProjectCompletionSessionChoice() {
            _uiState.update { it.copy(pendingProjectCompletionSession = null) }
        }

        private fun handleProjectCompletionResult(
            projectId: Long,
            requestVersion: Long,
            selectionVersion: Long,
            result: ProjectCompletionResult,
        ) {
            if (selectionVersion != projectSelectionVersion || _uiState.value.projectId != projectId) return
            val completed =
                result == ProjectCompletionResult.Completed ||
                    result is ProjectCompletionResult.CompletedNow
            if (!completed && requestVersion != projectCompletionVersion) return
            when (result) {
                ProjectCompletionResult.Completed,
                is ProjectCompletionResult.CompletedNow,
                -> {
                    if (result is ProjectCompletionResult.CompletedNow) {
                        analytics.track(UsageEvent.PROJECT_COMPLETED)
                        _pendingCompletion.value =
                            ProjectCompletionCelebration(
                                result.snapshot,
                                _uiState.value.latestPhotos
                                    .firstOrNull()
                                    ?.photoUri,
                            )
                    }
                    clearCompletedProjectState(projectId)
                    closeSelectedProject(selectionVersion)
                }

                is ProjectCompletionResult.NeedsActiveSessionChoice -> {
                    _uiState.update { it.copy(pendingProjectCompletionSession = result.session) }
                }

                is ProjectCompletionResult.NeedsRecoveryReview -> {
                    _uiState.update {
                        it.copy(
                            pendingProjectCompletionSession = null,
                            showSessionRecoveryPrompt = true,
                        )
                    }
                }

                ProjectCompletionResult.ProjectUnavailable -> {}

                ProjectCompletionResult.HistoryLimitReached -> {
                    showWorkSessionError(R.string.work_session_history_full)
                }

                ProjectCompletionResult.PersistenceFailure -> {
                    showWorkSessionError(R.string.work_session_could_not_save) {
                        if (_uiState.value.projectId == projectId) {
                            launchProjectCompletion(projectId, choice = null)
                        }
                    }
                    hasProjectCompletionRetry = true
                }
            }
        }

        private fun clearCompletedProjectState(projectId: Long) {
            _uiState.update { state ->
                when {
                    state.projectId == projectId -> {
                        state.copy(
                            projectId = null,
                            pendingProjectCompletionSession = null,
                        )
                    }

                    state.pendingProjectCompletionSession?.projectId == projectId -> {
                        state.copy(pendingProjectCompletionSession = null)
                    }

                    else -> {
                        state
                    }
                }
            }
        }

        private fun invalidateProjectCompletion() {
            projectCompletionVersion++
            if (hasProjectCompletionRetry) dismissWorkSessionError()
            cancelProjectCompletionSessionChoice()
        }

        fun setTargetRows(
            target: Int?,
            expectedProjectId: Long? = _uiState.value.projectId,
        ) {
            val projectId = _uiState.value.projectId ?: return
            if (projectId != expectedProjectId || (target != null && target !in 1..MAX_TARGET_ROWS)) return
            val selectionVersion = projectSelectionVersion
            val requestVersion = ++targetRowsRequestVersion
            _uiState.update { it.copy(targetRows = target) }
            launchProjectContentMutation {
                targetRowsSaveMutex.withLock {
                    persistTargetRows(projectId, target, selectionVersion, requestVersion)
                }
            }
        }

        private suspend fun persistTargetRows(
            projectId: Long,
            target: Int?,
            selectionVersion: Long,
            requestVersion: Long,
        ): Boolean {
            val saved =
                tryProjectWrite {
                    repository.setTargetRows(projectId, target)
                    analytics.track(
                        UsageEvent.COUNTER_TARGET_CHANGED,
                        if (target != null) UsageDetail.ENABLED else UsageDetail.DISABLED,
                    )
                    true
                }
            val readVersion = counterStateVersion
            val persisted = repository.getProject(projectId) ?: return false
            if (requestVersion != targetRowsRequestVersion ||
                selectionVersion != projectSelectionVersion || _uiState.value.projectId != projectId
            ) {
                return saved
            }
            _uiState.update { state ->
                if (state.targetRows == target) state.copy(targetRows = persisted.targetRows) else state
            }
            if (saved && readVersion == counterStateVersion) syncWidget(persisted)
            return saved
        }

        fun deleteProject(id: Long) {
            launchProjectDeletion(id, discardActiveSession = false)
        }

        fun deleteProjectDiscardingActiveSession(expectedSession: ActiveWorkSession) {
            val state = _uiState.value
            val projectId = expectedSession.projectId
            if (state.pendingProjectDeletionSession != expectedSession || state.projectId != projectId) return
            launchProjectDeletion(projectId, discardActiveSession = true, expectedSession = expectedSession)
        }

        private fun launchProjectDeletion(
            projectId: Long,
            discardActiveSession: Boolean,
            expectedSession: ActiveWorkSession? = null,
        ) {
            if (projectDeletionJob?.isActive == true) return
            val selectionVersion = projectSelectionVersion
            projectDeletionJob =
                viewModelScope.launch {
                    try {
                        handleProjectDeletionResult(
                            id = projectId,
                            selectionVersion = selectionVersion,
                            result =
                                repository.deleteProjectResolvingActiveSession(
                                    id = projectId,
                                    discardActiveSession = discardActiveSession,
                                    expectedSession = expectedSession,
                                ),
                        )
                    } finally {
                        projectDeletionJob = null
                    }
                }
        }

        fun reactivateProject(
            projectId: Long? = _uiState.value.projectId,
            expectedCompletedAt: Long? = _uiState.value.completedAt,
        ) {
            val state = _uiState.value
            if (projectId == null || projectId != state.projectId || expectedCompletedAt != state.completedAt) return
            if (!state.isCompleted || reactivationJob?.isActive == true || pendingReactivation != null) return
            pendingReactivation = PendingProjectReactivation(projectId, expectedCompletedAt)
            retryPendingReactivation()
        }

        fun dismissPendingReactivation() {
            clearPendingReactivation()
            reactivationJob?.cancel()
        }

        fun retryPendingReactivation() {
            launchPendingReactivation(checkEligibility = false)
        }

        private fun launchPendingReactivation(checkEligibility: Boolean) {
            val request = pendingReactivation ?: return
            val state = _uiState.value
            if (state.projectId == null) return
            if (state.projectId != request.projectId ||
                !state.isCompleted ||
                state.completedAt != request.completedAt
            ) {
                dismissPendingReactivation()
                return
            }
            if (reactivationJob?.isActive == true) {
                reactivationRetryRequested = true
                return
            }
            reactivationJob =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    var limited = false
                    try {
                        if (checkEligibility && showReactivationPromptIfLimited()) return@launch
                        limited = performPendingReactivation(request)
                    } finally {
                        if (reactivationJob === coroutineContext[Job]) {
                            reactivationJob = null
                            val reconsider = reactivationRetryRequested || (limited && !checkEligibility)
                            reactivationRetryRequested = false
                            if (pendingReactivation == request && reconsider) {
                                launchPendingReactivation(checkEligibility = true)
                            }
                        }
                    }
                }
            reactivationJob?.start()
        }

        private suspend fun showReactivationPromptIfLimited(): Boolean {
            val activeCount = repository.getActiveProjectCount()
            if (activeCount < 1 || proManager.hasFeature(ProFeature.UNLIMITED_PROJECTS)) return false
            _uiState.update { it.copy(reactivationPromptCount = activeCount) }
            return true
        }

        private suspend fun performPendingReactivation(request: PendingProjectReactivation): Boolean {
            val result = repository.reactivateProject(request.projectId, request.completedAt)
            if (pendingReactivation != request) return false
            when (result) {
                ProjectReactivationResult.LimitReached -> {
                    val activeCount = repository.getActiveProjectCount()
                    _uiState.update { it.copy(reactivationPromptCount = activeCount) }
                    return true
                }

                ProjectReactivationResult.Reactivated,
                ProjectReactivationResult.ProjectUnavailable,
                -> {
                    clearPendingReactivation()
                }

                ProjectReactivationResult.PersistenceFailure -> {
                    clearPendingReactivation()
                    reactivationErrorsChannel.send(Unit)
                }
            }
            return false
        }

        private fun clearPendingReactivation() {
            pendingReactivation = null
            reactivationRetryRequested = false
            _uiState.update { it.copy(reactivationPromptCount = null) }
        }

        fun cancelProjectDeletionSessionChoice() {
            _uiState.update { it.copy(pendingProjectDeletionSession = null) }
        }

        private fun handleProjectDeletionResult(
            id: Long,
            selectionVersion: Long,
            result: ProjectDeletionResult,
        ) {
            if (selectionVersion != projectSelectionVersion) return
            when (result) {
                ProjectDeletionResult.Deleted -> {
                    if (_uiState.value.projectId == id) {
                        _uiState.update {
                            it.copy(
                                projectId = null,
                                pendingProjectDeletionSession = null,
                            )
                        }
                        closeSelectedProject(selectionVersion)
                    }
                }

                is ProjectDeletionResult.NeedsActiveSessionDiscard -> {
                    if (_uiState.value.projectId == id) {
                        _uiState.update { it.copy(pendingProjectDeletionSession = result.session) }
                    }
                }

                ProjectDeletionResult.ProjectUnavailable -> {}

                ProjectDeletionResult.PersistenceFailure -> {
                    showWorkSessionError(R.string.work_session_could_not_discard) { deleteProject(id) }
                }
            }
        }

        private fun showWorkSessionError(
            messageRes: Int,
            retry: (() -> Unit)? = null,
        ) {
            invalidateProjectCompletion()
            pendingWorkSessionRetry = retry
            _uiState.update {
                it.copy(
                    workSessionErrorRes = messageRes,
                    workSessionErrorCanRetry = retry != null,
                )
            }
        }

        fun dismissWorkSessionError() {
            hasProjectCompletionRetry = false
            pendingWorkSessionRetry = null
            _uiState.update { it.copy(workSessionErrorRes = null, workSessionErrorCanRetry = false) }
        }

        fun retryWorkSessionAction() {
            val retry = pendingWorkSessionRetry
            dismissWorkSessionError()
            retry?.invoke()
        }

        private fun launchWorkSessionAction(block: suspend () -> Unit) {
            if (workSessionActionJob?.isActive == true) return
            invalidateProjectCompletion()
            workSessionActionJob = viewModelScope.launch { block() }
        }

        fun increment() {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val updatedCounter = CounterLogic.increment(state.counter)
            analytics.track(UsageEvent.COUNTER_INCREMENTED)
            if (!applyLocalCounterChange(projectId, state, updatedCounter)) return
            persistCount(MainCounterChange.Increment)
        }

        fun dismissReadingLineNotice() {
            viewModelScope.launch { onboardingStateRepository.dismissReadingLineNotice() }
        }

        fun setKeepScreenAwake(enabled: Boolean) {
            viewModelScope.launch { preferencesManager.setKeepScreenAwake(enabled) }
        }

        fun hideProjectSetup(projectId: Long) {
            if (_uiState.value.projectId != projectId) return
            val selectionVersion = projectSelectionVersion
            applicationScope.launch {
                val hidden =
                    try {
                        onboardingStateRepository.hideProjectSetup(projectId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        false
                    }
                if (!hidden && selectionVersion == projectSelectionVersion && _uiState.value.projectId == projectId) {
                    projectContentErrorsChannel.send(Unit)
                }
            }
        }

        fun celebrateProjectSetup(
            projectId: Long,
            routeEntryGeneration: Long,
        ) {
            val visit = ProjectSetupVisit(projectId, routeEntryGeneration)
            if (_uiState.value.projectId != projectId || _projectSetupCelebration.value == visit) return
            // Muistijälki säilyy kierrossa, mutta ei siirry seuraavalle käynnille tai uuteen prosessiin.
            _projectSetupCelebration.value = visit
            persistProjectSetup { onboardingStateRepository.markProjectSetupCelebrated() }
        }

        private fun persistProjectSetup(action: suspend () -> Unit) {
            applicationScope.launch {
                try {
                    action()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Log.w("CounterViewModel", "Unable to persist setup guidance state")
                }
            }
        }

        fun decrement() {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val updatedCounter = CounterLogic.decrement(state.counter)
            analytics.track(UsageEvent.COUNTER_DECREMENTED)
            if (!applyLocalCounterChange(projectId, state, updatedCounter)) return
            persistCount(MainCounterChange.Decrement)
        }

        fun undo() {
            analytics.track(UsageEvent.COUNTER_UNDO_REQUESTED)
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val selectionVersion = projectSelectionVersion
            val actionVersion = ++counterActionVersion
            val stitchVersion = stitchActionVersion
            launchProjectContentMutation {
                if (applyUndo(projectId)) {
                    updateSelectedProjectState(projectId, selectionVersion) {
                        it.withCommittedCounterAction(actionVersion)
                    }
                    inAppReviewManager.recordAction()
                }
                val readVersion = counterStateVersion
                val updatedProject = loadProjectAfterCountChange(projectId) ?: return@launchProjectContentMutation true
                val currentState = _uiState.value
                if (selectionVersion != projectSelectionVersion ||
                    currentState.projectId != projectId ||
                    readVersion != counterStateVersion ||
                    actionVersion != counterActionVersion
                ) {
                    return@launchProjectContentMutation true
                }
                counterStateVersion++
                lastConfirmedCounterProject = updatedProject

                _uiState.update { latestState ->
                    if (latestState.projectId == projectId) {
                        val stitch = latestState.reconciledStitch(stitchVersion, updatedProject.currentStitch)
                        latestState
                            .withCounterChange(
                                latestState.counter.copy(count = updatedProject.count),
                                resetStitch = false,
                            ).copy(currentStitch = stitch)
                    } else {
                        latestState
                    }
                }
                syncRepeatSectionCounters(updatedProject.count, _uiState.value.projectCounters, persist = false)
                if (selectionVersion == projectSelectionVersion && _uiState.value.projectId == projectId) {
                    syncWidget(updatedProject)
                }
                true
            }
        }

        private suspend fun applyUndo(projectId: Long): Boolean =
            try {
                counterWriteMutex.withLock {
                    repository.applyMainCounterChange(projectId, MainCounterChange.Undo)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                projectContentErrorsChannel.send(Unit)
                false
            }

        fun reset() {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val updatedCounter = CounterLogic.reset(state.counter)
            if (!applyLocalCounterChange(projectId, state, updatedCounter)) return
            persistCount(MainCounterChange.Reset)
        }

        private fun applyLocalCounterChange(
            projectId: Long,
            state: CounterUiState,
            updatedCounter: CounterState,
        ): Boolean {
            if (updatedCounter.count == state.counter.count) return false
            if (state.counter.stepSize > 1) {
                _stepFeedback.tryEmit(MainCounterStepFeedback(projectId, updatedCounter.count - state.counter.count))
            }
            _uiState.update {
                it.withCounterChange(updatedCounter, resetStitch = state.stitchTrackingEnabled, confirmedCount = null)
            }
            syncRepeatSectionCounters(updatedCounter.count, state.projectCounters, persist = false)
            return true
        }

        fun incrementSecondary() {
            if (!_uiState.value.canUseSecondaryCounter) return
            _uiState.update {
                it.copy(secondaryCount = (it.secondaryCount.toLong() + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            }
            persistSecondary(increment = true)
        }

        fun decrementSecondary() {
            if (!_uiState.value.canUseSecondaryCounter) return
            _uiState.update { it.copy(secondaryCount = maxOf(0, it.secondaryCount - 1)) }
            persistSecondary(increment = false)
        }

        private fun persistSecondary(increment: Boolean) {
            val projectId = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            val action = ++secondaryActionVersion
            launchProjectContentMutation {
                secondaryCountSaveMutex.withLock {
                    val saved = tryProjectWrite { repository.applySecondaryCounterStep(projectId, increment) }
                    if (!saved && action == secondaryActionVersion) {
                        restoreSecondaryCount(projectId, selectionVersion, action)
                    }
                    saved
                }
            }
        }

        private suspend fun restoreSecondaryCount(
            projectId: Long,
            selectionVersion: Long,
            action: Long,
        ) {
            var readVersion: Long
            var persisted: CounterProject
            do {
                readVersion = counterStateVersion
                persisted = repository.getProject(projectId) ?: return
                if (_uiState.value.projectId != projectId || selectionVersion != projectSelectionVersion ||
                    action != secondaryActionVersion
                ) {
                    return
                }
            } while (readVersion != counterStateVersion)
            _uiState.update {
                it.copy(
                    secondaryCount = persisted.secondaryCount,
                    secondaryCounterUsed = persisted.secondaryCounterUsed,
                )
            }
        }

        // — Multiple Counters —

        private fun observeProjectCounters(
            projectId: Long,
            persistInitialSync: Boolean = true,
        ) {
            counterCollectionJob?.cancel()
            counterCollectionJob =
                viewModelScope.launch {
                    var persistSync = persistInitialSync
                    projectCounterRepository.getCountersForProject(projectId).collect { counters ->
                        val visibleCounters = withoutLegacySecondaryBackfillCopies(counters)
                        syncRepeatSectionCounters(
                            mainRowCount = _uiState.value.counter.count,
                            counters = visibleCounters,
                            persist = persistSync,
                        )
                        persistSync = true
                        _uiState.update { it.copy(countersLoadedProjectId = projectId) }
                    }
                }
        }

        fun addProjectCounter(
            draft: ProjectCounterDraft,
            formToken: String? = null,
        ): Boolean {
            if (projectCounterCreationInFlight) return false
            val state = _uiState.value
            val projectId = state.projectId ?: return false
            pendingProjectCounterCreation =
                PendingProjectCounterCreation(projectId, state.counter.count, draft, formToken)
            if (!canAddProjectCounter(draft)) return false
            addPendingProjectCounter()
            return true
        }

        fun retryAddProjectCounter(formToken: String?): Boolean {
            val pending = pendingProjectCounterCreation ?: return false
            if (pending.projectId != _uiState.value.projectId || pending.formToken != formToken) return false
            if (!canAddProjectCounter(pending.draft)) return false
            addPendingProjectCounter()
            return true
        }

        private fun addPendingProjectCounter() {
            val pending = pendingProjectCounterCreation ?: return
            pendingProjectCounterCreation = null
            projectCounterCreationInFlight = true
            launchProjectContentMutation {
                try {
                    val draft = pending.draft
                    val counter =
                        ProjectCounter(
                            projectId = pending.projectId,
                            name = draft.name,
                            count = draft.count,
                            target = draft.target,
                            unitType = draft.unitType,
                            customUnit = draft.customUnit,
                            repeatAt = draft.repeatAt,
                            stepSize = draft.stepSize,
                            counterType = draft.counterType,
                            startingStitches = draft.startingStitches,
                            stitchChange = draft.stitchChange,
                            shapeEveryN = draft.shapeEveryN,
                            repeatStartRow = draft.repeatStartRow,
                            repeatEndRow = draft.repeatEndRow,
                            totalRepeats = draft.totalRepeats,
                            currentRepeat = draft.currentRepeat,
                            linkedToMainCounter = draft.linkedToMainCounter,
                        )
                    val initialCounter =
                        if (draft.counterType == ProjectCounterType.REPEAT_SECTION) {
                            RepeatSectionLogic.updatePosition(counter, pending.mainRowCount)
                        } else {
                            counter
                        }
                    val saved =
                        projectCounterRepository.addCounter(
                            initialCounter,
                        ) is ProjectCounterMutationResult.Success
                    saved.also {
                        if (saved) {
                            pending.formToken?.let { projectCounterCreatedChannel.send(it) }
                            analytics.track(
                                UsageEvent.EXTRA_COUNTER_CREATED,
                                counterDetail(draft.counterType),
                                if (draft.linkedToMainCounter) UsageDetail.ENABLED else UsageDetail.DISABLED,
                            )
                        }
                    }
                } finally {
                    projectCounterCreationInFlight = false
                }
            }
        }

        private fun canAddProjectCounter(draft: ProjectCounterDraft): Boolean {
            if (!proManager.hasFeature(ProFeature.MULTIPLE_COUNTERS)) return false
            return when (draft.counterType) {
                ProjectCounterType.SHAPING -> proManager.hasFeature(ProFeature.SHAPING_COUNTER)
                ProjectCounterType.REPEAT_SECTION -> proManager.hasFeature(ProFeature.REPEAT_SECTION)
                else -> true
            }
        }

        private fun canUseProjectCounter(counter: ProjectCounter): Boolean = canUseProjectCounter(counter.id)

        private fun canUseProjectCounter(counterId: Long): Boolean =
            _uiState.value.projectCounters.any { it.id == counterId }

        fun incrementProjectCounter(counter: ProjectCounter) {
            if (!canUseProjectCounter(counter)) return
            launchProjectContentMutation {
                val saved = projectCounterRepository.incrementCounter(counter) is ProjectCounterMutationResult.Success
                saved.also {
                    if (saved) analytics.track(UsageEvent.EXTRA_COUNTER_USED, counterDetail(counter.counterType))
                }
            }
        }

        fun decrementProjectCounter(counter: ProjectCounter) {
            if (!canUseProjectCounter(counter)) return
            launchProjectContentMutation {
                val saved = projectCounterRepository.decrementCounter(counter) is ProjectCounterMutationResult.Success
                saved.also {
                    if (saved) analytics.track(UsageEvent.EXTRA_COUNTER_USED, counterDetail(counter.counterType))
                }
            }
        }

        fun resetProjectCounter(counterId: Long) {
            if (!canUseProjectCounter(counterId)) return
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                projectCounterRepository.resetCounter(projectId, counterId) is ProjectCounterMutationResult.Success
            }
        }

        fun deleteProjectCounter(counterId: Long) {
            if (!canUseProjectCounter(counterId)) return
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                projectCounterRepository.deleteCounter(projectId, counterId) is ProjectCounterMutationResult.Success
            }
        }

        private fun saveCounterEdit(
            editor: CounterEditor? = counterEditorState.value,
            refreshed: suspend () -> CounterEditor? = { null },
            save: suspend () -> Boolean,
        ) {
            if (savingCounterEdit || editor != counterEditorState.value) return
            savingCounterEdit = true
            launchProjectContentMutation {
                try {
                    val saved = save()
                    val replacement = if (saved) null else refreshed()
                    val isOpen = editor != null && counterEditorState.value?.token == editor.token
                    if (isOpen && (saved || replacement != null)) setCounterEditor(replacement)
                    // Avoin lomake kertoo väliin tulleesta muutoksesta itse, joten yleistä virhettä ei tarvita.
                    saved || (isOpen && replacement != null)
                } finally {
                    savingCounterEdit = false
                }
            }
        }

        internal fun editMainCounter(
            editor: CounterEditor.Main,
            edited: CounterSettings,
        ) {
            val projectId = editor.projectId
            if (_uiState.value.projectId != projectId) return
            saveCounterEdit(
                editor = editor,
                refreshed = {
                    repository
                        .getProject(projectId)
                        ?.takeIf { !it.isCompleted && it.mainSettings() != editor.original }
                        ?.let { editor.copy(original = it.mainSettings(), changedElsewhere = true) }
                },
            ) {
                counterWriteMutex.withLock { repository.editMainCounter(projectId, editor.original, edited) }
            }
        }

        internal fun editCountUp(
            editor: CounterEditor.Extra,
            edited: CounterSettings,
        ) {
            val original = editor.original
            if (!canUseProjectCounter(original)) return
            saveCounterEdit(
                editor = editor,
                refreshed = {
                    projectCounterRepository
                        .getCountersForProject(original.projectId)
                        .first()
                        .firstOrNull { it.id == original.id && it != original }
                        ?.let { editor.copy(original = it, changedElsewhere = true) }
                },
            ) {
                projectCounterRepository.editCountUp(original, edited) is ProjectCounterMutationResult.Success
            }
        }

        fun renameProjectCounter(
            counterId: Long,
            name: String,
            onSaved: () -> Unit = {},
        ) {
            if (!canUseProjectCounter(counterId)) return
            val projectId = _uiState.value.projectId ?: return
            saveCounterEdit {
                val saved =
                    projectCounterRepository.renameCounter(
                        projectId,
                        counterId,
                        name,
                    ) is ProjectCounterMutationResult.Success
                if (saved) onSaved()
                saved
            }
        }

        // — Row Reminders —

        private fun observeReminders(projectId: Long) {
            reminderCollectionJob?.cancel()
            reminderCollectionJob =
                viewModelScope.launch {
                    reminderRepository.getRemindersForProject(projectId).collect { reminders ->
                        _uiState.update { it.withReminderList(reminders).copy(remindersLoadedProjectId = projectId) }
                    }
                }
        }

        fun addReminder(
            targetRow: Int,
            repeatInterval: Int?,
            message: String,
        ): Boolean {
            val projectId = _uiState.value.projectId ?: return false
            pendingReminderDraft = PendingReminderDraft(projectId, targetRow, repeatInterval, message)
            if (!proManager.hasFeature(ProFeature.ROW_REMINDERS)) return false
            return addPendingReminder()
        }

        fun retryAddReminder(): Boolean {
            if (!proManager.hasFeature(ProFeature.ROW_REMINDERS)) return false
            return addPendingReminder()
        }

        private fun addPendingReminder(): Boolean {
            val draft = pendingReminderDraft ?: return false
            if (reminderCreationInFlight) return false
            reminderCreationInFlight = true
            pendingReminderDraft = null
            launchProjectContentMutation {
                try {
                    reminderRepository.insert(
                        RowReminder(
                            projectId = draft.projectId,
                            targetRow = draft.targetRow,
                            repeatInterval = draft.repeatInterval,
                            message = draft.message,
                        ),
                    ) is ReminderMutationResult.Success
                } finally {
                    reminderCreationInFlight = false
                }
            }
            return true
        }

        fun updateReminder(
            reminder: RowReminder,
            targetRow: Int,
            repeatInterval: Int?,
            message: String,
        ) {
            val projectId = _uiState.value.projectId ?: return
            if (reminder.projectId != projectId) return
            launchProjectContentMutation {
                reminderRepository.update(
                    projectId,
                    reminder.copy(
                        targetRow = targetRow,
                        repeatInterval = repeatInterval,
                        message = message,
                        isCompleted = false,
                    ),
                    expectedReminder = reminder,
                ) is ReminderMutationResult.Success
            }
        }

        fun dismissReminder(reminderId: Long) {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val reminder = state.reminders.find { it.id == reminderId } ?: return
            launchProjectContentMutation {
                if (reminder.repeatInterval == null) {
                    // Kertaluonteinen — merkitään valmiiksi
                    val result =
                        reminderRepository.update(
                            projectId,
                            reminder.copy(isCompleted = true),
                            expectedReminder = reminder,
                        )
                    if (result !is ReminderMutationResult.Success) return@launchProjectContentMutation false
                }
                // Toistuva — piilotetaan vain UI-alertista seuraavaan riviin asti
                val pendingAction = counterActionVersion.takeIf { projectSelectionVersion in pendingCounterWrites }
                _uiState.update {
                    if (it.projectId == projectId) it.withDismissedReminder(reminderId, pendingAction) else it
                }
                true
            }
        }

        fun deleteReminder(reminder: RowReminder) {
            val projectId = _uiState.value.projectId ?: return
            if (reminder.projectId != projectId) return
            launchProjectContentMutation {
                reminderRepository.delete(projectId, reminder.id, reminder) is ReminderMutationResult.Success
            }
        }

        // — Progress Photos —

        private fun observeLatestPhotos(projectId: Long) {
            photoCollectionJob?.cancel()
            photoCollectionJob =
                viewModelScope.launch {
                    var checkedPhoto: ProgressPhoto? = null
                    var displayable = false
                    photoRepository.getLatestPhotos(projectId).collectLatest { photos ->
                        val recent = photos.firstOrNull()?.copy(note = null)
                        _uiState.update {
                            it.copy(
                                latestPhotos = photos,
                                showCountRecoveryHint =
                                    it.showCountRecoveryHint &&
                                        (recent == checkedPhoto || (recent == null && it.latestPhotos.isEmpty())),
                            )
                        }
                        val candidate =
                            recent ?: photoRepository.findLatestComparisonPhoto(projectId)?.copy(note = null)
                        if (candidate != checkedPhoto) {
                            _uiState.update { it.copy(showCountRecoveryHint = false) }
                            displayable =
                                candidate != null &&
                                candidate.projectId == projectId &&
                                candidate.recordedCount != null &&
                                photoRepository.canDisplayComparisonPhoto(candidate)
                            checkedPhoto = candidate
                        }
                        _uiState.update { it.copy(showCountRecoveryHint = displayable && it.projectId == projectId) }
                    }
                }
        }

        fun savePhoto(
            sourceUri: Uri,
            expectedProjectId: Long? = savedStateHandle[KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID],
        ): Boolean {
            val projectId = expectedProjectId ?: return false
            if (!canFinishProgressPhotoCreation(projectId) || !hasExternalResultOwner(projectId)) return false
            launchPhotoOperation {
                markCameraPhase(context, CameraPhase.PROJECT_SAVE)
                var handedToRepository = false
                try {
                    restoredExternalResultState(projectId) ?: return@launchPhotoOperation
                    handedToRepository = true
                    if (photoRepository.savePhoto(projectId, sourceUri) <= 0L) {
                        photoErrorsChannel.send(Unit)
                        return@launchPhotoOperation
                    }
                    analytics.track(UsageEvent.PROGRESS_PHOTO_ADDED)
                    if (savedStateHandle.get<Long>(KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID) == projectId) {
                        cancelProgressPhotoCreation()
                    }
                } finally {
                    markCameraPhase(context, null)
                    if (!handedToRepository) {
                        withContext(NonCancellable + ioDispatcher) {
                            photoRepository.deletePendingPhotoFile(
                                AppFileStorage.resolveAppOwnedFile(context, sourceUri)?.absolutePath,
                            )
                        }
                    }
                }
            }
            return true
        }

        fun authorizeProgressPhotoCreation(projectId: Long): Boolean {
            if (projectId != _uiState.value.projectId || !proManager.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS)) {
                return false
            }
            savedStateHandle[KEY_PROGRESS_PHOTO_CREATION_AUTHORIZED] = true
            savedStateHandle[KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID] = projectId
            return true
        }

        fun cancelProgressPhotoCreation() {
            savedStateHandle.remove<Boolean>(KEY_PROGRESS_PHOTO_CREATION_AUTHORIZED)
            savedStateHandle.remove<Long>(KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID)
        }

        private fun canFinishProgressPhotoCreation(projectId: Long): Boolean =
            proManager.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS) ||
                (
                    savedStateHandle.get<Boolean>(KEY_PROGRESS_PHOTO_CREATION_AUTHORIZED) == true &&
                        savedStateHandle.get<Long>(KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID) == projectId
                )

        private fun hasExternalResultOwner(projectId: Long): Boolean =
            _uiState.value.projectId == projectId ||
                (_uiState.value.isRestoringProject && savedStateHandle.get<Long>(KEY_SELECTED_PROJECT_ID) == projectId)

        private suspend fun restoredExternalResultState(projectId: Long): CounterUiState? =
            _uiState.first { !it.isRestoringProject }.takeIf { it.projectId == projectId }

        fun createPhotoCaptureTarget(
            projectId: Long,
            onDiscarded: () -> Unit = {},
            onCreated: (PhotoCaptureTarget?) -> Unit,
        ) {
            if (!canFinishProgressPhotoCreation(projectId) || !hasExternalResultOwner(projectId)) {
                onCreated(null)
                return
            }
            viewModelScope.launch {
                if (restoredExternalResultState(projectId) == null) {
                    onCreated(null)
                    return@launch
                }
                val selectionVersion = projectSelectionVersion
                val target =
                    runCatching {
                        val (file, uri) = photoRepository.createPhotoCaptureTarget(projectId)
                        PhotoCaptureTarget(
                            uri = uri,
                            filePath = file.absolutePath,
                        )
                    }.onFailure { failure ->
                        if (failure is CancellationException) throw failure
                    }.getOrNull()
                if (selectionVersion != projectSelectionVersion || _uiState.value.projectId != projectId) {
                    onDiscarded()
                    discardUnclaimedPhotoTarget(target)
                    return@launch
                }
                if (target == null) photoErrorsChannel.send(Unit)
                onCreated(target)
            }
        }

        private suspend fun discardUnclaimedPhotoTarget(target: PhotoCaptureTarget?) {
            if (target == null) return
            runCatching { photoRepository.deletePendingPhotoFile(target.filePath) }
                .onFailure { failure -> if (failure is CancellationException) throw failure }
        }

        fun deletePendingPhotoFile(filePath: String?) {
            viewModelScope.launch {
                photoRepository.deletePendingPhotoFile(filePath)
            }
        }

        fun updatePhotoNote(
            photoId: Long,
            note: String?,
        ) {
            launchPhotoOperation {
                photoRepository.updatePhotoNote(photoId, note)
            }
        }

        fun deletePhoto(photo: ProgressPhoto) {
            launchPhotoOperation {
                photoRepository.deletePhoto(photo)
            }
        }

        private fun launchPhotoOperation(operation: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    operation()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    photoErrorsChannel.send(Unit)
                }
            }
        }

        fun setNotes(notes: String) {
            val state = _uiState.value
            if (!state.canUseNotes) return
            val id = state.projectId ?: return
            val selectionVersion = projectSelectionVersion
            val pendingSave =
                pendingNotesBase?.takeIf { it.selectionVersion == selectionVersion }
                    ?: PendingNotesSave(selectionVersion, state.notes)
            val request = Any()
            pendingSave.latestRequest = request
            pendingNotesBase = pendingSave
            _uiState.update { it.copy(notes = notes, notesSaveFailed = false) }
            launchProjectContentMutation(applicationScope) {
                notesSaveMutex.withLock {
                    val result =
                        repository.saveProjectNotes(
                            id = id,
                            baseNotes = pendingSave.baseNotes,
                            requestedNotes = notes,
                        )
                    if (result !is ProjectNotesSaveResult.Saved) {
                        restoreNotesAfterRejectedSave(id, pendingSave, request, result)
                        return@withLock false
                    }
                    pendingSave.baseNotes = notes
                    _uiState.update { currentState ->
                        if (currentState.projectId != id || selectionVersion != projectSelectionVersion) {
                            return@update currentState
                        }
                        if (!isLatestNotesSave(pendingSave, request) || currentState.notes != notes) {
                            return@update currentState
                        }
                        pendingNotesBase = null
                        currentState.copy(notes = result.project.notes)
                    }
                    true
                }
            }
        }

        private fun restoreNotesAfterRejectedSave(
            projectId: Long,
            pendingSave: PendingNotesSave,
            request: Any,
            result: ProjectNotesSaveResult,
        ) {
            if (!isLatestNotesSave(pendingSave, request) ||
                pendingSave.selectionVersion != projectSelectionVersion ||
                _uiState.value.projectId != projectId
            ) {
                return
            }
            if (result == ProjectNotesSaveResult.PersistenceFailure) {
                _uiState.update { it.copy(notesSaveFailed = true) }
                return
            }
            pendingNotesBase = null
            val stored = lastConfirmedCounterProject?.takeIf { it.id == projectId }?.notes ?: pendingSave.baseNotes
            _uiState.update { it.copy(notes = stored) }
        }

        private fun isLatestNotesSave(
            pendingSave: PendingNotesSave,
            request: Any,
        ): Boolean =
            pendingNotesBase === pendingSave &&
                pendingSave.latestRequest === request

        fun setProjectDetails(
            name: String,
            craftType: CraftType,
            mainCounterLabelType: MainCounterLabelType,
            mainCounterCustomLabel: String?,
        ) {
            val projectName = name.trim()
            if (projectName.isEmpty()) return
            val id = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            launchProjectContentMutation {
                val readVersion = counterStateVersion
                val savedProject =
                    repository.updateProjectDetails(
                        id = id,
                        name = projectName,
                        craftType = craftType,
                        mainCounterLabelType = mainCounterLabelType,
                        mainCounterCustomLabel = mainCounterCustomLabel,
                    ) ?: return@launchProjectContentMutation false
                _uiState.update { state ->
                    if (state.projectId == id && selectionVersion == projectSelectionVersion) {
                        state.copy(
                            projectName = savedProject.name,
                            craftType = savedProject.craftType,
                            mainCounterLabelType = savedProject.mainCounterLabelType,
                            mainCounterCustomLabel = savedProject.mainCounterCustomLabel,
                        )
                    } else {
                        state
                    }
                }
                if (selectionVersion == projectSelectionVersion && readVersion == counterStateVersion) {
                    syncWidget(savedProject)
                }
                true
            }
        }

        fun setStepSize(
            size: Int,
            expectedProjectId: Long? = _uiState.value.projectId,
            onResult: (Boolean) -> Unit,
        ): Job {
            val selectionVersion = projectSelectionVersion
            return viewModelScope.launch {
                onResult(saveStepSize(size, expectedProjectId, selectionVersion))
            }
        }

        private suspend fun saveStepSize(
            size: Int,
            expectedProjectId: Long?,
            selectionVersion: Long,
        ): Boolean {
            val id = expectedProjectId ?: return false
            return stepSizeSaveMutex.withLock {
                if (_uiState.value.projectId != id ||
                    selectionVersion != projectSelectionVersion ||
                    size !in 1..MAX_MAIN_COUNTER_STEP_SIZE
                ) {
                    return@withLock false
                }
                val saved = tryProjectWrite { repository.updateProjectStepSize(id, size) }
                if (saved) analytics.track(UsageEvent.COUNTER_STEP_CHANGED)
                if (_uiState.value.projectId != id || selectionVersion != projectSelectionVersion) {
                    return@withLock false
                }
                if (saved) {
                    _uiState.update { current ->
                        current.copy(counter = CounterLogic.setStepSize(current.counter, size))
                    }
                }
                saved
            }
        }

        fun attachPattern(
            uri: String,
            name: String,
            expectedProjectId: Long? = _uiState.value.projectId,
            onResult: (ProjectDocumentMutationResult) -> Unit = {},
        ) {
            if (uri.isBlank()) {
                onResult(ProjectDocumentMutationResult.PersistenceFailure)
                return
            }
            val projectId = expectedProjectId
            if (projectId == null || !hasExternalResultOwner(projectId)) {
                onResult(ProjectDocumentMutationResult.StaleAction)
                return
            }

            viewModelScope.launch {
                patternImportsInFlight++
                _patternImportInProgress.value = true
                try {
                    onResult(importPattern(projectId, uri, name))
                } finally {
                    patternImportsInFlight--
                    _patternImportInProgress.value = patternImportsInFlight > 0
                }
            }
        }

        private suspend fun importPattern(
            projectId: Long,
            uri: String,
            name: String,
        ): ProjectDocumentMutationResult {
            if (restoredExternalResultState(projectId) == null) return ProjectDocumentMutationResult.StaleAction
            analytics.track(UsageEvent.PDF_IMPORT_STARTED, UsageDetail.SOURCE_FILE)
            val sourceUri = uri.toUri()
            val sanitizedName = resolvePatternName(sourceUri, name)
            val attachment =
                preparePatternAttachment(
                    sourceUriString = uri,
                    projectId = projectId,
                    sanitizedName = sanitizedName,
                )
            if (attachment == null) {
                analytics.track(UsageEvent.PDF_IMPORT_FAILED, UsageDetail.SOURCE_FILE)
                return ProjectDocumentMutationResult.PersistenceFailure
            }
            val result =
                persistPatternAttachment(
                    projectId = projectId,
                    // Tiedosto säilyttää alkuperäisen nimensä, nimikkeeksi luettava ohjeen nimi.
                    patternName = PatternDisplayNames.documentLabel(sanitizedName),
                    attachment = attachment,
                )
            analytics.track(
                if (result is ProjectDocumentMutationResult.Added ||
                    result == ProjectDocumentMutationResult.AlreadyAttached
                ) {
                    UsageEvent.PDF_IMPORT_SUCCEEDED
                } else {
                    UsageEvent.PDF_IMPORT_FAILED
                },
                UsageDetail.SOURCE_FILE,
            )
            return result
        }

        private suspend fun resolvePatternName(
            uri: Uri,
            providedName: String,
        ): String {
            if (providedName.isNotBlank()) return providedName
            return patternDocumentStorage.readSharedPdfDisplayName(context, uri)
                ?: uri.lastPathSegment
                ?: context.getString(R.string.pattern_pdf_fallback_name)
        }

        fun attachSavedPattern(pattern: SavedPattern) {
            if (pattern.id <= 0L) return
            val projectId = _uiState.value.projectId
            if (projectId == null) {
                pendingSavedPatternAttachment = pattern
                return
            }
            pendingSavedPatternAttachment = null
            if (pattern.isWebPatternCompatible) {
                attachSavedPatternMetadata(pattern.id) { result ->
                    if (result !is SavedPatternMetadataMutationResult.Attached &&
                        result !is SavedPatternMetadataMutationResult.AlreadyAttached
                    ) {
                        projectContentErrorsChannel.trySend(Unit)
                    }
                }
                return
            }
            launchProjectContentMutation {
                repository.attachSavedPattern(
                    projectId = projectId,
                    savedPatternId = pattern.id,
                ) != null
            }
        }

        /** Kirjaston Liitä projektiin: käyttäjä valitsi projektin, joten laskurin valintaa ei käytetä. */
        fun attachSavedPatternToProject(
            projectId: Long,
            savedPatternId: Long,
            onResult: (attached: Boolean) -> Unit,
        ) {
            if (projectId <= 0L || savedPatternId <= 0L) {
                onResult(false)
                return
            }
            viewModelScope.launch {
                val attached =
                    tryProjectWrite {
                        repository.attachSavedPattern(projectId = projectId, savedPatternId = savedPatternId) != null
                    }
                onResult(attached)
            }
        }

        fun attachSavedPatternMetadata(
            savedPatternId: Long,
            expectedExistingSavedPatternId: Long? = null,
            projectId: Long? = _uiState.value.projectId,
            onResult: (SavedPatternMetadataMutationResult) -> Unit = {},
        ) {
            if (projectId == null || savedPatternId <= 0L) {
                onResult(SavedPatternMetadataMutationResult.ProjectMissing)
                return
            }
            viewModelScope.launch {
                val result =
                    try {
                        repository.attachSavedPatternMetadata(
                            projectId = projectId,
                            savedPatternId = savedPatternId,
                            expectedExistingSavedPatternId = expectedExistingSavedPatternId,
                        )
                    } catch (cancellation: CancellationException) {
                        onResult(SavedPatternMetadataMutationResult.PersistenceFailure)
                        throw cancellation
                    } catch (_: Exception) {
                        SavedPatternMetadataMutationResult.PersistenceFailure
                    }
                onResult(result)
            }
        }

        fun unlinkSavedPatternMetadata(
            expectedSavedPatternId: Long,
            onResult: (SavedPatternMetadataMutationResult) -> Unit = {},
        ) {
            val projectId = _uiState.value.projectId
            if (projectId == null || expectedSavedPatternId <= 0L) {
                onResult(SavedPatternMetadataMutationResult.ProjectMissing)
                return
            }
            viewModelScope.launch {
                val result =
                    try {
                        repository.unlinkSavedPatternMetadata(projectId, expectedSavedPatternId)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        SavedPatternMetadataMutationResult.PersistenceFailure
                    }
                onResult(result)
            }
        }

        private fun attachPendingSavedPatternIfReady() {
            val pattern = pendingSavedPatternAttachment ?: return
            if (_uiState.value.projectId == null) return
            attachSavedPattern(pattern)
        }

        private suspend fun preparePatternAttachment(
            sourceUriString: String,
            projectId: Long,
            sanitizedName: String,
        ): PatternAttachment? {
            val sourceUri = sourceUriString.toUri()
            val appOwnedFile =
                withContext(ioDispatcher) {
                    AppFileStorage.resolveAppOwnedFile(context, sourceUri)?.let { it.isFile }
                }
            if (appOwnedFile == false) return null
            val sourceIsAppOwned = appOwnedFile == true

            val copiedUri =
                copyPatternToInternalIfNeeded(
                    sourceIsAppOwned = sourceIsAppOwned,
                    projectId = projectId,
                    sourceUri = sourceUri,
                    sanitizedName = sanitizedName,
                )
            val reusableUri =
                try {
                    findReusablePatternUri(copiedUri, sanitizedName)
                } catch (cancellation: CancellationException) {
                    if (copiedUri != null) {
                        withContext(NonCancellable + ioDispatcher) {
                            AppFileStorage.deleteIfAppOwned(context, copiedUri)
                        }
                    }
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
            val internalUri =
                resolvePatternAttachmentUri(
                    sourceUriString = sourceUriString,
                    copiedUriString = reusableUri ?: copiedUri,
                    isSourceAppOwned = sourceIsAppOwned,
                ) ?: return null

            return PatternAttachment(
                internalUri = internalUri,
                copiedUri = copiedUri,
                reusableUri = reusableUri,
            )
        }

        private suspend fun copyPatternToInternalIfNeeded(
            sourceIsAppOwned: Boolean,
            projectId: Long,
            sourceUri: Uri,
            sanitizedName: String,
        ): String? =
            if (sourceIsAppOwned) {
                null
            } else {
                withPickedPdfReadAccess(context, sourceUri, ioDispatcher) {
                    patternDocumentStorage.copyPdfToInternal(
                        context = context,
                        projectId = projectId,
                        sourceUri = sourceUri,
                        fileName = sanitizedName,
                    )
                }
            }

        private suspend fun findReusablePatternUri(
            copiedUri: String?,
            sanitizedName: String,
        ): String? =
            copiedUri?.let { copiedPatternUri ->
                savedPatternRepository.findReusableImportedPatternUrl(
                    candidatePatternUrl = copiedPatternUri,
                    name = sanitizedName,
                )
            }

        private suspend fun persistPatternAttachment(
            projectId: Long,
            patternName: String,
            attachment: PatternAttachment,
        ): ProjectDocumentMutationResult {
            val result =
                runCatching {
                    repository.attachPattern(
                        id = projectId,
                        patternUri = attachment.internalUri,
                        patternName = patternName,
                        currentPatternPage = 0,
                        patternRowMapping = null,
                        fallbackPatternUri = attachment.copiedUri.takeIf { attachment.reusableUri != null },
                    )
                }
            if (attachment.reusableUri != null) {
                attachment.copiedUri?.let { copiedUri ->
                    withContext(NonCancellable) {
                        runCatching { savedPatternRepository.deleteLocalPatternFileIfUnused(copiedUri) }
                    }
                }
            }
            val outcome = result.getOrNull()
            if (outcome != null && outcome != ProjectDocumentMutationResult.DuplicateDocumentKey) return outcome
            val committed =
                withContext(NonCancellable) {
                    runCatching { repository.isPatternDocumentAttached(projectId, attachment.internalUri) }
                        .getOrNull()
                }
            if (committed == false) {
                attachment.copiedUri
                    ?.takeIf { attachment.reusableUri == null }
                    ?.let { failedUri ->
                        withContext(NonCancellable + ioDispatcher) {
                            runCatching { savedPatternRepository.deleteLocalPatternFileIfUnused(failedUri) }
                        }
                    }
            }
            val failure = result.exceptionOrNull()
            if (failure is CancellationException) throw failure
            return outcome ?: ProjectDocumentMutationResult.PersistenceFailure
        }

        private data class PatternAttachment(
            val internalUri: String,
            val copiedUri: String?,
            val reusableUri: String?,
        )

        fun detachPattern() {
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                when (repository.detachPattern(projectId)) {
                    is ProjectDocumentMutationResult.Removed,
                    ProjectDocumentMutationResult.MissingDocument,
                    -> true

                    else -> false
                }
            }
        }

        fun updatePatternPage(
            page: Int,
            documentId: Long? = null,
            documentSelectionVersion: Long? = null,
        ) {
            val projectId = _uiState.value.projectId ?: return
            val sanitizedPage = page.coerceAtLeast(0)
            val selectionVersion = projectSelectionVersion
            launchProjectContentMutation {
                val paused = repository.updateCurrentPatternPage(projectId, sanitizedPage, documentId)
                if (paused && documentId != null && documentSelectionVersion != null &&
                    selectionVersion == projectSelectionVersion
                ) {
                    _viewerEvents.emit(
                        CounterViewerEvent.ReadingLineFollowingPaused(
                            documentId,
                            documentSelectionVersion,
                            R.string.pattern_follow_paused_page,
                        ),
                    )
                }
                true
            }
        }

        fun updatePatternRowMapping(
            mapping: String?,
            documentId: Long? = null,
            documentRowMapping: String? = null,
        ) {
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                if (documentId == null) {
                    repository.updatePatternRowMapping(projectId, mapping)
                    true
                } else {
                    repository.updatePatternRowMappingIfUnchanged(projectId, mapping, documentId, documentRowMapping)
                }
            }
        }

        fun setReadingLineEnabled(
            enabled: Boolean,
            documentId: Long? = null,
        ) {
            val projectId = _uiState.value.projectId ?: return
            launchProjectContentMutation {
                repository.updateReadingLineVisibility(projectId, enabled, documentId)
                analytics.track(
                    UsageEvent.READING_AID_CHANGED,
                    UsageDetail.HORIZONTAL_GUIDE,
                    if (enabled) UsageDetail.ENABLED else UsageDetail.DISABLED,
                )
                true
            }
        }

        fun commitManualReadingLinePosition(
            yFraction: Float,
            documentId: Long? = null,
            documentSelectionVersion: Long? = null,
        ) {
            val projectId = _uiState.value.projectId ?: return
            val sanitizedYFraction = sanitizeReadingLineYFraction(yFraction)
            val selectionVersion = projectSelectionVersion
            launchProjectContentMutation {
                val paused = repository.commitManualReadingLinePosition(projectId, sanitizedYFraction, documentId)
                if (paused && documentId != null && documentSelectionVersion != null &&
                    selectionVersion == projectSelectionVersion
                ) {
                    _viewerEvents.emit(
                        CounterViewerEvent.ReadingLineFollowingPaused(
                            documentId,
                            documentSelectionVersion,
                            R.string.pattern_follow_paused_move,
                        ),
                    )
                }
                true
            }
        }

        fun setReadingLineFollowCurrentRow(
            enabled: Boolean,
            documentId: Long,
            fromNotice: Boolean = false,
            documentSelectionVersion: Long? = null,
        ) {
            val projectId = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            launchProjectContentMutation {
                val resolution =
                    repository
                        .setReadingLineFollowCurrentRow(
                            projectId,
                            enabled,
                            documentId,
                            showReadingLine = enabled,
                        )
                if (enabled && resolution == null) return@launchProjectContentMutation false
                if (fromNotice && resolution != null) onboardingStateRepository.dismissReadingLineNotice()
                analytics.track(
                    UsageEvent.READING_AID_CHANGED,
                    UsageDetail.FOLLOW_ROW,
                    if (enabled) UsageDetail.ENABLED else UsageDetail.DISABLED,
                )
                if (enabled && resolution != null && selectionVersion == projectSelectionVersion) {
                    _viewerEvents.emit(
                        CounterViewerEvent.ReadingLineFollowingResumed(
                            documentId = documentId,
                            calibrated = resolution.kind.isCalibrated,
                            documentSelectionVersion = documentSelectionVersion,
                        ),
                    )
                }
                true
            }
        }

        fun setVerticalReadingGuideEnabled(
            enabled: Boolean,
            documentId: Long? = null,
        ) {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            launchProjectContentMutation {
                repository.updateVerticalReadingGuide(
                    id = projectId,
                    enabled = enabled,
                    xFraction = state.verticalReadingGuideXFraction.takeIf { documentId == null },
                    documentId = documentId,
                )
                analytics.track(
                    UsageEvent.READING_AID_CHANGED,
                    UsageDetail.VERTICAL_GUIDE,
                    if (enabled) UsageDetail.ENABLED else UsageDetail.DISABLED,
                )
                true
            }
        }

        fun updateVerticalReadingGuideXFraction(
            xFraction: Float,
            documentId: Long? = null,
        ) {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val sanitizedXFraction = sanitizeReadingGuideFraction(xFraction)
            launchProjectContentMutation {
                repository.updateVerticalReadingGuide(
                    id = projectId,
                    enabled = state.verticalReadingGuideEnabled.takeIf { documentId == null },
                    xFraction = sanitizedXFraction,
                    documentId = documentId,
                )
                true
            }
        }

        fun centerVerticalReadingGuide(documentId: Long? = null) {
            updateVerticalReadingGuideXFraction(DEFAULT_READING_GUIDE_FRACTION, documentId)
        }

        fun upsertPatternRowMarker(
            row: Int,
            page: Int,
            yPosition: Float,
            documentId: Long? = null,
            documentRowMapping: String? = null,
        ) {
            val markers = currentPatternRowMarkers(documentId, documentRowMapping)?.toMutableList() ?: return
            val sanitizedY = yPosition.coerceIn(0f, 1f)
            val index = markers.indexOfFirst { it.row == row && it.page == page }
            val marker = RowMarker(row = row, page = page, yPosition = sanitizedY)
            if (index >= 0) {
                markers[index] = marker
            } else {
                markers += marker
            }
            updatePatternRowMapping(serializeMapping(markers), documentId, documentRowMapping)
        }

        fun removePatternRowMarker(
            row: Int,
            page: Int,
            documentId: Long? = null,
            documentRowMapping: String? = null,
        ) {
            val currentMarkers = currentPatternRowMarkers(documentId, documentRowMapping) ?: return
            val markers = currentMarkers.filterNot { it.row == row && it.page == page }
            if (markers.size == currentMarkers.size) return
            updatePatternRowMapping(serializeMapping(markers), documentId, documentRowMapping)
        }

        fun removePatternRowMarkersForPage(
            page: Int,
            documentId: Long? = null,
            documentRowMapping: String? = null,
        ) {
            val currentMarkers = currentPatternRowMarkers(documentId, documentRowMapping) ?: return
            val markers = currentMarkers.filterNot { it.page == page }
            if (markers.size == currentMarkers.size) return
            updatePatternRowMapping(serializeMapping(markers), documentId, documentRowMapping)
        }

        fun mergePatternRowMarkers(
            markersToMerge: List<RowMarker>,
            documentId: Long,
            documentRowMapping: String?,
            documentSelectionVersion: Long,
        ) {
            if (markersToMerge.isEmpty()) return
            val projectId = _uiState.value.projectId ?: return
            val selectionVersion = projectSelectionVersion
            val markers = currentPatternRowMarkers(documentId, documentRowMapping)?.toMutableList() ?: return
            markersToMerge.forEach { marker ->
                val index = markers.indexOfFirst { it.row == marker.row && it.page == marker.page }
                if (index >= 0) {
                    markers[index] = marker
                } else {
                    markers += marker
                }
            }
            val mapping = serializeMapping(markers)
            launchProjectContentMutation {
                val saved =
                    repository.saveReadingLineCalibration(projectId, mapping, documentId, documentRowMapping)
                        ?: return@launchProjectContentMutation false
                if (selectionVersion == projectSelectionVersion) {
                    _viewerEvents.emit(
                        CounterViewerEvent.ReadingLineCalibrationSaved(
                            documentId = documentId,
                            documentSelectionVersion = documentSelectionVersion,
                            following = saved.readingLineFollowCurrentRow,
                            lineVisible = saved.readingLineEnabled,
                        ),
                    )
                }
                true
            }
        }

        private fun currentPatternRowMarkers(
            documentId: Long?,
            documentRowMapping: String?,
        ): List<RowMarker>? {
            val state = _uiState.value
            if (documentId == null && state.patternUri == null) return null
            val mapping = if (documentId == null) state.patternRowMapping else documentRowMapping
            return parseMapping(mapping)
        }

        private fun persistCount(change: MainCounterChange) {
            val actionVersion = ++counterActionVersion
            val stitchVersion = stitchActionVersion
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val selectionVersion = projectSelectionVersion
            val versionBeforeWrite = counterStateVersion
            pendingCounterWrites[selectionVersion] = (pendingCounterWrites[selectionVersion] ?: 0) + 1
            viewModelScope.launch {
                val changed =
                    try {
                        counterWriteMutex.withLock { applyCountChange(projectId, change, state.counter.stepSize) }
                    } finally {
                        finishPendingCounterWrite(selectionVersion)
                    }
                if (changed) {
                    updateSelectedProjectState(projectId, selectionVersion) {
                        it.withCommittedCounterAction(actionVersion)
                    }
                    inAppReviewManager.recordAction()
                }
                val readVersion = counterStateVersion
                val persisted = loadProjectAfterCountChange(projectId)
                if (selectionVersion != projectSelectionVersion ||
                    _uiState.value.projectId != projectId ||
                    readVersion != counterStateVersion ||
                    actionVersion != counterActionVersion
                ) {
                    return@launch
                }
                val confirmed =
                    persisted
                        ?: lastConfirmedCounterProject?.takeIf {
                            it.id == projectId && (!changed || versionBeforeWrite != readVersion)
                        }
                        ?: return@launch
                lastConfirmedCounterProject = confirmed
                counterStateVersion++
                _uiState.update {
                    val stitch = it.reconciledStitch(stitchVersion, confirmed.currentStitch)
                    it
                        .withCounterChange(it.counter.copy(count = confirmed.count), resetStitch = false)
                        .copy(currentStitch = stitch)
                }
                syncRepeatSectionCounters(confirmed.count, _uiState.value.projectCounters, persist = false)
                if (persisted != null &&
                    selectionVersion == projectSelectionVersion &&
                    _uiState.value.projectId == projectId
                ) {
                    syncWidget(persisted)
                }
            }
        }

        private fun CounterUiState.reconciledStitch(
            versionAtTap: Long,
            persistedStitch: Int,
        ): Int = if (versionAtTap == stitchActionVersion) persistedStitch else currentStitch

        private fun finishPendingCounterWrite(selectionVersion: Long) {
            val remaining = requireNotNull(pendingCounterWrites[selectionVersion]) - 1
            if (remaining == 0) {
                pendingCounterWrites.remove(selectionVersion)
            } else {
                pendingCounterWrites[selectionVersion] = remaining
            }
        }

        private suspend fun applyCountChange(
            projectId: Long,
            change: MainCounterChange,
            stepSize: Int,
        ): Boolean {
            val changed =
                try {
                    repository.applyMainCounterChange(projectId, change, stepSize)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (!changed) projectContentErrorsChannel.send(Unit)
            return changed
        }

        private suspend fun loadProjectAfterCountChange(projectId: Long): CounterProject? =
            try {
                repository.getProject(projectId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The Room observation can still deliver a committed count.
                null
            }

        private suspend fun syncWidget(project: CounterProject) {
            if (_uiState.value.projectId != project.id) return
            val widgetData =
                project.toWidgetData().copy(
                    targetRows = project.targetRows?.takeIf { it > 0 },
                    sectionName = project.sectionName?.takeIf { it.isNotBlank() },
                    totalStitches = project.stitchCount?.takeIf { it > 0 },
                )
            try {
                CounterWidgetState.syncAll(context, widgetData)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // The persisted project remains authoritative if widget refresh fails.
            }
        }

        fun selectProjectById(id: Long) {
            selectProjectByIdForLaunch(id)
        }

        fun selectProjectByIdForLaunch(
            id: Long,
            canSelect: () -> Boolean = { true },
            onLoaded: (Boolean) -> Unit = {},
        ) {
            projectSelectionVersion++
            if (id != (_uiState.value.projectId ?: pendingReactivation?.projectId)) dismissPendingReactivation()
            projectSelectionJob?.cancel()
            val selectionJob =
                viewModelScope.launch(start = CoroutineStart.LAZY) {
                    var loaded = false
                    try {
                        loaded = loadProjectForLaunch(id, canSelect)
                        onLoaded(loaded)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        onLoaded(false)
                    } finally {
                        if (projectSelectionJob === currentCoroutineContext()[Job]) {
                            _uiState.update { it.copy(isRestoringProject = false) }
                            if (!loaded) {
                                resumeProjectAfterFailedLaunch()
                            }
                        }
                    }
                }
            projectSelectionJob = selectionJob
            selectionJob.start()
        }

        private suspend fun resumeProjectAfterFailedLaunch() {
            projectSelectionJob = null
            val state = _uiState.value
            when {
                state.projectId != null -> observeSelectedProject(state.projectId)
                savedStateHandle.get<Long>(KEY_SELECTED_PROJECT_ID) != null -> restoreSelectedProject()
                state.projectsLoaded && pendingReactivation == null -> openProjectFromActiveList(state.projects)
            }
        }

        private suspend fun loadProjectForLaunch(
            id: Long,
            canSelect: () -> Boolean,
        ): Boolean {
            val project = repository.getProject(id)
            currentCoroutineContext().ensureActive()
            if (project == null || !canSelect()) return false
            openProject(project)
            return true
        }

        fun setStitchCount(
            count: Int?,
            enableTracking: Boolean = false,
        ) {
            if (count != null && count <= 0) return
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val shouldDisableTracking = count == null
            val nextStitch = count?.let { total -> state.currentStitch.coerceIn(0, total) } ?: 0
            _uiState.update {
                it.copy(
                    stitchCount = count,
                    stitchTrackingEnabled = !shouldDisableTracking && (enableTracking || it.stitchTrackingEnabled),
                    currentStitch = nextStitch,
                )
            }
            persistStitchChange(projectId) {
                repository.updateProjectStitchCount(projectId, count, enableTracking)
            }
        }

        fun incrementStitch() {
            changeStitch(increment = true)
        }

        fun decrementStitch() {
            changeStitch(increment = false)
        }

        private fun changeStitch(increment: Boolean) {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val totalStitches = state.stitchCount ?: return
            if (!state.stitchTrackingEnabled || totalStitches <= 0 || state.currentStitch !in 0..totalStitches) return
            val delta = if (increment) 1L else -1L
            val nextStitch =
                (state.currentStitch.toLong() + delta)
                    .coerceIn(0L, totalStitches.toLong())
                    .toInt()
            if (nextStitch == state.currentStitch) return
            _uiState.update { it.copy(currentStitch = nextStitch) }
            persistStitchChange(projectId) {
                repository.applyStitchChange(projectId, increment)
            }
        }

        fun setStitchTrackingEnabled(enabled: Boolean) {
            val state = _uiState.value
            val projectId = state.projectId ?: return
            val stitchCount = state.stitchCount
            if (enabled && (stitchCount == null || stitchCount <= 0)) return
            _uiState.update {
                it.copy(
                    stitchTrackingEnabled = enabled,
                    currentStitch = if (enabled) it.currentStitch.coerceIn(0, requireNotNull(stitchCount)) else 0,
                )
            }
            persistStitchChange(projectId) {
                repository.updateStitchTrackingEnabled(projectId, enabled).also { saved ->
                    if (saved) {
                        analytics.track(
                            UsageEvent.STITCH_TRACKING_CHANGED,
                            if (enabled) UsageDetail.ENABLED else UsageDetail.DISABLED,
                        )
                    }
                }
            }
        }

        private suspend fun tryProjectWrite(operation: suspend () -> Boolean): Boolean =
            try {
                operation()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }

        private fun persistStitchChange(
            projectId: Long,
            operation: suspend () -> Boolean,
        ) {
            val selectionVersion = projectSelectionVersion
            val actionVersion = ++stitchActionVersion
            val mainActionVersion = counterActionVersion
            launchProjectContentMutation {
                // Row changes reset the stitch, so both writes must follow tap order.
                val saved = counterWriteMutex.withLock { tryProjectWrite(operation) }
                val readVersion = projectObservationVersion
                val persisted = repository.getProject(projectId) ?: return@launchProjectContentMutation false
                val writeIsCurrent =
                    actionVersion == stitchActionVersion &&
                        mainActionVersion == counterActionVersion &&
                        readVersion == projectObservationVersion
                if (writeIsCurrent) {
                    updateSelectedProjectState(projectId, selectionVersion) {
                        it.copy(
                            stitchCount = persisted.stitchCount,
                            currentStitch = persisted.currentStitch,
                            stitchTrackingEnabled = persisted.stitchTrackingEnabled,
                        )
                    }
                }
                saved
            }
        }

        private fun syncRepeatSectionCounters(
            mainRowCount: Int,
            counters: List<ProjectCounter>,
            persist: Boolean,
        ) {
            val syncedCounters =
                counters.map { counter ->
                    if (counter.counterType == ProjectCounterType.REPEAT_SECTION) {
                        RepeatSectionLogic.updatePosition(counter, mainRowCount)
                    } else {
                        counter
                    }
                }

            _uiState.update { it.copy(projectCounters = syncedCounters) }

            if (!persist) return

            syncedCounters
                .zip(counters)
                .filter { (updated, original) ->
                    updated.id == original.id &&
                        (updated.count != original.count || updated.currentRepeat != original.currentRepeat)
                }.forEach { (updated, _) ->
                    viewModelScope.launch {
                        projectCounterRepository.updateRepeatSectionState(
                            projectId = updated.projectId,
                            id = updated.id,
                        )
                    }
                }
        }

        override fun onCleared() {
            selectedProjectJob?.cancel()
            ProcessLifecycleOwner.get().lifecycle.removeObserver(lifecycleObserver)
        }

        private companion object {
            const val KEY_COUNTER_EDITOR = "counter.editor"
            const val KEY_SELECTED_PROJECT_ID = "counter.selected_project_id"
            const val KEY_PROGRESS_PHOTO_CREATION_AUTHORIZED = "counter.progress_photo_creation_authorized"
            const val KEY_PROGRESS_PHOTO_CREATION_PROJECT_ID = "counter.progress_photo_creation_project_id"
        }
    }

internal inline fun runProjectYarnNoteSaveIfAllowed(
    noteId: Long,
    canUseYarnCards: Boolean,
    save: (Long) -> Unit,
): Boolean {
    if (!canUseYarnCards) return false
    save(noteId)
    return true
}
