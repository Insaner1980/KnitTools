package com.finnvek.knittools.repository

import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ProjectDocumentDao
import com.finnvek.knittools.data.local.ProjectDocumentEntity
import com.finnvek.knittools.data.local.ProjectDocumentProgress
import com.finnvek.knittools.data.local.distinctSqliteQueryChunks
import com.finnvek.knittools.data.local.toDomain
import com.finnvek.knittools.domain.model.DEFAULT_READING_GUIDE_FRACTION
import com.finnvek.knittools.domain.model.DEFAULT_READING_LINE_Y_FRACTION
import com.finnvek.knittools.domain.model.PROJECT_DOCUMENT_LABEL_MAX_LENGTH
import com.finnvek.knittools.domain.model.PatternAnnotationDocumentKey
import com.finnvek.knittools.domain.model.PatternDisplayNames
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.domain.model.ProjectDocumentLabelValidation
import com.finnvek.knittools.domain.model.inDocumentOrder
import com.finnvek.knittools.domain.model.sanitizeReadingGuideFraction
import com.finnvek.knittools.domain.model.sanitizeReadingLineYFraction
import com.finnvek.knittools.domain.model.takeWithoutSplittingSurrogatePair
import com.finnvek.knittools.domain.model.validateProjectDocumentLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ProjectDocumentMutationResult {
    data class Added(
        val document: ProjectDocument,
    ) : ProjectDocumentMutationResult

    data object AlreadyAttached : ProjectDocumentMutationResult

    data object DuplicateUri : ProjectDocumentMutationResult

    data object DuplicateDocumentKey : ProjectDocumentMutationResult

    data object MissingProject : ProjectDocumentMutationResult

    data object MissingDocument : ProjectDocumentMutationResult

    data object MissingSavedPattern : ProjectDocumentMutationResult

    data object MetadataOnlyPattern : ProjectDocumentMutationResult

    data object PdfUnavailable : ProjectDocumentMutationResult

    data object InvalidLabel : ProjectDocumentMutationResult

    data object StaleAction : ProjectDocumentMutationResult

    data object PrimaryChanged : ProjectDocumentMutationResult

    data object Reordered : ProjectDocumentMutationResult

    data object Renamed : ProjectDocumentMutationResult

    data object Selected : ProjectDocumentMutationResult

    data class Removed(
        val document: ProjectDocument,
        val newPrimary: ProjectDocument?,
    ) : ProjectDocumentMutationResult

    data object ViewerStateUpdated : ProjectDocumentMutationResult

    data object PersistenceFailure : ProjectDocumentMutationResult
}

internal sealed interface SavedPatternDocumentPreparation {
    data object AlreadyAttached : SavedPatternDocumentPreparation

    data object MissingSavedPattern : SavedPatternDocumentPreparation

    data object MetadataOnlyPattern : SavedPatternDocumentPreparation

    data object PdfUnavailable : SavedPatternDocumentPreparation

    data class Ready(
        val localPdfUri: String,
    ) : SavedPatternDocumentPreparation
}

@Singleton
// Dokumenttien järjestys-, primääri- ja tiedostoinvariantit kuuluvat samaan repository-rajaan.
@Suppress("TooManyFunctions")
class ProjectDocumentRepository
    @Inject
    constructor(
        private val documentDao: ProjectDocumentDao,
        private val projectDao: CounterProjectDao,
        private val savedPatternRepository: SavedPatternRepository,
        private val layerRepository: PatternAnnotationLayerRepository,
        private val transactionRunner: DatabaseTransactionRunner,
        private val fileAvailability: ProjectDocumentFileAvailability,
        private val fileReferenceCoordinator: PatternFileReferenceCoordinator = PatternFileReferenceCoordinator(),
    ) {
        private val removal = Removal()

        fun observeDocuments(projectId: Long): Flow<List<ProjectDocument>> =
            documentDao
                .observeForProject(projectId)
                .map { rows -> rows.map(ProjectDocumentEntity::toDomain).inDocumentOrder() }
                .retryOnRepositoryReadFailure()

        fun observeActiveDocument(projectId: Long): Flow<ProjectDocument?> =
            documentDao
                .observeActiveDocument(projectId)
                .map { it?.toDomain() }
                .retryOnRepositoryReadFailure()

        internal fun observeAutomaticPageChanges(projectId: Long): Flow<ProjectDocumentProgress> =
            flow {
                var previous: ProjectDocumentProgress? = null
                documentDao.observeActiveDocumentProgress(projectId).collect { current ->
                    val before = previous
                    previous = current
                    if (before == null || current == null || before.documentId != current.documentId) return@collect
                    if (current.followsCurrentRow &&
                        current.rowCount != before.rowCount &&
                        current.page != before.page
                    ) {
                        emit(current)
                    }
                }
            }.retryOnRepositoryReadFailure()

        fun observeDocuments(projectIds: List<Long>): Flow<Map<Long, List<ProjectDocument>>> {
            val idChunks = projectIds.distinctSqliteQueryChunks()
            if (idChunks.isEmpty()) return flowOf(emptyMap())
            val documentRows =
                if (idChunks.size == 1) {
                    documentDao.observeForProjects(idChunks.single())
                } else {
                    combine(idChunks.map(documentDao::observeForProjects)) { rowsByChunk ->
                        rowsByChunk.flatMap { rows -> rows }
                    }
                }
            return documentRows
                .map { rows ->
                    rows
                        .map(ProjectDocumentEntity::toDomain)
                        .groupBy(ProjectDocument::projectId)
                        .mapValues { (_, documents) -> documents.inDocumentOrder() }
                }.retryOnRepositoryReadFailure()
        }

        suspend fun getDocuments(projectId: Long): List<ProjectDocument> =
            documentDao.getForProject(projectId).map(ProjectDocumentEntity::toDomain).inDocumentOrder()

        suspend fun getDocuments(projectIds: List<Long>): Map<Long, List<ProjectDocument>> =
            projectIds
                .distinctSqliteQueryChunks()
                .flatMap { chunk -> documentDao.getForProjects(chunk) }
                .map(ProjectDocumentEntity::toDomain)
                .groupBy(ProjectDocument::projectId)
                .mapValues { (_, documents) -> documents.inDocumentOrder() }

        suspend fun getDocument(documentId: Long): ProjectDocument? = documentDao.getById(documentId)?.toDomain()

        suspend fun getPrimary(projectId: Long): ProjectDocument? = documentDao.getPrimary(projectId)?.toDomain()

        suspend fun getDistinctUris(projectId: Long): List<String> = documentDao.getDistinctUris(projectId)

        internal suspend fun getFirstProjectIdByUri(localPdfUri: String): Long? =
            documentDao.getFirstProjectIdByUri(localPdfUri.trim())

        suspend fun getActiveDocument(projectId: Long): ProjectDocument? {
            val activeKey = layerRepository.getActiveProjectLayer(projectId)?.owner?.documentKey
            return activeKey
                ?.let { documentDao.getByDocumentKey(projectId, it)?.toDomain() }
                ?: getPrimary(projectId)
        }

        suspend fun addSavedPattern(
            projectId: Long,
            savedPatternId: Long,
        ): ProjectDocumentMutationResult =
            mutation {
                fileReferenceCoordinator.withReferenceLock {
                    when (val preparation = prepareSavedPatternDocument(projectId, savedPatternId)) {
                        SavedPatternDocumentPreparation.AlreadyAttached -> {
                            ProjectDocumentMutationResult.AlreadyAttached
                        }

                        SavedPatternDocumentPreparation.MissingSavedPattern -> {
                            ProjectDocumentMutationResult.MissingSavedPattern
                        }

                        SavedPatternDocumentPreparation.MetadataOnlyPattern -> {
                            ProjectDocumentMutationResult.MetadataOnlyPattern
                        }

                        SavedPatternDocumentPreparation.PdfUnavailable -> {
                            ProjectDocumentMutationResult.PdfUnavailable
                        }

                        is SavedPatternDocumentPreparation.Ready -> {
                            transactionRunner.run {
                                addSavedPatternInCurrentTransaction(
                                    projectId = projectId,
                                    savedPatternId = savedPatternId,
                                    verifiedLocalPdfUri = preparation.localPdfUri,
                                )
                            }
                        }
                    }
                }
            }

        suspend fun addImportedPdf(
            projectId: Long,
            localPdfUri: String,
            label: String,
            documentKey: String? = null,
        ): ProjectDocumentMutationResult =
            mutation {
                fileReferenceCoordinator.withReferenceLock {
                    preflightImportedPdf(localPdfUri, label, documentKey)?.let { return@withReferenceLock it }
                    transactionRunner.run {
                        addImportedPdfInCurrentTransaction(projectId, localPdfUri, label, documentKey)
                    }
                }
            }

        internal suspend fun prepareSavedPatternDocument(
            projectId: Long,
            savedPatternId: Long,
        ): SavedPatternDocumentPreparation {
            if (documentDao.getBySavedPatternId(projectId, savedPatternId) != null) {
                return SavedPatternDocumentPreparation.AlreadyAttached
            }
            val pattern =
                savedPatternRepository.getById(savedPatternId)
                    ?: return SavedPatternDocumentPreparation.MissingSavedPattern
            val localPdfUri = pattern.localPdfUri?.trim().orEmpty()
            if (localPdfUri.isEmpty()) return SavedPatternDocumentPreparation.MetadataOnlyPattern
            if (!fileAvailability.isAvailable(localPdfUri)) return SavedPatternDocumentPreparation.PdfUnavailable
            return SavedPatternDocumentPreparation.Ready(localPdfUri)
        }

        internal suspend fun preflightImportedPdf(
            localPdfUri: String,
            label: String,
            documentKey: String? = null,
        ): ProjectDocumentMutationResult? {
            if (
                validateProjectDocumentLabel(label) !is ProjectDocumentLabelValidation.Valid ||
                (documentKey != null && documentKey.trim().isEmpty())
            ) {
                return ProjectDocumentMutationResult.InvalidLabel
            }
            val normalizedUri = localPdfUri.trim()
            return ProjectDocumentMutationResult.PdfUnavailable.takeIf {
                normalizedUri.isEmpty() || !fileAvailability.isAvailable(normalizedUri)
            }
        }

        internal suspend fun addSavedPatternInCurrentTransaction(
            projectId: Long,
            savedPatternId: Long,
            verifiedLocalPdfUri: String,
        ): ProjectDocumentMutationResult {
            if (documentDao.getBySavedPatternId(projectId, savedPatternId) != null) {
                return ProjectDocumentMutationResult.AlreadyAttached
            }
            val pattern =
                savedPatternRepository.getById(savedPatternId)
                    ?: return ProjectDocumentMutationResult.MissingSavedPattern
            val currentLocalPdfUri = pattern.localPdfUri?.trim().orEmpty()
            if (currentLocalPdfUri.isEmpty()) return ProjectDocumentMutationResult.MetadataOnlyPattern
            if (currentLocalPdfUri != verifiedLocalPdfUri) return ProjectDocumentMutationResult.PdfUnavailable
            return addDocumentInCurrentTransaction(
                projectId = projectId,
                savedPatternId = savedPatternId,
                localPdfUri = currentLocalPdfUri,
                label = pattern.name.trim().takeWithoutSplittingSurrogatePair(PROJECT_DOCUMENT_LABEL_MAX_LENGTH),
                documentKey = PatternAnnotationDocumentKey.savedPattern(savedPatternId),
            )
        }

        internal suspend fun hasSavedPatternDocumentInCurrentTransaction(
            projectId: Long,
            savedPatternId: Long,
        ): Boolean = documentDao.getBySavedPatternId(projectId, savedPatternId) != null

        @Suppress("ReturnCount") // Fail-fast-palautukset estävät osittaiset kirjoitukset transaktion sisällä.
        internal suspend fun addImportedPdfInCurrentTransaction(
            projectId: Long,
            localPdfUri: String,
            label: String,
            documentKey: String? = null,
            makeLabelUnique: Boolean = false,
        ): ProjectDocumentMutationResult {
            val validatedLabel = validateProjectDocumentLabel(label)
            val normalizedLabel =
                (validatedLabel as? ProjectDocumentLabelValidation.Valid)?.label
                    ?: return ProjectDocumentMutationResult.InvalidLabel
            val normalizedUri = localPdfUri.trim()
            val normalizedRequestedKey = documentKey?.trim()
            if (normalizedUri.isEmpty() || (documentKey != null && normalizedRequestedKey.isNullOrEmpty())) {
                return ProjectDocumentMutationResult.InvalidLabel
            }
            if (projectDao.getProject(projectId) == null) return ProjectDocumentMutationResult.MissingProject
            if (documentDao.getByUri(projectId, normalizedUri) != null) {
                return ProjectDocumentMutationResult.DuplicateUri
            }
            if (!normalizedRequestedKey.isNullOrEmpty() &&
                documentDao.getByDocumentKey(projectId, normalizedRequestedKey) != null
            ) {
                return ProjectDocumentMutationResult.DuplicateDocumentKey
            }
            val documentLabel =
                if (makeLabelUnique) {
                    PatternDisplayNames.uniqueDocumentLabel(
                        normalizedLabel,
                        documentDao.getForProject(projectId).map { it.label }.toSet(),
                    )
                } else {
                    normalizedLabel
                }
            val savedPatternId =
                savedPatternRepository.saveImportedPatternIfMissingInCurrentTransaction(normalizedUri, documentLabel)
                    ?: return ProjectDocumentMutationResult.PersistenceFailure
            val result =
                addDocumentInCurrentTransaction(
                    projectId = projectId,
                    savedPatternId = savedPatternId,
                    localPdfUri = normalizedUri,
                    label = documentLabel,
                    documentKey = normalizedRequestedKey ?: PatternAnnotationDocumentKey.savedPattern(savedPatternId),
                )
            if (result !is ProjectDocumentMutationResult.Added) abortMutation(result)
            return result
        }

        suspend fun rename(
            projectId: Long,
            documentId: Long,
            label: String,
        ): ProjectDocumentMutationResult {
            val validated = validateProjectDocumentLabel(label)
            if (validated !is ProjectDocumentLabelValidation.Valid) {
                return ProjectDocumentMutationResult.InvalidLabel
            }
            return mutation {
                val document =
                    ownedDocument(projectId, documentId)
                        ?: return@mutation ProjectDocumentMutationResult.MissingDocument
                val changed =
                    documentDao.updateLabel(
                        document.id,
                        projectId,
                        validated.label,
                        System.currentTimeMillis(),
                    )
                if (changed == 1) ProjectDocumentMutationResult.Renamed else ProjectDocumentMutationResult.StaleAction
            }
        }

        suspend fun moveEarlier(
            projectId: Long,
            documentId: Long,
        ): ProjectDocumentMutationResult = reorder(projectId, documentId, -1)

        suspend fun moveLater(
            projectId: Long,
            documentId: Long,
        ): ProjectDocumentMutationResult = reorder(projectId, documentId, 1)

        suspend fun setPrimary(
            projectId: Long,
            documentId: Long,
        ): ProjectDocumentMutationResult =
            mutation {
                transactionRunner.run {
                    val target =
                        ownedDocument(projectId, documentId)
                            ?: return@run ProjectDocumentMutationResult.MissingDocument
                    if (target.isPrimary) return@run ProjectDocumentMutationResult.PrimaryChanged
                    val now = System.currentTimeMillis()
                    if (documentDao.clearPrimary(projectId, now) != 1) {
                        abortMutation(ProjectDocumentMutationResult.StaleAction)
                    }
                    if (documentDao.setPrimary(documentId, projectId, now) != 1) {
                        abortMutation(ProjectDocumentMutationResult.StaleAction)
                    }
                    ProjectDocumentMutationResult.PrimaryChanged
                }
            }

        suspend fun select(
            projectId: Long,
            documentId: Long,
        ): ProjectDocumentMutationResult =
            mutation {
                val candidate =
                    ownedDocument(projectId, documentId)
                        ?: return@mutation ProjectDocumentMutationResult.MissingDocument
                if (!fileAvailability.isAvailable(candidate.localPdfUri)) {
                    return@mutation ProjectDocumentMutationResult.PdfUnavailable
                }
                transactionRunner.run {
                    val target =
                        ownedDocument(projectId, documentId)
                            ?: return@run ProjectDocumentMutationResult.MissingDocument
                    layerRepository.activateProjectLayerInTransaction(projectId, target.documentKey)
                    ProjectDocumentMutationResult.Selected
                }
            }

        suspend fun remove(
            projectId: Long,
            documentId: Long,
        ): ProjectDocumentMutationResult {
            var removedDuringTransaction: ProjectDocumentMutationResult.Removed? = null
            val result =
                try {
                    mutation {
                        val current = ownedDocument(projectId, documentId)
                        val key = current?.let { savedPatternRepository.pdfContentKey(it.localPdfUri) }
                        transactionRunner.run {
                            removal.run(projectId, documentId, current?.localPdfUri, key).also {
                                removedDuringTransaction = it as? ProjectDocumentMutationResult.Removed
                            }
                        }
                    }
                } catch (cancellation: CancellationException) {
                    // The transaction may have committed before the caller received its result.
                    removedDuringTransaction?.let { cleanUpRemovedDocument(it.document, verifyRemoval = true) }
                    throw cancellation
                }
            if (result is ProjectDocumentMutationResult.Removed) cleanUpRemovedDocument(result.document)
            return result
        }

        private suspend fun cleanUpRemovedDocument(
            document: ProjectDocument,
            verifyRemoval: Boolean = false,
        ) {
            withContext(NonCancellable) {
                try {
                    if (verifyRemoval && ownedDocument(document.projectId, document.id) != null) return@withContext
                    savedPatternRepository.deleteLocalPatternFileIfUnused(document.localPdfUri)
                } catch (_: Exception) {
                    // Cleanup failure must not change the committed removal result.
                }
            }
        }

        @Suppress("kotlin:S107") // Repository välittää yhden dokumenttitilan kentät atomisesti DAO:lle.
        suspend fun updateViewerState(
            projectId: Long,
            documentId: Long,
            currentPage: Int,
            rowMapping: String?,
            readingLineEnabled: Boolean,
            readingLineYFraction: Float,
            readingLineFollowCurrentRow: Boolean,
            verticalReadingGuideEnabled: Boolean,
            verticalReadingGuideXFraction: Float,
        ): ProjectDocumentMutationResult =
            mutation {
                val changed =
                    documentDao.updateViewerState(
                        documentId = documentId,
                        projectId = projectId,
                        currentPage = currentPage.coerceAtLeast(0),
                        rowMapping = rowMapping,
                        readingLineEnabled = readingLineEnabled,
                        readingLineYFraction = sanitizeReadingLineYFraction(readingLineYFraction),
                        readingLineFollowCurrentRow = readingLineFollowCurrentRow,
                        verticalReadingGuideEnabled = verticalReadingGuideEnabled,
                        verticalReadingGuideXFraction = sanitizeReadingGuideFraction(verticalReadingGuideXFraction),
                        updatedAt = System.currentTimeMillis(),
                    )
                if (changed == 1) {
                    ProjectDocumentMutationResult.ViewerStateUpdated
                } else {
                    ProjectDocumentMutationResult.MissingDocument
                }
            }

        suspend fun isAvailable(document: ProjectDocument): Boolean = fileAvailability.isAvailable(document.localPdfUri)

        suspend fun updateViewerStateInTransaction(document: ProjectDocument): Boolean =
            documentDao.updateViewerState(
                documentId = document.id,
                projectId = document.projectId,
                currentPage = document.currentPage.coerceAtLeast(0),
                rowMapping = document.rowMapping,
                readingLineEnabled = document.readingLineEnabled,
                readingLineYFraction = sanitizeReadingLineYFraction(document.readingLineYFraction),
                readingLineFollowCurrentRow = document.readingLineFollowCurrentRow,
                verticalReadingGuideEnabled = document.verticalReadingGuideEnabled,
                verticalReadingGuideXFraction = sanitizeReadingGuideFraction(document.verticalReadingGuideXFraction),
                updatedAt = System.currentTimeMillis(),
            ) == 1

        @Suppress("ReturnCount", "kotlin:S3776") // Lisäys kirjoittaa primääridokumentin invariantit yhdessä.
        private suspend fun addDocumentInCurrentTransaction(
            projectId: Long,
            savedPatternId: Long?,
            localPdfUri: String,
            label: String,
            documentKey: String,
        ): ProjectDocumentMutationResult {
            val validated = validateProjectDocumentLabel(label)
            val normalizedUri = localPdfUri.trim()
            val normalizedKey = documentKey.trim()
            if (validated !is ProjectDocumentLabelValidation.Valid ||
                normalizedUri.isEmpty() ||
                normalizedKey.isEmpty()
            ) {
                return ProjectDocumentMutationResult.InvalidLabel
            }
            if (projectDao.getProject(projectId) == null) {
                return ProjectDocumentMutationResult.MissingProject
            }
            if (savedPatternId != null && documentDao.getBySavedPatternId(projectId, savedPatternId) != null) {
                return ProjectDocumentMutationResult.AlreadyAttached
            }
            if (documentDao.getByUri(projectId, normalizedUri) != null) {
                return ProjectDocumentMutationResult.DuplicateUri
            }
            if (documentDao.getByDocumentKey(projectId, normalizedKey) != null) {
                return ProjectDocumentMutationResult.DuplicateDocumentKey
            }
            val highestSortOrder = documentDao.getHighestSortOrder(projectId)
            val isFirstDocument = highestSortOrder == null
            val nextSortOrder =
                ((highestSortOrder ?: -1).toLong() + 1L)
                    .coerceIn(0L, Int.MAX_VALUE.toLong())
                    .toInt()
            val now = System.currentTimeMillis()
            val entity =
                ProjectDocumentEntity(
                    projectId = projectId,
                    savedPatternId = savedPatternId,
                    documentKey = normalizedKey,
                    label = validated.label,
                    localPdfUri = normalizedUri,
                    sortOrder = nextSortOrder,
                    isPrimary = isFirstDocument,
                    currentPage = 0,
                    rowMapping = null,
                    readingLineEnabled = false,
                    readingLineYFraction = DEFAULT_READING_LINE_Y_FRACTION,
                    readingLineFollowCurrentRow = true,
                    verticalReadingGuideEnabled = false,
                    verticalReadingGuideXFraction = DEFAULT_READING_GUIDE_FRACTION,
                    createdAt = now,
                    updatedAt = now,
                )
            val id = documentDao.insert(entity)
            if (documentDao.preferredImportKeys(projectId).any { it.startsWith("pdf-sha256:") }) {
                val previous = savedPatternRepository.pdfContentKey(normalizedUri)
                if (!previous.isNullOrBlank() && previous != normalizedKey) {
                    layerRepository.rekeyProjectDocumentInTransaction(projectId, previous, normalizedKey)
                }
            }
            if (isFirstDocument) {
                layerRepository.activateProjectLayerInTransaction(projectId, normalizedKey)
            }
            return ProjectDocumentMutationResult.Added(entity.copy(id = id).toDomain())
        }

        private suspend fun reorder(
            projectId: Long,
            documentId: Long,
            direction: Int,
        ): ProjectDocumentMutationResult =
            mutation {
                transactionRunner.run {
                    val ordered =
                        documentDao.getForProject(projectId).map(ProjectDocumentEntity::toDomain).inDocumentOrder()
                    val currentIndex = ordered.indexOfFirst { it.id == documentId }
                    if (currentIndex < 0) return@run ProjectDocumentMutationResult.MissingDocument
                    val targetIndex = currentIndex + direction
                    if (targetIndex !in ordered.indices) return@run ProjectDocumentMutationResult.StaleAction
                    val reordered = ordered.toMutableList()
                    val current = reordered.removeAt(currentIndex)
                    reordered.add(targetIndex, current)
                    val now = System.currentTimeMillis()
                    reordered.forEachIndexed { index, document ->
                        if (document.sortOrder != index &&
                            documentDao.updateSortOrder(document.id, projectId, index, now) != 1
                        ) {
                            abortMutation(ProjectDocumentMutationResult.StaleAction)
                        }
                    }
                    ProjectDocumentMutationResult.Reordered
                }
            }

        private suspend fun ownedDocument(
            projectId: Long,
            documentId: Long,
        ): ProjectDocument? = documentDao.getById(documentId)?.takeIf { it.projectId == projectId }?.toDomain()

        private suspend fun mutation(
            block: suspend () -> ProjectDocumentMutationResult,
        ): ProjectDocumentMutationResult =
            try {
                block()
            } catch (aborted: MutationAborted) {
                aborted.result
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                ProjectDocumentMutationResult.PersistenceFailure
            }

        private fun abortMutation(result: ProjectDocumentMutationResult): Nothing = throw MutationAborted(result)

        private inner class Removal {
            suspend fun run(
                projectId: Long,
                documentId: Long,
                expectedUri: String?,
                contentKey: String?,
            ): ProjectDocumentMutationResult {
                val target =
                    ownedDocument(projectId, documentId)
                        ?: return ProjectDocumentMutationResult.MissingDocument
                if (target.localPdfUri != expectedUri) return ProjectDocumentMutationResult.StaleAction
                val remaining =
                    documentDao
                        .getForProject(projectId)
                        .filterNot { it.id == documentId }
                        .map(ProjectDocumentEntity::toDomain)
                        .inDocumentOrder()
                val fallback = remaining.firstOrNull()
                val now = System.currentTimeMillis()
                updatePrimary(target, fallback, now)
                updateActiveLayer(target, fallback)
                if (contentKey.isNullOrBlank()) {
                    preserveLegacyLayerForReattachment(target)
                } else {
                    layerRepository.rekeyProjectDocumentInTransaction(projectId, target.documentKey, contentKey)
                }
                projectDao.clearLegacyPatternUriIfMatching(projectId, target.localPdfUri)
                if (documentDao.delete(documentId, projectId) != 1) {
                    abortMutation(ProjectDocumentMutationResult.StaleAction)
                }
                normalizeOrder(projectId, remaining, now)
                return ProjectDocumentMutationResult.Removed(target, documentDao.getPrimary(projectId)?.toDomain())
            }

            private suspend fun preserveLegacyLayerForReattachment(target: ProjectDocument) {
                if (target.documentKey != PatternAnnotationDocumentKey.legacyProject(target.projectId)) return
                val matchingSavedPattern =
                    target.savedPatternId
                        ?.let { savedPatternRepository.getById(it) }
                        ?.takeIf { it.localPdfUri == target.localPdfUri }
                val savedId =
                    matchingSavedPattern?.id
                        ?: savedPatternRepository.findSavedPatternIdByLocalPdfUri(target.localPdfUri)
                        ?: return
                layerRepository.rekeyProjectDocumentInTransaction(
                    target.projectId,
                    target.documentKey,
                    PatternAnnotationDocumentKey.savedPattern(savedId),
                )
            }

            private suspend fun updatePrimary(
                target: ProjectDocument,
                fallback: ProjectDocument?,
                updatedAt: Long,
            ) {
                if (!target.isPrimary) return
                if (documentDao.clearPrimary(target.projectId, updatedAt) != 1) {
                    abortMutation(ProjectDocumentMutationResult.StaleAction)
                }
                if (fallback != null && documentDao.setPrimary(fallback.id, target.projectId, updatedAt) != 1) {
                    abortMutation(ProjectDocumentMutationResult.StaleAction)
                }
            }

            private suspend fun updateActiveLayer(
                target: ProjectDocument,
                fallback: ProjectDocument?,
            ) {
                val activeKey = layerRepository.getActiveProjectLayer(target.projectId)?.owner?.documentKey
                if (activeKey != target.documentKey) return
                if (fallback == null) {
                    layerRepository.deactivateProjectLayersInTransaction(target.projectId)
                } else {
                    layerRepository.activateProjectLayerInTransaction(target.projectId, fallback.documentKey)
                }
            }

            private suspend fun normalizeOrder(
                projectId: Long,
                documents: List<ProjectDocument>,
                updatedAt: Long,
            ) {
                documents.forEachIndexed { index, document ->
                    if (document.sortOrder != index &&
                        documentDao.updateSortOrder(document.id, projectId, index, updatedAt) != 1
                    ) {
                        abortMutation(ProjectDocumentMutationResult.StaleAction)
                    }
                }
            }
        }

        internal class MutationAborted(
            val result: ProjectDocumentMutationResult,
        ) : RuntimeException()
    }
