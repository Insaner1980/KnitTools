package com.finnvek.knittools.repository

import android.content.Context
import android.net.Uri
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ProgressPhotoDao
import com.finnvek.knittools.data.local.ProgressPhotoEntity
import com.finnvek.knittools.data.local.distinctSqliteQueryChunks
import com.finnvek.knittools.data.local.toDomain
import com.finnvek.knittools.data.storage.PhotoAvailability
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.takeWithoutSplittingSurrogatePair
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProgressPhotoRepository
    @Inject
    constructor(
        private val dao: ProgressPhotoDao,
        private val storage: ProgressPhotoStorage,
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        private val transactionRunner: DatabaseTransactionRunner,
    ) {
        fun observeLatestPhotoUris(): Flow<Map<Long, String>> =
            dao
                .observeLatestPhotosPerProject()
                .observeAvailable()
                .map { photos -> photos.associate { it.projectId to it.photoUri } }
                .retryOnRepositoryReadFailure()

        fun getAllPhotos(): Flow<List<ProgressPhoto>> =
            dao
                .getAllPhotos()
                .observeAvailable()
                .retryOnRepositoryReadFailure()

        fun getAllPhotoCount(): Flow<Int> = getAllPhotos().map { it.size }

        fun getPhotosForProject(projectId: Long): Flow<List<ProgressPhoto>> =
            dao
                .getPhotosForProject(projectId)
                .observeAvailable()
                .retryOnRepositoryReadFailure()

        fun observeComparisonPhotos(projectId: Long): Flow<List<ProgressPhoto>> =
            dao
                .getPhotosForProject(projectId)
                .observeAvailable(pruneMissing = false)
                .retryOnRepositoryReadFailure()

        internal suspend fun comparisonPhotosOnce(projectId: Long): List<ProgressPhoto> =
            dao
                .getPhotosForProject(projectId)
                .first()
                .sortedByDescending { it.id }
                .mapNotNull(::availableComparisonPhoto)
                .dropWhile { !isDecodableComparisonPhoto(it) }

        // The recent-photo list can be empty even with an available photo beyond its window.
        internal suspend fun findLatestComparisonPhoto(projectId: Long): ProgressPhoto? =
            withContext(ioDispatcher) {
                try {
                    transactionRunner.run {
                        var offset = 0
                        var selected: ProgressPhoto?
                        do {
                            val page = dao.getLatestPhotos(projectId, offset = offset).first()
                            selected =
                                page.firstNotNullOfOrNull { row ->
                                    availableComparisonPhoto(row)?.takeIf(::isDecodableComparisonPhoto)
                                }
                            offset += page.size
                        } while (selected == null && page.isNotEmpty())
                        selected
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }

        private fun availableComparisonPhoto(photo: ProgressPhotoEntity): ProgressPhoto? =
            photo.takeIf { storage.photoAvailability(context, it.photoUri) == PhotoAvailability.Available }?.toDomain()

        internal suspend fun canDisplayComparisonPhoto(photo: ProgressPhoto): Boolean =
            withContext(ioDispatcher) { isDecodableComparisonPhoto(photo) }

        internal fun isDecodableComparisonPhoto(photo: ProgressPhoto): Boolean =
            storage.isDecodablePhoto(context, photo.photoUri)

        fun getLatestPhotos(projectId: Long): Flow<List<ProgressPhoto>> =
            dao
                .getLatestPhotos(projectId)
                .observeAvailable()
                .retryOnRepositoryReadFailure()

        fun getPhotoCount(projectId: Long): Flow<Int> = dao.getPhotoCount(projectId).retryOnRepositoryReadFailure()

        suspend fun createPhotoCaptureTarget(projectId: Long): Pair<File, Uri> {
            var unclaimedFile: File? = null
            try {
                val target =
                    withContext(ioDispatcher) {
                        storage.createPhotoFile(context, projectId, pending = true).also { unclaimedFile = it.first }
                    }
                unclaimedFile = null
                return target
            } finally {
                unclaimedFile?.let { file ->
                    withContext(ioDispatcher + NonCancellable) {
                        storage.deletePendingPhotoFile(file.absolutePath)
                    }
                }
            }
        }

        suspend fun getPhotoCountsByProjectIds(projectIds: List<Long>): Map<Long, Int> =
            projectIds
                .distinctSqliteQueryChunks()
                .flatMap { chunk -> dao.getPhotoCountsByProjectIds(chunk) }
                .associate { it.projectId to it.count }

        suspend fun savePhoto(
            projectId: Long,
            sourceUri: Uri,
            note: String? = null,
        ): Long =
            try {
                withContext(ioDispatcher) {
                    val snapshot = dao.photoCounterSnapshot(projectId)
                    val (file, _) = storage.createPhotoFile(context, projectId)
                    val targetUri = Uri.fromFile(file).toString()
                    val saved =
                        try {
                            storage.compressAndSave(context, sourceUri, file)
                        } catch (failure: IOException) {
                            runCatching { storage.deletePhoto(context, projectId, targetUri) }
                            throw failure
                        }
                    if (!saved) {
                        runCatching { storage.deletePhoto(context, projectId, targetUri) }
                        return@withContext 0L
                    }
                    runCatching {
                        dao.insert(
                            ProgressPhotoEntity(
                                projectId = projectId,
                                photoUri = targetUri,
                                rowNumber = snapshot.rowNumber,
                                historyIdAtCapture = snapshot.historyId,
                                note = note?.takeWithoutSplittingSurrogatePair(100),
                            ),
                        )
                    }.fold(
                        onSuccess = { it },
                        onFailure = { failure ->
                            withContext(NonCancellable) {
                                val mayBePublished =
                                    runCatching { dao.getAllPhotosOnce().any { it.photoUri == targetUri } }
                                        .getOrDefault(true)
                                if (!mayBePublished) {
                                    runCatching { storage.deletePhoto(context, projectId, targetUri) }
                                }
                            }
                            throw failure
                        },
                    )
                }
            } finally {
                withContext(NonCancellable + ioDispatcher) { storage.deleteTemporarySource(context, sourceUri) }
            }

        suspend fun updatePhotoNote(
            id: Long,
            note: String?,
        ) {
            dao.updateNote(id, note?.takeWithoutSplittingSurrogatePair(100)?.ifBlank { null })
        }

        suspend fun deletePhoto(photo: ProgressPhoto) {
            val stored = dao.getByIds(listOf(photo.id)).singleOrNull() ?: return
            if (stored.projectId != photo.projectId) return
            try {
                dao.delete(stored.id)
            } catch (cancelled: CancellationException) {
                withContext(ioDispatcher + NonCancellable) {
                    if (runCatching { dao.getByIds(listOf(stored.id)).isEmpty() }.getOrDefault(false)) {
                        cleanupDeletedPhotos(listOf(stored))
                    }
                }
                throw cancelled
            }
            cleanupDeletedPhotos(listOf(stored))
        }

        suspend fun deletePhotos(ids: List<Long>) {
            val idChunks = ids.distinctSqliteQueryChunks()
            if (idChunks.isEmpty()) return
            val photos = idChunks.flatMap { chunk -> dao.getByIds(chunk) }
            if (photos.isEmpty()) return
            val photoIdChunks = photos.map { it.id }.distinctSqliteQueryChunks()
            try {
                transactionRunner.run {
                    photoIdChunks.forEach { chunk -> dao.deleteByIds(chunk) }
                }
            } catch (cancelled: CancellationException) {
                withContext(ioDispatcher + NonCancellable) {
                    // Room can commit before cancellation reaches the caller. Confirm which rows are gone.
                    val remainingIds =
                        runCatching { photoIdChunks.flatMap { dao.getByIds(it) }.map { it.id }.toSet() }
                            .getOrNull()
                    if (remainingIds != null) {
                        cleanupDeletedPhotos(photos.filterNot { it.id in remainingIds })
                    }
                }
                throw cancelled
            }
            cleanupDeletedPhotos(photos)
        }

        suspend fun deletePendingPhotoFile(filePath: String?) {
            withContext(ioDispatcher) {
                storage.deletePendingPhotoFile(filePath)
            }
        }

        private suspend fun cleanupDeletedPhotos(photos: List<ProgressPhotoEntity>) {
            withContext(ioDispatcher + NonCancellable) {
                photos.forEach { photo ->
                    runCatching {
                        storage.deletePhoto(context, photo.projectId, photo.photoUri)
                    }
                }
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        private fun Flow<List<ProgressPhotoEntity>>.observeAvailable(
            pruneMissing: Boolean = true,
        ): Flow<List<ProgressPhoto>> =
            transformLatest { photos ->
                var retryDelay = 1_000L
                do {
                    var retry = false
                    val visible =
                        withContext(ioDispatcher) {
                            photos.mapNotNull { photo ->
                                when (storage.photoAvailability(context, photo.photoUri)) {
                                    PhotoAvailability.Available -> {
                                        photo.toDomain()
                                    }

                                    PhotoAvailability.Unreachable -> {
                                        retry = true
                                        null
                                    }

                                    PhotoAvailability.Missing -> {
                                        if (pruneMissing) dao.delete(photo.id)
                                        null
                                    }
                                }
                            }
                        }
                    emit(visible)
                    if (retry) {
                        delay(retryDelay)
                        retryDelay = (retryDelay * 2).coerceAtMost(60_000L)
                    }
                } while (retry)
            }
    }
