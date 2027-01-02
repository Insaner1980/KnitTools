package com.finnvek.knittools.repository

import android.content.Context
import com.finnvek.knittools.data.backup.BackupLimits
import com.finnvek.knittools.data.local.CounterHistoryEntity
import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ProjectCounterDao
import com.finnvek.knittools.data.local.ProjectCounterEntity
import com.finnvek.knittools.data.local.ProjectDocumentDao
import com.finnvek.knittools.data.local.SessionDao
import com.finnvek.knittools.data.local.toEntity
import com.finnvek.knittools.data.storage.PatternDocumentStorage
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.domain.model.CounterHistoryAction
import com.finnvek.knittools.domain.model.MainCounterChange
import com.finnvek.knittools.domain.model.PatternAnnotationLayer
import com.finnvek.knittools.domain.model.PatternAnnotationOwner
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.ProjectDocument
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CounterRepositoryMainCounterChangeTest {
    @Test
    fun `next step trims valid text and respects concurrent edits on save and completion`() =
        runTest {
            val dao = mockk<CounterProjectDao>()
            val repository = buildRepository(dao, mockk())
            val limit = BackupLimits.MAX_FIELD_CHARACTERS
            val longest = "x".repeat(limit)
            coEvery { dao.updateNextStep(7L, null, longest) } returns 1
            coEvery { dao.updateNextStep(7L, "stale", "cuff") } returns 0
            coEvery { dao.updateNextStep(7L, "stale", null) } returns 0
            coEvery { dao.updateNextStep(7L, longest, null) } returns 1

            assertFalse(repository.saveNextStep(7L, null, "  "))
            assertFalse(repository.saveNextStep(7L, null, longest + "x"))
            assertTrue(repository.saveNextStep(7L, null, " $longest "))
            assertFalse(repository.saveNextStep(7L, "stale", "cuff"))
            assertFalse(repository.completeNextStep(7L, "stale"))
            assertTrue(repository.completeNextStep(7L, longest))
            coVerify(exactly = 4) { dao.updateNextStep(any(), any(), any()) }
        }

    @Test
    fun `correction preview matches clamped linked change and undo restores the actual delta once`() =
        runTest {
            val fixture = CorrectionFixture()
            val repository = fixture.repository
            val source = requireNotNull(fixture.snapshot()?.correctionSource)
            assertEquals(7, source.count)
            assertEquals(4, source.photoReading)
            assertEquals(listOf(0), source.linkedPreview(0))
            assertNull(source.latestHistoryId)
            assertTrue(repository.correctMainCounter(source, 0))
            assertEquals(0, fixture.linked.count)
            assertFalse(repository.correctMainCounter(source, 3))

            val corrected = requireNotNull(fixture.snapshot())
            assertEquals(0, corrected.project.count)
            assertEquals(1L, corrected.undoCorrectionId)
            assertEquals(1L, corrected.correctionSource?.latestHistoryId)
            assertEquals(CounterHistoryAction.CORRECTION, corrected.history.single().action)
            assertEquals(corrected.history, repository.observeCounterHistory(7L).first())
            assertFalse(repository.undoCountCorrection(7L, 9L, 2L, 0))
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 1))
            fixture.photo = fixture.photo?.copy(id = 10L)
            assertNull(fixture.snapshot()?.undoCorrectionId)
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 0))
            fixture.photo = fixture.photo?.copy(id = 9L)
            assertTrue(repository.undoCountCorrection(7L, 9L, 1L, 0))
            assertEquals(7, fixture.project?.count)
            assertEquals(2, fixture.linked.count)
            assertTrue(fixture.history.isEmpty())
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 7))
        }

    @Test
    fun `correction requires the same active project decodable photo and linked readings`() =
        runTest {
            val fixture = CorrectionFixture()
            val repository = fixture.repository
            val source = requireNotNull(fixture.snapshot()?.correctionSource)
            assertFalse(repository.correctMainCounter(source, -1))
            assertFalse(repository.correctMainCounter(source, source.count))
            assertFalse(repository.correctMainCounter(source.copy(projectId = 0L), 4))
            fixture.decodable = false
            assertFalse(repository.correctMainCounter(source, 4))
            fixture.decodable = true
            fixture.linked = fixture.linked.copy(count = 3)
            assertFalse(repository.correctMainCounter(source, 4))
            fixture.linked = fixture.linked.copy(count = 2)
            val project = requireNotNull(fixture.project)
            fixture.project = project.copy(isCompleted = true)
            assertNull(fixture.snapshot()?.correctionSource)
            assertFalse(repository.correctMainCounter(source, 4))
            fixture.project = project
            fixture.photo = null
            assertNull(fixture.snapshot()?.correctionSource)
            assertFalse(repository.correctMainCounter(source, 4))
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 7))
            fixture.project = null
            assertNull(fixture.snapshot())
            assertFalse(repository.correctMainCounter(source, 4))
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 7))
            assertTrue(fixture.history.isEmpty())
        }

    @Test
    fun `main undo cannot discard stitches added after a correction`() =
        runTest {
            val fixture = CorrectionFixture()
            val repository = fixture.repository
            val source = requireNotNull(fixture.snapshot()?.correctionSource)
            assertTrue(repository.correctMainCounter(source, 4))
            assertTrue(repository.observeCanUndo(7L).first())
            fixture.project = fixture.project?.copy(stitchTrackingEnabled = true, stitchCount = 8, currentStitch = 3)
            assertFalse(repository.observeCanUndo(7L).first())
            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))
            assertEquals(4, fixture.project?.count)
            assertEquals(3, fixture.project?.currentStitch)
            assertTrue(repository.undoCountCorrection(7L, 9L, fixture.history.single().id, 4, confirmedStitches = 3))
        }

    @Test
    fun `undo rejects stale stitches invalid identities and damaged correction history`() =
        runTest {
            val fixture = CorrectionFixture()
            val repository = fixture.repository
            fixture.project = fixture.project?.copy(stitchTrackingEnabled = true, stitchCount = 8, currentStitch = 3)
            assertEquals(3, fixture.snapshot()?.correctionSource?.stitchToReset)
            assertFalse(repository.undoCountCorrection(0L, 9L, 1L, 7))
            assertFalse(repository.undoCountCorrection(7L, 0L, 1L, 7))
            assertFalse(repository.undoCountCorrection(7L, 9L, 0L, 7))
            assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 7, 2))
            val entry =
                CounterHistoryEntity(id = 1L, projectId = 7L, action = "correction", previousValue = 2, newValue = 7)
            for (invalid in listOf(entry, entry.copy(linkedCounterDeltasJson = "{"), entry.copy(previousValue = 7))) {
                fixture.history.clear()
                fixture.history += invalid
                assertNull(fixture.snapshot()?.undoCorrectionId)
                assertFalse(repository.undoCountCorrection(7L, 9L, 1L, 7, 3))
                assertEquals(invalid, fixture.history.single())
            }
            assertEquals(7, fixture.project?.count)
        }

    @Test
    fun `undo restores actual linked changes across clamping and repository recreation`() =
        runTest {
            val cases =
                listOf(
                    MainCounterChange.Reset to 2,
                    MainCounterChange.Decrement to 2,
                    MainCounterChange.Increment to Int.MAX_VALUE,
                    MainCounterChange.Increment to Int.MIN_VALUE,
                )
            for ((change, initialLinkedCount) in cases) {
                var project = CounterProjectEntity(id = 7L, name = "Undo", count = 7, stepSize = 5)
                var linked =
                    ProjectCounterEntity(
                        id = 20L,
                        projectId = 7L,
                        name = "Linked",
                        count = initialLinkedCount,
                        linkedToMainCounter = true,
                    )
                val history = mutableListOf<CounterHistoryEntity>()
                val projectDao = mockk<CounterProjectDao>(relaxed = true)
                val counterDao = mockk<ProjectCounterDao>(relaxed = true)
                coEvery { projectDao.getProject(7L) } answers { project }
                every { counterDao.getCountersForProject(7L) } answers { flowOf(listOf(linked)) }
                coEvery { counterDao.updateCount(20L, any()) } answers { linked = linked.copy(count = secondArg()) }
                projectDao.recordCounterHistory(7L, history) { project = project.copy(count = it) }

                assertTrue(buildRepository(projectDao, counterDao).applyMainCounterChange(7L, change))
                if (initialLinkedCount == Int.MIN_VALUE) assertEquals(5, linked.count)
                val addedLater = linked.copy(id = 21L, count = 9)
                every { counterDao.getCountersForProject(7L) } answers { flowOf(listOf(linked, addedLater)) }
                val manualDelta = if (change == MainCounterChange.Reset) 1 else 0
                linked = linked.copy(count = linked.count + manualDelta, linkedToMainCounter = false)

                assertTrue(buildRepository(projectDao, counterDao).applyMainCounterChange(7L, MainCounterChange.Undo))

                assertEquals(7, project.count)
                assertEquals(initialLinkedCount.coerceAtLeast(0) + manualDelta, linked.count)
                coVerify(exactly = 0) { counterDao.updateCount(21L, any()) }
            }
        }

    @Test
    fun `step size update validates and targets only the existing project step`() =
        runTest {
            val dao = mockk<CounterProjectDao>(relaxed = true)
            val transaction = MainCounterRecordingTransactionRunner()
            coEvery { dao.getProject(7L) } returns CounterProjectEntity(id = 7L, name = "Step", count = 42)
            coEvery { dao.getProject(8L) } returns null
            val repository = buildRepository(dao, mockk(relaxed = true), transaction)
            assertTrue(repository.updateProjectStepSize(7L, 5))
            assertFalse(repository.updateProjectStepSize(8L, 5))
            assertFalse(repository.updateProjectStepSize(7L, 0))
            assertFalse(repository.updateProjectStepSize(7L, 100))
            coVerify(exactly = 1) { dao.updateStepSize(7L, 5, any()) }
            coVerify(exactly = 0) { dao.updateCount(any(), any(), any()) }
            assertEquals(2, transaction.runCount)
        }

    @Test
    fun `applyMainCounterChange increments linked counters by the real main-counter delta`() =
        runTest {
            val transactionRunner = MainCounterRecordingTransactionRunner()
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 5, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Cardigan",
                    count = 10,
                    stepSize = 2,
                    stitchCount = 80,
                    stitchTrackingEnabled = true,
                    currentStitch = 11,
                )
            val writeTransactions = mutableListOf<Int?>()
            coEvery {
                projectDao.updateCounterStateWithHistory(any(), any(), any(), any(), any(), any(), any())
            } answers {
                writeTransactions += transactionRunner.activeTransaction
            }
            coEvery { projectDao.updateCurrentStitch(any(), any(), any()) } answers {
                writeTransactions += transactionRunner.activeTransaction
            }
            coEvery { counterDao.updateCount(any(), any()) } answers {
                writeTransactions += transactionRunner.activeTransaction
            }
            coEvery { counterDao.updateRepeatSectionState(any(), any(), any()) } answers {
                writeTransactions += transactionRunner.activeTransaction
            }
            val repository = buildRepository(projectDao, counterDao, transactionRunner)

            val changed = repository.applyMainCounterChange(7L, MainCounterChange.Increment)

            assertTrue(changed)
            assertEquals(1, transactionRunner.runCount)
            assertEquals(List(4) { 1 }, writeTransactions)
            coVerify {
                projectDao.updateCounterStateWithHistory(
                    projectId = 7L,
                    count = 12,
                    stepSize = 2,
                    action = "increment",
                    previousValue = 10,
                    updatedAt = any(),
                    linkedCounterDeltasJson = any(),
                )
                projectDao.updateCurrentStitch(7L, 0, any())
                counterDao.updateCount(20L, 7)
                counterDao.updateRepeatSectionState(22L, 2, 3)
            }
            coVerify(exactly = 0) { counterDao.updateCount(21L, any()) }
        }

    @Test
    fun `queued tap uses displayed step without replacing a newer step preference`() =
        runTest {
            val dao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { dao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Scarf", count = 10, stepSize = 5)
            val counters = linkedCounterDao(projectId = 7L, linkedCount = 4, unlinkedCount = 9)
            val repository = buildRepository(dao, counters)

            assertTrue(repository.applyMainCounterChange(7L, MainCounterChange.Increment, stepAtTap = 2))
            coVerify { dao.updateCounterStateWithHistory(7L, 12, 5, "increment", 10, any(), any()) }
        }

    @Test
    fun `applyMainCounterChange ignores repeat sections even if their linked flag is true`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao =
                linkedCounterDao(
                    projectId = 7L,
                    linkedCount = 5,
                    unlinkedCount = 9,
                    repeatSectionLinked = true,
                )
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Cardigan", count = 10, stepSize = 2)
            val repository = buildRepository(projectDao, counterDao)

            val changed = repository.applyMainCounterChange(7L, MainCounterChange.Increment)

            assertTrue(changed)
            coVerify { counterDao.updateCount(20L, 7) }
            coVerify(exactly = 0) { counterDao.updateCount(22L, any()) }
        }

    @Test
    fun `applyMainCounterChange decrement uses clamped main delta for linked counters`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 3, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Hat", count = 1, stepSize = 3)
            val repository = buildRepository(projectDao, counterDao)

            val changed = repository.applyMainCounterChange(7L, MainCounterChange.Decrement)

            assertTrue(changed)
            coVerify {
                projectDao.updateCounterStateWithHistory(
                    projectId = 7L,
                    count = 0,
                    stepSize = 3,
                    action = "decrement",
                    previousValue = 1,
                    updatedAt = any(),
                    linkedCounterDeltasJson = any(),
                )
                counterDao.updateCount(20L, 2)
            }
        }

    @Test
    fun `applyMainCounterChange reset moves linked counters by reset delta without going below zero`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 4, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Sweater", count = 30, stepSize = 1)
            val repository = buildRepository(projectDao, counterDao)

            val changed = repository.applyMainCounterChange(7L, MainCounterChange.Reset)

            assertTrue(changed)
            coVerify {
                projectDao.updateCounterStateWithHistory(
                    projectId = 7L,
                    count = 0,
                    stepSize = 1,
                    action = "reset",
                    previousValue = 30,
                    updatedAt = any(),
                    linkedCounterDeltasJson = any(),
                )
                counterDao.updateCount(20L, 0)
            }
        }

    @Test
    fun `applyMainCounterChange undo applies inverse history delta to linked counters`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 6, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Socks",
                    count = 12,
                    stepSize = 1,
                    stitchCount = 80,
                    stitchTrackingEnabled = true,
                    currentStitch = 8,
                )
            coEvery { projectDao.getLatestHistory(7L) } returns
                CounterHistoryEntity(
                    id = 55L,
                    projectId = 7L,
                    action = "increment",
                    previousValue = 10,
                    newValue = 12,
                )
            val repository = buildRepository(projectDao, counterDao)

            val changed = repository.applyMainCounterChange(7L, MainCounterChange.Undo)

            assertTrue(changed)
            coVerify {
                projectDao.updateCount(7L, 10, any())
                projectDao.deleteHistoryById(55L)
                projectDao.updateCurrentStitch(7L, 0, any())
                counterDao.updateCount(20L, 4)
            }
        }

    // CPD-OFF: Undo-testin skenaariokohtainen asetelma pidetaan testin yhteydessa.
    @Test
    fun `undo rejects history that no longer matches current project state`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 6, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Socks", count = 13)
            coEvery { projectDao.getLatestHistory(7L) } returns
                CounterHistoryEntity(
                    id = 55L,
                    projectId = 7L,
                    action = "increment",
                    previousValue = 10,
                    newValue = 12,
                )
            val repository = buildRepository(projectDao, counterDao)

            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            coVerify(exactly = 0) {
                projectDao.updateCount(any(), any(), any())
                projectDao.deleteHistoryById(any())
                counterDao.updateCount(any(), any())
            }
        }
    // CPD-ON

    @Test
    fun `undo rejects incompatible history action`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Socks", count = 12)
            coEvery { projectDao.getLatestHistory(7L) } returns
                CounterHistoryEntity(
                    id = 55L,
                    projectId = 7L,
                    action = "import",
                    previousValue = 10,
                    newValue = 12,
                )
            val repository = buildRepository(projectDao, linkedCounterDao(7L, 0, 0))

            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            coVerify(exactly = 0) {
                projectDao.updateCount(any(), any(), any())
                projectDao.deleteHistoryById(any())
            }
        }

    @Test
    fun `undo is unavailable for negative restored counts and inconsistent action direction`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            var project = CounterProjectEntity(id = 7L, name = "Socks", count = -1)
            var history =
                CounterHistoryEntity(id = 55L, projectId = 7L, action = "decrement", previousValue = 3, newValue = -1)
            every { projectDao.observeProject(7L) } answers { flowOf(project) }
            coEvery { projectDao.getProject(7L) } answers { project }
            coEvery { projectDao.getLatestHistory(7L) } answers { history }
            val repository = buildRepository(projectDao, linkedCounterDao(7L, 0, 0))

            assertFalse(repository.observeCanUndo(7L).first())
            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            history = history.copy(newValue = 0)
            assertFalse(repository.observeCanUndo(7L).first())
            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            project = project.copy(count = 4)
            history = history.copy(newValue = 4)
            assertFalse(repository.observeCanUndo(7L).first())
            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            project = project.copy(count = 0)
            history = history.copy(action = "increment", previousValue = -1, newValue = 0)
            assertFalse(repository.observeCanUndo(7L).first())
            assertFalse(repository.applyMainCounterChange(7L, MainCounterChange.Undo))

            coVerify(exactly = 0) {
                projectDao.updateCount(any(), any(), any())
                projectDao.deleteHistoryById(any())
            }
        }

    @Test
    fun `applyWidgetCountChange uses the same linked-counter delta semantics`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 0, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Widget project", count = 5, stepSize = 1)
            val repository = buildRepository(projectDao, counterDao)

            val changed = repository.applyWidgetCountChange(7L, increment = true)

            assertTrue(changed)
            coVerify {
                projectDao.updateCounterStateWithHistory(
                    projectId = 7L,
                    count = 6,
                    stepSize = 1,
                    action = "increment",
                    previousValue = 5,
                    updatedAt = any(),
                    linkedCounterDeltasJson = any(),
                )
                counterDao.updateCount(20L, 1)
            }
        }

    @Test
    fun `applyMainCounterChange leaves completed and unchanged projects untouched`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val counterDao = linkedCounterDao(projectId = 7L, linkedCount = 1, unlinkedCount = 9)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(id = 7L, name = "Done", count = 5, isCompleted = true)
            val repository = buildRepository(projectDao, counterDao)

            val completedChanged = repository.applyMainCounterChange(7L, MainCounterChange.Increment)

            coEvery { projectDao.getProject(8L) } returns
                CounterProjectEntity(id = 8L, name = "Zero", count = 0, stepSize = 3)
            val unchanged = repository.applyMainCounterChange(8L, MainCounterChange.Decrement)

            assertFalse(completedChanged)
            assertFalse(unchanged)
            coVerify(exactly = 0) {
                projectDao.updateCounterStateWithHistory(any(), any(), any(), any(), any(), any(), any())
                counterDao.updateCount(any(), any())
            }
        }

    @Test
    fun `stitch count update clamps and persists the complete state atomically`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Cardigan",
                    stitchCount = 96,
                    stitchTrackingEnabled = true,
                    currentStitch = 90,
                )
            val repository = buildRepository(projectDao, mockk(relaxed = true))

            assertTrue(repository.updateProjectStitchCount(7L, 80))
            assertFalse(repository.updateProjectStitchCount(7L, 0))

            coVerify(exactly = 1) {
                projectDao.updateStitchState(
                    id = 7L,
                    stitchCount = 80,
                    trackingEnabled = true,
                    currentStitch = 80,
                    updatedAt = any(),
                )
            }
        }

    @Test
    fun `stitch tracking enable starts from a valid disabled state and disable resets it`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Cardigan",
                    stitchCount = 80,
                    stitchTrackingEnabled = false,
                    currentStitch = 75,
                )
            val repository = buildRepository(projectDao, mockk(relaxed = true))

            assertTrue(repository.updateStitchTrackingEnabled(7L, true))
            assertTrue(repository.updateStitchTrackingEnabled(7L, false))

            coVerify {
                projectDao.updateStitchState(7L, 80, true, 0, any())
                projectDao.updateStitchState(7L, 80, false, 0, any())
            }
        }

    @Test
    fun `stitch change rejects hidden completed and out of range state`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val repository = buildRepository(projectDao, mockk(relaxed = true))

            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Hidden",
                    stitchCount = null,
                    stitchTrackingEnabled = true,
                    currentStitch = 2,
                )
            assertFalse(repository.applyStitchChange(7L, increment = false))

            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Completed",
                    stitchCount = 80,
                    stitchTrackingEnabled = true,
                    currentStitch = 2,
                    isCompleted = true,
                )
            assertFalse(repository.applyStitchChange(7L, increment = true))

            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Invalid",
                    stitchCount = 80,
                    stitchTrackingEnabled = true,
                    currentStitch = 81,
                )
            assertFalse(repository.applyStitchChange(7L, increment = false))

            coVerify(exactly = 0) { projectDao.updateCurrentStitch(any(), any(), any()) }
        }

    @Test
    fun `stitch increment reaches Int maximum without overflow`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Large",
                    stitchCount = Int.MAX_VALUE,
                    stitchTrackingEnabled = true,
                    currentStitch = Int.MAX_VALUE - 1,
                )
            val repository = buildRepository(projectDao, mockk(relaxed = true))

            assertTrue(repository.applyStitchChange(7L, increment = true))

            coVerify { projectDao.updateCurrentStitch(7L, Int.MAX_VALUE, any()) }
        }

    @Test
    fun `transaction cancellation propagates`() =
        runTest {
            val repository =
                buildRepository(
                    mockk(relaxed = true),
                    mockk(relaxed = true),
                    transactionRunner =
                        object : DatabaseTransactionRunner {
                            override suspend fun <T> run(block: suspend () -> T): T =
                                throw CancellationException("cancelled")
                        },
                )

            try {
                repository.applyMainCounterChange(7L, MainCounterChange.Increment)
                fail("CancellationException expected")
            } catch (_: CancellationException) {
                // Peruutus kuuluu välittää kutsujalle muuttamatta sitä tavalliseksi virheeksi.
            }
        }
}

class CounterRepositoryReadingGuideTest {
    @Test
    fun `follow moves hidden reading line to exact marker in the counter transaction`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Followed",
                    count = 7,
                    stepSize = 1,
                )
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            val document =
                projectDocument(
                    rowMapping = "[{\"row\":8,\"page\":2,\"yPosition\":0.7}]",
                    readingLineYFraction = 0.4f,
                )
            coEvery { documentRepository.getActiveDocument(7L) } returns document
            val transactions = MainCounterRecordingTransactionRunner()
            var countTransaction: Int? = null
            var viewerTransaction: Int? = null
            coEvery {
                projectDao.updateCounterStateWithHistory(any(), any(), any(), any(), any(), any(), any())
            } answers {
                countTransaction = transactions.activeTransaction
            }
            coEvery { documentRepository.updateViewerStateInTransaction(any()) } answers {
                viewerTransaction = transactions.activeTransaction
                true
            }
            val repository = buildRepository(projectDao, linkedCounterDao(7L, 0, 0), transactions, documentRepository)

            assertTrue(repository.applyMainCounterChange(7L, MainCounterChange.Increment))
            assertEquals(1, countTransaction)
            assertEquals(countTransaction, viewerTransaction)

            coVerify {
                documentRepository.updateViewerStateInTransaction(
                    match { it.id == document.id && it.currentPage == 2 && it.readingLineYFraction == 0.7f },
                )
            }
        }

    @Test
    fun `undo restores the reading line origin after every kind of move`() =
        runTest {
            val first = "[{\"row\":8,\"page\":1,\"yPosition\":0.18}]"
            val partial =
                "[{\"row\":10,\"page\":0,\"yPosition\":0.2},{\"row\":50,\"page\":0,\"yPosition\":0.6}]"
            val moves = listOf(Triple(7, 1, first), Triple(42, 33, partial), Triple(42, 403, null))
            for ((start, step, mapping) in moves) {
                val document = projectDocument(rowMapping = mapping, readingLineYFraction = 0.5f)
                val fixture = ReadingLineFixture(start, step, document)
                val before = fixture.position
                assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Increment))
                assertNotEquals(before, fixture.position)
                assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Undo))
                assertEquals("$start + $step", before, fixture.position)
            }
        }

    @Test
    fun `undo leaves a reading line that was moved after the change where it is`() =
        runTest {
            val moves =
                listOf<(ProjectDocument) -> ProjectDocument>(
                    { it.copy(readingLineYFraction = 0.3f) },
                    { it.copy(currentPage = 2) },
                    { it.copy(id = 22L, readingLineYFraction = 0.4f) },
                )
            for (move in moves) {
                val fixture = ReadingLineFixture(7, 1, projectDocument())
                assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Increment))
                fixture.document = move(fixture.document)
                val moved = fixture.position
                assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Undo))
                assertEquals(moved, fixture.position)
            }
        }

    @Test
    fun `undo does not move a line that started following after the change`() =
        runTest {
            val fixture = ReadingLineFixture(7, 1, projectDocument(readingLineFollowCurrentRow = false))
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Increment))
            fixture.document = fixture.document.copy(readingLineFollowCurrentRow = true)
            val before = fixture.position
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Undo))
            assertEquals(before, fixture.position)
        }

    @Test
    fun `undo follows the marked rows when following started after the change`() =
        runTest {
            val mapping = "[{\"row\":7,\"page\":0,\"yPosition\":0.25},{\"row\":8,\"page\":0,\"yPosition\":0.75}]"
            val fixture = ReadingLineFixture(7, 1, projectDocument(readingLineFollowCurrentRow = false))
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Increment))
            fixture.document =
                fixture.document.copy(
                    rowMapping = mapping,
                    readingLineYFraction = 0.75f,
                    readingLineFollowCurrentRow = true,
                )
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Undo))
            assertEquals(0.25f, fixture.document.readingLineYFraction, 0f)
        }

    @Test
    fun `undo of history saved without a line origin still follows the row change`() =
        runTest {
            val fixture = ReadingLineFixture(7, 1, projectDocument())
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Increment))
            fixture.history[0] = fixture.history[0].copy(linkedCounterDeltasJson = "{}")
            assertTrue(fixture.repository.applyMainCounterChange(7L, MainCounterChange.Undo))
            assertEquals(0.5f, fixture.document.readingLineYFraction, 0.0001f)
        }

    @Test
    fun `paused follow leaves persisted page and Y unchanged`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Paused",
                    count = 7,
                )
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            coEvery { documentRepository.getActiveDocument(7L) } returns
                projectDocument(
                    currentPage = 3,
                    readingLineYFraction = 0.6f,
                    readingLineFollowCurrentRow = false,
                )
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documentRepository)

            assertTrue(repository.applyMainCounterChange(7L, MainCounterChange.Increment))

            coVerify(exactly = 0) { documentRepository.updateViewerStateInTransaction(any()) }
        }

    @Test
    fun `calibration re-evaluates current row with zero delta`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Calibrated",
                    count = 12,
                )
            val mapping = "[{\"row\":12,\"page\":4,\"yPosition\":0.35}]"
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            val document = projectDocument()
            coEvery { documentRepository.getActiveDocument(7L) } returns document
            coEvery { documentRepository.updateViewerStateInTransaction(any()) } returns true
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documentRepository)

            repository.updatePatternRowMapping(7L, mapping)

            coVerify {
                documentRepository.updateViewerStateInTransaction(
                    match {
                        it.id == document.id &&
                            it.rowMapping == mapping &&
                            it.currentPage == 4 &&
                            it.readingLineYFraction == 0.35f
                    },
                )
            }
        }

    @Test
    fun `manual page and line movement pause follow without creating markers`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            coEvery { projectDao.getProject(7L) } returns
                CounterProjectEntity(
                    id = 7L,
                    name = "Manual",
                )
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            var document = projectDocument(currentPage = 1, readingLineYFraction = 0.4f).copy(readingLineEnabled = true)
            coEvery { documentRepository.getActiveDocument(7L) } answers { document }
            coEvery { documentRepository.updateViewerStateInTransaction(any()) } answers {
                document = firstArg()
                true
            }
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documentRepository)

            assertTrue(repository.updateCurrentPatternPage(7L, 2))
            assertFalse(repository.updateCurrentPatternPage(7L, 3))
            assertNull(document.rowMapping)
            document = projectDocument(currentPage = 1, readingLineYFraction = 0.4f).copy(readingLineEnabled = true)
            assertTrue(repository.commitManualReadingLinePosition(7L, 0.8f))
            assertFalse(repository.commitManualReadingLinePosition(7L, 0.85f))
            assertNull(document.rowMapping)

            coVerify {
                documentRepository.updateViewerStateInTransaction(
                    match { it.currentPage == 2 && it.readingLineYFraction == 0.4f && !it.readingLineFollowCurrentRow },
                )
                documentRepository.updateViewerStateInTransaction(
                    match { it.currentPage == 3 && it.readingLineYFraction == 0.4f && !it.readingLineFollowCurrentRow },
                )
                documentRepository.updateViewerStateInTransaction(
                    match { it.currentPage == 1 && it.readingLineYFraction == 0.8f && !it.readingLineFollowCurrentRow },
                )
                documentRepository.updateViewerStateInTransaction(
                    match {
                        it.currentPage == 1 && it.readingLineYFraction == 0.85f && !it.readingLineFollowCurrentRow
                    },
                )
            }
        }

    @Test
    fun `reading line writes clamp out of range positions on the active document`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val documents = mockk<ProjectDocumentRepository>(relaxed = true)
            val active = projectDocument()
            coEvery { documents.getActiveDocument(7L) } returns active
            coEvery { documents.updateViewerStateInTransaction(any()) } returns true
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documents)

            repository.updateReadingLine(7L, true, 1.5f)
            repository.updateReadingLine(7L, false, 0.4f)

            coVerify(exactly = 1) {
                documents.updateViewerStateInTransaction(
                    active.copy(readingLineEnabled = true, readingLineYFraction = 0.95f),
                )
            }
            coVerify(exactly = 1) {
                documents.updateViewerStateInTransaction(
                    active.copy(readingLineEnabled = false, readingLineYFraction = 0.4f),
                )
            }
        }

    @Test
    fun `reading line persists the active document and preserves its other viewer settings in the transaction`() =
        runTest {
            val transaction = MainCounterRecordingTransactionRunner()
            val projects = mockk<CounterProjectDao>()
            val documents = mockk<ProjectDocumentDao>()
            val layers = mockk<PatternAnnotationLayerRepository>()
            val active =
                projectDocument(currentPage = 3, rowMapping = "1:3:0.2").copy(
                    verticalReadingGuideEnabled = true,
                    verticalReadingGuideXFraction = 0.7f,
                )
            coEvery { layers.getActiveProjectLayer(7L) } returns null
            coEvery { documents.getPrimary(7L) } returns active.toEntity()
            coEvery {
                documents.updateViewerState(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
            } answers {
                assertEquals(1, transaction.activeTransaction)
                1
            }
            val repository =
                buildRepository(
                    projects,
                    linkedCounterDao(7L, 0, 0),
                    transaction,
                    ProjectDocumentRepository(documents, projects, mockk(), layers, transaction, mockk()),
                )

            repository.updateReadingLine(7L, true, -1f)

            coVerify(exactly = 1) {
                documents.updateViewerState(
                    documentId = active.id,
                    projectId = active.projectId,
                    currentPage = active.currentPage,
                    rowMapping = active.rowMapping,
                    readingLineEnabled = true,
                    readingLineYFraction = 0.05f,
                    readingLineFollowCurrentRow = true,
                    verticalReadingGuideEnabled = true,
                    verticalReadingGuideXFraction = 0.7f,
                    updatedAt = any(),
                )
            }
        }

    @Test
    fun `reading line visibility and a delayed drag stay on the selected secondary document`() =
        runTest {
            val transaction = MainCounterRecordingTransactionRunner()
            val projects = mockk<CounterProjectDao>()
            val documents = mockk<ProjectDocumentDao>()
            val layers = mockk<PatternAnnotationLayerRepository>()
            val secondary =
                projectDocument(currentPage = 4, rowMapping = "2:4:0.3", readingLineYFraction = 0.3f).copy(
                    id = 22L,
                    documentKey = "import:22",
                    isPrimary = false,
                    sortOrder = 1,
                    verticalReadingGuideEnabled = true,
                    verticalReadingGuideXFraction = 0.7f,
                )
            coEvery { layers.getActiveProjectLayer(7L) } returns
                PatternAnnotationLayer(
                    owner = PatternAnnotationOwner.Project(7L, secondary.documentKey),
                    isActive = true,
                    createdAt = 1L,
                    updatedAt = 1L,
                )
            coEvery { documents.getPrimary(7L) } returns projectDocument().toEntity()
            coEvery { documents.getByDocumentKey(7L, secondary.documentKey) } returns secondary.toEntity()
            coEvery {
                documents.updateViewerState(22L, 7L, 4, secondary.rowMapping, true, any(), any(), true, 0.7f, any())
            } answers {
                assertTrue(transaction.activeTransaction != null)
                1
            }
            val repository =
                buildRepository(
                    projects,
                    linkedCounterDao(7L, 0, 0),
                    transaction,
                    ProjectDocumentRepository(documents, projects, mockk(), layers, transaction, mockk()),
                )

            repository.updateReadingLineVisibility(7L, true)
            coEvery { layers.getActiveProjectLayer(7L) } returns null
            coEvery { documents.getById(22L) } returns secondary.copy(readingLineEnabled = true).toEntity()
            assertTrue(repository.commitManualReadingLinePosition(7L, 1.2f, secondary.id))

            coVerify(exactly = 1) {
                documents.updateViewerState(22L, 7L, 4, secondary.rowMapping, true, 0.3f, true, true, 0.7f, any())
                documents.updateViewerState(22L, 7L, 4, secondary.rowMapping, true, 0.95f, false, true, 0.7f, any())
            }
            coVerify(exactly = 0) { documents.getPrimary(7L) }
        }

    @Test
    fun `viewer write targets the document that initiated the action`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            val selectedDocument = projectDocument(currentPage = 1)
            coEvery { documentRepository.getDocument(selectedDocument.id) } returns selectedDocument
            coEvery { documentRepository.updateViewerStateInTransaction(any()) } returns true
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documentRepository)

            repository.updateCurrentPatternPage(7L, 2, selectedDocument.id)

            coVerify(exactly = 0) { documentRepository.getActiveDocument(7L) }
            coVerify(exactly = 1) {
                documentRepository.updateViewerStateInTransaction(
                    match { it.id == selectedDocument.id && it.currentPage == 2 },
                )
            }
        }

    @Test
    fun `partial vertical guide writes preserve the target document state`() =
        runTest {
            val projectDao = mockk<CounterProjectDao>(relaxed = true)
            val documentRepository = mockk<ProjectDocumentRepository>(relaxed = true)
            var selectedDocument =
                projectDocument().copy(
                    verticalReadingGuideEnabled = true,
                    verticalReadingGuideXFraction = 0.8f,
                )
            coEvery { documentRepository.getDocument(selectedDocument.id) } answers { selectedDocument }
            coEvery { documentRepository.updateViewerStateInTransaction(any()) } answers {
                selectedDocument = firstArg()
                true
            }
            val repository =
                buildRepository(projectDao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documentRepository)

            repository.updateVerticalReadingGuide(
                id = 7L,
                enabled = false,
                xFraction = null,
                documentId = selectedDocument.id,
            )
            repository.updateVerticalReadingGuide(
                id = 7L,
                enabled = null,
                xFraction = 0.3f,
                documentId = selectedDocument.id,
            )

            coVerify(exactly = 1) {
                documentRepository.updateViewerStateInTransaction(
                    match { !it.verticalReadingGuideEnabled && it.verticalReadingGuideXFraction == 0.8f },
                )
            }
            coVerify(exactly = 1) {
                documentRepository.updateViewerStateInTransaction(
                    match { !it.verticalReadingGuideEnabled && it.verticalReadingGuideXFraction == 0.3f },
                )
            }
        }
}

private class ReadingLineFixture(
    count: Int,
    step: Int,
    var document: ProjectDocument,
) {
    private var project = CounterProjectEntity(id = 7L, name = "Line", count = count, stepSize = step)
    val history = mutableListOf<CounterHistoryEntity>()
    val position get() = Triple(document.id, document.currentPage, document.readingLineYFraction)
    val repository: CounterRepository

    init {
        val dao = mockk<CounterProjectDao>(relaxed = true)
        coEvery { dao.getProject(7L) } answers { project }
        dao.recordCounterHistory(7L, history) { project = project.copy(count = it) }
        val documents = mockk<ProjectDocumentRepository>()
        coEvery { documents.getActiveDocument(7L) } answers { document }
        coEvery { documents.updateViewerStateInTransaction(any()) } answers {
            document = firstArg()
            true
        }
        repository = buildRepository(dao, linkedCounterDao(7L, 0, 0), projectDocumentRepository = documents)
    }
}

private class CorrectionFixture {
    var project: CounterProjectEntity? = CounterProjectEntity(id = 7L, name = "Cuff", count = 7)
    var photo: ProgressPhoto? = ProgressPhoto(9L, 7L, "file:///cuff.jpg", 4)
    var decodable = true
    var linked = ProjectCounterEntity(id = 20L, projectId = 7L, name = "Linked", count = 2, linkedToMainCounter = true)
    val history = mutableListOf<CounterHistoryEntity>()
    val repository: CounterRepository

    init {
        val dao = mockk<CounterProjectDao>(relaxed = true)
        val counters = mockk<ProjectCounterDao>(relaxed = true)
        val photos = mockk<ProgressPhotoRepository>()
        val manual = linked.copy(id = 21L, linkedToMainCounter = false)
        val repeat = linked.copy(id = 22L, counterType = "REPEAT_SECTION")
        coEvery { dao.getProject(7L) } answers { project }
        every { dao.observeProject(7L) } answers { flowOf(project) }
        every { dao.observeCounterHistory(7L) } answers { flowOf(history.toList()) }
        dao.recordCounterHistory(7L, history) { project = project?.copy(count = it) }
        every { counters.getCountersForProject(7L) } answers { flowOf(listOf(linked, manual, repeat)) }
        coEvery { counters.updateCount(20L, any()) } answers { linked = linked.copy(count = secondArg()) }
        every { photos.observeComparisonPhotos(7L) } answers { flowOf(listOfNotNull(photo)) }
        coEvery { photos.comparisonPhotosOnce(7L) } answers { listOfNotNull(photo) }
        every { photos.isDecodableComparisonPhoto(any()) } answers { decodable }
        repository = buildRepository(dao, counters, photos = photos)
    }

    suspend fun snapshot(): CountRecoverySnapshot? = repository.observeCountRecovery(7L).first()
}

private fun linkedCounterDao(
    projectId: Long,
    linkedCount: Int,
    unlinkedCount: Int,
    repeatSectionLinked: Boolean = false,
): ProjectCounterDao =
    mockk<ProjectCounterDao>(relaxed = true).also { dao ->
        every { dao.getCountersForProject(projectId) } returns
            flowOf(
                listOf(
                    ProjectCounterEntity(
                        id = 20L,
                        projectId = projectId,
                        name = "Linked",
                        count = linkedCount,
                        linkedToMainCounter = true,
                    ),
                    ProjectCounterEntity(
                        id = 21L,
                        projectId = projectId,
                        name = "Manual",
                        count = unlinkedCount,
                        linkedToMainCounter = false,
                    ),
                    ProjectCounterEntity(
                        id = 22L,
                        projectId = projectId,
                        name = "Repeat section",
                        count = 0,
                        counterType = "REPEAT_SECTION",
                        repeatStartRow = 1,
                        repeatEndRow = 5,
                        totalRepeats = 4,
                        linkedToMainCounter = repeatSectionLinked,
                    ),
                ),
            )
    }

private fun buildRepository(
    projectDao: CounterProjectDao,
    projectCounterDao: ProjectCounterDao,
    transactionRunner: DatabaseTransactionRunner = ImmediateRecordingTransactionRunner,
    projectDocumentRepository: ProjectDocumentRepository = emptyProjectDocumentRepository(),
    photos: ProgressPhotoRepository? = null,
): CounterRepository =
    CounterRepository(
        dao = projectDao,
        // CPD-OFF: Testin skenaariokohtainen asetelma pidetaan paikallisena ja luettavana.
        projectCounterDao = projectCounterDao,
        sessionDao = mockk<SessionDao>(relaxed = true),
        photoStorage = mockk<ProgressPhotoStorage>(relaxed = true),
        patternDocumentStorage = mockk<PatternDocumentStorage>(relaxed = true),
        context = mockk<Context>(relaxed = true),
        yarnCardRepository = mockk(relaxed = true),
        savedPatternRepository = mockk(relaxed = true),
        projectDocumentRepository = projectDocumentRepository,
        projectFolderDao = mockk(relaxed = true),
        transactionRunner = transactionRunner,
        ioDispatcher = Dispatchers.Unconfined,
        progressPhotoRepository = photos,
    )

private fun emptyProjectDocumentRepository(): ProjectDocumentRepository =
    mockk<ProjectDocumentRepository>(relaxed = true).also { repository ->
        coEvery { repository.getActiveDocument(any()) } returns null
    }

private fun projectDocument(
    currentPage: Int = 0,
    rowMapping: String? = null,
    readingLineYFraction: Float = 0.5f,
    readingLineFollowCurrentRow: Boolean = true,
): ProjectDocument =
    ProjectDocument(
        id = 21L,
        projectId = 7L,
        savedPatternId = null,
        documentKey = "import:21",
        label = "Pattern",
        localPdfUri = "content://pattern",
        sortOrder = 0,
        isPrimary = true,
        currentPage = currentPage,
        rowMapping = rowMapping,
        readingLineEnabled = false,
        readingLineYFraction = readingLineYFraction,
        readingLineFollowCurrentRow = readingLineFollowCurrentRow,
        verticalReadingGuideEnabled = false,
        verticalReadingGuideXFraction = 0.5f,
        createdAt = 1L,
        updatedAt = 1L,
    )

private object ImmediateRecordingTransactionRunner : DatabaseTransactionRunner {
    // CPD-ON
    override suspend fun <T> run(block: suspend () -> T): T = block()
}

private class MainCounterRecordingTransactionRunner : DatabaseTransactionRunner {
    var runCount: Int = 0
        private set
    var activeTransaction: Int? = null
        private set

    override suspend fun <T> run(block: suspend () -> T): T {
        activeTransaction = ++runCount
        try {
            return block()
        } finally {
            activeTransaction = null
        }
    }
}
