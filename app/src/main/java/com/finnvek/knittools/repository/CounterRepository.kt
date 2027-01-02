package com.finnvek.knittools.repository

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.annotation.VisibleForTesting
import com.finnvek.knittools.data.backup.BackupLimits
import com.finnvek.knittools.data.local.ActiveSessionEntity
import com.finnvek.knittools.data.local.CounterHistoryEntity
import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.CounterSessionUndo
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.LinkedCounterDeltas
import com.finnvek.knittools.data.local.MAX_COMPLETED_SESSIONS
import com.finnvek.knittools.data.local.ProjectCompletionEntity
import com.finnvek.knittools.data.local.ProjectCounterDao
import com.finnvek.knittools.data.local.ProjectCreationReceiptEntity
import com.finnvek.knittools.data.local.ProjectFolderAssignmentEntity
import com.finnvek.knittools.data.local.ProjectFolderDao
import com.finnvek.knittools.data.local.SessionDao
import com.finnvek.knittools.data.local.SessionEntity
import com.finnvek.knittools.data.local.SessionProjectActivity
import com.finnvek.knittools.data.local.encodeSessionUnit
import com.finnvek.knittools.data.local.toDomain
import com.finnvek.knittools.data.local.toEntity
import com.finnvek.knittools.data.storage.NotesDraftStorage
import com.finnvek.knittools.data.storage.PatternDocumentStorage
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.data.time.SessionTimeSource
import com.finnvek.knittools.data.time.UnavailableBootSessionTimeSource
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.calculator.CounterLogic
import com.finnvek.knittools.domain.calculator.CounterState
import com.finnvek.knittools.domain.calculator.CounterValueFormatter
import com.finnvek.knittools.domain.calculator.MAX_MAIN_COUNTER_STEP_SIZE
import com.finnvek.knittools.domain.calculator.MAX_PROJECT_START_COUNT
import com.finnvek.knittools.domain.calculator.MAX_TARGET_ROWS
import com.finnvek.knittools.domain.calculator.ProjectCounterLogic
import com.finnvek.knittools.domain.calculator.ProjectStartValues
import com.finnvek.knittools.domain.calculator.ReadingLineLocationResolution
import com.finnvek.knittools.domain.calculator.RepeatSectionLogic
import com.finnvek.knittools.domain.calculator.TargetInput
import com.finnvek.knittools.domain.calculator.evaluateActiveSessionTime
import com.finnvek.knittools.domain.calculator.parseMapping
import com.finnvek.knittools.domain.calculator.parseProjectStartCount
import com.finnvek.knittools.domain.calculator.parseTargetRows
import com.finnvek.knittools.domain.calculator.resolveReadingLineLocation
import com.finnvek.knittools.domain.calculator.saturatingAdd
import com.finnvek.knittools.domain.model.ActiveSessionRecoveryReason
import com.finnvek.knittools.domain.model.ActiveSessionTimeEvaluation
import com.finnvek.knittools.domain.model.ActiveSessionTimingAnchors
import com.finnvek.knittools.domain.model.ActiveWorkSession
import com.finnvek.knittools.domain.model.COUNT_CORRECTION_ACTION
import com.finnvek.knittools.domain.model.CountCorrectionSource
import com.finnvek.knittools.domain.model.CounterHistory
import com.finnvek.knittools.domain.model.CounterHistoryAction
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.KnitSession
import com.finnvek.knittools.domain.model.LinkedCounterReading
import com.finnvek.knittools.domain.model.MainCounterChange
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.OnboardingDraft
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.ProjectCompletion
import com.finnvek.knittools.domain.model.ProjectCompletionSnapshot
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.domain.model.ProjectSortOrder
import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.SessionTimeSnapshot
import com.finnvek.knittools.domain.model.advanceReadingLineForRowDelta
import com.finnvek.knittools.domain.model.isWebPatternCompatible
import com.finnvek.knittools.domain.model.mainSettings
import com.finnvek.knittools.domain.model.resolvedMainCounterLabelType
import com.finnvek.knittools.domain.model.sanitizeMainCounterCustomLabel
import com.finnvek.knittools.domain.model.sanitizeReadingGuideFraction
import com.finnvek.knittools.domain.model.sanitizeReadingLineYFraction
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.widget.CounterWidgetState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

internal class SessionHistoryLimitReachedException : IllegalStateException()

data class ProjectCreationOptions(
    val startValues: ProjectStartValues = ProjectStartValues(),
    val attemptId: String? = null,
)

internal class OnboardingCreateTransactionException(
    cause: Exception,
) : Exception(cause)

sealed interface ProjectCreationResult {
    data class Created(
        val projectId: Long,
        val wasFirstProject: Boolean = false,
        val alreadyExisted: Boolean = false,
    ) : ProjectCreationResult

    data object LimitReached : ProjectCreationResult

    data object InvalidProject : ProjectCreationResult

    data object FolderMissing : ProjectCreationResult
}

sealed interface ProjectReactivationResult {
    data object Reactivated : ProjectReactivationResult

    data object ProjectUnavailable : ProjectReactivationResult

    data object LimitReached : ProjectReactivationResult

    data object PersistenceFailure : ProjectReactivationResult
}

internal class CancelledNotesMerge(
    val previousNotes: String,
    val mergedNotes: String,
    cause: CancellationException,
) : CancellationException("Cancelled while saving merged notes") {
    init {
        initCause(cause)
    }
}

sealed interface ProjectNotesSaveResult {
    data class Saved(
        val project: CounterProject,
    ) : ProjectNotesSaveResult

    data object ProjectUnavailable : ProjectNotesSaveResult

    data object FeatureUnavailable : ProjectNotesSaveResult

    data object PersistenceFailure : ProjectNotesSaveResult
}

internal data class CountRecoverySnapshot(
    val project: CounterProject,
    val history: List<CounterHistory>,
    val photos: List<ProgressPhoto>,
    val correctionSource: CountCorrectionSource?,
    val undoCorrectionId: Long?,
)

@Singleton
@Suppress("LargeClass") // Pää- ja widget-laskurin atomiset invariantit kuuluvat samaan repository-rajaan.
class CounterRepository
    @Inject
    constructor(
        private val dao: CounterProjectDao,
        private val projectCounterDao: ProjectCounterDao,
        private val sessionDao: SessionDao,
        private val photoStorage: ProgressPhotoStorage,
        private val patternDocumentStorage: PatternDocumentStorage,
        @param:ApplicationContext private val context: Context,
        private val yarnCardRepository: YarnCardRepository,
        private val savedPatternRepository: SavedPatternRepository,
        private val projectDocumentRepository: ProjectDocumentRepository,
        private val projectFolderDao: ProjectFolderDao,
        private val transactionRunner: DatabaseTransactionRunner,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        private val sessionTimeSource: SessionTimeSource = UnavailableBootSessionTimeSource,
        private val proManager: ProManager? = null,
        private val fileReferenceCoordinator: PatternFileReferenceCoordinator = PatternFileReferenceCoordinator(),
        private val progressPhotoRepository: ProgressPhotoRepository? = null,
    ) {
        fun observeCounterHistory(projectId: Long): Flow<List<CounterHistory>> =
            dao
                .observeCounterHistory(projectId)
                .map { entries -> entries.map { it.toHistory() } }
                .retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        internal fun observeCountRecovery(projectId: Long): Flow<CountRecoverySnapshot?> {
            require(projectId > 0)
            val photoRepository = checkNotNull(progressPhotoRepository)
            return combine(
                dao.observeProject(projectId),
                dao.observeCounterHistory(projectId),
                projectCounterDao.getCountersForProject(projectId),
                photoRepository.observeComparisonPhotos(projectId),
            ) { _, _, _, _ ->
                // Observe all dependencies, then read them together so a write cannot split the preview.
                transactionRunner.run { countRecoverySnapshot(projectId) }
            }.retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)
        }

        private suspend fun countRecoverySnapshot(projectId: Long): CountRecoverySnapshot? {
            val project = dao.getProject(projectId)?.toDomain() ?: return null
            val entries = dao.observeCounterHistory(projectId).first()
            val latest = entries.maxByOrNull { it.id }
            val photos = checkNotNull(progressPhotoRepository).comparisonPhotosOnce(projectId)
            val photo = photos.firstOrNull()
            return CountRecoverySnapshot(
                project = project,
                history = entries.map { it.toHistory() },
                photos = photos,
                correctionSource = correctionSource(project, photo, latest),
                undoCorrectionId = photo?.let { latest?.takeIf { entry -> entry.canUndoCorrection(project, it) }?.id },
            )
        }

        private suspend fun correctionSource(
            project: CounterProject,
            photo: ProgressPhoto?,
            latest: CounterHistoryEntity?,
        ): CountCorrectionSource? {
            if (photo == null || project.isCompleted || project.count < 0) return null
            val linked =
                projectCounterDao.getCountersForProject(project.id).first().mapNotNull { counter ->
                    val type = ProjectCounterType.fromPersistedValue(counter.counterType)
                    if (counter.linkedToMainCounter && ProjectCounterLogic.canLinkToMainCounter(type)) {
                        LinkedCounterReading(counter.id, counter.name, counter.count)
                    } else {
                        null
                    }
                }
            return CountCorrectionSource(
                projectId = project.id,
                photoId = photo.id,
                photoUri = photo.photoUri,
                photoReading = photo.rowNumber,
                photoCreatedAt = photo.createdAt,
                count = project.count,
                latestHistoryId = latest?.id,
                labelType =
                    resolvedMainCounterLabelType(
                        project.craftType,
                        project.mainCounterLabelType,
                        project.mainCounterCustomLabel,
                    ),
                customLabel = project.mainCounterCustomLabel,
                stitchToReset = if (project.stitchTrackingEnabled) project.currentStitch else 0,
                linked = linked,
            )
        }

        private fun CounterHistoryEntity.toHistory(): CounterHistory =
            CounterHistory(id, CounterHistoryAction.fromPersistedValue(action), previousValue, newValue, timestamp)

        fun observeCanUndo(projectId: Long): Flow<Boolean> =
            dao
                .observeProject(projectId)
                .map { project ->
                    project != null &&
                        !project.isCompleted &&
                        dao.getLatestHistory(projectId)?.canUndoFromCounter(project) == true
                }.retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        fun observeCompletions(projectId: Long? = null): Flow<List<ProjectCompletion>> =
            dao
                .observeCompletions(projectId)
                .map { events -> events.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        fun getAllProjects(): Flow<List<CounterProject>> =
            dao
                .getAllProjects()
                .map { projects -> projects.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()

        fun getActiveProjects(): Flow<List<CounterProject>> = getActiveProjects(ProjectSortOrder.UPDATED)

        fun getActiveProjects(sortOrder: ProjectSortOrder): Flow<List<CounterProject>> =
            when (sortOrder) {
                ProjectSortOrder.NAME -> dao.getActiveProjectsByName()
                ProjectSortOrder.CREATED -> dao.getActiveProjectsByCreated()
                ProjectSortOrder.UPDATED -> dao.getActiveProjects()
            }.map { projects -> projects.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()

        fun getCompletedProjects(sortOrder: ProjectSortOrder): Flow<List<CounterProject>> =
            when (sortOrder) {
                ProjectSortOrder.NAME -> dao.getCompletedProjectsByName()
                ProjectSortOrder.CREATED -> dao.getCompletedProjectsByCreated()
                ProjectSortOrder.UPDATED -> dao.getCompletedProjects()
            }.map { projects -> projects.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()

        fun observeHasAnyProject(): Flow<Boolean> =
            dao.observeHasAnyProject().retryOnRepositoryReadFailure().flowOn(ioDispatcher)

        suspend fun hasAnyProject(): Boolean = dao.hasAnyProject()

        suspend fun getActiveProjectCount(): Int = dao.getActiveProjectCount()

        suspend fun getProject(id: Long): CounterProject? = dao.getProject(id)?.toDomain()

        suspend fun isPatternDocumentAttached(
            projectId: Long,
            localPdfUri: String,
        ): Boolean = projectDocumentRepository.getDocuments(projectId).any { it.localPdfUri == localPdfUri }

        internal suspend fun deleteUnreferencedPatternPdf(localPdfUri: String) =
            savedPatternRepository.deleteLocalPatternFileIfUnused(localPdfUri)

        fun observeProject(id: Long): Flow<CounterProject?> =
            dao
                .observeProject(id)
                .map { it?.toDomain() }
                .retryOnRepositoryReadFailure()

        suspend fun findOnboardingProject(draftId: String): Long? = dao.findOnboardingProjectId(draftId)

        @Suppress("TooGenericExceptionCaught") // The caller checks the receipt after any ambiguous transaction failure.
        suspend fun createOnboardingProject(
            draft: OnboardingDraft,
            canCreateAdditionalProjects: Boolean,
        ): ProjectCreationResult =
            withContext(ioDispatcher) {
                awaitAdditionalProjectAccess()
                fileReferenceCoordinator.withReferenceLock {
                    dao.findOnboardingProjectId(draft.id)?.let {
                        return@withReferenceLock ProjectCreationResult.Created(it)
                    }
                    val startValues =
                        onboardingStartValues(draft) ?: return@withReferenceLock ProjectCreationResult.InvalidProject
                    val pdfUri = draft.pdfUri
                    val pdfName = draft.pdfName.orEmpty()
                    if (pdfUri != null && projectDocumentRepository.preflightImportedPdf(pdfUri, pdfName) != null) {
                        return@withReferenceLock ProjectCreationResult.InvalidProject
                    }
                    try {
                        transactionRunner.run {
                            dao.findOnboardingProjectId(draft.id)?.let { return@run ProjectCreationResult.Created(it) }
                            val result =
                                insertProjectInCurrentTransaction(
                                    name = draft.name,
                                    craftType = draft.projectCraftType,
                                    mainCounterLabelType = draft.projectCraftType.defaultMainCounterLabelType(),
                                    mainCounterCustomLabel = null,
                                    canCreateAdditionalProjects = canCreateAdditionalProjects,
                                    targetFolderId = null,
                                    startValues = startValues,
                                )
                            if (result !is ProjectCreationResult.Created) return@run result
                            attachOnboardingPdfInCurrentTransaction(result.projectId, pdfUri, pdfName)
                            dao.insertOnboardingProject(
                                com.finnvek.knittools.data.local
                                    .OnboardingProjectEntity(draft.id, result.projectId),
                            )
                            result
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        throw OnboardingCreateTransactionException(failure)
                    }
                }
            }

        private suspend fun attachOnboardingPdfInCurrentTransaction(
            projectId: Long,
            pdfUri: String?,
            pdfName: String,
        ) {
            if (pdfUri == null) return
            val added = projectDocumentRepository.addImportedPdfInCurrentTransaction(projectId, pdfUri, pdfName)
            check(added is ProjectDocumentMutationResult.Added) { "Onboarding PDF attachment failed" }
            linkPrimaryDocumentPatternInTransaction(projectId, null, added)
        }

        private fun onboardingStartValues(draft: OnboardingDraft): ProjectStartValues? {
            if (draft.id.isBlank()) return null
            val count = parseProjectStartCount(draft.initialCount) ?: return null
            val target = parseTargetRows(draft.targetRows)
            if (target == TargetInput.Invalid) return null
            return ProjectStartValues(count, (target as? TargetInput.Valid)?.value)
        }

        suspend fun findProjectCreationResult(attemptId: String): ProjectCreationResult.Created? =
            dao.findProjectCreationReceipt(attemptId)?.let { receipt ->
                ProjectCreationResult.Created(receipt.projectId, receipt.wasFirstProject, alreadyExisted = true)
            }

        suspend fun createProject(
            name: String,
            craftType: CraftType = CraftType.KNITTING,
            mainCounterLabelType: MainCounterLabelType = craftType.defaultMainCounterLabelType(),
            mainCounterCustomLabel: String? = null,
            canCreateAdditionalProjects: Boolean,
            targetFolderId: Long? = null,
            options: ProjectCreationOptions = ProjectCreationOptions(),
        ): ProjectCreationResult {
            awaitAdditionalProjectAccess()
            return try {
                transactionRunner.run {
                    val attemptId = options.attemptId
                    if (attemptId != null) findProjectCreationResult(attemptId)?.let { return@run it }
                    val wasFirstProject = !dao.hasAnyProject()
                    val result =
                        insertProjectInCurrentTransaction(
                            name = name,
                            craftType = craftType,
                            mainCounterLabelType = mainCounterLabelType,
                            mainCounterCustomLabel = mainCounterCustomLabel,
                            canCreateAdditionalProjects = canCreateAdditionalProjects,
                            targetFolderId = targetFolderId,
                            startValues = options.startValues,
                        )
                    if (result is ProjectCreationResult.Created) {
                        if (attemptId != null) {
                            dao.insertProjectCreationReceipt(
                                ProjectCreationReceiptEntity(attemptId, result.projectId, wasFirstProject),
                            )
                        }
                        result.copy(
                            wasFirstProject = wasFirstProject,
                        )
                    } else {
                        result
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (constraint: SQLiteConstraintException) {
                if (targetFolderId != null && projectFolderDao.getById(targetFolderId) == null) {
                    ProjectCreationResult.FolderMissing
                } else {
                    throw constraint
                }
            }
        }

        /**
         * Uusi projekti ja tuotu PDF samassa transaktiossa: epäonnistunut liitos peruu myös projektin,
         * jottei tyhjä projekti jää viemään ilmaisversion ainoaa aktiivista paikkaa.
         */
        suspend fun createProjectWithImportedPdf(
            name: String,
            canCreateAdditionalProjects: Boolean,
            patternUri: String,
            patternName: String,
        ): ProjectCreationResult {
            awaitAdditionalProjectAccess()
            return fileReferenceCoordinator.withReferenceLock {
                if (projectDocumentRepository.preflightImportedPdf(patternUri, patternName) != null) {
                    return@withReferenceLock ProjectCreationResult.InvalidProject
                }
                transactionRunner.run {
                    // A restored save can retry the same staged file after the original transaction committed.
                    projectDocumentRepository.getFirstProjectIdByUri(patternUri)?.let { projectId ->
                        return@run ProjectCreationResult.Created(projectId, alreadyExisted = true)
                    }
                    val created =
                        insertProjectInCurrentTransaction(
                            name = name,
                            craftType = CraftType.KNITTING,
                            mainCounterLabelType = CraftType.KNITTING.defaultMainCounterLabelType(),
                            mainCounterCustomLabel = null,
                            canCreateAdditionalProjects = canCreateAdditionalProjects,
                            targetFolderId = null,
                        )
                    if (created !is ProjectCreationResult.Created) return@run created
                    val added =
                        projectDocumentRepository.addImportedPdfInCurrentTransaction(
                            created.projectId,
                            patternUri,
                            patternName,
                        )
                    // Poikkeus peruu koko transaktion, myös juuri luodun projektin.
                    check(added is ProjectDocumentMutationResult.Added) { "Imported PDF attachment failed: $added" }
                    linkPrimaryDocumentPatternInTransaction(created.projectId, currentLinkedPatternId = null, added)
                    created
                }
            }
        }

        private suspend fun insertProjectInCurrentTransaction(
            name: String,
            craftType: CraftType,
            mainCounterLabelType: MainCounterLabelType,
            mainCounterCustomLabel: String?,
            canCreateAdditionalProjects: Boolean,
            targetFolderId: Long?,
            startValues: ProjectStartValues = ProjectStartValues(),
        ): ProjectCreationResult {
            if (!canAddActiveProject(canCreateAdditionalProjects)) return ProjectCreationResult.LimitReached
            val (initialCount, targetRows) = startValues
            if (initialCount !in 0..MAX_PROJECT_START_COUNT ||
                (
                    targetRows != null &&
                        targetRows !in 1..MAX_TARGET_ROWS
                )
            ) {
                return ProjectCreationResult.InvalidProject
            }
            val projectName = uniqueProjectName(name) ?: return ProjectCreationResult.InvalidProject
            val labelType =
                validatedMainCounterLabelType(
                    craftType = craftType,
                    labelType = mainCounterLabelType,
                    customLabel = mainCounterCustomLabel,
                ) ?: return ProjectCreationResult.InvalidProject
            if (targetFolderId != null && projectFolderDao.getById(targetFolderId) == null) {
                return ProjectCreationResult.FolderMissing
            }
            val now = System.currentTimeMillis()
            val projectId =
                dao.insert(
                    CounterProject(
                        name = projectName,
                        craftType = craftType,
                        mainCounterLabelType = labelType,
                        mainCounterCustomLabel = sanitizeMainCounterCustomLabel(mainCounterCustomLabel),
                        count = initialCount,
                        targetRows = targetRows,
                        createdAt = now,
                        updatedAt = now,
                    ).toEntity(),
                )
            if (targetFolderId != null) {
                projectFolderDao.insertOrReplaceAssignment(
                    ProjectFolderAssignmentEntity(projectId = projectId, folderId = targetFolderId),
                )
            }
            return ProjectCreationResult.Created(projectId)
        }

        /** Ensisijainen tuotu PDF antaa projektille ohjeen tiedot, jos projektilla ei vielä ole niitä. */
        private suspend fun linkPrimaryDocumentPatternInTransaction(
            projectId: Long,
            currentLinkedPatternId: Long?,
            added: ProjectDocumentMutationResult.Added,
        ) {
            if (!added.document.isPrimary || currentLinkedPatternId != null) return
            dao.updatePatternInformation(
                id = projectId,
                linkedPatternId = added.document.savedPatternId,
                patternName = added.document.label,
                updatedAt = System.currentTimeMillis(),
            )
        }

        suspend fun updateProject(project: CounterProject) {
            transactionRunner.run {
                val current = dao.getProject(project.id) ?: return@run
                if (current.isCompleted != project.isCompleted) return@run
                val projectName = uniqueProjectName(project.name, excludedProjectId = project.id) ?: return@run
                val normalized =
                    normalizeProjectDetails(
                        project.copy(name = projectName, count = current.count, nextStep = current.nextStep),
                    ) ?: return@run
                dao.update(normalized.copy(updatedAt = System.currentTimeMillis()).toEntity())
            }
        }

        suspend fun saveNextStep(
            id: Long,
            expected: String?,
            instruction: String,
        ): Boolean {
            val nextStep = instruction.trim()
            if (nextStep.length !in 1..BackupLimits.MAX_FIELD_CHARACTERS) return false
            return dao.updateNextStep(id, expected, nextStep) == 1
        }

        suspend fun completeNextStep(
            id: Long,
            expected: String,
        ): Boolean = dao.updateNextStep(id, expected, null) == 1

        suspend fun updateProjectDetails(
            id: Long,
            name: String,
            craftType: CraftType,
            mainCounterLabelType: MainCounterLabelType,
            mainCounterCustomLabel: String?,
        ): CounterProject? =
            transactionRunner.run {
                val projectName = uniqueProjectName(name, excludedProjectId = id) ?: return@run null
                val labelType =
                    validatedMainCounterLabelType(
                        craftType = craftType,
                        labelType = mainCounterLabelType,
                        customLabel = mainCounterCustomLabel,
                    ) ?: return@run null
                val customLabel = sanitizeMainCounterCustomLabel(mainCounterCustomLabel)
                val updatedAt = System.currentTimeMillis()
                dao.updateProjectDetails(
                    id = id,
                    name = projectName,
                    craftType = craftType.persistedValue,
                    mainCounterLabelType = labelType.persistedValue,
                    mainCounterCustomLabel = customLabel.takeIf { labelType == MainCounterLabelType.CUSTOM },
                    updatedAt = updatedAt,
                )
                dao.getProject(id)?.toDomain()
            }

        private fun CounterSettings.hasValidValues(expected: CounterSettings): Boolean =
            count >= 0 &&
                (target == null || target in 1..MAX_TARGET_ROWS) &&
                (stepSize in 1..MAX_MAIN_COUNTER_STEP_SIZE || stepSize == expected.stepSize)

        suspend fun editMainCounter(
            id: Long,
            expected: CounterSettings,
            settings: CounterSettings,
        ): Boolean {
            val label = settings.unitType ?: return false
            if (!settings.hasValidValues(expected)) return false
            val custom =
                sanitizeMainCounterCustomLabel(settings.customUnit).takeIf {
                    label ==
                        MainCounterLabelType.CUSTOM
                }
            if (label == MainCounterLabelType.CUSTOM && custom == null) return false
            val saved =
                transactionRunner.run {
                    val stored = dao.getProject(id) ?: return@run false
                    val project = stored.toDomain()
                    if (stored.isCompleted || project.mainSettings() != expected) return@run false
                    val updated =
                        stored.copy(
                            mainCounterName = settings.name?.let(ProjectCounterLogic::normalizeName)?.ifBlank { null },
                            mainCounterLabelType = label.persistedValue,
                            mainCounterCustomLabel = custom,
                            stepSize = settings.stepSize,
                            targetRows = settings.target,
                            updatedAt = System.currentTimeMillis(),
                        )
                    dao.update(updated)
                    if (settings.count != project.count) {
                        val change =
                            if (settings.count >
                                project.count
                            ) {
                                MainCounterChange.Increment
                            } else {
                                MainCounterChange.Decrement
                            }
                        changeMainCounterInTransaction(id) {
                            applyHistoryTrackedMainCounterChange(
                                id,
                                updated.toDomain(),
                                CounterState(settings.count, settings.stepSize),
                                change.historyAction,
                            )
                        }
                    } else {
                        true
                    }
                }
            if (saved) refreshWidgetsAfterCommit()
            return saved
        }

        suspend fun applyMainCounterChange(
            id: Long,
            change: MainCounterChange,
            stepAtTap: Int? = null,
        ): Boolean =
            transactionRunner.run {
                val storedProject = dao.getProject(id) ?: return@run false
                if (storedProject.isCompleted) return@run false

                val project = storedProject.toDomain()
                val undoHistory =
                    if (change == MainCounterChange.Undo) {
                        dao.getLatestHistory(id)?.takeIf { it.canUndoFromCounter(storedProject) }
                    } else {
                        null
                    }
                changeMainCounterInTransaction(id, undoHistory) {
                    if (change == MainCounterChange.Undo) {
                        undoMainCounterChange(id, project, undoHistory)
                    } else {
                        val before = CounterState(project.count, stepAtTap ?: project.stepSize)
                        val after = change.applyTo(before).copy(stepSize = project.stepSize)
                        applyHistoryTrackedMainCounterChange(id, project, after, change.historyAction)
                    }
                }
            }

        internal suspend fun correctMainCounter(
            expected: CountCorrectionSource,
            target: Int,
        ): Boolean {
            if (expected.projectId <= 0 || target < 0 || target == expected.count) return false
            val photoRepository = checkNotNull(progressPhotoRepository)
            val changed =
                transactionRunner.run {
                    val id = expected.projectId
                    val project = dao.getProject(id)?.toDomain() ?: return@run false
                    val photo = photoRepository.comparisonPhotosOnce(id).firstOrNull() ?: return@run false
                    val source = correctionSource(project, photo, dao.getLatestHistory(id))
                    if (source != expected || !photoRepository.isDecodableComparisonPhoto(photo)) return@run false
                    changeMainCounterInTransaction(id, correction = true) {
                        applyHistoryTrackedMainCounterChange(
                            id,
                            project,
                            CounterState(target, project.stepSize),
                            COUNT_CORRECTION_ACTION,
                            photo.id,
                        )
                    }
                }
            if (changed) refreshWidgetsAfterCommit()
            return changed
        }

        internal suspend fun undoCountCorrection(
            projectId: Long,
            photoId: Long,
            historyId: Long,
            expectedCount: Int,
            confirmedStitches: Int = 0,
        ): Boolean {
            if (projectId <= 0 || photoId <= 0 || historyId <= 0) return false
            val changed =
                transactionRunner.run {
                    val project = dao.getProject(projectId)?.toDomain() ?: return@run false
                    val stitches = if (project.stitchTrackingEnabled) project.currentStitch else 0
                    if (stitches != confirmedStitches) return@run false
                    val photo = checkNotNull(progressPhotoRepository).comparisonPhotosOnce(projectId).firstOrNull()
                    if (photo?.id != photoId || project.count != expectedCount) return@run false
                    val history = dao.getLatestHistory(projectId) ?: return@run false
                    if (history.id != historyId || !history.canUndoCorrection(project, photo)) return@run false
                    changeMainCounterInTransaction(projectId, history) {
                        undoMainCounterChange(projectId, project, history)
                    }
                }
            if (changed) refreshWidgetsAfterCommit()
            return changed
        }

        private suspend fun refreshWidgetsAfterCommit() {
            try {
                withContext(NonCancellable) { CounterWidgetState.refreshAll(context) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A widget refresh cannot roll back a committed write.
            }
        }

        private suspend fun changeMainCounterInTransaction(
            id: Long,
            undoHistory: CounterHistoryEntity? = null,
            correction: Boolean = false,
            write: suspend () -> Boolean,
        ): Boolean {
            if (!write()) return false
            val updated = checkNotNull(dao.getProject(id))
            checkpointActiveSessionForRowChange(
                projectId = id,
                newRow = updated.count,
                undoneReset = undoHistory?.action == MainCounterChange.Reset.historyAction,
                undoHistory = undoHistory,
                restrictSessionToProject = correction || undoHistory?.action == COUNT_CORRECTION_ACTION,
            )
            return true
        }

        suspend fun applyWidgetCountChange(
            id: Long,
            increment: Boolean,
        ): Boolean =
            applyMainCounterChange(
                id = id,
                change = if (increment) MainCounterChange.Increment else MainCounterChange.Decrement,
            )

        suspend fun saveProjectNotes(
            id: Long,
            baseNotes: String,
            requestedNotes: String,
            creationAuthorized: Boolean = false,
        ): ProjectNotesSaveResult {
            var pendingMerge: Pair<String, String>? = null
            return try {
                val notesEntitled = prepareNotesAccess(id, requestedNotes, creationAuthorized)
                transactionRunner.run {
                    val current =
                        dao.getProject(id)?.toDomain()
                            ?: return@run ProjectNotesSaveResult.ProjectUnavailable
                    val canCreateNotes =
                        current.notesCreated ||
                            current.notes.isNotBlank() ||
                            creationAuthorized ||
                            (notesEntitled && proManager?.hasCurrentFeature(ProFeature.NOTES) != false)
                    if (!canCreateNotes && requestedNotes.isNotBlank()) {
                        return@run ProjectNotesSaveResult.FeatureUnavailable
                    }
                    val notesToSave =
                        mergeProjectNotes(
                            baseNotes = baseNotes,
                            requestedNotes = requestedNotes,
                            currentNotes = current.notes,
                        )
                    require(notesToSave.length <= BackupLimits.MAX_ROW_CHARACTERS) { "Notes exceed backup limit" }
                    val updatedAt = System.currentTimeMillis()
                    val hasNotes = notesToSave.isNotBlank()
                    if (notesToSave != requestedNotes && notesToSave != current.notes) {
                        pendingMerge = current.notes to notesToSave
                    }
                    dao.updateNotes(id, notesToSave, updatedAt, hasNotes)
                    ProjectNotesSaveResult.Saved(
                        current.copy(
                            notes = notesToSave,
                            notesCreated = current.notesCreated || hasNotes,
                            updatedAt = updatedAt,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                pendingMerge?.let { (previous, merged) -> throw CancelledNotesMerge(previous, merged, cancelled) }
                throw cancelled
            } catch (_: Exception) {
                ProjectNotesSaveResult.PersistenceFailure
            }
        }

        private suspend fun prepareNotesAccess(
            id: Long,
            requestedNotes: String,
            creationAuthorized: Boolean,
        ): Boolean =
            creationAuthorized ||
                requestedNotes.isBlank() ||
                dao.getProject(id)?.let { it.notesCreated || it.notes.isNotBlank() } != false ||
                hasEntitlementAfterInitialLoad(ProFeature.NOTES)

        suspend fun updateProjectSecondaryCount(
            id: Long,
            secondaryCount: Int,
        ): Boolean = writeSecondaryCount(id) { secondaryCount }

        suspend fun applySecondaryCounterStep(
            id: Long,
            increment: Boolean,
        ): Boolean =
            writeSecondaryCount(id) { count ->
                val counter = CounterState(count = count)
                if (increment) CounterLogic.increment(counter).count else CounterLogic.decrement(counter).count
            }

        private suspend fun writeSecondaryCount(
            id: Long,
            nextCount: (Int) -> Int,
        ): Boolean {
            val secondaryEntitled =
                dao.getProject(id)?.secondaryCounterUsed != false ||
                    hasEntitlementAfterInitialLoad(ProFeature.SECONDARY_COUNTER)
            return transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run false
                val secondaryCount = nextCount(project.secondaryCount)
                if (project.isCompleted || secondaryCount < 0) return@run false
                val canUseSecondaryCounter =
                    project.secondaryCounterUsed ||
                        (secondaryEntitled && proManager?.hasCurrentFeature(ProFeature.SECONDARY_COUNTER) != false)
                if (!canUseSecondaryCounter) return@run false

                dao.updateSecondaryCount(id, secondaryCount, System.currentTimeMillis())
                true
            }
        }

        suspend fun updateProjectStitchCount(
            id: Long,
            stitchCount: Int?,
            enableTracking: Boolean = false,
        ): Boolean {
            if (stitchCount != null && stitchCount <= 0) return false
            return transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run false
                if (project.isCompleted) return@run false
                val trackingEnabled = stitchCount != null && (enableTracking || project.stitchTrackingEnabled)
                val currentStitch =
                    stitchCount
                        ?.takeIf { trackingEnabled }
                        ?.let { project.currentStitch.coerceIn(0, it) }
                        ?: 0
                dao.updateStitchState(
                    id = id,
                    stitchCount = stitchCount,
                    trackingEnabled = trackingEnabled,
                    currentStitch = currentStitch,
                    updatedAt = System.currentTimeMillis(),
                )
                true
            }
        }

        suspend fun updateStitchTrackingEnabled(
            id: Long,
            enabled: Boolean,
        ): Boolean =
            transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run false
                if (project.isCompleted || (enabled && project.stitchCount == null)) return@run false
                val currentStitch = if (enabled) project.currentStitch else 0
                dao.updateStitchState(
                    id = id,
                    stitchCount = project.stitchCount,
                    trackingEnabled = enabled,
                    currentStitch = currentStitch,
                    updatedAt = System.currentTimeMillis(),
                )
                true
            }

        suspend fun applyStitchChange(
            id: Long,
            increment: Boolean,
        ): Boolean =
            transactionRunner.run {
                val project = dao.getProject(id) ?: return@run false
                val stitchCount = project.stitchCount ?: return@run false
                if (
                    project.isCompleted ||
                    !project.stitchTrackingEnabled ||
                    stitchCount <= 0 ||
                    project.currentStitch !in 0..stitchCount
                ) {
                    return@run false
                }
                val nextStitch =
                    if (increment) {
                        (project.currentStitch.toLong() + 1L)
                            .coerceAtMost(stitchCount.toLong())
                            .toInt()
                    } else {
                        (project.currentStitch.toLong() - 1L)
                            .coerceAtLeast(0L)
                            .toInt()
                    }
                if (nextStitch == project.currentStitch) return@run false
                dao.updateCurrentStitch(id, nextStitch, System.currentTimeMillis())
                true
            }

        suspend fun attachPattern(
            id: Long,
            patternUri: String,
            patternName: String,
            currentPatternPage: Int,
            patternRowMapping: String?,
            makeLabelUnique: Boolean = false,
            fallbackPatternUri: String? = null,
        ): ProjectDocumentMutationResult {
            val result =
                fileReferenceCoordinator.withReferenceLock {
                    val primaryFailure = projectDocumentRepository.preflightImportedPdf(patternUri, patternName)
                    val attachmentUri =
                        fallbackPatternUri?.takeIf { primaryFailure == ProjectDocumentMutationResult.PdfUnavailable }
                            ?: patternUri
                    val preflightFailure =
                        if (attachmentUri != patternUri) {
                            projectDocumentRepository.preflightImportedPdf(attachmentUri, patternName)
                        } else {
                            primaryFailure
                        }
                    preflightFailure ?: try {
                        transactionRunner.run {
                            val project = dao.getProject(id)
                            val added =
                                projectDocumentRepository.addImportedPdfInCurrentTransaction(
                                    id,
                                    attachmentUri,
                                    patternName,
                                    makeLabelUnique = makeLabelUnique,
                                )
                            if (added is ProjectDocumentMutationResult.Added) {
                                linkPrimaryDocumentPatternInTransaction(id, project?.linkedPatternId, added)
                                if (currentPatternPage != 0 || patternRowMapping != null) {
                                    check(
                                        projectDocumentRepository.updateViewerStateInTransaction(
                                            added.document.copy(
                                                currentPage = currentPatternPage,
                                                rowMapping = patternRowMapping,
                                            ),
                                        ),
                                    )
                                }
                            }
                            added
                        }
                    } catch (aborted: ProjectDocumentRepository.MutationAborted) {
                        aborted.result
                    }
                }
            if (result !is ProjectDocumentMutationResult.Added &&
                result != ProjectDocumentMutationResult.AlreadyAttached &&
                result != ProjectDocumentMutationResult.DuplicateUri &&
                result != ProjectDocumentMutationResult.DuplicateDocumentKey
            ) {
                error("Project document attachment failed: $result")
            }
            return result
        }

        // Liitos validoidaan ja kirjoitetaan yhtenä atomisena polkuna.
        suspend fun attachSavedPattern(
            projectId: Long,
            savedPatternId: Long,
        ): SavedPattern? =
            fileReferenceCoordinator.withReferenceLock {
                val preparation = projectDocumentRepository.prepareSavedPatternDocument(projectId, savedPatternId)
                if (preparation == SavedPatternDocumentPreparation.MissingSavedPattern ||
                    preparation == SavedPatternDocumentPreparation.PdfUnavailable
                ) {
                    return@withReferenceLock null
                }
                transactionRunner.run {
                    val project = dao.getProject(projectId) ?: return@run null
                    val pattern = savedPatternRepository.getById(savedPatternId) ?: return@run null
                    val result =
                        attachPreparedSavedPattern(
                            projectId = projectId,
                            savedPatternId = savedPatternId,
                            preparation = preparation,
                            linkedPatternId = project.linkedPatternId,
                            pattern = pattern,
                        )
                    if (!result.isSuccessfulSavedPatternAttachment()) return@run null
                    pattern
                }
            }

        private suspend fun attachPreparedSavedPattern(
            projectId: Long,
            savedPatternId: Long,
            preparation: SavedPatternDocumentPreparation,
            linkedPatternId: Long?,
            pattern: SavedPattern,
        ): ProjectDocumentMutationResult? =
            when (preparation) {
                SavedPatternDocumentPreparation.MetadataOnlyPattern -> {
                    attachMetadataOnlySavedPattern(projectId, linkedPatternId, pattern)
                }

                SavedPatternDocumentPreparation.AlreadyAttached -> {
                    if (
                        projectDocumentRepository.hasSavedPatternDocumentInCurrentTransaction(
                            projectId,
                            savedPatternId,
                        )
                    ) {
                        ProjectDocumentMutationResult.AlreadyAttached
                    } else {
                        null
                    }
                }

                is SavedPatternDocumentPreparation.Ready -> {
                    attachSavedPatternDocument(
                        projectId = projectId,
                        savedPatternId = savedPatternId,
                        verifiedLocalPdfUri = preparation.localPdfUri,
                        linkedPatternId = linkedPatternId,
                        pattern = pattern,
                    )
                }

                SavedPatternDocumentPreparation.MissingSavedPattern,
                SavedPatternDocumentPreparation.PdfUnavailable,
                -> {
                    null
                }
            }

        private suspend fun attachMetadataOnlySavedPattern(
            projectId: Long,
            linkedPatternId: Long?,
            pattern: SavedPattern,
        ): ProjectDocumentMutationResult? {
            if (!pattern.localPdfUri.isNullOrBlank()) return null
            if (
                pattern.isWebPatternCompatible &&
                linkedPatternId != null &&
                linkedPatternId != pattern.id
            ) {
                return null
            }
            dao.updatePatternInformation(
                id = projectId,
                linkedPatternId = pattern.id,
                patternName = pattern.name,
                updatedAt = System.currentTimeMillis(),
            )
            return ProjectDocumentMutationResult.MetadataOnlyPattern
        }

        private suspend fun attachSavedPatternDocument(
            projectId: Long,
            savedPatternId: Long,
            verifiedLocalPdfUri: String,
            linkedPatternId: Long?,
            pattern: SavedPattern,
        ): ProjectDocumentMutationResult {
            val added =
                projectDocumentRepository.addSavedPatternInCurrentTransaction(
                    projectId = projectId,
                    savedPatternId = savedPatternId,
                    verifiedLocalPdfUri = verifiedLocalPdfUri,
                )
            if (added is ProjectDocumentMutationResult.Added && added.document.isPrimary && linkedPatternId == null) {
                dao.updatePatternInformation(
                    id = projectId,
                    linkedPatternId = pattern.id,
                    patternName = pattern.name,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            return added
        }

        private fun ProjectDocumentMutationResult?.isSuccessfulSavedPatternAttachment(): Boolean =
            this == ProjectDocumentMutationResult.MetadataOnlyPattern ||
                this is ProjectDocumentMutationResult.Added ||
                this == ProjectDocumentMutationResult.AlreadyAttached

        @Suppress("kotlin:S3776") // Atominen korvauspolku pitää stale-action-tarkistukset samassa transaktiossa.
        suspend fun attachSavedPatternMetadata(
            projectId: Long,
            savedPatternId: Long,
            expectedExistingSavedPatternId: Long? = null,
        ): SavedPatternMetadataMutationResult =
            persistSavedPatternMetadataMutation {
                transactionRunner.run {
                    val project =
                        dao.getProject(projectId)
                            ?: return@run SavedPatternMetadataMutationResult.ProjectMissing
                    val pattern =
                        savedPatternRepository.getById(savedPatternId)
                            ?: return@run SavedPatternMetadataMutationResult.PatternMissing
                    if (!pattern.isWebPatternCompatible) {
                        return@run SavedPatternMetadataMutationResult.NotWebPattern
                    }
                    if (project.linkedPatternId == savedPatternId && project.patternName == pattern.name) {
                        return@run SavedPatternMetadataMutationResult.AlreadyAttached(savedPatternId)
                    }
                    if (project.linkedPatternId == null && expectedExistingSavedPatternId != null) {
                        return@run SavedPatternMetadataMutationResult.StaleAction
                    }
                    if (project.linkedPatternId != null && project.linkedPatternId != savedPatternId) {
                        if (expectedExistingSavedPatternId == null) {
                            return@run SavedPatternMetadataMutationResult.ReplacementRequired(project.linkedPatternId)
                        }
                        if (expectedExistingSavedPatternId != project.linkedPatternId) {
                            return@run SavedPatternMetadataMutationResult.StaleAction
                        }
                    }

                    dao.updatePatternInformation(
                        id = projectId,
                        linkedPatternId = savedPatternId,
                        patternName = pattern.name,
                        updatedAt = System.currentTimeMillis(),
                    )
                    SavedPatternMetadataMutationResult.Attached(savedPatternId)
                }
            }

        suspend fun unlinkSavedPatternMetadata(
            projectId: Long,
            expectedSavedPatternId: Long,
        ): SavedPatternMetadataMutationResult =
            persistSavedPatternMetadataMutation {
                transactionRunner.run {
                    val project =
                        dao.getProject(projectId)
                            ?: return@run SavedPatternMetadataMutationResult.ProjectMissing
                    if (project.linkedPatternId == null) {
                        return@run SavedPatternMetadataMutationResult.AlreadyUnlinked
                    }
                    if (project.linkedPatternId != expectedSavedPatternId) {
                        return@run SavedPatternMetadataMutationResult.StaleAction
                    }

                    val updated =
                        dao.clearPatternInformationIfLinked(
                            projectId = projectId,
                            expectedSavedPatternId = expectedSavedPatternId,
                            updatedAt = System.currentTimeMillis(),
                        )
                    if (updated == 1) {
                        SavedPatternMetadataMutationResult.Unlinked
                    } else {
                        SavedPatternMetadataMutationResult.StaleAction
                    }
                }
            }

        suspend fun detachPattern(id: Long): ProjectDocumentMutationResult {
            val primary =
                projectDocumentRepository.getPrimary(id) ?: return ProjectDocumentMutationResult.MissingDocument
            return projectDocumentRepository.remove(id, primary.id)
        }

        private suspend fun persistSavedPatternMetadataMutation(
            mutation: suspend () -> SavedPatternMetadataMutationResult,
        ): SavedPatternMetadataMutationResult =
            try {
                mutation()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                SavedPatternMetadataMutationResult.PersistenceFailure
            }

        suspend fun updateCurrentPatternPage(
            id: Long,
            page: Int,
            documentId: Long? = null,
        ): Boolean =
            transactionRunner.run {
                val document = viewerDocument(id, documentId) ?: return@run false
                val targetPage = page.coerceAtLeast(0)
                check(
                    projectDocumentRepository.updateViewerStateInTransaction(
                        document.copy(currentPage = targetPage, readingLineFollowCurrentRow = false),
                    ),
                )
                document.readingLineEnabled &&
                    document.readingLineFollowCurrentRow &&
                    document.currentPage != targetPage
            }

        suspend fun updatePatternRowMapping(
            id: Long,
            mapping: String?,
            documentId: Long? = null,
        ) {
            transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run
                val document = viewerDocument(id, documentId) ?: return@run
                val updatedDocument = document.copy(rowMapping = mapping)
                if (updatedDocument.readingLineFollowCurrentRow) {
                    applyReadingLineFollow(
                        document = updatedDocument,
                        previousRow = project.count,
                        newRow = project.count,
                    )
                } else {
                    check(projectDocumentRepository.updateViewerStateInTransaction(updatedDocument))
                }
            }
        }

        suspend fun updatePatternRowMappingIfUnchanged(
            id: Long,
            mapping: String?,
            documentId: Long,
            expectedMapping: String?,
        ): Boolean =
            persistPatternRowMappingIfUnchanged(
                id,
                mapping,
                documentId,
                expectedMapping,
                requireActiveDocument = false,
            ) != null

        internal suspend fun saveReadingLineCalibration(
            id: Long,
            mapping: String?,
            documentId: Long,
            expectedMapping: String?,
        ): ProjectDocument? =
            persistPatternRowMappingIfUnchanged(id, mapping, documentId, expectedMapping, requireActiveDocument = true)

        private suspend fun persistPatternRowMappingIfUnchanged(
            id: Long,
            mapping: String?,
            documentId: Long,
            expectedMapping: String?,
            requireActiveDocument: Boolean,
        ): ProjectDocument? =
            transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run null
                val document =
                    if (requireActiveDocument) {
                        viewerDocument(id, null)?.takeIf { it.id == documentId }
                    } else {
                        viewerDocument(id, documentId)
                    } ?: return@run null
                if (document.rowMapping != expectedMapping) return@run null
                val updatedDocument = document.copy(rowMapping = mapping)
                if (updatedDocument.readingLineFollowCurrentRow) {
                    val location = checkNotNull(applyReadingLineFollow(updatedDocument, project.count, project.count))
                    updatedDocument.copy(
                        currentPage = location.targetPage,
                        readingLineYFraction = location.targetYFraction,
                    )
                } else {
                    check(projectDocumentRepository.updateViewerStateInTransaction(updatedDocument))
                    updatedDocument
                }
            }

        suspend fun updateReadingLine(
            id: Long,
            enabled: Boolean,
            yFraction: Float,
            documentId: Long? = null,
        ) {
            val sanitizedYFraction = sanitizeReadingLineYFraction(yFraction)
            transactionRunner.run {
                val document = viewerDocument(id, documentId) ?: return@run
                check(
                    projectDocumentRepository.updateViewerStateInTransaction(
                        document.copy(readingLineEnabled = enabled, readingLineYFraction = sanitizedYFraction),
                    ),
                )
            }
        }

        suspend fun updateReadingLineVisibility(
            id: Long,
            enabled: Boolean,
            documentId: Long? = null,
        ) {
            transactionRunner.run {
                val document = viewerDocument(id, documentId) ?: return@run
                check(
                    projectDocumentRepository.updateViewerStateInTransaction(
                        document.copy(readingLineEnabled = enabled),
                    ),
                )
            }
        }

        suspend fun commitManualReadingLinePosition(
            id: Long,
            yFraction: Float,
            documentId: Long? = null,
        ): Boolean =
            transactionRunner.run {
                val document = viewerDocument(id, documentId) ?: return@run false
                check(
                    projectDocumentRepository.updateViewerStateInTransaction(
                        document.copy(
                            readingLineYFraction = sanitizeReadingLineYFraction(yFraction),
                            readingLineFollowCurrentRow = false,
                        ),
                    ),
                )
                document.readingLineEnabled && document.readingLineFollowCurrentRow
            }

        suspend fun setReadingLineFollowCurrentRow(
            id: Long,
            enabled: Boolean,
            documentId: Long? = null,
            showReadingLine: Boolean = false,
        ): ReadingLineLocationResolution? =
            transactionRunner.run {
                val project = dao.getProject(id)?.toDomain() ?: return@run null
                val document = viewerDocument(id, documentId) ?: return@run null
                if (!enabled) {
                    check(
                        projectDocumentRepository.updateViewerStateInTransaction(
                            document.copy(readingLineFollowCurrentRow = false),
                        ),
                    )
                    return@run null
                }
                applyReadingLineFollow(
                    document =
                        document.copy(
                            readingLineFollowCurrentRow = true,
                            readingLineEnabled = document.readingLineEnabled || showReadingLine,
                        ),
                    previousRow = project.count,
                    newRow = project.count,
                )
            }

        suspend fun updateVerticalReadingGuide(
            id: Long,
            enabled: Boolean?,
            xFraction: Float?,
            documentId: Long? = null,
        ) {
            transactionRunner.run {
                val document = viewerDocument(id, documentId) ?: return@run
                check(
                    projectDocumentRepository.updateViewerStateInTransaction(
                        document.copy(
                            verticalReadingGuideEnabled = enabled ?: document.verticalReadingGuideEnabled,
                            verticalReadingGuideXFraction =
                                xFraction?.let(::sanitizeReadingGuideFraction)
                                    ?: document.verticalReadingGuideXFraction,
                        ),
                    ),
                )
            }
        }

        suspend fun updateProjectStepSize(
            id: Long,
            stepSize: Int,
        ): Boolean =
            withContext(ioDispatcher) {
                if (stepSize !in 1..MAX_MAIN_COUNTER_STEP_SIZE) {
                    return@withContext false
                }
                transactionRunner.run {
                    if (dao.getProject(id) == null) return@run false
                    dao.updateStepSize(id, stepSize, System.currentTimeMillis())
                    true
                }
            }

        suspend fun archiveProject(
            id: Long,
            completedAt: Long,
        ) {
            completeProjectWithSessionChoice(
                projectId = id,
                choice = null,
                completedAtMillis = completedAt,
            )
        }

        suspend fun reactivateProject(
            id: Long,
            expectedCompletedAt: Long?,
            canCreateAdditionalProjects: Boolean = true,
        ): ProjectReactivationResult =
            try {
                awaitAdditionalProjectAccess()
                transactionRunner.run {
                    val project = dao.getProject(id) ?: return@run ProjectReactivationResult.ProjectUnavailable
                    if (!project.isCompleted || project.completedAt != expectedCompletedAt) {
                        return@run ProjectReactivationResult.ProjectUnavailable
                    }
                    if (!canAddActiveProject(canCreateAdditionalProjects)) {
                        return@run ProjectReactivationResult.LimitReached
                    }
                    dao.reactivateProject(id, System.currentTimeMillis())
                    ProjectReactivationResult.Reactivated
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ProjectReactivationResult.PersistenceFailure
            }

        /**
         * Testien siivouspolku. Kulkee samaa poistopolkua kuin käyttöliittymä, mutta ei hylkää
         * aktiivista istuntoa ja välittää tietokantavirheet kutsujalle tulosarvon sijaan.
         */
        @VisibleForTesting
        internal suspend fun deleteProject(id: Long) {
            deleteProjectResolvingActiveSessionInternal(id, discardActiveSession = false, expectedSession = null)
        }

        suspend fun getProjectCount(): Int = dao.getProjectCount()

        suspend fun getLatestActiveProject(): CounterProject? = dao.getLatestActiveProject()?.toDomain()

        private suspend fun uniqueProjectName(
            name: String,
            excludedProjectId: Long? = null,
        ): String? {
            val existingNames =
                dao
                    .getAllProjectsOnce()
                    .asSequence()
                    .filter { project -> excludedProjectId == null || project.id != excludedProjectId }
                    .map { it.name }
                    .toList()
            return ProjectNameRules.uniqueName(name, existingNames)
        }

        /**
         * Wait for initial entitlement outside Room. Admission uses the current state inside Room.
         */
        private suspend fun awaitAdditionalProjectAccess() {
            proManager?.hasFeatureAfterInitialLoad(ProFeature.UNLIMITED_PROJECTS)
        }

        // Ilman ProManageria (testit, esikatselu) portit ovat auki kaikille ominaisuuksille samalla tavalla.
        private suspend fun hasEntitlementAfterInitialLoad(feature: ProFeature): Boolean =
            proManager?.hasFeatureAfterInitialLoad(feature) ?: true

        private suspend fun canAddActiveProject(fallbackAllowsAdditionalProjects: Boolean): Boolean =
            (proManager?.hasCurrentFeature(ProFeature.UNLIMITED_PROJECTS) ?: fallbackAllowsAdditionalProjects) ||
                dao.getActiveProjectCount() == 0

        private fun normalizeProjectDetails(project: CounterProject): CounterProject? {
            val labelType =
                validatedMainCounterLabelType(
                    craftType = project.craftType,
                    labelType = project.mainCounterLabelType,
                    customLabel = project.mainCounterCustomLabel,
                ) ?: return null
            return project.copy(
                mainCounterLabelType = labelType,
                mainCounterCustomLabel =
                    sanitizeMainCounterCustomLabel(project.mainCounterCustomLabel)
                        .takeIf { labelType == MainCounterLabelType.CUSTOM },
            )
        }

        private fun validatedMainCounterLabelType(
            craftType: CraftType,
            labelType: MainCounterLabelType,
            customLabel: String?,
        ): MainCounterLabelType? =
            if (labelType == MainCounterLabelType.CUSTOM && sanitizeMainCounterCustomLabel(customLabel) == null) {
                null
            } else {
                resolvedMainCounterLabelType(craftType, labelType, customLabel)
            }

        private suspend fun applyHistoryTrackedMainCounterChange(
            id: Long,
            project: CounterProject,
            after: CounterState,
            action: String,
            correctionPhotoId: Long? = null,
        ): Boolean {
            if (after.count == project.count) return false

            val updatedAt = System.currentTimeMillis()
            val linkedDeltas = applyCounterPositions(id, after.count, after.count.toLong() - project.count)
            // Kumoaminen tarvitsee viivan lähtöpaikan: merkit ja sivun reunat estävät sen laskemisen takaisin.
            val line =
                projectDocumentRepository.getActiveDocument(id)?.let { document ->
                    val y = sanitizeReadingLineYFraction(document.readingLineYFraction)
                    val move = applyReadingLineFollow(document, project.count, after.count)
                    LinkedCounterDeltas.ReadingLineUndo(
                        documentId = document.id,
                        page = document.currentPage,
                        y = y,
                        movedPage = move?.targetPage ?: document.currentPage,
                        movedY = move?.targetYFraction ?: y,
                    )
                }
            dao.updateCounterStateWithHistory(
                projectId = id,
                count = after.count,
                stepSize = after.stepSize,
                action = action,
                previousValue = project.count,
                updatedAt = updatedAt,
                linkedCounterDeltasJson =
                    LinkedCounterDeltas.encode(linkedDeltas, correctionPhotoId, line, lineTracked = true),
            )
            resetCurrentStitchIfNeeded(id, project, updatedAt)
            return true
        }

        private suspend fun undoMainCounterChange(
            id: Long,
            project: CounterProject,
            history: CounterHistoryEntity?,
        ): Boolean {
            if (history == null) return false
            val updatedAt = System.currentTimeMillis()
            dao.updateCount(id, history.previousValue, updatedAt)
            dao.deleteHistoryById(history.id)
            resetCurrentStitchIfNeeded(id, project, updatedAt)
            val snapshot = history.linkedCounterDeltasJson?.let(LinkedCounterDeltas::decodeSnapshot)
            applyCounterPositions(
                id,
                history.previousValue,
                history.previousValue.toLong() - history.newValue,
                snapshot?.deltas?.mapValues { (_, delta) -> -delta },
            )
            projectDocumentRepository.getActiveDocument(id)?.let { document ->
                undoReadingLineMove(document, project.count, history.previousValue, snapshot)
            }
            return true
        }

        private fun CounterHistoryEntity.canUndoFromCounter(project: CounterProjectEntity): Boolean {
            // Uusien silmukoiden hylkäyksen voi vahvistaa vain korjausnäkymässä.
            if (action == COUNT_CORRECTION_ACTION && project.stitchTrackingEnabled && project.currentStitch > 0) {
                return false
            }
            return isReversibleFor(project.id, project.count)
        }

        private fun CounterHistoryEntity.isReversibleFor(
            expectedProjectId: Long,
            currentCount: Int,
        ): Boolean {
            if (
                projectId != expectedProjectId ||
                previousValue < 0 ||
                currentCount < 0 ||
                newValue != currentCount
            ) {
                return false
            }
            return when (action) {
                MainCounterChange.Increment.historyAction -> newValue > previousValue
                MainCounterChange.Decrement.historyAction -> newValue < previousValue
                MainCounterChange.Reset.historyAction -> newValue == 0 && previousValue > 0
                COUNT_CORRECTION_ACTION -> newValue != previousValue && correctionSnapshot() != null
                else -> false
            }
        }

        private fun CounterHistoryEntity.correctionSnapshot(): LinkedCounterDeltas.Snapshot? =
            linkedCounterDeltasJson?.let { runCatching { LinkedCounterDeltas.decodeSnapshot(it) }.getOrNull() }

        private fun CounterHistoryEntity.canUndoCorrection(
            project: CounterProject,
            photo: ProgressPhoto,
        ): Boolean =
            !project.isCompleted && action == COUNT_CORRECTION_ACTION &&
                isReversibleFor(project.id, project.count) && correctionSnapshot()?.photoId == photo.id

        private suspend fun applyReadingLineFollow(
            document: ProjectDocument,
            previousRow: Int,
            newRow: Int,
        ): ReadingLineLocationResolution? {
            if (!document.readingLineFollowCurrentRow) return null
            val resolution = resolveFollowedLine(document, previousRow, newRow)
            moveReadingLine(document, resolution.targetPage, resolution.targetYFraction)
            return resolution
        }

        /**
         * Palauttaa viivan lähtöpaikkaan, jos se on yhä siinä, mihin kumottava muutos sen jätti.
         * Muualle siirretty viiva pysyy paikallaan, ellei käyttäjän merkintä kerro rivin paikkaa.
         */
        private suspend fun undoReadingLineMove(
            document: ProjectDocument,
            previousRow: Int,
            newRow: Int,
            snapshot: LinkedCounterDeltas.Snapshot?,
        ) {
            if (!document.readingLineFollowCurrentRow) return
            val line = snapshot?.line
            if (line != null && line.documentId == document.id && line.movedPage == document.currentPage &&
                (line.movedY ?: advanceReadingLineForRowDelta(line.y, previousRow - newRow)) ==
                document.readingLineYFraction
            ) {
                moveReadingLine(document, line.page, line.y)
                return
            }
            val resolution = resolveFollowedLine(document, previousRow, newRow)
            if (snapshot?.lineTracked != true || resolution.kind.isCalibrated) {
                moveReadingLine(document, resolution.targetPage, resolution.targetYFraction)
            }
        }

        private fun resolveFollowedLine(
            document: ProjectDocument,
            previousRow: Int,
            newRow: Int,
        ): ReadingLineLocationResolution =
            resolveReadingLineLocation(
                markers = parseMapping(document.rowMapping),
                previousRow = previousRow,
                newRow = newRow,
                currentPage = document.currentPage,
                currentYFraction = document.readingLineYFraction,
            )

        private suspend fun moveReadingLine(
            document: ProjectDocument,
            page: Int,
            yFraction: Float,
        ) = check(
            projectDocumentRepository.updateViewerStateInTransaction(
                document.copy(currentPage = page, readingLineYFraction = yFraction),
            ),
        )

        private suspend fun viewerDocument(
            projectId: Long,
            documentId: Long?,
        ): ProjectDocument? =
            if (documentId == null) {
                projectDocumentRepository.getActiveDocument(projectId)
            } else {
                projectDocumentRepository.getDocument(documentId)?.takeIf { it.projectId == projectId }
            }

        private suspend fun resetCurrentStitchIfNeeded(
            id: Long,
            project: CounterProject,
            updatedAt: Long,
        ) {
            if (project.stitchTrackingEnabled) {
                dao.updateCurrentStitch(id, 0, updatedAt)
            }
        }

        private fun MainCounterChange.applyTo(before: CounterState): CounterState =
            when (this) {
                MainCounterChange.Increment -> CounterLogic.increment(before)
                MainCounterChange.Decrement -> CounterLogic.decrement(before)
                MainCounterChange.Reset -> CounterState(count = 0, stepSize = before.stepSize)
                MainCounterChange.Undo -> before
            }

        private val MainCounterChange.historyAction: String
            get() =
                when (this) {
                    MainCounterChange.Increment -> "increment"
                    MainCounterChange.Decrement -> "decrement"
                    MainCounterChange.Reset -> "reset"
                    MainCounterChange.Undo -> "undo"
                }

        private suspend fun applyCounterPositions(
            projectId: Long,
            mainCount: Int,
            delta: Long,
            counterDeltas: Map<Long, Int>? = null,
        ): Map<Long, Int> {
            if (delta == 0L) return emptyMap()
            val appliedDeltas = mutableMapOf<Long, Int>()
            val counters = projectCounterDao.getCountersForProject(projectId).first()
            for (counter in counters) {
                if (counter.counterType == ProjectCounterType.REPEAT_SECTION.persistedValue) {
                    val updated = RepeatSectionLogic.updatePosition(counter.toDomain(), mainCount)
                    if (updated.count != counter.count || updated.currentRepeat != counter.currentRepeat) {
                        projectCounterDao.updateRepeatSectionState(counter.id, updated.count, updated.currentRepeat)
                    }
                }
            }
            counters
                .filter { counter ->
                    (counterDeltas?.containsKey(counter.id) ?: counter.linkedToMainCounter) &&
                        ProjectCounterLogic.canLinkToMainCounter(
                            ProjectCounterType.fromPersistedValue(counter.counterType),
                        )
                }.forEach { counter ->
                    val requestedDelta =
                        if (counterDeltas == null) delta else counterDeltas[counter.id]?.toLong() ?: return@forEach
                    val previousCount = counter.count.coerceAtLeast(0)
                    val updatedCount = ProjectCounterLogic.countAfterMainCounterDelta(counter.count, requestedDelta)
                    if (updatedCount != counter.count) {
                        projectCounterDao.updateCount(counter.id, updatedCount)
                        appliedDeltas[counter.id] = updatedCount - previousCount
                    }
                }
            return appliedDeltas
        }

        suspend fun undoLastChange(projectId: Long) {
            applyMainCounterChange(projectId, MainCounterChange.Undo)
        }

        suspend fun setTargetRows(
            projectId: Long,
            targetRows: Int?,
        ) {
            require(targetRows == null || targetRows in 1..MAX_TARGET_ROWS) { "Target rows out of range" }
            dao.updateTargetRows(projectId, targetRows, System.currentTimeMillis())
        }

        fun observeActiveSession(): Flow<ActiveWorkSession?> =
            sessionDao
                .observeActiveSession()
                .map { it?.toDomain() }
                .distinctUntilChanged()
                .retryOnRepositoryReadFailure()

        suspend fun refreshActiveSession(): ActiveWorkSession? =
            transactionRunner.run {
                synchronizeActiveSession(sessionTimeSource.snapshot())?.toDomain()
            }

        suspend fun activeSessionDurationSeconds(session: ActiveWorkSession): Long =
            withContext(ioDispatcher) {
                // Tarkistettavan istunnon kesto on tarkistettava kesto, vaikka kello olisi taas luotettava.
                val evaluation =
                    if (session.needsRecoveryReview) {
                        null
                    } else {
                        evaluateActiveSessionTime(session.timingAnchors, sessionTimeSource.snapshot())
                    }
                (evaluation as? ActiveSessionTimeEvaluation.Trusted)?.totalDurationSeconds
                    ?: saturatingAdd(
                        session.timingAnchors.checkpointedDurationSeconds,
                        session.recoverySuggestedDurationSeconds ?: 0L,
                    )
            }

        suspend fun activeSessionNeedsRecovery(session: ActiveWorkSession): Boolean =
            withContext(ioDispatcher) {
                session.needsRecoveryReview ||
                    evaluateActiveSessionTime(
                        session.timingAnchors,
                        sessionTimeSource.snapshot(),
                    ) is ActiveSessionTimeEvaluation.NeedsReview
            }

        suspend fun startSession(projectId: Long): StartSessionResult =
            runSessionMutation(StartSessionResult.PersistenceFailure, StartSessionResult.HistoryLimitReached) {
                val project =
                    dao.getProject(projectId)?.toDomain()
                        ?: return@runSessionMutation StartSessionResult.ProjectMissing
                if (project.isCompleted) return@runSessionMutation StartSessionResult.ProjectCompleted
                val current = synchronizeActiveSession(sessionTimeSource.snapshot())
                if (current != null) {
                    val active = current.toDomain()
                    return@runSessionMutation if (current.projectId == projectId) {
                        StartSessionResult.AlreadyActive(active)
                    } else {
                        StartSessionResult.ProjectConflict(active, projectId)
                    }
                }

                createStartedSession(project, sessionTimeSource.snapshot())
            }

        suspend fun checkpointActiveSession(): ActiveWorkSession? =
            transactionRunner.run {
                val now = sessionTimeSource.snapshot()
                val active = synchronizeActiveSession(now) ?: return@run null
                checkpointTrustedSession(active, now).toDomain()
            }

        suspend fun markRecoveryPromptShown(
            sessionToken: String,
            recoveryIntervalToken: String,
        ): Boolean =
            transactionRunner.run {
                val active = sessionDao.getActiveSession() ?: return@run false
                if (active.sessionToken != sessionToken || active.recoveryIntervalToken != recoveryIntervalToken) {
                    return@run false
                }
                if (!active.recoveryPromptShown) {
                    sessionDao.updateActiveSession(
                        active.copy(
                            recoveryPromptShown = true,
                            updatedAtWallMillis = sessionTimeSource.snapshot().wallClockMillis,
                        ),
                    )
                }
                true
            }

        suspend fun stopSession(
            sessionToken: String,
            reviewedDurationSeconds: Long,
            reviewedRowsWorked: Int,
            reviewedEndRow: Int,
        ): StopSessionResult =
            runSessionMutation(StopSessionResult.PersistenceFailure, StopSessionResult.HistoryLimitReached) {
                val now = sessionTimeSource.snapshot()
                val active =
                    synchronizeActiveSession(now)
                        ?: return@runSessionMutation StopSessionResult.NoActiveSession
                if (active.sessionToken != sessionToken) return@runSessionMutation StopSessionResult.StaleAction
                if (active.recoveryReason != null) {
                    return@runSessionMutation StopSessionResult.NeedsRecoveryReview(active.toDomain())
                }
                val currentDurationSeconds =
                    (evaluateActiveSessionTime(active.timingAnchors(), now) as? ActiveSessionTimeEvaluation.Trusted)
                        ?.totalDurationSeconds
                        ?: return@runSessionMutation StopSessionResult.NeedsRecoveryReview(active.toDomain())
                if (
                    // Background checkpoints must not invalidate an unchanged Stop summary.
                    reviewedDurationSeconds !in active.reviewedDurationBaselineSeconds..currentDurationSeconds ||
                    reviewedRowsWorked != active.trustedRowsWorked ||
                    reviewedEndRow != active.trustedLastObservedRow
                ) {
                    return@runSessionMutation StopSessionResult.StaleAction
                }
                val completedSessionId =
                    insertCompletedSession(
                        active = active,
                        durationSeconds = reviewedDurationSeconds,
                        rowsWorked = reviewedRowsWorked,
                        endRow = reviewedEndRow,
                    )
                sessionDao.deleteActiveSession(active.sessionToken)
                StopSessionResult.Saved(completedSessionId)
            }

        suspend fun discardActiveSession(sessionToken: String): StopSessionResult =
            runSessionMutation(StopSessionResult.PersistenceFailure) {
                val active =
                    sessionDao.getActiveSession()
                        ?: return@runSessionMutation StopSessionResult.NoActiveSession
                if (active.sessionToken != sessionToken) return@runSessionMutation StopSessionResult.StaleAction
                sessionDao.deleteActiveSession(sessionToken)
                StopSessionResult.Discarded
            }

        suspend fun addRecoveryInterval(
            sessionToken: String,
            recoveryIntervalToken: String,
            durationSeconds: Long,
        ): RecoveryResolutionResult =
            runSessionMutation(
                RecoveryResolutionResult.PersistenceFailure,
                RecoveryResolutionResult.HistoryLimitReached,
            ) {
                val active =
                    activeRecoverySession(sessionToken, recoveryIntervalToken)
                        ?: return@runSessionMutation RecoveryResolutionResult.StaleAction
                val checkpointed = saturatingAdd(active.checkpointedDurationSeconds, durationSeconds)
                if (durationSeconds < 0L || !canRepresentCompletedDuration(active.startedAtWallMillis, checkpointed)) {
                    return@runSessionMutation RecoveryResolutionResult.InvalidDuration
                }
                val now = sessionTimeSource.snapshot()
                val updated =
                    active.copy(
                        trustedRowsWorked = saturatingRows(active.trustedRowsWorked, active.pendingRowsWorked),
                        pendingRowsWorked = 0,
                        trustedLastObservedRow = active.lastObservedRow,
                        reviewedRowsWorked = saturatingRows(active.trustedRowsWorked, active.pendingRowsWorked),
                        reviewedLastObservedRow = active.lastObservedRow,
                        unreviewedRowsWorked = 0,
                        checkpointedDurationSeconds = checkpointed,
                        reviewedDurationBaselineSeconds = checkpointed,
                        segmentStartedAtWallMillis = now.wallClockMillis,
                        segmentStartedElapsedRealtimeMillis = now.elapsedRealtimeMillis,
                        bootCount = now.bootCount,
                        recoveryReason = null,
                        recoveryIntervalToken = null,
                        recoverySuggestedDurationSeconds = null,
                        recoveryPromptShown = false,
                        updatedAtWallMillis = now.wallClockMillis,
                    )
                if (evaluateActiveSessionTime(updated.timingAnchors(), now) !is ActiveSessionTimeEvaluation.Trusted) {
                    return@runSessionMutation RecoveryResolutionResult.PersistenceFailure
                }
                sessionDao.updateActiveSession(updated)
                RecoveryResolutionResult.Continued(updated.toDomain())
            }

        suspend fun editRecoveryDurationAndStop(
            sessionToken: String,
            recoveryIntervalToken: String,
            totalDurationSeconds: Long,
        ): RecoveryResolutionResult =
            runSessionMutation(
                RecoveryResolutionResult.PersistenceFailure,
                RecoveryResolutionResult.HistoryLimitReached,
            ) {
                val active =
                    activeRecoverySession(sessionToken, recoveryIntervalToken)
                        ?: return@runSessionMutation RecoveryResolutionResult.StaleAction
                if (!canRepresentCompletedDuration(active.startedAtWallMillis, totalDurationSeconds)) {
                    return@runSessionMutation RecoveryResolutionResult.InvalidDuration
                }
                val completedSessionId =
                    insertCompletedSession(
                        active = active,
                        durationSeconds = totalDurationSeconds,
                        rowsWorked = saturatingRows(active.trustedRowsWorked, active.pendingRowsWorked),
                        endRow = active.lastObservedRow,
                    )
                sessionDao.deleteActiveSession(active.sessionToken)
                RecoveryResolutionResult.EditedAndStopped(completedSessionId)
            }

        suspend fun discardRecoveryInterval(
            sessionToken: String,
            recoveryIntervalToken: String,
        ): RecoveryResolutionResult =
            runSessionMutation(
                RecoveryResolutionResult.PersistenceFailure,
                RecoveryResolutionResult.HistoryLimitReached,
            ) {
                val active =
                    sessionDao.getActiveSession()
                        ?: return@runSessionMutation RecoveryResolutionResult.StaleAction
                if (
                    active.sessionToken != sessionToken ||
                    active.recoveryIntervalToken != recoveryIntervalToken ||
                    active.recoveryReason == null
                ) {
                    return@runSessionMutation RecoveryResolutionResult.StaleAction
                }
                val completedSessionId =
                    insertCompletedSession(
                        active = active,
                        durationSeconds = active.checkpointedDurationSeconds,
                        rowsWorked = active.trustedRowsWorked,
                        endRow = active.trustedLastObservedRow,
                    )
                sessionDao.deleteActiveSession(active.sessionToken)
                RecoveryResolutionResult.DiscardedAndStopped(completedSessionId)
            }

        private suspend fun activeRecoverySession(
            sessionToken: String,
            recoveryIntervalToken: String,
        ): ActiveSessionEntity? =
            sessionDao.getActiveSession()?.takeIf { active ->
                active.sessionToken == sessionToken &&
                    active.recoveryIntervalToken == recoveryIntervalToken &&
                    active.recoveryReason != null
            }

        suspend fun replaceActiveSession(
            requestedProjectId: Long,
            expectedSession: ActiveWorkSession,
            saveCurrent: Boolean,
        ): StartSessionResult =
            runSessionMutation(StartSessionResult.PersistenceFailure, StartSessionResult.HistoryLimitReached) {
                val requested =
                    dao.getProject(requestedProjectId)?.toDomain()
                        ?: return@runSessionMutation StartSessionResult.ProjectMissing
                if (requested.isCompleted) return@runSessionMutation StartSessionResult.ProjectCompleted
                val now = sessionTimeSource.snapshot()
                val current = synchronizeActiveSession(now)
                if (current == null) {
                    return@runSessionMutation createStartedSession(requested, now)
                }
                if (!current.matchesDecision(expectedSession)) {
                    return@runSessionMutation StartSessionResult.ProjectConflict(current.toDomain(), requestedProjectId)
                }
                if (saveCurrent && current.recoveryReason != null) {
                    return@runSessionMutation StartSessionResult.ProjectConflict(current.toDomain(), requestedProjectId)
                }
                if (saveCurrent) {
                    saveAndDeleteActiveSession(current, now)
                } else {
                    sessionDao.deleteActiveSession(current.sessionToken)
                }
                createStartedSession(requested, now)
            }

        suspend fun completeProjectWithSessionChoice(
            projectId: Long,
            choice: ActiveSessionCompletionChoice?,
            completedAtMillis: Long? = null,
            expectedSession: ActiveWorkSession? = null,
        ): ProjectCompletionResult =
            runSessionMutation(
                ProjectCompletionResult.PersistenceFailure,
                ProjectCompletionResult.HistoryLimitReached,
            ) {
                val project = dao.getProject(projectId)
                if (project == null) {
                    return@runSessionMutation ProjectCompletionResult.ProjectUnavailable
                }
                if (project.isCompleted) return@runSessionMutation ProjectCompletionResult.Completed
                val now = sessionTimeSource.snapshot()
                val active = synchronizeActiveSession(now)
                val activeSessionResult =
                    finalizeActiveSessionForCompletion(projectId, choice, active, now, expectedSession)
                if (activeSessionResult != null) return@runSessionMutation activeSessionResult
                val completedAt = completedAtMillis ?: now.wallClockMillis
                dao.archiveProject(projectId, project.count, completedAt, completedAt)
                val eventId =
                    dao.insertCompletion(
                        ProjectCompletionEntity(projectId = projectId, completedAt = completedAt, zoneId = now.zoneId),
                    )
                ProjectCompletionResult.CompletedNow(
                    ProjectCompletionSnapshot(
                        eventId = eventId,
                        completionZoneId = now.zoneId,
                        project =
                            project.toDomain().copy(
                                isCompleted = true,
                                totalRows = project.count,
                                completedAt = completedAt,
                                updatedAt = completedAt,
                            ),
                        totalSessionMinutes = sessionDao.getTotalMinutes(projectId),
                    ),
                )
            }.also { result ->
                if (result is ProjectCompletionResult.CompletedNow) refreshWidgetsAfterCommit()
            }

        private suspend fun finalizeActiveSessionForCompletion(
            projectId: Long,
            choice: ActiveSessionCompletionChoice?,
            active: ActiveSessionEntity?,
            now: SessionTimeSnapshot,
            expectedSession: ActiveWorkSession?,
        ): ProjectCompletionResult? {
            if (active?.projectId != projectId) {
                return if (expectedSession != null) ProjectCompletionResult.ProjectUnavailable else null
            }
            if (choice == null || !active.matchesDecision(expectedSession)) {
                return ProjectCompletionResult.NeedsActiveSessionChoice(active.toDomain())
            }
            if (choice == ActiveSessionCompletionChoice.SAVE && active.recoveryReason != null) {
                return ProjectCompletionResult.NeedsRecoveryReview(active.toDomain())
            }
            if (choice == ActiveSessionCompletionChoice.SAVE) {
                saveAndDeleteActiveSession(active, now)
            } else {
                sessionDao.deleteActiveSession(active.sessionToken)
            }
            return null
        }

        suspend fun deleteProjectResolvingActiveSession(
            id: Long,
            discardActiveSession: Boolean,
            expectedSession: ActiveWorkSession? = null,
        ): ProjectDeletionResult =
            try {
                deleteProjectResolvingActiveSessionInternal(id, discardActiveSession, expectedSession)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ProjectDeletionResult.PersistenceFailure
            }

        private suspend fun deleteProjectResolvingActiveSessionInternal(
            id: Long,
            discardActiveSession: Boolean,
            expectedSession: ActiveWorkSession?,
        ): ProjectDeletionResult {
            val conflict =
                transactionRunner.run {
                    val project = dao.getProject(id) ?: return@run ProjectDeletionResult.ProjectUnavailable
                    val active = sessionDao.getActiveSession()
                    if (active?.projectId == project.id &&
                        (!discardActiveSession || !active.matchesDecision(expectedSession))
                    ) {
                        ProjectDeletionResult.NeedsActiveSessionDiscard(active.toDomain())
                    } else {
                        null
                    }
                }
            if (conflict != null) return conflict

            var cleanup: ProjectFileCleanup? = null
            val result =
                try {
                    fileReferenceCoordinator.withReferenceLock {
                        cleanup =
                            captureProjectCleanup(id)
                                ?: return@withReferenceLock ProjectDeletionResult.ProjectUnavailable
                        transactionRunner.run {
                            deleteProjectInCurrentTransaction(id, discardActiveSession, expectedSession)
                        }
                    }
                } catch (cancelled: CancellationException) {
                    cleanup?.let { finishProjectDeletion(it, verifyDeletion = true) }
                    throw cancelled
                }
            if (result == ProjectDeletionResult.Deleted) {
                cleanup?.let { finishProjectDeletion(it) }
            }
            return result
        }

        private suspend fun deleteProjectInCurrentTransaction(
            id: Long,
            discardActiveSession: Boolean,
            expectedSession: ActiveWorkSession?,
        ): ProjectDeletionResult {
            val project = dao.getProject(id) ?: return ProjectDeletionResult.ProjectUnavailable
            val active = sessionDao.getActiveSession()
            if (active?.projectId == project.id) {
                if (!discardActiveSession || !active.matchesDecision(expectedSession)) {
                    return ProjectDeletionResult.NeedsActiveSessionDiscard(active.toDomain())
                }
                sessionDao.deleteActiveSession(active.sessionToken)
            }
            yarnCardRepository.clearLinkedProject(id)
            dao.delete(id)
            return ProjectDeletionResult.Deleted
        }

        private fun ActiveSessionEntity.matchesDecision(expected: ActiveWorkSession?): Boolean =
            expected != null &&
                projectId == expected.projectId &&
                sessionToken == expected.sessionToken &&
                recoveryIntervalToken == expected.recoveryIntervalToken

        private suspend fun captureProjectCleanup(id: Long): ProjectFileCleanup? {
            val project = dao.getProject(id) ?: return null
            val patternUris =
                (projectDocumentRepository.getDistinctUris(id) + listOfNotNull(project.patternUri))
                    .filter(String::isNotBlank)
                    .distinct()
            return ProjectFileCleanup(projectId = id, patternUris = patternUris)
        }

        private suspend fun finishProjectDeletion(
            cleanup: ProjectFileCleanup,
            verifyDeletion: Boolean = false,
        ) {
            withContext(NonCancellable) {
                if (verifyDeletion) {
                    val deleted =
                        withContext(ioDispatcher) {
                            runCatching { dao.getProject(cleanup.projectId) == null }.getOrDefault(false)
                        }
                    if (!deleted) return@withContext
                }
                try {
                    CounterWidgetState.refreshAll(context)
                } catch (_: Exception) {
                    // A widget refresh failure must not undo the result or skip file cleanup.
                }
                withContext(ioDispatcher) {
                    runCatching { photoStorage.deleteProjectPhotos(context, cleanup.projectId) }
                    runCatching { patternDocumentStorage.deleteProjectCaptureImages(context, cleanup.projectId) }
                    NotesDraftStorage.publicationLock.withLock {
                        runCatching { NotesDraftStorage.deleteProjectDrafts(context, cleanup.projectId) }
                    }
                }
                cleanup.patternUris.forEach { patternUri ->
                    runCatching { savedPatternRepository.deleteLocalPatternFileIfUnused(patternUri) }
                }
            }
        }

        private data class ProjectFileCleanup(
            val projectId: Long,
            val patternUris: List<String>,
        )

        // Session-metodit
        fun getSessionsForProject(projectId: Long): Flow<List<KnitSession>> =
            sessionDao.getSessionsForProject(projectId).toDomainSessions()

        fun getAllSessions(projectId: Long?): Flow<List<KnitSession>> =
            sessionDao.getAllSessions(projectId).toDomainSessions()

        /** Koostaa yhden eheän tilannekuvan säilyttämättä istuntohistoriaa muistissa. */
        @OptIn(ExperimentalCoroutinesApi::class)
        fun <T> observeSessionsForInsights(
            projectId: Long?,
            start: Long?,
            zone: ZoneId,
            create: (SessionInsightsFacts) -> T,
            accumulate: suspend (T, List<KnitSession>) -> Unit,
        ): Flow<T> =
            sessionDao
                .observeSessionChanges()
                .mapLatest {
                    transactionRunner.run {
                        val facts =
                            SessionInsightsFacts(
                                sessionDao.hasAnySessions(),
                                sessionDao.getSessionProjectActivity(projectId),
                            )
                        val firstSessionDate = if (start == null) firstInsightDate(projectId, zone) else null
                        val result = create(facts.copy(firstSessionDate = firstSessionDate))
                        var afterId = Long.MIN_VALUE
                        do {
                            currentCoroutineContext().ensureActive()
                            val batch =
                                when {
                                    projectId == null && start == null -> {
                                        sessionDao.getInsightSessionBatch(afterId)
                                    }

                                    projectId == null && start != null -> {
                                        sessionDao.getInsightSessionBatchSince(
                                            afterId,
                                            start,
                                        )
                                    }

                                    projectId != null && start == null -> {
                                        sessionDao.getProjectInsightSessionBatch(
                                            projectId,
                                            afterId,
                                        )
                                    }

                                    else -> {
                                        sessionDao.getProjectInsightSessionBatchSince(
                                            requireNotNull(projectId),
                                            afterId,
                                            requireNotNull(start),
                                        )
                                    }
                                }
                            if (batch.isEmpty()) break
                            accumulate(result, batch.map { it.toDomain() })
                            afterId = batch.last().id
                        } while (true)
                        result
                    }
                }.retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        private suspend fun firstInsightDate(
            projectId: Long?,
            fallbackZone: ZoneId,
        ): LocalDate? {
            val earliestStart = sessionDao.getFirstSessionStart(projectId) ?: return null
            val windowMillis = 36L * 60L * 60L * 1_000L
            val latestStart = earliestStart.coerceAtMost(Long.MAX_VALUE - windowMillis) + windowMillis
            var first: LocalDate? = null
            var afterId = Long.MIN_VALUE
            // Vyöhykkeet kattavat -18..+18 tuntia. Myöhemmät alut eivät voi edeltää näitä paikallispäiviä.
            do {
                currentCoroutineContext().ensureActive()
                val batch = sessionDao.getInsightFirstDateBatch(projectId, afterId, latestStart)
                if (batch.isEmpty()) break
                batch.forEach { row ->
                    val zone = row.zoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: fallbackZone
                    val date =
                        Instant
                            .ofEpochMilli(row.startedAt)
                            .atZone(zone)
                            .toLocalDate()
                    first = first?.let { minOf(it, date) } ?: date
                }
                afterId = batch.last().id
            } while (true)
            return first
        }

        suspend fun insertSession(session: KnitSession): Long =
            transactionRunner.run { insertCompletedSessionRow(session.toEntity()) }

        suspend fun deleteSession(id: Long) = sessionDao.deleteById(id)

        suspend fun getTotalMinutesForProject(projectId: Long): Int = sessionDao.getTotalMinutes(projectId)

        fun observeHasSessionsForProject(projectId: Long): Flow<Boolean> =
            sessionDao
                .observeSessionChanges()
                .map { sessionDao.hasSessions(projectId) }
                .retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        private suspend fun synchronizeActiveSession(
            now: SessionTimeSnapshot,
            expectedProjectId: Long? = null,
        ): ActiveSessionEntity? {
            val active = sessionDao.getActiveSession() ?: return null
            if (expectedProjectId != null && active.projectId != expectedProjectId) return null
            if (active.recoveryReason != null && active.recoveryIntervalToken != null) return active
            if (
                active.recoveryReason != null ||
                active.sessionToken.isBlank() ||
                active.projectId <= 0L ||
                runCatching { ZoneId.of(active.startZoneId) }.isFailure
            ) {
                val malformed =
                    active.copy(
                        recoveryReason = ActiveSessionRecoveryReason.INVALID_ANCHORS.name,
                        recoveryIntervalToken = UUID.randomUUID().toString(),
                        recoverySuggestedDurationSeconds = null,
                        recoveryPromptShown = false,
                        updatedAtWallMillis = now.wallClockMillis,
                    )
                sessionDao.updateActiveSession(malformed)
                return malformed
            }
            return when (val evaluation = evaluateActiveSessionTime(active.timingAnchors(), now)) {
                is ActiveSessionTimeEvaluation.Trusted -> {
                    active
                }

                is ActiveSessionTimeEvaluation.NeedsReview -> {
                    val recoveryBase =
                        if (evaluation.reason == ActiveSessionRecoveryReason.LONG_RUNNING) {
                            active.copy(
                                checkpointedDurationSeconds = active.reviewedDurationBaselineSeconds,
                                trustedLastObservedRow = active.reviewedLastObservedRow,
                                trustedRowsWorked = active.reviewedRowsWorked,
                                pendingRowsWorked =
                                    saturatingRows(
                                        active.trustedRowsWorked,
                                        active.pendingRowsWorked,
                                    ) - active.reviewedRowsWorked,
                                unreviewedRowsWorked = 0,
                            )
                        } else {
                            active
                        }
                    val recovery =
                        recoveryBase.copy(
                            recoveryReason = evaluation.reason.name,
                            recoveryIntervalToken = UUID.randomUUID().toString(),
                            recoverySuggestedDurationSeconds = evaluation.suggestedPendingDurationSeconds,
                            recoveryPromptShown = false,
                            updatedAtWallMillis = now.wallClockMillis,
                        )
                    sessionDao.updateActiveSession(recovery)
                    recovery
                }
            }
        }

        private suspend fun checkpointTrustedSession(
            active: ActiveSessionEntity,
            now: SessionTimeSnapshot,
        ): ActiveSessionEntity {
            if (active.recoveryReason != null) return active
            return when (val evaluation = evaluateActiveSessionTime(active.timingAnchors(), now)) {
                is ActiveSessionTimeEvaluation.NeedsReview -> {
                    synchronizeActiveSession(now) ?: active
                }

                is ActiveSessionTimeEvaluation.Trusted -> {
                    val remainingMillis =
                        (now.elapsedRealtimeMillis - active.segmentStartedElapsedRealtimeMillis) % 1_000L
                    val updated =
                        active.copy(
                            checkpointedDurationSeconds = evaluation.totalDurationSeconds,
                            segmentStartedAtWallMillis = now.wallClockMillis - remainingMillis,
                            segmentStartedElapsedRealtimeMillis = now.elapsedRealtimeMillis - remainingMillis,
                            bootCount = now.bootCount,
                            updatedAtWallMillis = now.wallClockMillis,
                        )
                    sessionDao.updateActiveSession(updated)
                    updated
                }
            }
        }

        private suspend fun checkpointActiveSessionForRowChange(
            projectId: Long,
            newRow: Int,
            undoneReset: Boolean,
            undoHistory: CounterHistoryEntity?,
            restrictSessionToProject: Boolean,
        ) {
            val now = sessionTimeSource.snapshot()
            val synchronized =
                synchronizeActiveSession(now, projectId.takeIf { restrictSessionToProject })
                    ?.takeIf { it.projectId == projectId }
            if (undoHistory == null) {
                val snapshot = synchronized?.let(CounterSessionUndo::capture)?.encode()
                dao.updateLatestHistorySessionUndo(projectId, snapshot ?: CounterSessionUndo.outsideSessionSnapshot)
            }
            if (synchronized == null) return
            if (undoHistory != null && restoreSessionRowsForUndo(synchronized, now, newRow, undoHistory)) {
                return
            }
            val delta = newRow.toLong() - synchronized.lastObservedRow.toLong()
            if (synchronized.recoveryReason != null) {
                val pendingRowsWorked =
                    if (undoneReset) {
                        positiveRowDelta(synchronized.trustedLastObservedRow, newRow)
                    } else {
                        val acceptedRows =
                            saturatingRows(synchronized.trustedRowsWorked, synchronized.pendingRowsWorked)
                        adjustRowsWorked(acceptedRows, delta) - synchronized.trustedRowsWorked
                    }
                sessionDao.updateActiveSession(
                    synchronized.copy(
                        lastObservedRow = newRow,
                        pendingRowsWorked = pendingRowsWorked,
                        updatedAtWallMillis = now.wallClockMillis,
                    ),
                )
                return
            }
            val checkpointed = checkpointTrustedSession(synchronized, now)
            val trustedRowsWorked =
                if (undoneReset) {
                    saturatingRows(
                        checkpointed.reviewedRowsWorked,
                        positiveRowDelta(checkpointed.reviewedLastObservedRow, newRow),
                    )
                } else {
                    adjustRowsWorked(checkpointed.trustedRowsWorked, delta)
                }
            sessionDao.updateActiveSession(
                checkpointed.copy(
                    lastObservedRow = newRow,
                    trustedLastObservedRow = newRow,
                    trustedRowsWorked = trustedRowsWorked,
                    unreviewedRowsWorked = trustedRowsWorked - checkpointed.reviewedRowsWorked,
                    updatedAtWallMillis = now.wallClockMillis,
                ),
            )
        }

        private suspend fun restoreSessionRowsForUndo(
            active: ActiveSessionEntity,
            now: SessionTimeSnapshot,
            newRow: Int,
            undoHistory: CounterHistoryEntity,
        ): Boolean {
            val snapshot = undoHistory.sessionUndoJson?.let(CounterSessionUndo::decodeOrNull)
            val checkpointed = checkpointTrustedSession(active, now)
            val restored = snapshot?.restoreRows(checkpointed)
            val changeBeforeSession =
                snapshot?.let { it.sessionToken != active.sessionToken }
                    ?: (undoHistory.timestamp < active.startedAtWallMillis)
            val updated =
                when {
                    restored != null -> {
                        restored
                    }

                    changeBeforeSession -> {
                        checkpointed.copy(
                            trustedLastObservedRow =
                                if (checkpointed.recoveryReason == null) {
                                    newRow
                                } else {
                                    checkpointed.trustedLastObservedRow
                                },
                        )
                    }

                    else -> {
                        return false
                    }
                }
            sessionDao.updateActiveSession(
                updated.copy(lastObservedRow = newRow, updatedAtWallMillis = now.wallClockMillis),
            )
            return true
        }

        private suspend fun saveAndDeleteActiveSession(
            active: ActiveSessionEntity,
            now: SessionTimeSnapshot,
        ): Long? {
            val evaluation = evaluateActiveSessionTime(active.timingAnchors(), now)
            val trusted = evaluation as? ActiveSessionTimeEvaluation.Trusted
            val completedSessionId =
                insertCompletedSession(
                    active = active,
                    durationSeconds = trusted?.totalDurationSeconds ?: active.checkpointedDurationSeconds,
                    rowsWorked = active.trustedRowsWorked,
                    endRow = active.trustedLastObservedRow,
                )
            sessionDao.deleteActiveSession(active.sessionToken)
            return completedSessionId
        }

        private suspend fun insertCompletedSession(
            active: ActiveSessionEntity,
            durationSeconds: Long,
            rowsWorked: Int,
            endRow: Int,
        ): Long? {
            val safeDuration = durationSeconds.coerceAtLeast(0L)
            val safeRows = rowsWorked.coerceAtLeast(0)
            if (safeDuration < 1L && safeRows == 0) return null
            val durationMinutes =
                saturatingAdd(safeDuration, 59L)
                    .div(60L)
                    .coerceAtMost(Int.MAX_VALUE.toLong())
                    .toInt()
            val durationMillis =
                if (safeDuration > Long.MAX_VALUE / 1_000L) Long.MAX_VALUE else safeDuration * 1_000L
            val endedAt = saturatingAdd(active.startedAtWallMillis.coerceAtLeast(0L), durationMillis)
            return insertCompletedSessionRow(
                SessionEntity(
                    projectId = active.projectId,
                    startedAt = active.startedAtWallMillis.coerceAtLeast(0L),
                    endedAt = endedAt,
                    startRow = active.startRow,
                    endRow = endRow,
                    durationMinutes = durationMinutes,
                    durationSeconds = safeDuration,
                    rowsWorked = safeRows,
                    zoneId = active.startZoneId,
                    counterUnit = active.counterUnit,
                ),
            )
        }

        private suspend fun insertCompletedSessionRow(session: SessionEntity): Long {
            if (sessionDao.countCompletedSessions() >= MAX_COMPLETED_SESSIONS) {
                throw SessionHistoryLimitReachedException()
            }
            return sessionDao.insert(session)
        }

        private suspend fun createStartedSession(
            project: CounterProject,
            now: SessionTimeSnapshot,
        ): StartSessionResult.Started {
            if (sessionDao.countCompletedSessions() >= MAX_COMPLETED_SESSIONS) {
                throw SessionHistoryLimitReachedException()
            }
            val startRow = project.count
            val session =
                ActiveSessionEntity(
                    sessionToken = UUID.randomUUID().toString(),
                    projectId = project.id,
                    counterUnit = CounterValueFormatter.mainCounterLabel(project).encodeSessionUnit(),
                    startedAtWallMillis = now.wallClockMillis,
                    startZoneId = now.zoneId,
                    startRow = startRow,
                    lastObservedRow = startRow,
                    trustedLastObservedRow = startRow,
                    trustedRowsWorked = 0,
                    pendingRowsWorked = 0,
                    reviewedRowsWorked = 0,
                    reviewedLastObservedRow = startRow,
                    unreviewedRowsWorked = 0,
                    checkpointedDurationSeconds = 0L,
                    reviewedDurationBaselineSeconds = 0L,
                    segmentStartedAtWallMillis = now.wallClockMillis,
                    segmentStartedElapsedRealtimeMillis = now.elapsedRealtimeMillis,
                    bootCount = now.bootCount,
                    recoveryReason = null,
                    recoveryIntervalToken = null,
                    recoverySuggestedDurationSeconds = null,
                    recoveryPromptShown = false,
                    updatedAtWallMillis = now.wallClockMillis,
                )
            sessionDao.insertActiveSession(session)
            return StartSessionResult.Started((synchronizeActiveSession(now) ?: session).toDomain())
        }

        private fun ActiveSessionEntity.timingAnchors() =
            ActiveSessionTimingAnchors(
                segmentStartedAtWallMillis = segmentStartedAtWallMillis,
                segmentStartedElapsedRealtimeMillis = segmentStartedElapsedRealtimeMillis,
                bootCount = bootCount,
                checkpointedDurationSeconds = checkpointedDurationSeconds,
                reviewedDurationBaselineSeconds = reviewedDurationBaselineSeconds,
            )

        private fun adjustRowsWorked(
            current: Int,
            delta: Long,
        ): Int =
            (current.toLong() + delta)
                .coerceIn(0L, Int.MAX_VALUE.toLong())
                .toInt()

        private fun positiveRowDelta(
            previous: Int,
            current: Int,
        ): Int =
            (current.toLong() - previous.toLong())
                .coerceIn(0L, Int.MAX_VALUE.toLong())
                .toInt()

        private fun saturatingRows(
            trusted: Int,
            pending: Int,
        ): Int =
            (trusted.toLong() + pending.toLong())
                .coerceIn(0L, Int.MAX_VALUE.toLong())
                .toInt()

        private fun canRepresentCompletedDuration(
            startedAtWallMillis: Long,
            durationSeconds: Long,
        ): Boolean {
            if (startedAtWallMillis < 0L || durationSeconds < 0L || durationSeconds > Long.MAX_VALUE / 1_000L) {
                return false
            }
            return startedAtWallMillis <= Long.MAX_VALUE - durationSeconds * 1_000L
        }

        private suspend fun <T> runSessionMutation(
            persistenceFailure: T,
            historyLimitReached: T? = null,
            block: suspend () -> T,
        ): T =
            try {
                transactionRunner.run(block)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: SessionHistoryLimitReachedException) {
                historyLimitReached ?: persistenceFailure
            } catch (_: Exception) {
                persistenceFailure
            }

        private fun Flow<List<SessionEntity>>.toDomainSessions(): Flow<List<KnitSession>> =
            distinctUntilChanged()
                .map { sessions -> sessions.map { it.toDomain() } }
                .flowOn(ioDispatcher)
                .retryOnRepositoryReadFailure()
    }

internal fun mergeProjectNotes(
    baseNotes: String,
    requestedNotes: String,
    currentNotes: String,
): String {
    if (currentNotes == baseNotes || currentNotes == requestedNotes) return requestedNotes
    if (requestedNotes == baseNotes) return currentNotes
    val mergedDeletion = mergeDeletedNoteBlocks(baseNotes, requestedNotes, currentNotes)
    return when {
        mergedDeletion != null -> {
            mergedDeletion
        }

        currentNotes.containsMergedNoteBlock(requestedNotes) -> {
            currentNotes
        }

        requestedNotes.containsMergedNoteBlock(currentNotes) -> {
            requestedNotes
        }

        baseNotes.isEmpty() -> {
            combineNoteBlocks(requestedNotes, currentNotes)
        }

        else -> {
            mergeIndependentNoteLines(baseNotes, requestedNotes, currentNotes)
                ?: mergeNoteSuffixes(baseNotes, requestedNotes, currentNotes)
        }
    }
}

private fun mergeIndependentNoteLines(
    base: String,
    requested: String,
    current: String,
): String? {
    val baseLines = base.split('\n')
    val requestedLines = requested.split('\n')
    val currentLines = current.split('\n')
    if (baseLines.size != requestedLines.size || baseLines.size != currentLines.size) {
        return mergeDisjointNoteRanges(baseLines, requestedLines, currentLines)
    }

    val merged =
        baseLines.mapIndexed { index, original ->
            val local = requestedLines[index]
            val stored = currentLines[index]
            when {
                local == original -> stored
                stored == original || stored == local -> local
                else -> return null
            }
        }
    return merged.joinToString("\n")
}

private data class NoteLineChange(
    val start: Int,
    val end: Int,
    val replacement: List<String>,
)

private fun mergeDisjointNoteRanges(
    base: List<String>,
    requested: List<String>,
    current: List<String>,
): String? {
    val changes = listOf(changedNoteLines(base, requested), changedNoteLines(base, current))
    val (first, second) = changes.sortedWith(compareBy(NoteLineChange::start, NoteLineChange::end))
    if (first.end > second.start || (first.start == second.start && first.end == second.end)) return null
    return buildList {
        addAll(base.subList(0, first.start))
        addAll(first.replacement)
        addAll(base.subList(first.end, second.start))
        addAll(second.replacement)
        addAll(base.subList(second.end, base.size))
    }.joinToString("\n")
}

private fun changedNoteLines(
    base: List<String>,
    edited: List<String>,
): NoteLineChange {
    val shorterSize = minOf(base.size, edited.size)
    var start = 0
    while (start < shorterSize && base[start] == edited[start]) start++
    var suffix = 0
    while (start + suffix < shorterSize && base[base.lastIndex - suffix] == edited[edited.lastIndex - suffix]) suffix++
    return NoteLineChange(start, base.size - suffix, edited.subList(start, edited.size - suffix))
}

private fun mergeNoteSuffixes(
    baseNotes: String,
    requestedNotes: String,
    currentNotes: String,
): String {
    val requestedSuffix = requestedNotes.removeKnownPrefix(baseNotes)
    val currentSuffix = currentNotes.removeKnownPrefix(baseNotes)

    if (requestedSuffix != null && currentSuffix != null) {
        if (requestedSuffix.startsWith(currentSuffix)) return requestedNotes
        if (currentSuffix.startsWith(requestedSuffix)) return currentNotes
    }
    return when {
        requestedSuffix != null -> currentNotes + requestedSuffix
        currentSuffix != null -> requestedNotes + currentSuffix
        else -> combineNoteBlocks(requestedNotes, currentNotes)
    }
}

private fun mergeDeletedNoteBlocks(
    base: String,
    requested: String,
    current: String,
): String? {
    if (base.isEmpty()) return null
    val baseBlocks = base.split(MERGED_NOTES_SEPARATOR)
    return applyNoteBlockDeletion(base, baseBlocks, requested, current)
        ?: applyNoteBlockDeletion(base, baseBlocks, current, requested)
}

private fun applyNoteBlockDeletion(
    baseText: String,
    base: List<String>,
    edited: String,
    other: String,
): String? {
    val kept = if (edited.isEmpty()) emptyList() else edited.split(MERGED_NOTES_SEPARATOR)
    if (kept.size >= base.size) return null
    val retained = retainedNoteBlocks(base, kept) ?: return null
    val suffix = other.removeKnownPrefix(baseText)
    if (suffix != null && suffix.startsWithLineBreak() && !suffix.startsWith(MERGED_NOTES_SEPARATOR)) {
        return edited + suffix
    }
    val otherBlocks = other.split(MERGED_NOTES_SEPARATOR)
    val otherRetained = retainedNoteBlocks(base, otherBlocks)
    if (otherRetained != null) {
        return base
            .filterIndexed { index, _ -> retained[index] && otherRetained[index] }
            .joinToString(MERGED_NOTES_SEPARATOR)
    }

    var baseIndex = 0
    val merged =
        otherBlocks.filter { block ->
            block != base.getOrNull(baseIndex) || retained[baseIndex++]
        }
    return if (baseIndex == base.size) {
        merged.joinToString(MERGED_NOTES_SEPARATOR)
    } else {
        var prefix = 0
        while (prefix < minOf(base.size, otherBlocks.size) && base[prefix] == otherBlocks[prefix]) prefix++
        val suffix = alignNoteBlockSuffix(base, otherBlocks, prefix, retained)
        val middle = base.subList(prefix, base.size - suffix)
        val middleKept = middle.filterIndexed { index, _ -> retained[prefix + index] }
        val mergedMiddle =
            mergeNoteBlockCounts(
                middle,
                middleKept,
                otherBlocks.subList(
                    prefix,
                    otherBlocks.size - suffix,
                ),
            )
        (
            base.take(prefix).filterIndexed { index, _ -> retained[index] } +
                mergedMiddle + base.takeLast(suffix).filterIndexed { index, _ -> retained[base.size - suffix + index] }
        ).joinToString(MERGED_NOTES_SEPARATOR)
    }
}

private fun alignNoteBlockSuffix(
    base: List<String>,
    other: List<String>,
    prefix: Int,
    retained: BooleanArray,
): Int {
    val limit = minOf(base.size, other.size) - prefix
    var suffix = 0
    while (suffix < limit && base[base.lastIndex - suffix] == other[other.lastIndex - suffix]) suffix++
    val boundary = base.size - suffix
    if (suffix == 0 || boundary == prefix || base[boundary - 1] != base[boundary]) return suffix

    // The local subsequence keeps the earliest copies in a run of identical blocks.
    // If only its tail matches, assign those kept copies to the matching tail first.
    val block = base[boundary]
    var start = boundary - 1
    while (start > prefix && base[start - 1] == block) start--
    var end = boundary + 1
    while (end < base.size && base[end] == block) end++
    retained.reverse(start, end)
    return suffix
}

private fun String.startsWithLineBreak(): Boolean = firstOrNull() == '\n' || firstOrNull() == '\r'

private fun retainedNoteBlocks(
    base: List<String>,
    edited: List<String>,
): BooleanArray? {
    var next = 0
    val retained =
        BooleanArray(base.size) { index ->
            val matches = base[index] == edited.getOrNull(next)
            if (matches) next++
            matches
        }
    return retained.takeIf { next == edited.size }
}

private fun mergeNoteBlockCounts(
    base: List<String>,
    kept: List<String>,
    other: List<String>,
): List<String> {
    val baseCounts = base.groupingBy { it }.eachCount()
    val keptCounts = kept.groupingBy { it }.eachCount()
    val remaining =
        other
            .groupingBy { it }
            .eachCount()
            .mapValues { (block, count) ->
                val added = (count - baseCounts.getOrDefault(block, 0)).coerceAtLeast(0)
                minOf(count, keptCounts.getOrDefault(block, 0) + added)
            }.toMutableMap()
    return other
        .filter { block ->
            val count = remaining.getValue(block)
            if (count > 0) remaining[block] = count - 1
            count > 0
        }
}

private fun String.removeKnownPrefix(prefix: String): String? =
    if (startsWith(prefix)) {
        removePrefix(prefix)
    } else {
        null
    }

private fun combineNoteBlocks(
    primary: String,
    secondary: String,
): String =
    when {
        primary.isBlank() -> secondary
        secondary.isBlank() -> primary
        else -> "$primary$MERGED_NOTES_SEPARATOR$secondary"
    }

private fun String.containsMergedNoteBlock(block: String): Boolean =
    block.isNotEmpty() && split(MERGED_NOTES_SEPARATOR).any { it == block }

private const val MERGED_NOTES_SEPARATOR = "\n\n---\n\n"

data class SessionInsightsFacts(
    val hasAnySessionData: Boolean,
    val projects: List<SessionProjectActivity>,
    val firstSessionDate: LocalDate? = null,
)
