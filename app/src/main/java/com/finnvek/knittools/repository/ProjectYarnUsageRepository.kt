package com.finnvek.knittools.repository

import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ProjectYarnNoteDao
import com.finnvek.knittools.data.local.ProjectYarnUsageDao
import com.finnvek.knittools.data.local.ProjectYarnUsageEntity
import com.finnvek.knittools.data.local.ResolvedUsageNote
import com.finnvek.knittools.data.local.YarnCardDao
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.calculator.YarnUsageCalculator
import com.finnvek.knittools.domain.model.ProjectYarnUsage
import com.finnvek.knittools.domain.model.ProjectYarnUsageItem
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

sealed interface YarnUsageResult {
    data class Created(
        val usage: ProjectYarnUsage,
    ) : YarnUsageResult

    data class Updated(
        val usage: ProjectYarnUsage,
    ) : YarnUsageResult

    data object Deleted : YarnUsageResult

    data class AlreadyExists(
        val usage: ProjectYarnUsage,
    ) : YarnUsageResult

    data object ProjectMissing : YarnUsageResult

    data object SourceMissing : YarnUsageResult

    data object SourceNotOwnedByProject : YarnUsageResult

    data object UsageMissing : YarnUsageResult

    data object InvalidAmounts : YarnUsageResult

    data object InvalidConversion : YarnUsageResult

    data object StaleAction : YarnUsageResult

    data object PersistenceFailure : YarnUsageResult
}

@Singleton
class ProjectYarnUsageRepository
    @Inject
    constructor(
        private val dao: ProjectYarnUsageDao,
        private val noteDao: ProjectYarnNoteDao,
        private val cardDao: YarnCardDao,
        private val transactionRunner: DatabaseTransactionRunner,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        fun observeForProject(projectId: Long): Flow<List<ProjectYarnUsageItem>?> =
            dao
                .observeProject(projectId)
                .map { it?.items() }
                .retryOnRepositoryReadFailure()
                .flowOn(ioDispatcher)

        suspend fun create(
            projectId: Long,
            source: YarnUsageSource,
            amounts: YarnUsageAmounts,
            fallbackName: String,
        ): YarnUsageResult =
            mutate {
                validate(amounts)?.let { return@mutate it }
                if (!dao.projectExists(projectId)) return@mutate YarnUsageResult.ProjectMissing
                val noteId = source.projectYarnNoteId
                val note = dao.getSourceNote(projectId, noteId, source.yarnCardId)
                if (!source.matches(note)) return@mutate sourceError(source)
                val cardId = note?.card?.id ?: source.yarnCardId
                existingUsage(
                    projectId,
                    cardId,
                    note?.note?.id,
                )?.let { return@mutate YarnUsageResult.AlreadyExists(it) }
                val card = note?.card ?: cardId?.let { dao.getLinkedCard(projectId, it) }
                if (noteId == null && card == null) return@mutate sourceError(source)
                val name = (note?.note?.name ?: card?.usageName().orEmpty()).ifBlank { fallbackName.trim() }
                if (name.isBlank()) return@mutate YarnUsageResult.SourceMissing
                val now = System.currentTimeMillis()
                val row =
                    ProjectYarnUsageEntity(
                        projectId = projectId,
                        yarnCardId = cardId,
                        projectYarnNoteId = note?.note?.id,
                        sourceNameSnapshot = name,
                        createdAt = now,
                        updatedAt = now,
                    ).withAmounts(amounts, now)
                YarnUsageResult.Created(row.copy(id = dao.insert(row)).toDomain())
            }

        suspend fun update(
            projectId: Long,
            id: Long,
            expectedUpdatedAt: Long,
            amounts: YarnUsageAmounts,
        ): YarnUsageResult =
            mutate {
                validate(amounts)?.let { return@mutate it }
                checkCurrent(projectId, id, expectedUpdatedAt)?.let { return@mutate it }
                val current = requireNotNull(dao.getById(id))
                val updatedAt = maxOf(System.currentTimeMillis(), Math.addExact(current.updatedAt, 1L))
                val next = current.withAmounts(amounts, updatedAt)
                check(dao.update(next) == 1)
                YarnUsageResult.Updated(next.toDomain())
            }

        suspend fun delete(
            projectId: Long,
            id: Long,
            expectedUpdatedAt: Long,
        ): YarnUsageResult =
            mutate {
                checkCurrent(projectId, id, expectedUpdatedAt)?.let { return@mutate it }
                check(dao.delete(id, projectId) == 1)
                YarnUsageResult.Deleted
            }

        private suspend fun checkCurrent(
            projectId: Long,
            id: Long,
            expectedUpdatedAt: Long,
        ): YarnUsageResult? {
            if (!dao.projectExists(projectId)) return YarnUsageResult.ProjectMissing
            val row = dao.getById(id) ?: return YarnUsageResult.UsageMissing
            if (row.projectId != projectId) return YarnUsageResult.SourceNotOwnedByProject
            return YarnUsageResult.StaleAction.takeIf { row.updatedAt != expectedUpdatedAt }
        }

        private fun YarnUsageSource.matches(note: ResolvedUsageNote?): Boolean =
            projectYarnNoteId == null || (note != null && (yarnCardId == null || yarnCardId == note.card?.id))

        private suspend fun existingUsage(
            projectId: Long,
            cardId: Long?,
            noteId: Long?,
        ): ProjectYarnUsage? {
            val rows = dao.getForSource(projectId, cardId, noteId)
            return (rows.firstOrNull { it.projectYarnNoteId == noteId } ?: rows.firstOrNull())?.toDomain()
        }

        private suspend fun sourceError(source: YarnUsageSource): YarnUsageResult {
            val note = source.projectYarnNoteId?.let { noteDao.getById(it) }
            val card = source.yarnCardId?.let { cardDao.getCard(it) }
            return if (note == null && card == null) {
                YarnUsageResult.SourceMissing
            } else {
                YarnUsageResult.SourceNotOwnedByProject
            }
        }

        private fun validate(amounts: YarnUsageAmounts): YarnUsageResult? {
            val meters = amounts.metersPerSkein
            val grams = amounts.gramsPerSkein
            val hasSkeinData = meters != null || grams != null
            return when {
                !YarnUsageCalculator.validAmounts(amounts) -> YarnUsageResult.InvalidAmounts
                hasSkeinData && !YarnUsageCalculator.validConversion(meters, grams) -> YarnUsageResult.InvalidConversion
                else -> null
            }
        }

        @Suppress("kotlin:S6311") // Repository-rajan transaktiot käyttävät projektin injektoitua IO-dispatcheria.
        private suspend fun mutate(block: suspend () -> YarnUsageResult): YarnUsageResult =
            withContext(ioDispatcher) {
                try {
                    transactionRunner.run(block)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    YarnUsageResult.PersistenceFailure
                }
            }
    }
