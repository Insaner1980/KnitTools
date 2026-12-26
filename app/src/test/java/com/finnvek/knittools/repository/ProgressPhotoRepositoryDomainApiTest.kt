package com.finnvek.knittools.repository

import android.content.Context
import android.net.Uri
import com.finnvek.knittools.data.local.ImmediateDatabaseTransactionRunner
import com.finnvek.knittools.data.local.PhotoCounterSnapshot
import com.finnvek.knittools.data.local.ProgressPhotoDao
import com.finnvek.knittools.data.local.ProgressPhotoEntity
import com.finnvek.knittools.data.local.ProjectPhotoCount
import com.finnvek.knittools.data.storage.PhotoAvailability
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.domain.model.ProgressPhoto
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressPhotoRepositoryDomainApiTest {
    private lateinit var context: Context

    @Before
    fun setup() {
        context = mockk(relaxed = true)
    }

    @Test
    fun `comparison skips a missing page of photos without pruning and verifies the selected image`() =
        runTest {
            val older = ProgressPhotoEntity(1L, 7L, "file:///older.jpg", 10, createdAt = 200L)
            val latest = ProgressPhotoEntity(2L, 7L, "file:///latest.jpg", 12, createdAt = 100L)
            val missing = (3L..7L).map { ProgressPhotoEntity(it, 7L, "file:///$it.jpg", 13, createdAt = 300L) }
            val dao = FakeProgressPhotoDao(listOf(older, latest) + missing)
            val storage = mockk<ProgressPhotoStorage>()
            every { storage.photoAvailability(context, any()) } returns PhotoAvailability.Missing
            every { storage.photoAvailability(context, older.photoUri) } returns PhotoAvailability.Available
            every { storage.photoAvailability(context, latest.photoUri) } returns PhotoAvailability.Available
            every { storage.isDecodablePhoto(context, older.photoUri) } returns true
            every { storage.isDecodablePhoto(context, latest.photoUri) } returns true
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    StandardTestDispatcher(testScheduler),
                    ImmediateDatabaseTransactionRunner,
                )
            val selected = requireNotNull(repository.findLatestComparisonPhoto(7L))
            assertEquals(latest.id, selected.id)
            val available = repository.comparisonPhotosOnce(7L)
            assertEquals(listOf(latest.id, older.id), available.map { it.id })
            assertEquals(available.toSet(), repository.observeComparisonPhotos(7L).first().toSet())
            assertTrue(dao.deletedIds.isEmpty())
            every { storage.isDecodablePhoto(context, latest.photoUri) } returns false
            assertFalse(repository.canDisplayComparisonPhoto(selected))
            assertEquals(older.id, repository.findLatestComparisonPhoto(7L)?.id)
            assertEquals(older.id, repository.comparisonPhotosOnce(7L).first().id)
            every { storage.isDecodablePhoto(context, latest.photoUri) } returns true
            assertTrue(repository.canDisplayComparisonPhoto(selected))
            every { storage.photoAvailability(context, latest.photoUri) } returns PhotoAvailability.Missing
            assertEquals(older.id, repository.findLatestComparisonPhoto(7L)?.id)
            every { storage.photoAvailability(context, older.photoUri) } returns PhotoAvailability.Missing
            assertNull(repository.findLatestComparisonPhoto(7L))
            assertNull(repository.findLatestComparisonPhoto(8L))
        }

    @Test
    fun `comparison treats read failures as unavailable but preserves cancellation`() =
        runTest {
            val dao = mockk<ProgressPhotoDao>()
            val repository =
                ProgressPhotoRepository(
                    dao,
                    mockk(),
                    context,
                    StandardTestDispatcher(testScheduler),
                    ImmediateDatabaseTransactionRunner,
                )
            every { dao.getLatestPhotos(7L) } throws IllegalStateException("read failed")
            assertNull(repository.findLatestComparisonPhoto(7L))
            val cancelled = CancellationException("cancelled")
            every { dao.getLatestPhotos(7L) } throws cancelled
            val result = runCatching { repository.findLatestComparisonPhoto(7L) }
            assertTrue(result.exceptionOrNull() is CancellationException)
            assertEquals(cancelled.message, result.exceptionOrNull()?.message)
        }

    @Test
    fun `cancelled capture target handoff discards its unclaimed file`() =
        runTest {
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            val target = File("build/test-progress-capture.jpg")
            lateinit var request: Job
            every { storage.createPhotoFile(context, 7L, pending = true) } answers {
                request.cancel()
                target to mockk()
            }
            val repository =
                ProgressPhotoRepository(
                    mockk(),
                    storage,
                    context,
                    StandardTestDispatcher(testScheduler),
                    ImmediateDatabaseTransactionRunner,
                )

            request = launch { repository.createPhotoCaptureTarget(7L) }
            request.join()

            assertTrue(request.isCancelled)
            verify(exactly = 1) { storage.deletePendingPhotoFile(target.absolutePath) }
        }

    @Test
    fun `thumbnail map excludes unavailable files`() =
        runTest {
            val dao = mockk<ProgressPhotoDao>(relaxed = true)
            every { dao.observeLatestPhotosPerProject() } returns
                flowOf(
                    listOf(
                        ProgressPhotoEntity(id = 1, projectId = 7, photoUri = "file:///available.jpg", rowNumber = 1),
                        ProgressPhotoEntity(id = 2, projectId = 8, photoUri = "file:///missing.jpg", rowNumber = 2),
                    ),
                )
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            every { storage.photoAvailability(context, "file:///available.jpg") } returns PhotoAvailability.Available
            every { storage.photoAvailability(context, "file:///missing.jpg") } returns PhotoAvailability.Missing
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )
            assertEquals(mapOf(7L to "file:///available.jpg"), repository.observeLatestPhotoUris().first())
            coVerify { dao.delete(2) }
        }

    @Test
    fun `progress photo repository exposes domain models and deletes by domain photo`() =
        runTest {
            val dao =
                FakeProgressPhotoDao(
                    progressPhotos =
                        listOf(
                            ProgressPhotoEntity(
                                id = 3L,
                                projectId = 7L,
                                photoUri = "file:///photo.jpg",
                                rowNumber = 12,
                                note = "Sleeve split",
                                createdAt = 300L,
                            ),
                        ),
                )
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            every { storage.photoAvailability(context, "file:///photo.jpg") } returns PhotoAvailability.Available
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val photos: List<ProgressPhoto> = repository.getAllPhotos().first()
            val projectPhotos: List<ProgressPhoto> = repository.getPhotosForProject(7L).first()
            repository.deletePhoto(photos.single())

            assertEquals("Sleeve split", photos.single().note)
            assertEquals(12, projectPhotos.single().rowNumber)
            assertEquals(3L, dao.lastDeletedId)
        }

    @Test
    fun `progress photo repository prunes unavailable photos before exposing galleries`() =
        runTest {
            val fixture = progressPhotoPruningFixture(UnconfinedTestDispatcher(testScheduler))

            val allPhotos = fixture.repository.getAllPhotos().first()
            val projectPhotos = fixture.repository.getPhotosForProject(7L).first()

            assertEquals(listOf(4L), allPhotos.map { it.id })
            assertEquals(listOf(4L), projectPhotos.map { it.id })
            assertEquals(listOf(3L), fixture.dao.deletedIds)
        }

    @Test
    fun `all photo count prunes unavailable photos before counting rows`() =
        runTest {
            val fixture = progressPhotoPruningFixture(UnconfinedTestDispatcher(testScheduler))

            val count = fixture.repository.getAllPhotoCount().first()

            assertEquals(1, count)
            assertEquals(listOf(3L), fixture.dao.deletedIds)
        }

    @Test
    fun `unreachable external photo is hidden but its row is kept`() =
        runTest {
            val externalUri = "content://other.app/photo.jpg"
            val availableUri = "file:///available.jpg"
            val dao =
                FakeProgressPhotoDao(
                    progressPhotos =
                        listOf(
                            ProgressPhotoEntity(id = 3L, projectId = 7L, photoUri = externalUri, rowNumber = 12),
                            ProgressPhotoEntity(id = 4L, projectId = 7L, photoUri = availableUri, rowNumber = 13),
                        ),
                )
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            every { storage.photoAvailability(context, externalUri) } returns PhotoAvailability.Unreachable
            every { storage.photoAvailability(context, availableUri) } returns PhotoAvailability.Available
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val photos = repository.getPhotosForProject(7L).first()
            assertEquals(1, repository.getAllPhotoCount().first())

            assertEquals(listOf(4L), photos.map { it.id })
            assertEquals(emptyList<Long>(), dao.deletedIds)
            every { storage.photoAvailability(context, externalUri) } returnsMany
                listOf(PhotoAvailability.Unreachable, PhotoAvailability.Available)
            val restored = repository.getPhotosForProject(7L).first { it.size == 2 }
            assertEquals(setOf(3L, 4L), restored.map { it.id }.toSet())
        }

    @Test
    fun `progress photo repository loads photo counts for projects in one dao call`() =
        runTest {
            val dao =
                FakeProgressPhotoDao(
                    progressPhotos =
                        listOf(
                            ProgressPhotoEntity(id = 1L, projectId = 7L, photoUri = "file:///a.jpg", rowNumber = 1),
                            ProgressPhotoEntity(id = 2L, projectId = 7L, photoUri = "file:///b.jpg", rowNumber = 2),
                            ProgressPhotoEntity(id = 3L, projectId = 8L, photoUri = "file:///c.jpg", rowNumber = 3),
                        ),
                )
            val repository =
                ProgressPhotoRepository(
                    dao,
                    mockk(relaxed = true),
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val counts = repository.getPhotoCountsByProjectIds(listOf(7L, 8L, 7L, 9L))

            assertEquals(mapOf(7L to 2, 8L to 1), counts)
            assertEquals(listOf(7L, 8L, 9L), dao.lastCountProjectIds)
        }

    @Test
    fun `progress photo repository saves compressed photo and removes temporary source`() =
        runTest {
            val dao = FakeProgressPhotoDao()
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            val targetFile =
                Files
                    .createTempFile("knittools-progress", ".jpg")
                    .toFile()
            val targetUriString = "file:///saved-progress.jpg"
            val sourceUri = mockk<Uri>()
            every { storage.createPhotoFile(context, 7L) } returns (targetFile to mockk())
            every { storage.compressAndSave(context, sourceUri, targetFile) } answers {
                dao.reading = PhotoCounterSnapshot(43, 18L)
                true
            }
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val savedId =
                withUriFromFile(targetFile, targetUriString) {
                    repository.savePhoto(7L, sourceUri, note = "a".repeat(120))
                }

            assertEquals(66L, savedId)
            assertEquals(17L, dao.lastInserted?.historyIdAtCapture)
            assertEquals(7L, dao.lastInserted?.projectId)
            assertEquals(targetUriString, dao.lastInserted?.photoUri)
            assertEquals(42, dao.lastInserted?.rowNumber)
            assertEquals(100, dao.lastInserted?.note?.length)
            verify { storage.deleteTemporarySource(context, sourceUri) }

            withUriFromFile(targetFile, targetUriString) {
                repository.savePhoto(7L, sourceUri, note = "a".repeat(99) + "\uD83D\uDE00")
            }
            assertEquals("a".repeat(99), dao.lastInserted?.note)
            assertEquals(43, dao.lastInserted?.rowNumber)
            assertEquals(18L, dao.lastInserted?.historyIdAtCapture)
            assertEquals(targetUriString, dao.lastInserted?.photoUri)
        }

    @Test
    fun `progress photo save cancelled before IO still cleans its source`() =
        runTest {
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            val sourceUri = mockk<Uri>()
            val repository =
                ProgressPhotoRepository(
                    FakeProgressPhotoDao(),
                    storage,
                    context,
                    StandardTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val save =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    repository.savePhoto(7L, sourceUri)
                }
            save.cancel()
            save.join()

            verify(exactly = 0) { storage.createPhotoFile(context, 7L) }
            verify(exactly = 1) { storage.deleteTemporarySource(context, sourceUri) }
        }

    @Test
    fun `progress photo repository deletes target file when compression fails`() =
        runTest {
            val dao = FakeProgressPhotoDao()
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            val targetFile =
                Files
                    .createTempFile("knittools-progress", ".jpg")
                    .toFile()
            val targetUriString = "file:///failed-progress.jpg"
            val sourceUri = mockk<Uri>()
            every { storage.createPhotoFile(context, 7L) } returns (targetFile to mockk())
            every { storage.compressAndSave(context, sourceUri, targetFile) } returns false
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            val savedId =
                withUriFromFile(targetFile, targetUriString) {
                    repository.savePhoto(7L, sourceUri)
                }

            assertEquals(0L, savedId)
            assertEquals(0, dao.insertCount)
            verify { storage.deletePhoto(context, 7L, targetUriString) }
            verify { storage.deleteTemporarySource(context, sourceUri) }
        }

    @Test
    fun `progress photo repository deletes selected photos by id`() =
        runTest {
            val dao =
                FakeProgressPhotoDao(
                    progressPhotos =
                        listOf(
                            ProgressPhotoEntity(id = 3L, projectId = 7L, photoUri = "file:///first.jpg", rowNumber = 1),
                            ProgressPhotoEntity(
                                id = 4L,
                                projectId = 7L,
                                photoUri = "file:///second.jpg",
                                rowNumber = 2,
                            ),
                        ),
                )
            val storage = mockk<ProgressPhotoStorage>(relaxed = true)
            val repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            repository.deletePhotos(listOf(3L, 4L))

            assertEquals(listOf(3L, 4L), dao.deletedIds)
            verify { storage.deletePhoto(context, 7L, "file:///first.jpg") }
            verify { storage.deletePhoto(context, 7L, "file:///second.jpg") }
        }

    @Test
    fun `progress photo repository normalizes blank note updates`() =
        runTest {
            val dao = FakeProgressPhotoDao()
            val repository =
                ProgressPhotoRepository(
                    dao,
                    mockk(relaxed = true),
                    context,
                    UnconfinedTestDispatcher(testScheduler),
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                )

            repository.updatePhotoNote(3L, "   ")
            repository.updatePhotoNote(4L, "a".repeat(120))

            assertEquals(mapOf(3L to null, 4L to "a".repeat(100)), dao.updatedNotes)

            val boundaryNotes =
                listOf(null to null, "" to null) +
                    (99..101).map { length -> "a".repeat(length) to "a".repeat(minOf(length, 100)) } +
                    (98..99).map { length ->
                        val prefix = "a".repeat(length)
                        val input = prefix + "\uD83D\uDE00"
                        input to if (length == 98) input else prefix
                    }
            for ((note, expected) in boundaryNotes) {
                repository.updatePhotoNote(5L, note)
                assertEquals(expected, dao.updatedNotes[5L])
            }
        }

    private fun progressPhotoPruningFixture(dispatcher: CoroutineDispatcher): ProgressPhotoPruningFixture {
        val unavailableUri = "file:///missing.jpg"
        val availableUri = "file:///available.jpg"
        val dao =
            FakeProgressPhotoDao(
                progressPhotos =
                    listOf(
                        ProgressPhotoEntity(id = 3L, projectId = 7L, photoUri = unavailableUri, rowNumber = 12),
                        ProgressPhotoEntity(id = 4L, projectId = 7L, photoUri = availableUri, rowNumber = 13),
                    ),
            )
        val storage = mockk<ProgressPhotoStorage>(relaxed = true)
        every { storage.photoAvailability(context, unavailableUri) } returns PhotoAvailability.Missing
        every { storage.photoAvailability(context, availableUri) } returns PhotoAvailability.Available
        return ProgressPhotoPruningFixture(
            dao = dao,
            repository =
                ProgressPhotoRepository(
                    dao,
                    storage,
                    context,
                    dispatcher,
                    transactionRunner = ImmediateDatabaseTransactionRunner,
                ),
        )
    }

    private data class ProgressPhotoPruningFixture(
        val dao: FakeProgressPhotoDao,
        val repository: ProgressPhotoRepository,
    )

    private class FakeProgressPhotoDao(
        progressPhotos: List<ProgressPhotoEntity> = emptyList(),
    ) : ProgressPhotoDao {
        override fun observeLatestPhotosPerProject(): Flow<List<ProgressPhotoEntity>> =
            flowOf(
                progressPhotos.groupBy { it.projectId }.values.map { photos ->
                    photos.maxWith(compareBy(ProgressPhotoEntity::createdAt, ProgressPhotoEntity::id))
                },
            )

        private val progressPhotos = progressPhotos.toMutableList()
        var lastInserted: ProgressPhotoEntity? = null
        var insertCount: Int = 0
        var lastDeletedId: Long? = null
        val deletedIds = mutableListOf<Long>()
        var lastCountProjectIds: List<Long> = emptyList()
        val updatedNotes = linkedMapOf<Long, String?>()

        override fun getPhotosForProject(projectId: Long): Flow<List<ProgressPhotoEntity>> =
            flowOf(projectPhotos(projectId))

        private fun projectPhotos(projectId: Long): List<ProgressPhotoEntity> =
            progressPhotos
                .filter { it.projectId == projectId }
                .sortedWith(compareByDescending<ProgressPhotoEntity> { it.createdAt }.thenByDescending { it.id })

        override fun getLatestPhotos(
            projectId: Long,
            limit: Int,
            offset: Int,
        ): Flow<List<ProgressPhotoEntity>> =
            flowOf(projectPhotos(projectId).sortedByDescending { it.id }.drop(offset).take(limit))

        var reading = PhotoCounterSnapshot(42, 17L)

        override suspend fun photoCounterSnapshot(projectId: Long): PhotoCounterSnapshot = reading

        override fun getPhotoCount(projectId: Long): Flow<Int> =
            flowOf(progressPhotos.count { it.projectId == projectId })

        override fun getAllPhotos(): Flow<List<ProgressPhotoEntity>> = flowOf(progressPhotos.toList())

        override suspend fun getAllPhotosOnce(): List<ProgressPhotoEntity> = progressPhotos.toList()

        override fun getAllPhotoCount(): Flow<Int> = flowOf(progressPhotos.size)

        override suspend fun getPhotoCountsByProjectIds(projectIds: List<Long>): List<ProjectPhotoCount> {
            lastCountProjectIds = projectIds
            return progressPhotos
                .filter { it.projectId in projectIds }
                .groupingBy { it.projectId }
                .eachCount()
                .map { (projectId, count) -> ProjectPhotoCount(projectId, count) }
        }

        override suspend fun insert(photo: ProgressPhotoEntity): Long {
            insertCount += 1
            lastInserted = photo
            return 66L
        }

        override suspend fun updateNote(
            id: Long,
            note: String?,
        ) {
            updatedNotes[id] = note
        }

        override suspend fun delete(id: Long) {
            lastDeletedId = id
            deletedIds += id
            progressPhotos.removeAll { it.id == id }
        }

        override suspend fun deleteByIds(ids: List<Long>) {
            deletedIds += ids
            progressPhotos.removeAll { it.id in ids }
        }

        override suspend fun getByIds(ids: List<Long>): List<ProgressPhotoEntity> =
            progressPhotos.filter { it.id in ids }
    }

    private suspend inline fun <T> withUriFromFile(
        file: File,
        uriString: String,
        block: suspend () -> T,
    ): T {
        mockkStatic(Uri::class)
        val uri = mockk<Uri>()
        every { Uri.fromFile(file) } returns uri
        every { uri.toString() } returns uriString
        return try {
            block()
        } finally {
            unmockkStatic(Uri::class)
        }
    }
}
