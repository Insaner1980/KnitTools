package com.finnvek.knittools.repository

import android.content.Context
import android.net.Uri
import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.YarnCardDao
import com.finnvek.knittools.data.local.YarnCardEntity
import com.finnvek.knittools.data.local.distinctSqliteQueryChunks
import com.finnvek.knittools.data.local.toDomain
import com.finnvek.knittools.data.local.toEntity
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.YarnPhotoStorage
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.StandardYarnWeight
import com.finnvek.knittools.domain.model.YARN_CARD_IDS_MAX_TOKENS
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.YarnCardStatus
import com.finnvek.knittools.domain.model.formatYarnCardIds
import com.finnvek.knittools.domain.model.parseYarnCardIdsWithinLimits
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

private const val PHOTO_STAGING_TIMEOUT_MS = 120_000L

@Singleton
class YarnCardRepository
    @Inject
    constructor(
        private val dao: YarnCardDao,
        private val counterProjectDao: CounterProjectDao,
        @param:ApplicationContext private val context: Context,
        private val transactionRunner: DatabaseTransactionRunner,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        private val yarnPhotoStorage: YarnPhotoStorage = YarnPhotoStorage(),
        private val proManager: ProManager? = null,
    ) {
        private val photoStorageMutex = Mutex()
        private val photoStagingMutex = Mutex()

        internal suspend fun <T> withPhotoStorageLock(block: suspend () -> T): T =
            photoStorageMutex.withLock { block() }

        fun getAllCards(): Flow<List<YarnCard>> =
            dao
                .getAllCards()
                .map { cards -> cards.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()

        fun observeCard(id: Long): Flow<YarnCard?> =
            dao
                .observeCard(id)
                .map { it?.toDomain() }
                .retryOnRepositoryReadFailure()

        suspend fun getCard(id: Long): YarnCard? = dao.getCard(id)?.toDomain()

        suspend fun getCards(ids: List<Long>): List<YarnCard> =
            ids
                .distinctSqliteQueryChunks()
                .flatMap { chunk -> dao.getCards(chunk) }
                .map { it.toDomain() }

        suspend fun saveCard(card: YarnCard): Long? {
            if (card.id == 0L) awaitNewCardAccess()
            return transactionRunner.run {
                saveCardInCurrentTransaction(card)
            }
        }

        /**
         * Wait for initial entitlement outside Room. Admission uses the current state inside Room.
         */
        internal suspend fun awaitNewCardAccess() {
            proManager?.hasFeatureAfterInitialLoad(ProFeature.UNLIMITED_YARN)
        }

        internal suspend fun saveCardInCurrentTransaction(card: YarnCard): Long? {
            val existingCard = card.id.takeIf { it != 0L }?.let { dao.getCard(it) }
            if (card.id != 0L && existingCard == null) return null
            if (existingCard == null && proManager?.hasCurrentFeature(ProFeature.UNLIMITED_YARN) == false) {
                return null
            }
            if (card.quantityInStash < 0) return null
            val projects = counterProjectDao.getAllProjectsOnce()
            val cardWithPreservedDetails = card.preserveSameCardDetails(existingCard)
            val linkedProjectId =
                cardWithPreservedDetails.linkedProjectId?.takeIf { projectId ->
                    projects.any { it.id == projectId }
                }
            val linkChanged = existingCard?.linkedProjectId != linkedProjectId
            if (linkChanged && !canLinkCard(projects, card.id.takeIf { it != 0L }, linkedProjectId)) return null
            val normalizedCard =
                cardWithPreservedDetails.copy(
                    status = YarnCardStatus.normalize(cardWithPreservedDetails.status),
                    weightCategory = StandardYarnWeight.normalizeLabel(cardWithPreservedDetails.weightCategory),
                    linkedProjectId = linkedProjectId,
                )
            val upsertedId = dao.upsert(normalizedCard.toEntity())
            val savedId = normalizedCard.id.takeIf { it != 0L } ?: upsertedId
            if (linkChanged) {
                updateProjectYarnLinks(
                    projects = projects,
                    cardId = savedId,
                    projectId = linkedProjectId,
                    updatedAt = System.currentTimeMillis(),
                )
            }
            return savedId
        }

        private fun YarnCard.preserveSameCardDetails(existingCard: YarnCardEntity?): YarnCard =
            existingCard?.let {
                copy(
                    fiberContent = it.fiberContent,
                    weightGrams = it.weightGrams,
                    lengthMeters = it.lengthMeters,
                    needleSize = it.needleSize,
                    gaugeInfo = it.gaugeInfo,
                    careSymbols = it.careSymbols,
                    photoUri = it.photoUri,
                    createdAt = it.createdAt,
                    quantityInStash = it.quantityInStash,
                    status = it.status,
                    linkedProjectId = it.linkedProjectId,
                )
            } ?: this

        fun getCardCount(): Flow<Int> = dao.getCardCount().retryOnRepositoryReadFailure()

        suspend fun updateQuantity(
            id: Long,
            quantity: Int,
        ): Boolean {
            if (quantity < 0) return false
            return dao.updateQuantity(id, quantity) > 0
        }

        suspend fun changeQuantity(
            id: Long,
            delta: Int,
        ): Boolean =
            transactionRunner.run {
                val current = dao.getCard(id) ?: return@run false
                val quantity = current.quantityInStash.toLong() + delta.toLong()
                if (quantity !in 0L..Int.MAX_VALUE.toLong()) return@run false
                dao.updateQuantity(id, quantity.toInt()) > 0
            }

        suspend fun updateStatus(
            id: Long,
            status: String,
        ): Boolean = dao.updateStatus(id, YarnCardStatus.normalize(status)) > 0

        suspend fun updatePhotoUri(
            id: Long,
            sourceUri: Uri,
        ): Boolean =
            photoStagingMutex.withLock {
                if (dao.getCard(id) == null) return@withLock false
                var unpublished: String? = null
                try {
                    val copied =
                        withTimeoutOrNull(PHOTO_STAGING_TIMEOUT_MS) {
                            withContext(ioDispatcher) {
                                yarnPhotoStorage.copyPhoto(context, id, sourceUri).also { unpublished = it }
                            }
                        } ?: throw IOException("Yarn photo transfer timed out")
                    photoStorageMutex.withLock publish@{
                        val current = dao.getCard(id) ?: return@publish false
                        unpublished = null
                        publishPhoto(id, copied, current.photoUri)
                    }
                } finally {
                    unpublished?.let { deleteAppOwnedPhoto(it) }
                }
            }

        private suspend fun publishPhoto(
            id: Long,
            copiedPhotoUri: String,
            previousPhotoUri: String,
        ): Boolean {
            val updateResult = runCatching { dao.updatePhotoUri(id, copiedPhotoUri) }
            updateResult.exceptionOrNull()?.let { failure ->
                withContext(ioDispatcher + NonCancellable) {
                    val isUnreferenced =
                        runCatching { dao.getCard(id)?.photoUri != copiedPhotoUri }.getOrDefault(false)
                    if (isUnreferenced) deleteAppOwnedPhoto(copiedPhotoUri)
                }
                throw failure
            }
            val updated = updateResult.getOrThrow() > 0
            if (updated) {
                deleteAppOwnedPhoto(previousPhotoUri)
            } else {
                deleteAppOwnedPhoto(copiedPhotoUri)
            }
            return updated
        }

        suspend fun pruneUnreferencedPhotoFiles(keepUris: Set<String> = emptySet()) {
            photoStagingMutex.withLock {
                photoStorageMutex.withLock {
                    val referencedPhotoUris =
                        dao
                            .getAllCards()
                            .first()
                            .map { card -> card.photoUri }
                            .filter { photoUri -> photoUri.isNotBlank() }
                            .toSet()
                    withContext(ioDispatcher) {
                        yarnPhotoStorage.pruneUnreferencedPhotos(context, referencedPhotoUris + keepUris)
                    }
                }
            }
        }

        suspend fun updateLinkedProjectId(
            id: Long,
            projectId: Long?,
            expectedLinkedProjectId: Long? = null,
        ): Boolean =
            transactionRunner.run {
                val card = dao.getCard(id) ?: return@run false
                if (expectedLinkedProjectId != null && card.linkedProjectId != expectedLinkedProjectId) return@run false
                val projects = counterProjectDao.getAllProjectsOnce()
                if (projectId != null && projects.none { it.id == projectId }) return@run false
                if (!canLinkCard(projects, id, projectId)) return@run false

                updateProjectYarnLinks(
                    projects = projects,
                    cardId = id,
                    projectId = projectId,
                    updatedAt = System.currentTimeMillis(),
                )
                dao.updateLinkedProjectId(id, projectId) > 0
            }

        suspend fun clearLinkedProject(projectId: Long) = dao.clearLinkedProject(projectId)

        suspend fun deleteCard(id: Long) = deleteCards(listOf(id))

        suspend fun deleteCards(ids: List<Long>): Boolean {
            val idChunks = ids.distinctSqliteQueryChunks()
            if (idChunks.isEmpty()) return true
            val distinctIds = idChunks.flatten()
            val cards =
                transactionRunner.run {
                    val cards = idChunks.flatMap { chunk -> dao.getCards(chunk) }
                    if (!removeCardIdsFromProjects(distinctIds.toSet())) return@run null
                    idChunks.forEach { chunk -> dao.deleteByIds(chunk) }
                    cards
                } ?: return false
            withContext(ioDispatcher + NonCancellable) {
                cards.forEach { card -> AppFileStorage.deleteIfAppOwned(context, card.photoUri) }
            }
            return true
        }

        private suspend fun removeCardIdsFromProjects(cardIds: Set<Long>): Boolean {
            val updatedAt = System.currentTimeMillis()
            val projects = counterProjectDao.getAllProjectsOnce()
            if (projects.any { parseYarnCardIdsWithinLimits(it.yarnCardIds) == null }) return false
            projects.forEach { project ->
                val currentIds = checkNotNull(parseYarnCardIdsWithinLimits(project.yarnCardIds))
                val nextIds = currentIds.filterNot { it in cardIds }
                if (nextIds.size != currentIds.size) {
                    counterProjectDao.updateYarnCardIds(
                        id = project.id,
                        yarnCardIds = formatYarnCardIds(nextIds),
                        updatedAt = updatedAt,
                    )
                }
            }
            return true
        }

        private suspend fun updateProjectYarnLinks(
            projects: List<CounterProjectEntity>,
            cardId: Long,
            projectId: Long?,
            updatedAt: Long,
        ) {
            projects.forEach { project ->
                val currentIds = checkNotNull(parseYarnCardIdsWithinLimits(project.yarnCardIds))
                val nextIds =
                    if (project.id == projectId) {
                        if (cardId in currentIds) currentIds else currentIds + cardId
                    } else {
                        currentIds.filterNot { it == cardId }
                    }
                val shouldUpdate =
                    if (project.id == projectId) {
                        cardId !in currentIds
                    } else {
                        cardId in currentIds
                    }
                if (shouldUpdate) {
                    counterProjectDao.updateYarnCardIds(
                        id = project.id,
                        yarnCardIds = formatYarnCardIds(nextIds),
                        updatedAt = updatedAt,
                    )
                }
            }
        }

        private fun canLinkCard(
            projects: List<CounterProjectEntity>,
            cardId: Long?,
            projectId: Long?,
        ): Boolean {
            if (projects.any { parseYarnCardIdsWithinLimits(it.yarnCardIds) == null }) return false
            val project = projects.firstOrNull { it.id == projectId } ?: return projectId == null
            val currentIds = checkNotNull(parseYarnCardIdsWithinLimits(project.yarnCardIds))
            return (cardId != null && cardId in currentIds) || currentIds.size < YARN_CARD_IDS_MAX_TOKENS
        }

        private suspend fun deleteAppOwnedPhoto(photoUri: String) {
            withContext(ioDispatcher + NonCancellable) {
                AppFileStorage.deleteIfAppOwned(context, photoUri)
            }
        }
    }
