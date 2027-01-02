package com.finnvek.knittools.ui.screens.pattern

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.domain.model.PatternBookmark
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.repository.ActivePatternBookmarks
import com.finnvek.knittools.repository.PatternBookmarkMutationResult
import com.finnvek.knittools.repository.PatternBookmarkRepository
import com.finnvek.knittools.repository.ProjectDocumentMutationResult
import com.finnvek.knittools.repository.ProjectDocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

enum class PatternBookmarkError {
    EMPTY_NAME,
    NAME_TOO_LONG,
    INVALID_LOCATION,
    STALE_DOCUMENT,
    NOT_FOUND,
    JUMP_FAILURE,
    SAVE_FAILURE,
    RENAME_FAILURE,
    DELETE_FAILURE,
}

data class PatternBookmarkUiState(
    val documentKey: String? = null,
    val bookmarks: List<PatternBookmark> = emptyList(),
    val selectedBookmarkId: Long? = null,
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val error: PatternBookmarkError? = null,
) {
    val selectedIndex: Int
        get() = bookmarks.indexOfFirst { it.id == selectedBookmarkId }

    val canGoPrevious: Boolean
        get() = selectedIndex > 0

    val canGoNext: Boolean
        get() = selectedIndex >= 0 && selectedIndex < bookmarks.lastIndex
}

enum class ProjectDocumentError {
    INVALID_LABEL,
    DUPLICATE,
    UNAVAILABLE,
    STALE_ACTION,
    MUTATION_FAILURE,
}

data class ProjectDocumentUiState(
    val documents: List<ProjectDocument> = emptyList(),
    val selectedDocumentId: Long? = null,
    val availability: Map<Long, Boolean> = emptyMap(),
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val error: ProjectDocumentError? = null,
) {
    val selectedDocument: ProjectDocument?
        get() = documents.firstOrNull { it.id == selectedDocumentId }

    fun isAvailable(documentId: Long): Boolean = availability[documentId] == true
}

internal data class PatternDocumentSelection(
    val documentId: Long?,
    val version: Long,
)

sealed interface PatternViewerEvent {
    data class BookmarkJumped(
        val requestId: Long,
        val bookmark: PatternBookmark,
        val documentSelectionVersion: Long,
        val pausedFollowing: Boolean = false,
    ) : PatternViewerEvent
}

private data class PatternBookmarkOperationState(
    val documentKey: String? = null,
    val isMutating: Boolean = false,
    val error: PatternBookmarkError? = null,
)

private data class ProjectDocumentOperationState(
    val pendingMutations: Int = 0,
    val error: ProjectDocumentError? = null,
) {
    val isMutating: Boolean get() = pendingMutations > 0
}

@HiltViewModel
class PatternViewerViewModel
    @Inject
    constructor(
        private val bookmarkRepository: PatternBookmarkRepository,
        private val documentRepository: ProjectDocumentRepository,
        private val savedStateHandle: SavedStateHandle,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        private val projectId = savedStateHandle.get<Long>(PROJECT_ID_KEY) ?: 0L
        internal val automaticPageChanges by lazy { documentRepository.observeAutomaticPageChanges(projectId) }
        private val selectedBookmarkId = MutableStateFlow<Long?>(null)
        private val operationState = MutableStateFlow(PatternBookmarkOperationState())
        private val observedBookmarks =
            bookmarkRepository
                .observeActiveBookmarks(projectId)
                .map<ActivePatternBookmarks, ActivePatternBookmarks?> { it }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000),
                    initialValue = null,
                )
        val uiState: StateFlow<PatternBookmarkUiState> =
            combine(observedBookmarks, selectedBookmarkId, operationState) { observed, selectedId, operation ->
                val currentOperation = operation.takeIf { it.documentKey == observed?.documentKey }
                if (observed == null) {
                    return@combine PatternBookmarkUiState(
                        selectedBookmarkId = selectedId,
                        isLoading = true,
                        isMutating = currentOperation?.isMutating == true,
                        error = currentOperation?.error,
                    )
                }
                PatternBookmarkUiState(
                    documentKey = observed.documentKey,
                    bookmarks = observed.bookmarks,
                    selectedBookmarkId = selectedId?.takeIf { id -> observed.bookmarks.any { it.id == id } },
                    isLoading = false,
                    isMutating = currentOperation?.isMutating == true,
                    error = currentOperation?.error,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = PatternBookmarkUiState(),
            )

        private val documents = MutableStateFlow<List<ProjectDocument>?>(null)
        private val selectedDocumentId =
            MutableStateFlow(savedStateHandle.get<Long>(SELECTED_DOCUMENT_ID_KEY))
        private val documentAvailability = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
        private val documentOperationState = MutableStateFlow(ProjectDocumentOperationState())
        val documentUiState: StateFlow<ProjectDocumentUiState> =
            combine(
                documents,
                selectedDocumentId,
                documentAvailability,
                documentOperationState,
            ) { currentDocuments, selectedId, availability, operation ->
                ProjectDocumentUiState(
                    documents = currentDocuments.orEmpty(),
                    selectedDocumentId = selectedId,
                    availability = availability,
                    isLoading = currentDocuments == null,
                    isMutating = operation.isMutating,
                    error = operation.error,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = ProjectDocumentUiState(),
            )

        private val eventChannel = Channel<PatternViewerEvent>(Channel.BUFFERED)
        val events =
            eventChannel.receiveAsFlow().filter { event ->
                when (event) {
                    is PatternViewerEvent.BookmarkJumped -> {
                        event.documentSelectionVersion == bookmarkDocumentSelectionVersion &&
                            documents.value?.any {
                                it.id == selectedDocumentId.value && it.documentKey == event.bookmark.documentKey
                            } == true
                    }
                }
            }
        private var nextRequestId = 1L
        private var bookmarkDocumentSelectionVersion = 0L
        internal val currentDocumentSelection: PatternDocumentSelection
            get() {
                val id = selectedDocumentId.value?.takeIf { id -> documents.value?.any { it.id == id } == true }
                return PatternDocumentSelection(id, bookmarkDocumentSelectionVersion)
            }

        private var initialDocumentSelectionApplied = false
        private var pendingInitialDocumentId: Long? = null
        private val documentMutationMutex = Mutex()
        private var selectionRequest = 0L
        private var pendingAddSelection: (() -> Boolean)? = null

        fun beginDocumentAdd(visit: Long = documentSheetVisit) {
            val request = selectionRequest
            pendingAddSelection = { documentSheetVisit == visit && selectionRequest == request }
        }

        init {
            viewModelScope.launch {
                documentRepository.observeDocuments(projectId).collect { observed ->
                    val previousIds = documents.value?.mapTo(mutableSetOf(), ProjectDocument::id)
                    documents.value = observed
                    documentAvailability.value =
                        observed.associate { document ->
                            document.id to
                                try {
                                    documentRepository.isAvailable(document)
                                } catch (cancellation: CancellationException) {
                                    throw cancellation
                                } catch (_: Exception) {
                                    false
                                }
                        }
                    val addedDocument =
                        previousIds
                            ?.let { ids -> observed.lastOrNull { it.id !in ids } }
                    val canSelectAdded = pendingAddSelection
                    if (addedDocument != null) pendingAddSelection = null
                    if (addedDocument != null && documentAvailability.value[addedDocument.id] == true &&
                        canSelectAdded?.invoke() != false
                    ) {
                        selectDocument(
                            addedDocument.id,
                            selectingAutomatically = true,
                            stillCurrent = canSelectAdded,
                        ) {}
                    } else {
                        reconcileDocumentSelection(observed)
                    }
                }
            }
        }

        val documentSheetVisit: Long
            get() = savedStateHandle[DOCUMENT_SHEET_VISIT_KEY] ?: 0L

        fun startDocumentSheetVisit() {
            savedStateHandle[DOCUMENT_SHEET_VISIT_KEY] = documentSheetVisit + 1L
        }

        fun retryDocumentSelection() {
            val selection = currentDocumentSelection
            val id = selection.documentId
            if (id == null || documentAvailability.value[id] != false) {
                documents.value?.let(::reconcileDocumentSelection)
                return
            }
            runDocumentMutation(
                mutation = { documentRepository.select(projectId, id) },
                shouldPublishResult = { currentDocumentSelection == selection },
                onSuccess = {
                    documentAvailability.update { it + (id to true) }
                    initialDocumentSelectionApplied = true
                },
            )
        }

        fun selectDocument(
            documentId: Long,
            onComplete: () -> Unit = {},
        ) = selectDocument(documentId, selectingAutomatically = false, onComplete = onComplete)

        private fun selectDocument(
            documentId: Long,
            selectingAutomatically: Boolean,
            stillCurrent: (() -> Boolean)? = null,
            onComplete: () -> Unit,
        ) {
            val document =
                documents.value?.firstOrNull { it.id == documentId }
                    ?: return documentOperationState.setDocumentError(ProjectDocumentError.STALE_ACTION)
            if (documentAvailability.value[documentId] != true) {
                return documentOperationState.setDocumentError(ProjectDocumentError.UNAVAILABLE)
            }
            if (!selectingAutomatically) selectionRequest++
            runDocumentMutation(
                mutation = { documentRepository.select(projectId, document.id) },
                canStart = { stillCurrent?.invoke() != false },
                shouldPublishResult = { stillCurrent?.invoke() != false },
                onUnavailable = {
                    documentAvailability.update { it + (document.id to false) }
                    if (selectingAutomatically) {
                        documents.value?.let(::reconcileDocumentSelection)
                    } else {
                        documentOperationState.setDocumentError(ProjectDocumentError.UNAVAILABLE)
                    }
                },
                onSuccess = { _ ->
                    initialDocumentSelectionApplied = true
                    updateSelectedDocument(document.id)
                },
                onComplete = onComplete,
            )
        }

        fun addSavedPattern(
            savedPatternId: Long,
            shouldPublishResult: () -> Boolean = { true },
            onComplete: (Boolean) -> Unit = {},
        ) {
            beginDocumentAdd()
            val selection = pendingAddSelection
            var succeeded = false
            runDocumentMutation(
                mutation = {
                    documentRepository.addSavedPattern(projectId, savedPatternId).also { result ->
                        if (result !is ProjectDocumentMutationResult.Added && pendingAddSelection === selection) {
                            pendingAddSelection = null
                        }
                    }
                },
                shouldPublishResult = shouldPublishResult,
                onSuccess = { succeeded = true },
                onComplete = { onComplete(succeeded) },
            )
        }

        fun handleDocumentAddResult(result: ProjectDocumentMutationResult) {
            if (result !is ProjectDocumentMutationResult.Added) {
                pendingAddSelection = null
                documentOperationState.setDocumentError(
                    result.toProjectDocumentError() ?: ProjectDocumentError.STALE_ACTION,
                )
            }
        }

        fun renameDocument(
            documentId: Long,
            label: String,
        ) {
            runDocumentMutation(mutation = { documentRepository.rename(projectId, documentId, label) })
        }

        fun moveDocumentEarlier(documentId: Long) {
            runDocumentMutation(mutation = { documentRepository.moveEarlier(projectId, documentId) })
        }

        fun moveDocumentLater(documentId: Long) {
            runDocumentMutation(mutation = { documentRepository.moveLater(projectId, documentId) })
        }

        fun setPrimaryDocument(documentId: Long) {
            runDocumentMutation(mutation = { documentRepository.setPrimary(projectId, documentId) })
        }

        fun removeDocument(documentId: Long) {
            runDocumentMutation(mutation = { documentRepository.remove(projectId, documentId) })
        }

        fun clearDocumentError() {
            documentOperationState.setDocumentError(null)
        }

        fun selectNearestBookmark(
            pageIndex: Int,
            yFraction: Float,
        ) {
            selectedBookmarkId.value =
                bookmarkIndexAtOrAfter(uiState.value.bookmarks, pageIndex, yFraction)
                    ?.let(uiState.value.bookmarks::get)
                    ?.id
        }

        fun addBookmark(
            name: String,
            pageIndex: Int,
            yFraction: Float,
            expectedDocumentKey: String? = uiState.value.documentKey,
            onSaved: () -> Unit = {},
        ) {
            if (operationState.value.isMutating) return
            val documentKey =
                expectedDocumentKey?.takeIf { it == uiState.value.documentKey }
                    ?: return setError(PatternBookmarkError.STALE_DOCUMENT)
            runMutation(
                mutation = { bookmarkRepository.add(projectId, documentKey, name, pageIndex, yFraction) },
                onSuccess = { result ->
                    selectedBookmarkId.value = result.bookmark.id
                    analytics.track(UsageEvent.BOOKMARK_CREATED)
                    onSaved()
                },
                failureError = PatternBookmarkError.SAVE_FAILURE,
            )
        }

        fun renameBookmark(
            bookmarkId: Long,
            name: String,
            onSaved: () -> Unit = {},
        ) {
            val documentKey = uiState.value.documentKey ?: return setError(PatternBookmarkError.STALE_DOCUMENT)
            runMutation(
                mutation = { bookmarkRepository.rename(projectId, documentKey, bookmarkId, name) },
                onSuccess = { result ->
                    selectedBookmarkId.value = result.bookmark.id
                    onSaved()
                },
                failureError = PatternBookmarkError.RENAME_FAILURE,
            )
        }

        fun deleteBookmark(bookmarkId: Long) {
            val documentKey = uiState.value.documentKey ?: return setError(PatternBookmarkError.STALE_DOCUMENT)
            runMutation(
                mutation = { bookmarkRepository.delete(projectId, documentKey, bookmarkId) },
                onSuccess = { selectedBookmarkId.value = null },
                failureError = PatternBookmarkError.DELETE_FAILURE,
            )
        }

        fun jumpToBookmark(bookmarkId: Long) {
            val documentKey = uiState.value.documentKey ?: return setError(PatternBookmarkError.STALE_DOCUMENT)
            val documentSelectionVersion = bookmarkDocumentSelectionVersion
            runMutation(
                mutation = { bookmarkRepository.jumpTo(projectId, documentKey, bookmarkId) },
                onSuccess = { result ->
                    selectedBookmarkId.value = result.bookmark.id
                    analytics.track(UsageEvent.BOOKMARK_OPENED)
                    eventChannel.send(
                        PatternViewerEvent.BookmarkJumped(
                            requestId = nextRequestId++,
                            bookmark = result.bookmark,
                            documentSelectionVersion = documentSelectionVersion,
                            pausedFollowing = result.pausedFollowing,
                        ),
                    )
                },
                failureError = PatternBookmarkError.JUMP_FAILURE,
            )
        }

        fun clearError() {
            operationState.update { it.copy(error = null) }
        }

        private fun runMutation(
            mutation: suspend () -> PatternBookmarkMutationResult,
            onSuccess: suspend (PatternBookmarkMutationResult.Success) -> Unit,
            failureError: PatternBookmarkError,
        ) {
            if (operationState.value.isMutating) return
            val documentKey = uiState.value.documentKey
            val documentSelectionVersion = bookmarkDocumentSelectionVersion

            fun isCurrentDocument(): Boolean =
                documentSelectionVersion == bookmarkDocumentSelectionVersion &&
                    documentKey == observedBookmarks.value?.documentKey

            operationState.value = PatternBookmarkOperationState(documentKey = documentKey, isMutating = true)
            viewModelScope.launch {
                try {
                    val result = mutation()
                    if (!isCurrentDocument()) return@launch
                    when (result) {
                        is PatternBookmarkMutationResult.Success -> onSuccess(result)
                        PatternBookmarkMutationResult.EmptyName -> setError(PatternBookmarkError.EMPTY_NAME)
                        PatternBookmarkMutationResult.NameTooLong -> setError(PatternBookmarkError.NAME_TOO_LONG)
                        PatternBookmarkMutationResult.InvalidLocation -> setError(PatternBookmarkError.INVALID_LOCATION)
                        PatternBookmarkMutationResult.StaleDocument -> setError(PatternBookmarkError.STALE_DOCUMENT)
                        PatternBookmarkMutationResult.NotFound -> setError(PatternBookmarkError.NOT_FOUND)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    if (isCurrentDocument()) setError(failureError)
                } finally {
                    if (documentSelectionVersion == bookmarkDocumentSelectionVersion) {
                        operationState.update { it.copy(isMutating = false) }
                    }
                }
            }
        }

        private fun setError(error: PatternBookmarkError) {
            operationState.update { it.copy(documentKey = uiState.value.documentKey, error = error) }
        }

        private fun updateSelectedDocument(documentId: Long?) {
            if (selectedDocumentId.value != documentId) {
                bookmarkDocumentSelectionVersion++
                selectedBookmarkId.value = null
                operationState.value = PatternBookmarkOperationState()
            }
            selectedDocumentId.value = documentId
            if (documentId == null) {
                savedStateHandle.remove<Long>(SELECTED_DOCUMENT_ID_KEY)
            } else {
                savedStateHandle[SELECTED_DOCUMENT_ID_KEY] = documentId
            }
        }

        private fun reconcileDocumentSelection(observed: List<ProjectDocument>) {
            if (observed.isEmpty()) {
                updateSelectedDocument(null)
                initialDocumentSelectionApplied = true
                return
            }
            val restored = selectedDocumentId.value?.let { id -> observed.firstOrNull { it.id == id } }
            val primary = observed.firstOrNull(ProjectDocument::isPrimary)
            val ordered = observed.sortedWith(compareBy(ProjectDocument::sortOrder, ProjectDocument::id))
            val fallback =
                sequenceOf(restored, primary)
                    .filterNotNull()
                    .plus(ordered)
                    .distinctBy(ProjectDocument::id)
                    .firstOrNull { documentAvailability.value[it.id] == true }
                    ?: restored
                    ?: primary
                    ?: ordered.first()
            if (!initialDocumentSelectionApplied || restored?.id != fallback.id) {
                if (documentAvailability.value[fallback.id] == true) {
                    if (pendingInitialDocumentId == fallback.id) return
                    pendingInitialDocumentId = fallback.id
                    selectDocument(fallback.id, selectingAutomatically = true) {
                        if (pendingInitialDocumentId == fallback.id) pendingInitialDocumentId = null
                    }
                } else {
                    initialDocumentSelectionApplied = true
                    updateSelectedDocument(fallback.id)
                    documentOperationState.setDocumentError(ProjectDocumentError.UNAVAILABLE)
                }
            }
        }

        private fun runDocumentMutation(
            mutation: suspend () -> ProjectDocumentMutationResult,
            canStart: () -> Boolean = { true },
            onUnavailable: () -> Unit = { documentOperationState.setDocumentError(ProjectDocumentError.UNAVAILABLE) },
            shouldPublishResult: () -> Boolean = { true },
            onSuccess: (ProjectDocumentMutationResult) -> Unit = {},
            onComplete: () -> Unit = {},
        ) {
            viewModelScope.launch {
                documentOperationState.update {
                    it.copy(
                        pendingMutations = it.pendingMutations + 1,
                        error = if (shouldPublishResult()) null else it.error,
                    )
                }
                try {
                    documentMutationMutex.withLock {
                        if (!canStart()) return@withLock
                        val result = mutation()
                        if (!shouldPublishResult()) return@withLock
                        documentOperationState.publishMutationResult(result, onSuccess, onUnavailable)
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    if (shouldPublishResult()) {
                        documentOperationState.setDocumentError(ProjectDocumentError.MUTATION_FAILURE)
                    }
                } finally {
                    documentOperationState.update { it.copy(pendingMutations = it.pendingMutations - 1) }
                    onComplete()
                }
            }
        }

        private companion object {
            const val PROJECT_ID_KEY = "projectId"
            const val SELECTED_DOCUMENT_ID_KEY = "selectedProjectDocumentId"
            const val DOCUMENT_SHEET_VISIT_KEY = "projectDocumentSheetVisit"
        }
    }

internal fun PatternViewerViewModel.jumpToPreviousBookmark() {
    val state = uiState.value
    adjacentBookmarkId(state.bookmarks, state.selectedBookmarkId, offset = -1)?.let(::jumpToBookmark)
}

internal fun PatternViewerViewModel.jumpToNextBookmark() {
    val state = uiState.value
    adjacentBookmarkId(state.bookmarks, state.selectedBookmarkId, offset = 1)?.let(::jumpToBookmark)
}

private fun MutableStateFlow<ProjectDocumentOperationState>.publishMutationResult(
    result: ProjectDocumentMutationResult,
    onSuccess: (ProjectDocumentMutationResult) -> Unit,
    onUnavailable: () -> Unit,
) {
    when (val error = result.toProjectDocumentError()) {
        null -> onSuccess(result)
        ProjectDocumentError.UNAVAILABLE -> onUnavailable()
        else -> setDocumentError(error)
    }
}

private fun MutableStateFlow<ProjectDocumentOperationState>.setDocumentError(error: ProjectDocumentError?) {
    update { it.copy(error = error) }
}

internal fun ProjectDocumentMutationResult.toProjectDocumentError(): ProjectDocumentError? =
    when (this) {
        is ProjectDocumentMutationResult.Added,
        ProjectDocumentMutationResult.PrimaryChanged,
        ProjectDocumentMutationResult.Reordered,
        ProjectDocumentMutationResult.Renamed,
        ProjectDocumentMutationResult.Selected,
        is ProjectDocumentMutationResult.Removed,
        ProjectDocumentMutationResult.ViewerStateUpdated,
        -> null

        ProjectDocumentMutationResult.InvalidLabel -> ProjectDocumentError.INVALID_LABEL

        ProjectDocumentMutationResult.AlreadyAttached,
        ProjectDocumentMutationResult.DuplicateUri,
        ProjectDocumentMutationResult.DuplicateDocumentKey,
        -> ProjectDocumentError.DUPLICATE

        ProjectDocumentMutationResult.PdfUnavailable -> ProjectDocumentError.UNAVAILABLE

        ProjectDocumentMutationResult.MissingDocument,
        ProjectDocumentMutationResult.MissingProject,
        ProjectDocumentMutationResult.MissingSavedPattern,
        ProjectDocumentMutationResult.MetadataOnlyPattern,
        ProjectDocumentMutationResult.StaleAction,
        -> ProjectDocumentError.STALE_ACTION

        ProjectDocumentMutationResult.PersistenceFailure -> ProjectDocumentError.MUTATION_FAILURE
    }

internal fun bookmarkIndexAtOrAfter(
    bookmarks: List<PatternBookmark>,
    pageIndex: Int,
    yFraction: Float,
): Int? {
    if (bookmarks.isEmpty()) return null
    val index =
        bookmarks.indexOfFirst {
            it.pageIndex > pageIndex ||
                (it.pageIndex == pageIndex && it.yFraction >= yFraction)
        }
    return if (index >= 0) index else bookmarks.lastIndex
}

internal fun adjacentBookmarkId(
    bookmarks: List<PatternBookmark>,
    selectedBookmarkId: Long?,
    offset: Int,
): Long? {
    val selectedIndex = bookmarks.indexOfFirst { it.id == selectedBookmarkId }
    if (selectedIndex < 0) return null
    return bookmarks.getOrNull(selectedIndex + offset)?.id
}
