package com.finnvek.knittools.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.storage.NotesDraft
import com.finnvek.knittools.data.storage.NotesDraftStorage
import com.finnvek.knittools.di.ApplicationScope
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.repository.CancelledNotesMerge
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.ProjectNotesSaveResult
import com.finnvek.knittools.repository.mergeProjectNotes
import com.finnvek.knittools.ui.navigation.toPositiveRouteIdOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

data class NotesEditorUiState(
    val projectName: String = "",
    val notes: String = "",
    val notesCreated: Boolean = false,
    val isLoaded: Boolean = false,
    val canEditNotes: Boolean = false,
    val isMissingProject: Boolean = false,
    val saveFailed: Boolean = false,
    val draftReadFailed: Boolean = false,
    val draftRecoveryFailed: Boolean = false,
    val exitRequested: Boolean = false,
) {
    internal val canFlushDraft: Boolean get() = isLoaded && canEditNotes && !isMissingProject && !draftReadFailed
}

@HiltViewModel
class NotesEditorViewModel
    @Inject
    constructor(
        private val repository: CounterRepository,
        private val proManager: ProManager,
        @param:ApplicationScope private val applicationScope: CoroutineScope,
        private val savedStateHandle: SavedStateHandle,
        private val draftStorage: NotesDraftStorage,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        val proState = proManager.proState
        val proAccessReady get() = proManager.initialStateReady
        private val projectId: Long? = savedStateHandle.get<Long>("projectId")?.toPositiveRouteIdOrNull()

        private val _uiState = MutableStateFlow(NotesEditorUiState())
        val uiState: StateFlow<NotesEditorUiState> = _uiState.asStateFlow()

        private var saveJob: Job? = null
        private var activeWrite: NotesWrite? = null
        private var interruptedWrite: InterruptedNotesWrite? = null
        private var draftWriteJob: Job? = null
        private val draftFileMutex = Mutex()
        private var draftRevision = 0L
        private var persistedNotes: String = ""
        private var latestStoredNotes: String = ""
        private var notesObservationVersion = 0L
        private var hasLocalEdits: Boolean = false
        private val draftReadAttempt = MutableStateFlow(0L)
        private var restoredDraftNeedsReview = false

        init {
            viewModelScope.launch {
                val loadedProjectId = projectId
                if (loadedProjectId == null) {
                    _uiState.update { it.copy(isMissingProject = true) }
                    return@launch
                }
                val projects =
                    repository.observeProject(loadedProjectId).onEach { project ->
                        if (project != null) {
                            latestStoredNotes = project.notes
                            notesObservationVersion++
                        }
                    }
                combine(projects, proState, draftReadAttempt) { project, _, _ ->
                    project
                }.collect { project ->
                    if (project == null) {
                        _uiState.update { it.copy(isMissingProject = true) }
                        return@collect
                    }
                    val canEditNotes =
                        project.notesCreated ||
                            proManager.hasFeature(ProFeature.NOTES) ||
                            savedStateHandle.get<Boolean>(NOTES_CREATION_AUTHORIZED_KEY) == true
                    if (!canEditNotes) {
                        _uiState.update { state ->
                            state.copy(
                                projectName = project.name,
                                notesCreated = project.notesCreated,
                                isLoaded = true,
                                canEditNotes = false,
                                isMissingProject = false,
                            )
                        }
                        return@collect
                    }
                    val restored =
                        if (!_uiState.value.isLoaded || !_uiState.value.canEditNotes ||
                            _uiState.value.draftReadFailed
                        ) {
                            try {
                                restoreDraft(loadedProjectId, project.notes)
                            } catch (_: IOException) {
                                // The patch is only a preview until the disk revision can be compared.
                                val preview =
                                    savedStateHandle.get<String>(NOTES_DRAFT_PATCH_KEY)?.let {
                                        restoreNotesDraftPatch(it, latestStoredNotes)?.notes
                                    }
                                _uiState.update {
                                    it.copy(
                                        projectName = project.name,
                                        notes = preview ?: latestStoredNotes,
                                        notesCreated = project.notesCreated,
                                        isLoaded = true,
                                        canEditNotes = true,
                                        isMissingProject = false,
                                        draftReadFailed = true,
                                        draftRecoveryFailed = false,
                                        saveFailed = true,
                                    )
                                }
                                return@collect
                            }
                        } else {
                            null
                        }
                    val restoredDraft = restored?.notes
                    val hasRestoredDraft = restoredDraft != null && restoredDraft != project.notes
                    if (restoredDraft == project.notes && !restoredDraftNeedsReview) {
                        clearSavedDraft()
                    }
                    val shouldAdoptNotes =
                        hasRestoredDraft ||
                            !_uiState.value.isLoaded ||
                            _uiState.value.draftReadFailed ||
                            !hasLocalEdits
                    if (shouldAdoptNotes) {
                        persistedNotes =
                            if (hasRestoredDraft) {
                                restored.baseNotes ?: project.notes
                            } else {
                                latestStoredNotes
                            }
                        hasLocalEdits = hasRestoredDraft
                    }
                    _uiState.update { state ->
                        state.copy(
                            projectName = project.name,
                            notesCreated = project.notesCreated,
                            notes =
                                when {
                                    hasRestoredDraft -> restoredDraft.orEmpty()
                                    shouldAdoptNotes -> latestStoredNotes
                                    else -> state.notes
                                },
                            isLoaded = true,
                            canEditNotes = canEditNotes,
                            isMissingProject = false,
                            draftReadFailed = false,
                            saveFailed = (state.saveFailed && !state.draftReadFailed) || restoredDraftNeedsReview,
                            draftRecoveryFailed =
                                state.draftRecoveryFailed || (restoredDraftNeedsReview && !hasRestoredDraft),
                        )
                    }
                    if (hasRestoredDraft && !restoredDraftNeedsReview) {
                        if (savedStateHandle.contains(NOTES_DRAFT_KEY) &&
                            !fitsSavedState(restoredDraft.orEmpty(), persistedNotes)
                        ) {
                            saveDraft(restoredDraft.orEmpty(), persistedNotes)
                        }
                        scheduleSave(loadedProjectId)
                    }
                }
            }
        }

        fun onNotesChanged(
            text: String,
            displayedNotes: String? = null,
        ) {
            val loadedProjectId = projectId ?: return
            val state = _uiState.value
            if (state.isMissingProject || !state.isLoaded || !state.canEditNotes || state.draftReadFailed) return
            val editedNotes =
                if (displayedNotes != null && displayedNotes != state.notes) {
                    mergeProjectNotes(displayedNotes, text, state.notes)
                } else {
                    text
                }
            restoredDraftNeedsReview = false
            _uiState.update { it.copy(notes = editedNotes, exitRequested = false, draftRecoveryFailed = false) }
            submittedWrite()?.takeIf { it.job.isActive }?.let { interruptedWrite = it }
            hasLocalEdits = editedNotes != persistedNotes || interruptedWrite != null
            saveJob?.cancel()
            if (!hasLocalEdits) {
                persistedNotes = latestStoredNotes
                clearSavedDraft()
                _uiState.update { it.copy(notes = persistedNotes, saveFailed = false) }
                return
            }
            saveDraft(editedNotes, persistedNotes)
            scheduleSave(loadedProjectId)
        }

        fun authorizeFirstNotesCreation() {
            savedStateHandle[NOTES_CREATION_AUTHORIZED_KEY] = true
            _uiState.update { it.copy(canEditNotes = true) }
        }

        fun cancelFirstNotesCreation() {
            if (persistedNotes.isEmpty() && _uiState.value.notes.isEmpty() &&
                interruptedWrite == null && !hasLocalEdits
            ) {
                savedStateHandle.remove<Boolean>(NOTES_CREATION_AUTHORIZED_KEY)
                _uiState.update { it.copy(canEditNotes = false) }
            }
        }

        fun saveImmediately(exitAfterSave: Boolean = false) {
            val loadedProjectId = projectId
            val state = _uiState.value
            if (loadedProjectId == null || state.isMissingProject || !state.isLoaded || !state.canEditNotes) {
                if (exitAfterSave) requestExit()
                return
            }
            if (state.draftReadFailed) {
                if (!exitAfterSave) draftReadAttempt.update { it + 1 }
                return
            }
            if (state.draftRecoveryFailed) return
            restoredDraftNeedsReview = false
            val write = activeWrite
            if (write != null && saveJob?.isActive == true) {
                if (exitAfterSave) write.exitAfterSave = true
                return
            }
            if (!hasLocalEdits) {
                if (exitAfterSave) requestExit()
                return
            }
            scheduleSave(loadedProjectId, debounce = false, exitAfterSave = exitAfterSave)
        }

        private fun requestExit() {
            _uiState.update { it.copy(exitRequested = true) }
        }

        fun consumeExitRequest(): Boolean = _uiState.getAndUpdate { it.copy(exitRequested = false) }.exitRequested

        private var saveReported = false

        private suspend fun persistNotes(
            loadedProjectId: Long,
            requestedNotes: String,
        ): Boolean {
            val observationVersion = notesObservationVersion
            val result =
                repository.saveProjectNotes(
                    id = loadedProjectId,
                    baseNotes = persistedNotes,
                    requestedNotes = requestedNotes,
                    creationAuthorized = savedStateHandle.get<Boolean>(NOTES_CREATION_AUTHORIZED_KEY) == true,
                )
            val savedProject =
                when (result) {
                    is ProjectNotesSaveResult.Saved -> {
                        activeWrite?.committed = true
                        result.project
                    }

                    ProjectNotesSaveResult.ProjectUnavailable -> {
                        _uiState.update { it.copy(isMissingProject = true) }
                        return false
                    }

                    ProjectNotesSaveResult.FeatureUnavailable -> {
                        _uiState.update { it.copy(canEditNotes = false) }
                        return false
                    }

                    ProjectNotesSaveResult.PersistenceFailure -> {
                        _uiState.update { it.copy(saveFailed = true) }
                        return false
                    }
                }
            if (!saveReported) {
                saveReported = true
                analytics.track(UsageEvent.NOTES_SAVED)
            }
            if (interruptedWrite?.job === currentCoroutineContext()[Job]) interruptedWrite = null
            val storedNotes =
                if (observationVersion != notesObservationVersion && latestStoredNotes != savedProject.notes) {
                    readStoredNotes(loadedProjectId).getOrElse {
                        interruptedWrite = submittedWrite(currentCoroutineContext()[Job])
                        _uiState.update { it.copy(saveFailed = true) }
                        return false
                    }
                } else {
                    savedProject.notes
                }
            return if (storedNotes == null) {
                _uiState.update { it.copy(isMissingProject = true) }
                false
            } else {
                applySavedNotes(savedProject, requestedNotes, storedNotes)
                true
            }
        }

        private fun applySavedNotes(
            savedProject: CounterProject,
            requestedNotes: String,
            storedNotes: String,
        ) {
            persistedNotes = storedNotes
            latestStoredNotes = storedNotes
            if (savedProject.notesCreated) {
                savedStateHandle.remove<Boolean>(NOTES_CREATION_AUTHORIZED_KEY)
            }
            val notes =
                mergeProjectNotes(
                    baseNotes = requestedNotes,
                    requestedNotes = _uiState.value.notes,
                    currentNotes = persistedNotes,
                )
            hasLocalEdits = notes != persistedNotes
            if (hasLocalEdits) {
                saveDraft(notes, persistedNotes)
            } else {
                clearSavedDraft()
            }
            _uiState.update { state ->
                state.copy(
                    projectName = savedProject.name,
                    notesCreated = savedProject.notesCreated,
                    notes = notes,
                    isMissingProject = false,
                    saveFailed = false,
                )
            }
        }

        private fun scheduleSave(
            loadedProjectId: Long,
            debounce: Boolean = true,
            exitAfterSave: Boolean = false,
        ) {
            saveJob?.cancel()
            val write = NotesWrite(exitAfterSave)
            activeWrite = if (debounce) null else write
            saveJob =
                viewModelScope.launch {
                    if (debounce) delay(DEBOUNCE_MS)
                    activeWrite = write
                    try {
                        savePendingNotes(loadedProjectId, write)
                    } catch (cancelled: CancelledNotesMerge) {
                        recordCancelledMerge(write, cancelled)
                        throw cancelled
                    } catch (cancelled: CancellationException) {
                        if (write.committed && activeWrite === write && hasLocalEdits) {
                            interruptedWrite = submittedWrite(currentCoroutineContext()[Job])
                        }
                        throw cancelled
                    } finally {
                        if (activeWrite === write) activeWrite = null
                    }
                }
        }

        private suspend fun savePendingNotes(
            loadedProjectId: Long,
            write: NotesWrite,
        ) {
            if (_uiState.value.draftReadFailed) return
            if (!reconcileInterruptedWrite(loadedProjectId)) return
            val requestedNotes = _uiState.value.notes
            write.submittedNotes = requestedNotes
            val saved = !hasLocalEdits || persistNotes(loadedProjectId, requestedNotes)
            if (saved && currentCoroutineContext().isActive && write.exitAfterSave) requestExit()
        }

        private suspend fun recordCancelledMerge(
            write: NotesWrite,
            cancelled: CancelledNotesMerge,
        ) {
            write.cancelledMerge = cancelled
            // ViewModel scope cancellation may finish before onCleared reads the active write.
            if (activeWrite === write && hasLocalEdits) {
                interruptedWrite = submittedWrite(currentCoroutineContext()[Job])
            }
        }

        private fun submittedWrite(job: Job? = saveJob): InterruptedNotesWrite? {
            val write = activeWrite ?: return null
            val notes = write.submittedNotes ?: return null
            return job?.let { InterruptedNotesWrite(it, notes, write) }
        }

        private suspend fun reconcileInterruptedWrite(loadedProjectId: Long): Boolean {
            val interrupted = interruptedWrite ?: return true
            interrupted.job.join()
            if (interruptedWrite !== interrupted) return true
            val storedNotes =
                readStoredNotes(loadedProjectId).getOrElse {
                    _uiState.update { it.copy(saveFailed = true) }
                    return false
                }
            interruptedWrite = null
            if (storedNotes == null) {
                _uiState.update { it.copy(isMissingProject = true) }
                return false
            }
            val (base, requestedNotes) =
                interrupted.reconcile(persistedNotes, _uiState.value.notes, storedNotes, latestStoredNotes)
            persistedNotes = base
            latestStoredNotes = storedNotes
            _uiState.update { it.copy(notes = requestedNotes) }
            hasLocalEdits = requestedNotes != persistedNotes
            if (hasLocalEdits) {
                saveDraft(requestedNotes, persistedNotes)
            } else {
                persistedNotes = storedNotes
                clearSavedDraft()
                _uiState.update { it.copy(notes = storedNotes, saveFailed = false) }
            }
            return true
        }

        private suspend fun readStoredNotes(loadedProjectId: Long): Result<String?> =
            try {
                var observationVersion: Long
                var stored: String?
                do {
                    observationVersion = notesObservationVersion
                    stored = repository.getProject(loadedProjectId)?.notes
                    currentCoroutineContext().ensureActive()
                } while (stored != null && observationVersion != notesObservationVersion && stored != latestStoredNotes)
                Result.success(stored)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (expectedReadFailure: Exception) {
                Result.failure(expectedReadFailure)
            }

        fun discardChanges() {
            restoredDraftNeedsReview = false
            saveJob?.cancel()
            interruptedWrite = null
            persistedNotes = latestStoredNotes
            hasLocalEdits = false
            clearSavedDraft()
            _uiState.update {
                it.copy(
                    notes = persistedNotes,
                    saveFailed = false,
                    draftReadFailed = false,
                    draftRecoveryFailed = false,
                    exitRequested = false,
                )
            }
        }

        private fun saveDraft(
            notes: String,
            baseNotes: String,
        ) {
            val loadedProjectId = projectId ?: return
            val fileId = storeInlineOrGetDraftFileId(notes, baseNotes) ?: return
            draftWriteJob?.cancel()
            draftWriteJob = viewModelScope.launch { persistLongDraft(loadedProjectId, fileId, notes, baseNotes) }
        }

        private fun storeInlineOrGetDraftFileId(
            notes: String,
            baseNotes: String,
        ): UUID? {
            if (fitsSavedState(notes, baseNotes)) {
                clearDraftFile()
                savedStateHandle.remove<String>(NOTES_DRAFT_PATCH_KEY)
                savedStateHandle[NOTES_DRAFT_KEY] = notes
                savedStateHandle[NOTES_DRAFT_BASE_KEY] = baseNotes
                return null
            }
            return ensureDraftFileId()
        }

        private suspend fun persistLongDraft(
            loadedProjectId: Long,
            fileId: UUID,
            notes: String,
            baseNotes: String,
            recoverable: Boolean = false,
        ) {
            draftFileMutex.withLock {
                val revision = ++draftRevision
                val written =
                    withContext(NonCancellable) {
                        NotesDraftStorage.publicationLock.withLock publication@{
                            val missing =
                                runCatching { repository.getProject(loadedProjectId) == null }.getOrDefault(false)
                            if (missing) {
                                draftStorage.delete(loadedProjectId, fileId)
                                return@publication null
                            }
                            val draft = NotesDraft(notes, baseNotes, revision, recoverable)
                            draftStorage.write(loadedProjectId, fileId, draft)
                        }
                    } ?: return@withLock
                currentCoroutineContext().ensureActive()
                if (written) {
                    clearInlineDraft()
                } else {
                    val patch = encodeNotesDraftPatch(baseNotes, notes, MAX_INLINE_DRAFT_CHARS)
                    savedStateHandle[NOTES_DRAFT_REVISION_KEY] = revision
                    savedStateHandle[NOTES_DRAFT_PATCH_KEY] = patch.orEmpty()
                }
            }
        }

        private suspend fun restoreDraft(
            loadedProjectId: Long,
            storedNotes: String,
        ): NotesDraft? {
            restoredDraftNeedsReview = false
            val patch = savedStateHandle.get<String>(NOTES_DRAFT_PATCH_KEY)
            val patchRevision = savedStateHandle.get<Long>(NOTES_DRAFT_REVISION_KEY) ?: 0L
            val draftKeys = listOf(NOTES_DRAFT_FILE_ID_KEY, NOTES_DRAFT_PATCH_KEY, NOTES_DRAFT_KEY)
            if (draftKeys.none(savedStateHandle::contains)) {
                draftStorage.claimRecoverable(loadedProjectId, viewModelScope.coroutineContext.job)?.let {
                    savedStateHandle[NOTES_DRAFT_FILE_ID_KEY] = it.toString()
                }
            }
            val diskDraft =
                draftFileId?.let { id ->
                    val read = draftStorage.readDraftFile(draftFileMutex, loadedProjectId, id)
                    // Discard retires the file ID even if its read is still in flight.
                    if (draftFileId != id) return null
                    read.getOrThrow()
                }
            draftRevision = maxOf(draftRevision, patchRevision, diskDraft?.revision ?: 0L)
            if (diskDraft != null && diskDraft.revision > patchRevision) {
                return diskDraft
            }
            if (patch != null) {
                restoreNotesDraftPatch(patch, storedNotes)?.let { return it }
                restoredDraftNeedsReview = true
            }
            val draft = savedStateHandle.fallbackDraft(patch, diskDraft)
            if (draft == null && savedStateHandle.contains(NOTES_DRAFT_FILE_ID_KEY)) restoredDraftNeedsReview = true
            return draft
        }

        private val draftFileId: UUID?
            get() =
                savedStateHandle.get<String>(NOTES_DRAFT_FILE_ID_KEY)?.let { value ->
                    runCatching { UUID.fromString(value) }.getOrNull()
                }

        private fun ensureDraftFileId(): UUID =
            draftFileId ?: UUID.randomUUID().also { savedStateHandle[NOTES_DRAFT_FILE_ID_KEY] = it.toString() }

        private fun clearDraftFile() {
            draftWriteJob?.cancel()
            val loadedProjectId = projectId ?: return
            val fileId = draftFileId ?: return
            savedStateHandle.remove<String>(NOTES_DRAFT_FILE_ID_KEY)
            applicationScope.launch {
                draftFileMutex.withLock {
                    NotesDraftStorage.publicationLock.withLock { draftStorage.delete(loadedProjectId, fileId) }
                }
            }
        }

        private fun clearInlineDraft() {
            savedStateHandle.remove<String>(NOTES_DRAFT_KEY)
            savedStateHandle.remove<String>(NOTES_DRAFT_BASE_KEY)
            savedStateHandle.remove<String>(NOTES_DRAFT_PATCH_KEY)
        }

        private fun clearSavedDraft() {
            clearInlineDraft()
            clearDraftFile()
        }

        private suspend fun retainFinalDraft(
            loadedProjectId: Long,
            notes: String,
            baseNotes: String,
        ) {
            persistLongDraft(loadedProjectId, ensureDraftFileId(), notes, baseNotes, recoverable = true)
        }

        override fun onCleared() {
            val state = _uiState.value
            val loadedProjectId = projectId ?: return
            if (!state.canFlushDraft || !hasLocalEdits || restoredDraftNeedsReview) return
            val draftBeforeClear = state.notes
            val baseBeforeClear = persistedNotes
            val interrupted = interruptedWrite ?: submittedWrite()

            @Suppress("TooGenericExceptionCaught")
            applicationScope.launch {
                try {
                    val (baseNotes, notesToSave) =
                        if (interrupted == null) {
                            baseBeforeClear to draftBeforeClear
                        } else {
                            interrupted.job.join()
                            val storedNotes =
                                readStoredNotes(loadedProjectId).getOrElse {
                                    retainFinalDraft(loadedProjectId, draftBeforeClear, baseBeforeClear)
                                    return@launch
                                } ?: return@launch
                            interrupted.reconcile(baseBeforeClear, draftBeforeClear, storedNotes, latestStoredNotes)
                        }
                    if (notesToSave == baseNotes) {
                        clearSavedDraft()
                        return@launch
                    }
                    retainFinalDraft(loadedProjectId, notesToSave, baseNotes)
                    val result =
                        repository.saveProjectNotes(
                            id = loadedProjectId,
                            baseNotes = baseNotes,
                            requestedNotes = notesToSave,
                            creationAuthorized =
                                savedStateHandle.get<Boolean>(NOTES_CREATION_AUTHORIZED_KEY) == true,
                        )
                    if (result is ProjectNotesSaveResult.Saved || result == ProjectNotesSaveResult.ProjectUnavailable) {
                        clearSavedDraft()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Viimeinen poistumistallennus ei saa kaataa sovellusta.
                }
            }
        }

        private class NotesWrite(
            var exitAfterSave: Boolean,
            var submittedNotes: String? = null,
            var cancelledMerge: CancelledNotesMerge? = null,
            var committed: Boolean = false,
        )

        private data class InterruptedNotesWrite(
            val job: Job,
            val submittedNotes: String,
            val write: NotesWrite,
        ) {
            fun reconcile(
                base: String,
                requested: String,
                stored: String,
                observed: String,
            ): Pair<String, String> {
                if (write.committed) return stored to mergeProjectNotes(submittedNotes, requested, stored)
                val merge = write.cancelledMerge
                if (merge != null) {
                    val current = if (stored == merge.mergedNotes) merge.previousNotes else stored
                    val editBase = if (stored == submittedNotes) submittedNotes else base
                    return stored to mergeProjectNotes(editBase, requested, current)
                }
                val previousWriteVisible = stored == submittedNotes || observed == submittedNotes
                return (if (previousWriteVisible) submittedNotes else base) to requested
            }
        }

        companion object {
            private const val DEBOUNCE_MS = 1000L
            private const val MAX_INLINE_DRAFT_CHARS = 16_384
            private const val NOTES_DRAFT_KEY = "notesDraft"
            private const val NOTES_DRAFT_BASE_KEY = "notesDraftBase"
            private const val NOTES_DRAFT_FILE_ID_KEY = "notesDraftFileId"
            private const val NOTES_DRAFT_PATCH_KEY = "notesDraftPatch"
            private const val NOTES_DRAFT_REVISION_KEY = "notesDraftRevision"
            private const val NOTES_CREATION_AUTHORIZED_KEY = "notesCreationAuthorized"

            private fun SavedStateHandle.fallbackDraft(
                patch: String?,
                diskDraft: NotesDraft?,
            ): NotesDraft? {
                if (patch != null && diskDraft?.baseNotes != null) {
                    return restoreNotesDraftPatch(patch, diskDraft.baseNotes) ?: diskDraft
                }
                return diskDraft ?: get<String>(NOTES_DRAFT_KEY)?.let { NotesDraft(it, get(NOTES_DRAFT_BASE_KEY)) }
            }

            private fun fitsSavedState(
                notes: String,
                baseNotes: String,
            ): Boolean = notes.length.toLong() + baseNotes.length <= MAX_INLINE_DRAFT_CHARS
        }
    }

private suspend fun NotesDraftStorage.readDraftFile(
    mutex: Mutex,
    projectId: Long,
    fileId: UUID,
): Result<NotesDraft?> =
    try {
        Result.success(mutex.withLock { read(projectId, fileId) })
    } catch (failure: IOException) {
        Result.failure(failure)
    }
