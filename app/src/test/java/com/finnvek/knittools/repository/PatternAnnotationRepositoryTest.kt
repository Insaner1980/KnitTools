package com.finnvek.knittools.repository

import com.finnvek.knittools.data.local.PatternAnnotationDao
import com.finnvek.knittools.data.local.PatternAnnotationTextConflict
import com.finnvek.knittools.data.local.toEntity
import com.finnvek.knittools.data.storage.PATTERN_PDF_EXPORT_MAX_ANNOTATIONS
import com.finnvek.knittools.data.storage.PATTERN_PDF_EXPORT_MAX_ANNOTATION_PAYLOAD_BYTES
import com.finnvek.knittools.domain.model.NormalizedPatternBounds
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.domain.model.PatternAnnotation
import com.finnvek.knittools.domain.model.PatternAnnotationKind
import com.finnvek.knittools.domain.model.PatternAnnotationOwner
import com.finnvek.knittools.domain.model.PatternAnnotationPageLimitException
import com.finnvek.knittools.domain.model.ShapePayload
import com.finnvek.knittools.domain.model.TextBoxPayload
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternAnnotationRepositoryTest {
    @Test
    fun `wait for a readable page retries an oversized page only until it becomes readable`() =
        runTest {
            val dao = mockk<PatternAnnotationDao>()
            every { dao.observePageChanges(7L, 3) } returns flowOf(true, false, true)
            coEvery { dao.getPageBounded(7L, 3) } throws PatternAnnotationPageLimitException() andThen emptyList()

            PatternAnnotationRepository(dao).awaitReadablePage(7L, 3)

            coVerify(exactly = 2) { dao.getPageBounded(7L, 3) }
        }

    @Test
    fun `wait for a readable page propagates unrelated read failures`() =
        runTest {
            val dao = mockk<PatternAnnotationDao>()
            val failure = IllegalStateException("Database unavailable")
            every { dao.observePageChanges(7L, 3) } returns flowOf(true)
            coEvery { dao.getPageBounded(7L, 3) } throws failure

            val result = runCatching { PatternAnnotationRepository(dao).awaitReadablePage(7L, 3) }

            assertSame(failure, result.exceptionOrNull())
        }

    @Test
    fun `text update advances stored timestamp or rejects overflow before writing`() =
        runTest {
            val owner = PatternAnnotationOwner.Project(7L, "project-document")
            for (timestamp in listOf(0L, Long.MAX_VALUE - 1L, Long.MAX_VALUE)) {
                val original =
                    annotation(id = 77L, layerId = 100L, zIndex = 0L).copy(
                        kind = PatternAnnotationKind.TEXT_BOX,
                        payload = TextBoxPayload(NormalizedPatternBounds(0.1f, 0.1f, 0.9f, 0.9f), "Before", 18f, 1),
                        updatedAt = timestamp,
                    )
                val dao = FakePatternAnnotationDao(listOf(original.toEntity()))
                val repository = PatternAnnotationRepository(dao)

                val result = runCatching { repository.updateText(owner, original, "After") }

                if (timestamp == Long.MAX_VALUE) {
                    assertTrue(result.exceptionOrNull() is ArithmeticException)
                    assertEquals(0, dao.updateWriteCount)
                    assertEquals(original.toEntity(), dao.getPageBounded(original.layerId, original.page).single())
                } else {
                    val updated = result.getOrThrow()
                    assertTrue(updated.updatedAt > timestamp)
                    assertEquals("After", (updated.payload as TextBoxPayload).text)
                    assertEquals(original.copy(payload = updated.payload, updatedAt = updated.updatedAt), updated)
                    assertEquals(1, dao.updateWriteCount)
                    assertEquals(updated.toEntity(), dao.getPageBounded(original.layerId, original.page).single())
                }
            }
        }

    @Test
    fun `redo clear tolerates a new timestamp but still rejects changed content`() =
        runTest {
            val original = annotation(id = 77L, layerId = 100L, zIndex = 0L).toEntity()
            val expected = DeletedPatternAnnotations(listOf(original))
            val updated = original.copy(updatedAt = original.updatedAt + 1)
            val repository = PatternAnnotationRepository(FakePatternAnnotationDao(listOf(updated)))
            assertEquals(listOf(updated), repository.clearPage(original.layerId, original.page, expected).rows)

            val changed = updated.copy(payloadJson = updated.payloadJson.replace("0.1", "0.2"))
            val concurrent = PatternAnnotationRepository(FakePatternAnnotationDao(listOf(changed)))
            val result = runCatching { concurrent.clearPage(original.layerId, original.page, expected) }
            assertTrue(result.exceptionOrNull() is PatternAnnotationTextConflict)
        }

    @Test
    fun `redo clear rejects a page with a new annotation from another viewer`() =
        runTest {
            val original = annotation(id = 77L, layerId = 100L, zIndex = 0L).toEntity()
            val expected = DeletedPatternAnnotations(listOf(original))
            val rows = listOf(original, original.copy(id = 78L, zIndex = 1L))
            val repository = PatternAnnotationRepository(FakePatternAnnotationDao(rows))

            val result = runCatching { repository.clearPage(original.layerId, original.page, expected) }

            assertTrue(result.exceptionOrNull() is PatternAnnotationTextConflict)
        }

    @Test
    fun `detached project layer rejects delayed annotation writes and reattach permits writing`() =
        runTest {
            val dao = FakePatternAnnotationDao()
            val repository = PatternAnnotationRepository(dao)
            val original = annotation(id = 77L, layerId = 100L, zIndex = 0L)
            repository.insertAnnotation(original)
            dao.layerIsActive = false

            val writes: List<suspend () -> Unit> =
                listOf(
                    { repository.insertAnnotation(original.copy(id = 0L)) },
                    { repository.updateAnnotation(original) },
                    { repository.restoreBatch(listOf(original)) },
                    { repository.clearPage(original.layerId, original.page) },
                    { repository.deleteAnnotation(original.id) },
                )
            writes.forEachIndexed { index, write ->
                val inserted = dao.lastInserted
                val updates = dao.updateWriteCount
                val rows = dao.getPageBounded(original.layerId, original.page).toList()
                val failure = runCatching { write() }.exceptionOrNull()
                assertEquals(inserted, dao.lastInserted)
                assertEquals(updates, dao.updateWriteCount)
                assertEquals(rows, dao.getPageBounded(original.layerId, original.page))
                assertTrue("Detached write $index must be rejected", failure is IllegalStateException)
            }

            dao.layerIsActive = true
            assertEquals(77L, repository.insertAnnotation(original.copy(id = 0L)))
        }

    @Test
    fun `export annotations preserve requested layer order`() =
        runTest {
            val master = annotation(id = 1L, layerId = 100L, zIndex = 10L)
            val project = annotation(id = 2L, layerId = 200L, zIndex = 0L)
            val repository =
                PatternAnnotationRepository(
                    FakePatternAnnotationDao(
                        patternAnnotations = listOf(project.toEntity(), master.toEntity()),
                    ),
                )

            val result = repository.getForLayers(listOf(master.layerId, project.layerId))

            assertEquals(listOf(master, project), result)
        }

    @Test
    fun `export query accepts annotation boundary and rejects boundary plus one`() =
        runTest {
            val acceptedRows =
                (1L..PATTERN_PDF_EXPORT_MAX_ANNOTATIONS.toLong()).map { id ->
                    annotation(id = id, layerId = 100L, zIndex = id).copy(page = (id / 256L).toInt()).toEntity()
                }
            val acceptedDao = FakePatternAnnotationDao(patternAnnotations = acceptedRows)
            val acceptedRepository = PatternAnnotationRepository(acceptedDao)

            val accepted =
                acceptedRepository.getForLayersForExport(
                    layerIds = listOf(100L),
                    maxAnnotations = PATTERN_PDF_EXPORT_MAX_ANNOTATIONS,
                    maxPayloadBytes = PATTERN_PDF_EXPORT_MAX_ANNOTATION_PAYLOAD_BYTES,
                )

            assertEquals(PATTERN_PDF_EXPORT_MAX_ANNOTATIONS + 1, acceptedDao.lastExportQueryLimit)
            assertEquals(PATTERN_PDF_EXPORT_MAX_ANNOTATIONS, accepted.size)

            val rejectedDao =
                FakePatternAnnotationDao(
                    patternAnnotations = acceptedRows + annotation(2_001L, 100L, 2_001L).toEntity(),
                )
            val rejectedRepository = PatternAnnotationRepository(rejectedDao)
            val failure =
                runCatching {
                    rejectedRepository.getForLayersForExport(
                        layerIds = listOf(100L),
                        maxAnnotations = PATTERN_PDF_EXPORT_MAX_ANNOTATIONS,
                        maxPayloadBytes = PATTERN_PDF_EXPORT_MAX_ANNOTATION_PAYLOAD_BYTES,
                    )
                }.exceptionOrNull()
            assertTrue(failure is IllegalStateException)
            assertEquals(null, rejectedDao.lastExportQueryLimit)
        }

    @Test
    fun `export rejects aggregate payload bytes before row materialization`() =
        runTest {
            val oversized =
                annotation(id = 1L, layerId = 100L, zIndex = 0L)
                    .toEntity()
                    .copy(payloadJson = "x".repeat(11))
            val dao = FakePatternAnnotationDao(patternAnnotations = listOf(oversized))
            val repository = PatternAnnotationRepository(dao)

            val failure =
                runCatching {
                    repository.getForLayersForExport(
                        layerIds = listOf(100L),
                        maxAnnotations = PATTERN_PDF_EXPORT_MAX_ANNOTATIONS,
                        maxPayloadBytes = 10L,
                    )
                }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertEquals(null, dao.lastExportQueryLimit)
        }

    private fun annotation(
        id: Long,
        layerId: Long,
        zIndex: Long,
    ) = PatternAnnotation(
        id = id,
        layerId = layerId,
        page = 0,
        kind = PatternAnnotationKind.LINE,
        payload =
            ShapePayload(
                start = NormalizedPatternPoint(0.1f, 0.1f),
                end = NormalizedPatternPoint(0.9f, 0.9f),
                strokeArgb = 0xFF000000.toInt(),
                strokeWidth = 2f,
            ),
        zIndex = zIndex,
        createdAt = id,
        updatedAt = id,
    )
}
