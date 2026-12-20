package com.finnvek.knittools.ui.screens.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.repository.ProjectFolderRepository
import com.finnvek.knittools.repository.isSuccess
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProjectFolderMoveViewModel
    @Inject
    constructor(
        private val repository: ProjectFolderRepository,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        private val _state = MutableStateFlow(ProjectFoldersState())
        val state = _state.asStateFlow()
        private val movedEventChannel = Channel<Long>(Channel.BUFFERED)
        val movedEvents = movedEventChannel.receiveAsFlow()
        private var projectId: Long? = null
        private var observation: Job? = null
        private var sheetGeneration = 0L
        private var failedMove: Pair<Long, Long?>? = null

        fun prepareProject(id: Long) {
            if (projectId != id) {
                failedMove = null
                projectId = id
                _state.value = ProjectFoldersState(isMutating = _state.value.isMutating)
            }
            retryLoading()
        }

        fun retryLoading() {
            observation?.cancel()
            observation =
                viewModelScope.launch {
                    repository
                        .observeOrganization(
                            onReadFailure = { _state.update { it.copy(readFailed = true) } },
                        ).collect { snapshot ->
                            _state.update { it.copy(snapshot = snapshot, isLoading = false, readFailed = false) }
                        }
                }
        }

        fun clearMoveFailure() {
            failedMove = null
            _state.update { it.copy(mutationError = null) }
        }

        fun stopObserving() {
            sheetGeneration++
            observation?.cancel()
            while (movedEventChannel.tryReceive().isSuccess) {
                // A dismissed sheet no longer owns these completions.
            }
        }

        fun retry() {
            if (_state.value.readFailed) {
                retryLoading()
                return
            }
            val failed = failedMove
            if (failed != null && failed.first == projectId) {
                moveTo(failed.second)
            } else {
                retryLoading()
            }
        }

        fun moveTo(folderId: Long?) {
            val id = projectId ?: return
            val generation = sheetGeneration
            if (_state.value.isMutating) return
            failedMove = null
            _state.update { it.copy(isMutating = true, mutationError = null) }
            viewModelScope.launch {
                try {
                    val result = repository.moveProjects(setOf(id), folderId)
                    if (result.isSuccess) {
                        analytics.track(UsageEvent.PROJECTS_MOVED)
                        if (generation == sheetGeneration) movedEventChannel.send(id)
                    } else if (generation == sheetGeneration && projectId == id) {
                        failedMove = id to folderId
                        _state.update { it.copy(mutationError = result) }
                    }
                } finally {
                    _state.update { it.copy(isMutating = false) }
                }
            }
        }
    }
