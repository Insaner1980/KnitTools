package com.finnvek.knittools.ui.screens.project

import androidx.lifecycle.SavedStateHandle
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.domain.calculator.ProjectStartValues
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.OnboardingStateRepository
import com.finnvek.knittools.repository.ProjectCreationOptions
import com.finnvek.knittools.repository.ProjectCreationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.Serializable
import java.util.UUID

internal data class PendingProjectCreation(
    val name: String,
    val craftType: CraftType,
    val mainCounterLabelType: MainCounterLabelType,
    val mainCounterCustomLabel: String?,
    val targetFolderId: Long?,
    val initialCount: Int = 0,
    val targetRows: Int? = null,
    val payloadVersion: Int = 3,
    val attemptId: String = UUID.randomUUID().toString(),
) : Serializable {
    private companion object {
        const val serialVersionUID = 1L
    }
}

internal class ProjectCreationActions(
    private val repository: CounterRepository,
    private val proManager: ProManager,
    private val savedStateHandle: SavedStateHandle,
    private val scope: CoroutineScope,
    private val preferencesManager: PreferencesManager,
    private val onboardingStateRepository: OnboardingStateRepository,
    private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    private val onFailure: (Throwable) -> Unit,
    private val onCreated: suspend (Long) -> Unit,
) {
    private val isPro: Boolean get() = proManager.hasFeature(ProFeature.UNLIMITED_PROJECTS)
    private val _projectCreationError = MutableStateFlow<ProjectCreationResult?>(null)
    val projectCreationError = _projectCreationError.asStateFlow()
    private val _projectCreationPromptCount = MutableStateFlow<Int?>(null)
    val projectCreationPromptCount = _projectCreationPromptCount.asStateFlow()
    val projectCreationPrompts = projectCreationPromptCount.filterNotNull()

    private val showCreateProjectDialogChannel = Channel<Unit>(Channel.BUFFERED)
    val showCreateProjectDialog = showCreateProjectDialogChannel.receiveAsFlow()

    private var pendingProjectCreation: PendingProjectCreation?
        get() {
            val restored = savedStateHandle.get<PendingProjectCreation>(PENDING_PROJECT_CREATION_KEY) ?: return null
            // Older submissions have no durable attempt ID and cannot be safely replayed.
            if (restored.payloadVersion != 3) {
                savedStateHandle.remove<PendingProjectCreation>(PENDING_PROJECT_CREATION_KEY)
                return null
            }
            return restored
        }
        set(value) {
            savedStateHandle[PENDING_PROJECT_CREATION_KEY] = value
        }
    private var projectCreationInFlight = false
    private var pendingCreationOpening: Boolean
        get() = savedStateHandle["pending_creation_opening"] ?: false
        set(value) {
            savedStateHandle["pending_creation_opening"] = value
        }
    private var creationContinuationJob: Job? = null
    private var creationReconciliationRequested = false

    init {
        scope.launch { repository.getActiveProjects().collect { reconcilePendingCreation() } }
        scope.launch { proManager.proState.collect { reconcilePendingCreation() } }
    }

    fun requestProjectCreation() {
        analytics.track(UsageEvent.PROJECT_CREATION_STARTED)
        _projectCreationError.value = null
        pendingCreationOpening = true
        reconcilePendingCreation()
    }

    fun dismissPendingProjectCreation() {
        pendingCreationOpening = false
        pendingProjectCreation = null
        _projectCreationPromptCount.value = null
        creationReconciliationRequested = false
        creationContinuationJob?.cancel()
    }

    fun clearProjectCreationError() {
        _projectCreationError.value = null
    }

    private fun reconcilePendingCreation() {
        if (creationContinuationJob?.isActive == true || projectCreationInFlight) {
            creationReconciliationRequested = true
            return
        }
        if (!pendingCreationOpening && pendingProjectCreation == null) return
        creationContinuationJob =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    runCatching {
                        reconcileCreationLimit()
                    }.onFailure { failure ->
                        if (failure is CancellationException) throw failure
                        onFailure(failure)
                    }
                } finally {
                    if (creationContinuationJob === coroutineContext[Job]) {
                        creationContinuationJob = null
                        val reconsider = creationReconciliationRequested
                        creationReconciliationRequested = false
                        if (reconsider) reconcilePendingCreation()
                    }
                }
            }
        creationContinuationJob?.start()
    }

    private suspend fun reconcileCreationLimit() {
        val request = pendingProjectCreation
        if (!pendingCreationOpening && request == null) return
        val alreadyCreated = request?.let { repository.findProjectCreationResult(it.attemptId) } != null
        if (pendingProjectCreation != request || (request == null && !pendingCreationOpening)) return
        if (!alreadyCreated && !isPro) {
            val count = repository.getActiveProjectCount()
            if (pendingProjectCreation != request || (request == null && !pendingCreationOpening)) return
            if (count >= 1 && !isPro) {
                _projectCreationPromptCount.value = count
                return
            }
        }
        resumePendingProjectCreation(reconsiderLimit = false)
    }

    fun create(request: PendingProjectCreation) {
        if (projectCreationInFlight) return
        pendingProjectCreation = request
        scope.launch { createProjectInternal(request) }
    }

    fun retryPendingProjectCreation() {
        resumePendingProjectCreation(reconsiderLimit = true)
    }

    private fun resumePendingProjectCreation(reconsiderLimit: Boolean) {
        if (pendingCreationOpening) {
            pendingCreationOpening = false
            _projectCreationPromptCount.value = null
            scope.launch { showCreateProjectDialogChannel.send(Unit) }
            return
        }
        val request = pendingProjectCreation ?: return
        scope.launch { createProjectInternal(request, reconsiderLimit) }
    }

    private suspend fun createProjectInternal(
        request: PendingProjectCreation,
        reconsiderLimit: Boolean = true,
    ) {
        if (projectCreationInFlight || pendingProjectCreation != request) return
        projectCreationInFlight = true
        analytics.track(UsageEvent.PROJECT_CREATION_SUBMITTED)
        var limited = false
        try {
            runCatching {
                _projectCreationError.value = null
                val result =
                    repository.createProject(
                        name = request.name,
                        craftType = request.craftType,
                        mainCounterLabelType = request.mainCounterLabelType,
                        mainCounterCustomLabel = request.mainCounterCustomLabel,
                        canCreateAdditionalProjects = isPro,
                        targetFolderId = request.targetFolderId,
                        options =
                            ProjectCreationOptions(
                                startValues = ProjectStartValues(request.initialCount, request.targetRows),
                                attemptId = request.attemptId,
                            ),
                    )
                if (result !is ProjectCreationResult.Created && pendingProjectCreation != request) return
                limited = handleCreationResult(request, result)
            }.onFailure { failure ->
                if (failure is CancellationException) throw failure
                if (pendingProjectCreation == request) {
                    analytics.track(UsageEvent.PROJECT_CREATION_FAILED)
                    onFailure(failure)
                }
            }
        } finally {
            projectCreationInFlight = false
            val reconsider = creationReconciliationRequested
            creationReconciliationRequested = false
            val shouldReconsiderLimit = limited && (reconsiderLimit || reconsider)
            if (pendingCreationOpening || (shouldReconsiderLimit && pendingProjectCreation == request)) {
                reconcilePendingCreation()
            }
        }
    }

    private suspend fun handleCreationResult(
        request: PendingProjectCreation,
        result: ProjectCreationResult,
    ): Boolean {
        when (result) {
            is ProjectCreationResult.Created -> {
                if (!result.alreadyExisted) analytics.track(UsageEvent.PROJECT_CREATED)
                persistCreationPreferences(request, result.projectId, result.wasFirstProject)
                if (pendingProjectCreation == request) {
                    _projectCreationPromptCount.value = null
                    onCreated(result.projectId)
                    if (pendingProjectCreation == request) pendingProjectCreation = null
                }
            }

            ProjectCreationResult.LimitReached -> {
                val activeCount = repository.getActiveProjectCount()
                if (pendingProjectCreation == request) _projectCreationPromptCount.value = activeCount
                return true
            }

            ProjectCreationResult.InvalidProject -> {
                analytics.track(UsageEvent.PROJECT_CREATION_FAILED)
                pendingProjectCreation = null
            }

            ProjectCreationResult.FolderMissing -> {
                analytics.track(UsageEvent.PROJECT_CREATION_FAILED)
                pendingProjectCreation = null
                _projectCreationError.value = result
            }
        }
        return false
    }

    private suspend fun persistCreationPreferences(
        request: PendingProjectCreation,
        projectId: Long,
        wasFirstProject: Boolean,
    ) {
        try {
            preferencesManager.setLastProjectCraftType(request.craftType)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Projekti on jo tallennettu: oletusvalinnan virhe ei saa tarjota uutta luontiyritystä.
        }
        if (wasFirstProject) {
            try {
                onboardingStateRepository.setStarterProject(projectId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Opastuksen tallennus ei muuta onnistunutta projektin luontia epäonnistumiseksi.
            }
        }
    }

    private companion object {
        const val PENDING_PROJECT_CREATION_KEY = "pending_project_creation"
    }
}
