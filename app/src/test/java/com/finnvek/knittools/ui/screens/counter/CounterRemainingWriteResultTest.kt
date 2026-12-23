package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.domain.model.MainCounterChange
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CounterRemainingWriteResultTest : CounterViewModelFixture() {
    @Test
    fun `a delayed stitch read cannot undo an observed main counter reset`() =
        runTest {
            val project = observedProject.value.copy(stitchCount = 10, stitchTrackingEnabled = true)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            val vm = viewModel()
            advanceUntilIdle()
            val entered = CompletableDeferred<Unit>()
            val read = CompletableDeferred<Unit>()
            coEvery { repository.applyStitchChange(7L, true) } returns true
            coEvery { repository.getProject(7L) } coAnswers {
                entered.complete(Unit)
                read.await()
                project.copy(currentStitch = 1)
            }
            vm.incrementStitch()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.currentStitch)
            observedProject.value = project.copy(count = project.count + 1)
            advanceUntilIdle()
            assertEquals(true, entered.isCompleted)
            read.complete(Unit)
            advanceUntilIdle()
            assertEquals(0, vm.uiState.value.currentStitch)
        }

    @Test
    fun `stitch tap waits for a delayed row write`() = verifyDelayedRowWrite(undo = false)

    @Test
    fun `stitch tap waits for a delayed undo write`() = verifyDelayedRowWrite(undo = true)

    private fun verifyDelayedRowWrite(undo: Boolean) =
        runTest {
            var stored = observedProject.value.copy(count = 4, stitchCount = 10, stitchTrackingEnabled = true)
            observedProject.value = stored
            every { repository.getActiveProjects() } returns flowOf(listOf(stored))
            every { repository.observeCanUndo(7L) } returns flowOf(true)
            val vm = viewModel()
            advanceUntilIdle()
            val releaseRow = CompletableDeferred<Unit>()
            coEvery { repository.applyMainCounterChange(7L, any(), any()) } coAnswers {
                releaseRow.await()
                stored = stored.copy(count = if (undo) 3 else 5, currentStitch = 0)
                true
            }
            coEvery { repository.applyStitchChange(7L, true) } coAnswers {
                stored = stored.copy(currentStitch = stored.currentStitch + 1)
                true
            }
            coEvery { repository.getProject(7L) } coAnswers { stored }

            if (undo) vm.undo() else vm.increment()
            advanceUntilIdle()
            vm.incrementStitch()
            advanceUntilIdle()
            releaseRow.complete(Unit)
            advanceUntilIdle()

            assertEquals(if (undo) 3 else 5, stored.count)
            assertEquals(stored.currentStitch, vm.uiState.value.currentStitch)
            assertEquals(1, stored.currentStitch)
        }

    @Test
    fun `delayed row read preserves a later stitch increment`() = verifyLateRowRead(undo = false)

    @Test
    fun `delayed undo read preserves a later stitch increment`() = verifyLateRowRead(undo = true)

    private fun verifyLateRowRead(undo: Boolean) =
        runTest {
            val project = observedProject.value.copy(count = 4, stitchCount = 10, stitchTrackingEnabled = true)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            every { repository.observeCanUndo(7L) } returns flowOf(true)
            val vm = viewModel()
            advanceUntilIdle()
            val rowRead = CompletableDeferred<Unit>()
            val committed = project.copy(count = if (undo) 3 else 5, currentStitch = 0)
            var first = true
            coEvery { repository.applyMainCounterChange(7L, any(), any()) } returns true
            coEvery { repository.applyStitchChange(7L, true) } returns true
            coEvery { repository.getProject(7L) } coAnswers {
                if (first) {
                    first = false
                    rowRead.await()
                    committed
                } else {
                    committed.copy(currentStitch = 1)
                }
            }

            if (undo) vm.undo() else vm.increment()
            advanceUntilIdle()
            assertEquals(false, first)
            vm.incrementStitch()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.currentStitch)
            rowRead.complete(Unit)
            advanceUntilIdle()

            assertEquals(committed.count, vm.uiState.value.counter.count)
            assertEquals(1, vm.uiState.value.currentStitch)
        }

    @Test
    fun `earlier stitch save preserves the next optimistic increment`() =
        runTest {
            var stored = observedProject.value.copy(stitchCount = 10, currentStitch = 0, stitchTrackingEnabled = true)
            observedProject.value = stored
            coEvery { repository.getProject(7L) } coAnswers { stored }
            val secondWrite = CompletableDeferred<Unit>()
            coEvery { repository.applyStitchChange(7L, true) } coAnswers {
                if (stored.currentStitch == 1) secondWrite.await()
                stored = stored.copy(currentStitch = stored.currentStitch + 1)
                true
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.incrementStitch()
            vm.incrementStitch()
            advanceUntilIdle()
            assertEquals(1, stored.currentStitch)
            assertEquals(2, vm.uiState.value.currentStitch)
            secondWrite.complete(Unit)
            advanceUntilIdle()
            assertEquals(2, stored.currentStitch)
            assertEquals(2, vm.uiState.value.currentStitch)
        }

    @Test
    fun `requested stitch activation saves the count and enables tracking through one mutation`() =
        runTest {
            var storedProject = observedProject.value
            coEvery { repository.getProject(7L) } coAnswers { storedProject }
            coEvery { repository.updateProjectStitchCount(7L, 100, true) } coAnswers {
                storedProject = storedProject.copy(stitchCount = 100, stitchTrackingEnabled = true)
                true
            }
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.setStitchCount(100, enableTracking = true)
            advanceUntilIdle()

            assertEquals(100, viewModel.uiState.value.stitchCount)
            assertEquals(true, viewModel.uiState.value.stitchTrackingEnabled)
            assertEquals(0, viewModel.uiState.value.currentStitch)
            coVerify(exactly = 1) { repository.updateProjectStitchCount(7L, 100, true) }
            coVerify(exactly = 0) { repository.updateStitchTrackingEnabled(any(), any()) }
        }

    @Test
    fun `ordinary stitch count editing keeps disabled tracking and clearing disables active tracking`() =
        runTest {
            var storedProject = observedProject.value.copy(stitchCount = 12)
            observedProject.value = storedProject
            every { repository.getActiveProjects() } returns flowOf(listOf(storedProject))
            coEvery { repository.getProject(7L) } coAnswers { storedProject }
            coEvery { repository.updateProjectStitchCount(7L, 100, false) } coAnswers {
                storedProject = storedProject.copy(stitchCount = 100)
                true
            }
            coEvery { repository.updateStitchTrackingEnabled(7L, true) } coAnswers {
                storedProject = storedProject.copy(stitchTrackingEnabled = true)
                true
            }
            coEvery { repository.updateProjectStitchCount(7L, null, false) } coAnswers {
                storedProject = storedProject.copy(stitchCount = null, stitchTrackingEnabled = false)
                true
            }
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.setStitchCount(100)
            advanceUntilIdle()
            assertEquals(100, viewModel.uiState.value.stitchCount)
            assertEquals(false, viewModel.uiState.value.stitchTrackingEnabled)
            viewModel.setStitchTrackingEnabled(true)
            advanceUntilIdle()
            assertEquals(true, viewModel.uiState.value.stitchTrackingEnabled)
            coVerify(exactly = 1) { repository.updateStitchTrackingEnabled(7L, true) }
            viewModel.setStitchCount(null)
            advanceUntilIdle()

            assertEquals(null, viewModel.uiState.value.stitchCount)
            assertEquals(false, viewModel.uiState.value.stitchTrackingEnabled)
            assertEquals(0, viewModel.uiState.value.currentStitch)
        }

    @Test
    fun `failed stitch activation restores persisted count and disabled state`() =
        runTest {
            val project = observedProject.value
            coEvery { repository.getProject(7L) } returns project
            coEvery { repository.updateProjectStitchCount(7L, 100, true) } throws IOException("stitch save failed")
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.projectContentErrors)
            advanceUntilIdle()

            viewModel.setStitchCount(100, enableTracking = true)
            assertEquals(true, viewModel.uiState.value.stitchTrackingEnabled)
            advanceUntilIdle()

            assertEquals(null, viewModel.uiState.value.stitchCount)
            assertEquals(false, viewModel.uiState.value.stitchTrackingEnabled)
            assertEquals(1, errors.size)
        }

    @Test
    fun `rejected undo reconciles an earlier optimistic count with storage`() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()
            val persisted = observedProject.value
            val pending = CompletableDeferred<Boolean>()
            coEvery { repository.applyMainCounterChange(7L, MainCounterChange.Increment, 1) } coAnswers {
                pending.await()
            }
            coEvery { repository.applyMainCounterChange(7L, MainCounterChange.Undo) } returns false
            coEvery { repository.getProject(7L) } returns persisted

            vm.increment()
            advanceUntilIdle()
            assertEquals(persisted.count + 1, vm.uiState.value.counter.count)
            vm.undo()
            pending.complete(false)
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.applyMainCounterChange(7L, MainCounterChange.Undo) }
            assertEquals(persisted.count, vm.uiState.value.counter.count)
        }

    @Test
    fun `undo and project detail failures are surfaced without changing displayed project`() =
        runTest {
            coEvery { repository.applyMainCounterChange(7L, MainCounterChange.Undo) } throws IOException("undo failed")
            coEvery { repository.updateProjectDetails(any(), any(), any(), any(), any()) } returns null
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.projectContentErrors)
            advanceUntilIdle()
            val project = observedProject.value

            viewModel.undo()
            advanceUntilIdle()
            viewModel.setProjectDetails("Changed", project.craftType, project.mainCounterLabelType, null)
            advanceUntilIdle()

            assertEquals(project.name, viewModel.uiState.value.projectName)
            assertEquals(project.count, viewModel.uiState.value.counter.count)
            assertEquals(2, errors.size)
        }

    @Test
    fun `rejected stitch changes and tracking toggles restore persisted stitch state`() =
        runTest {
            val project = observedProject.value.copy(stitchCount = 10, currentStitch = 2, stitchTrackingEnabled = true)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            coEvery { repository.applyStitchChange(7L, false) } returns false
            coEvery { repository.updateStitchTrackingEnabled(7L, false) } returns false
            coEvery { repository.updateProjectStitchCount(7L, null) } returns false
            coEvery { repository.getProject(7L) } returns project
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.projectContentErrors)
            advanceUntilIdle()

            viewModel.decrementStitch()
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.currentStitch)
            viewModel.setStitchTrackingEnabled(false)
            advanceUntilIdle()
            assertEquals(true, viewModel.uiState.value.stitchTrackingEnabled)
            assertEquals(2, viewModel.uiState.value.currentStitch)
            assertEquals(2, errors.size)
            viewModel.setStitchCount(null)
            advanceUntilIdle()
            assertEquals(10, viewModel.uiState.value.stitchCount)
            assertEquals(true, viewModel.uiState.value.stitchTrackingEnabled)
            assertEquals(2, viewModel.uiState.value.currentStitch)
            assertEquals(3, errors.size)
        }

    @Test
    fun `target writes reject a stale project and invalid values`() =
        runTest {
            val project = observedProject.value.copy(targetRows = 12)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            coEvery { repository.getProject(7L) } returns project
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.setTargetRows(20, expectedProjectId = 8L)
            viewModel.setTargetRows(0, expectedProjectId = 7L)
            viewModel.setTargetRows(100_000, expectedProjectId = 7L)
            advanceUntilIdle()

            assertEquals(12, viewModel.uiState.value.targetRows)
            coVerify(exactly = 0) { repository.setTargetRows(any(), any()) }
        }

    @Test
    fun `a delayed target read cannot overwrite a newer observed target`() =
        runTest {
            val project = observedProject.value.copy(targetRows = 12)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            val vm = viewModel()
            advanceUntilIdle()
            val entered = CompletableDeferred<Unit>()
            val read = CompletableDeferred<Unit>()
            coEvery { repository.setTargetRows(7L, 20) } returns Unit
            coEvery { repository.getProject(7L) } coAnswers {
                entered.complete(Unit)
                read.await()
                project.copy(targetRows = 20)
            }

            vm.setTargetRows(20)
            advanceUntilIdle()
            observedProject.value = project.copy(targetRows = 30)
            advanceUntilIdle()
            assertEquals(true, entered.isCompleted)
            read.complete(Unit)
            advanceUntilIdle()

            assertEquals(30, vm.uiState.value.targetRows)
        }

    @Test
    fun `failed target save restores stored target and reports failure`() =
        runTest {
            val project = observedProject.value.copy(targetRows = 12)
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            coEvery { repository.setTargetRows(7L, 20) } throws IOException("target failed")
            coEvery { repository.getProject(7L) } returns project
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.projectContentErrors)
            advanceUntilIdle()

            viewModel.setTargetRows(20)
            advanceUntilIdle()

            assertEquals(12, viewModel.uiState.value.targetRows)
            assertEquals(1, errors.size)
        }
}
