package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.ActiveSessionRecoveryReason
import com.finnvek.knittools.domain.model.ActiveWorkSession
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.repository.ActiveSessionCompletionChoice
import com.finnvek.knittools.repository.ProjectCompletionResult
import com.finnvek.knittools.repository.ProjectDeletionResult
import com.finnvek.knittools.repository.StartSessionResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CounterViewModelCompletionTest : CounterViewModelFixture() {
    @Test
    fun `a second press from the old deletion dialog cannot discard the replacement session`() =
        runTest {
            val original = activeSession().copy(projectId = 7L)
            val replacement = original.copy(sessionToken = "replacement")
            coEvery { repository.deleteProjectResolvingActiveSession(7L, false) } returns
                ProjectDeletionResult.NeedsActiveSessionDiscard(original)
            coEvery { repository.deleteProjectResolvingActiveSession(7L, true, original) } returns
                ProjectDeletionResult.NeedsActiveSessionDiscard(replacement)
            coEvery { repository.deleteProjectResolvingActiveSession(7L, true, replacement) } returns
                ProjectDeletionResult.Deleted
            val viewModel = viewModel()
            runCurrent()
            viewModel.deleteProject(7L)
            runCurrent()
            val confirmOriginal = { viewModel.deleteProjectDiscardingActiveSession(original) }
            confirmOriginal()
            runCurrent()
            assertEquals(replacement, viewModel.uiState.value.pendingProjectDeletionSession)

            confirmOriginal()
            runCurrent()

            coVerify(exactly = 0) { repository.deleteProjectResolvingActiveSession(7L, true, replacement) }
            assertEquals(replacement, viewModel.uiState.value.pendingProjectDeletionSession)
        }

    @Test
    fun `switching projects invalidates an already displayed deletion choice`() =
        runTest {
            val session = activeSession().copy(projectId = 7L)
            coEvery { repository.deleteProjectResolvingActiveSession(7L, false) } returns
                ProjectDeletionResult.NeedsActiveSessionDiscard(session)
            val viewModel = viewModel()
            runCurrent()
            viewModel.deleteProject(7L)
            runCurrent()
            assertEquals(session, viewModel.uiState.value.pendingProjectDeletionSession)

            selectOtherProject(viewModel)
            viewModel.deleteProjectDiscardingActiveSession(session)
            runCurrent()

            assertNull(viewModel.uiState.value.pendingProjectDeletionSession)
            coVerify(exactly = 0) { repository.deleteProjectResolvingActiveSession(any(), true, any()) }
        }

    @Test
    fun `late deletion prompt cannot attach to another selected project`() =
        runTest {
            assertLateDeletionIgnored(
                ProjectDeletionResult.NeedsActiveSessionDiscard(activeSession().copy(projectId = 7L)),
            )
        }

    @Test
    fun `late deletion failure cannot replace another selected projects retry state`() =
        runTest {
            assertLateDeletionIgnored(ProjectDeletionResult.PersistenceFailure)
        }

    private fun TestScope.assertLateDeletionIgnored(result: ProjectDeletionResult) {
        val deletion = CompletableDeferred<ProjectDeletionResult>()
        coEvery { repository.deleteProjectResolvingActiveSession(7L, false) } coAnswers { deletion.await() }
        val viewModel = viewModel()
        runCurrent()
        viewModel.deleteProject(7L)
        runCurrent()
        val otherState = selectOtherProject(viewModel)

        deletion.complete(result)
        runCurrent()

        assertOtherProjectUnchanged(viewModel, otherState)
        coVerify(exactly = 1) { repository.deleteProjectResolvingActiveSession(7L, false) }
        coVerify(exactly = 0) { repository.deleteProjectResolvingActiveSession(8L, any(), any()) }
    }

    @Test
    fun `completion failure after project switch cannot retry another project`() =
        runTest {
            val completion = CompletableDeferred<ProjectCompletionResult>()
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } coAnswers { completion.await() }
            coEvery { repository.completeProjectWithSessionChoice(8L, any()) } returns ProjectCompletionResult.Completed
            val secondProject = CounterProject(id = 8L, name = "Other", count = 23)
            every { repository.observeProject(8L) } returns flowOf(secondProject)
            val session = activeSession()
            every { repository.observeActiveSession() } returns flowOf(session)
            coEvery { repository.refreshActiveSession() } returns session
            val viewModel = viewModel()
            advanceUntilIdle()

            viewModel.completeProject()
            runCurrent()
            viewModel.selectProject(secondProject)
            runCurrent()
            completion.complete(ProjectCompletionResult.PersistenceFailure)
            runCurrent()
            viewModel.retryWorkSessionAction()
            advanceUntilIdle()

            coVerify(exactly = 0) { repository.completeProjectWithSessionChoice(8L, any()) }
            coVerify(exactly = 1) { repository.completeProjectWithSessionChoice(7L, null) }
            assertEquals(8L, viewModel.uiState.value.projectId)
            assertEquals(23, viewModel.uiState.value.counter.count)
            assertEquals(session, viewModel.uiState.value.activeSession)
            assertNull(viewModel.uiState.value.pendingProjectCompletionSession)
            assertNull(viewModel.uiState.value.workSessionErrorRes)
        }

    @Test
    fun `project switch invalidates a pending completion retry`() =
        runTest {
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } returns
                ProjectCompletionResult.PersistenceFailure
            coEvery { repository.completeProjectWithSessionChoice(8L, any()) } returns ProjectCompletionResult.Completed
            observeSession(activeSession())
            val viewModel = viewModel()
            runCurrent()
            viewModel.completeProject()
            runCurrent()
            assertTrue(viewModel.uiState.value.workSessionErrorCanRetry)

            val otherState = selectOtherProject(viewModel)
            viewModel.retryWorkSessionAction()
            runCurrent()

            assertOtherProjectUnchanged(viewModel, otherState)
            coVerify(exactly = 1) { repository.completeProjectWithSessionChoice(7L, null) }
            assertNull(viewModel.uiState.value.workSessionErrorRes)
            assertFalse(viewModel.uiState.value.workSessionErrorCanRetry)
        }

    @Test
    fun `same project completion retry can complete successfully`() =
        runTest {
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } returnsMany
                listOf(ProjectCompletionResult.PersistenceFailure, ProjectCompletionResult.Completed)
            val viewModel = viewModel()
            runCurrent()

            viewModel.completeProject()
            runCurrent()
            assertEquals(7L, viewModel.uiState.value.projectId)
            assertTrue(viewModel.uiState.value.workSessionErrorCanRetry)
            viewModel.retryWorkSessionAction()
            runCurrent()

            coVerify(exactly = 2) { repository.completeProjectWithSessionChoice(7L, null) }
            assertNull(viewModel.uiState.value.projectId)
            assertNull(viewModel.uiState.value.workSessionErrorRes)
        }

    @Test
    fun `completion retry success after switching projects preserves the new project`() =
        runTest { assertLateCompletionRetryIgnored(ProjectCompletionResult.Completed) }

    @Test
    fun `completion retry failure after switching projects preserves the new project`() =
        runTest { assertLateCompletionRetryIgnored(ProjectCompletionResult.PersistenceFailure) }

    @Test
    fun `completion retry session choice after switching projects preserves the new project`() =
        runTest {
            assertLateCompletionRetryIgnored(
                ProjectCompletionResult.NeedsActiveSessionChoice(activeSession().copy(projectId = 7L)),
            )
        }

    @Test
    fun `completion retry recovery review after switching projects preserves the new project`() =
        runTest {
            assertLateCompletionRetryIgnored(
                ProjectCompletionResult.NeedsRecoveryReview(
                    activeSession().copy(projectId = 7L, recoveryReason = ActiveSessionRecoveryReason.REBOOTED),
                ),
            )
        }

    @Test
    fun `completion retry after failed session save asks for the current session choice`() =
        runTest { assertCompletionRetryRechecksSession(saveOriginalSession = true) }

    @Test
    fun `completion retry after failed session discard asks for the current session choice`() =
        runTest { assertCompletionRetryRechecksSession(saveOriginalSession = false) }

    @Test
    fun `late completion failure cannot replace a newer work session retry`() =
        runTest {
            val completion = CompletableDeferred<ProjectCompletionResult>()
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } coAnswers { completion.await() }
            val session = activeSession().copy(projectId = 7L)
            coEvery { repository.startSession(7L) } returnsMany
                listOf(StartSessionResult.PersistenceFailure, StartSessionResult.Started(session))
            val viewModel = viewModel()
            runCurrent()
            viewModel.completeProject()
            runCurrent()
            viewModel.startWorkSession()
            runCurrent()
            val newerErrorState = viewModel.uiState.value
            assertEquals(R.string.work_session_could_not_start, newerErrorState.workSessionErrorRes)

            completion.complete(ProjectCompletionResult.PersistenceFailure)
            runCurrent()
            assertEquals(newerErrorState, viewModel.uiState.value)
            viewModel.retryWorkSessionAction()
            runCurrent()

            coVerify(exactly = 1) { repository.completeProjectWithSessionChoice(7L, null) }
            coVerify(exactly = 2) { repository.startSession(7L) }
            assertEquals(7L, viewModel.uiState.value.projectId)
            assertNull(viewModel.uiState.value.workSessionErrorRes)
        }

    @Test
    fun `a committed completion closes the project even after a newer session action`() =
        runTest {
            val completion = CompletableDeferred<ProjectCompletionResult>()
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } coAnswers { completion.await() }
            coEvery { repository.startSession(7L) } returns StartSessionResult.PersistenceFailure
            val viewModel = viewModel()
            runCurrent()
            viewModel.completeProject()
            runCurrent()
            viewModel.startWorkSession()
            runCurrent()
            assertEquals(R.string.work_session_could_not_start, viewModel.uiState.value.workSessionErrorRes)

            completion.complete(ProjectCompletionResult.Completed)
            runCurrent()

            assertNull(viewModel.uiState.value.projectId)
        }

    @Test
    fun `returning to the original project does not revive an old completion result`() =
        runTest {
            val completion = CompletableDeferred<ProjectCompletionResult>()
            coEvery { repository.completeProjectWithSessionChoice(7L, null) } coAnswers { completion.await() }
            val viewModel = viewModel()
            runCurrent()
            viewModel.completeProject()
            runCurrent()
            selectOtherProject(viewModel)
            viewModel.selectProject(observedProject.value)
            runCurrent()

            completion.complete(ProjectCompletionResult.PersistenceFailure)
            runCurrent()
            viewModel.retryWorkSessionAction()
            runCurrent()

            coVerify(exactly = 1) { repository.completeProjectWithSessionChoice(7L, null) }
            assertEquals(7L, viewModel.uiState.value.projectId)
            assertNull(viewModel.uiState.value.workSessionErrorRes)
        }

    private fun TestScope.assertLateCompletionRetryIgnored(result: ProjectCompletionResult) {
        val completion = CompletableDeferred<ProjectCompletionResult>()
        var attempts = 0
        coEvery { repository.completeProjectWithSessionChoice(7L, null) } coAnswers {
            if (++attempts == 1) ProjectCompletionResult.PersistenceFailure else completion.await()
        }
        observeSession(activeSession())
        val viewModel = viewModel()
        runCurrent()
        viewModel.completeProject()
        runCurrent()
        assertTrue(viewModel.uiState.value.workSessionErrorCanRetry)
        viewModel.retryWorkSessionAction()
        runCurrent()
        coVerify(exactly = 2) { repository.completeProjectWithSessionChoice(7L, null) }
        val otherState = selectOtherProject(viewModel)

        completion.complete(result)
        runCurrent()

        assertOtherProjectUnchanged(viewModel, otherState)
        assertNull(viewModel.uiState.value.pendingProjectCompletionSession)
        assertNull(viewModel.uiState.value.workSessionErrorRes)
        assertFalse(viewModel.uiState.value.showSessionRecoveryPrompt)
    }

    private fun TestScope.assertCompletionRetryRechecksSession(saveOriginalSession: Boolean) {
        val originalSession = activeSession().copy(projectId = 7L)
        val sessions = observeSession(originalSession)
        val currentSession = originalSession.copy(sessionToken = "replacement", startRow = 12)
        val originalChoice =
            if (saveOriginalSession) ActiveSessionCompletionChoice.SAVE else ActiveSessionCompletionChoice.DISCARD
        val newChoice =
            if (saveOriginalSession) ActiveSessionCompletionChoice.DISCARD else ActiveSessionCompletionChoice.SAVE
        coEvery { repository.completeProjectWithSessionChoice(7L, null) } returnsMany
            listOf(
                ProjectCompletionResult.NeedsActiveSessionChoice(originalSession),
                ProjectCompletionResult.NeedsActiveSessionChoice(currentSession),
            )
        coEvery {
            repository.completeProjectWithSessionChoice(
                7L,
                originalChoice,
                expectedSession = originalSession,
            )
        } returns
            ProjectCompletionResult.PersistenceFailure
        coEvery { repository.completeProjectWithSessionChoice(7L, newChoice, expectedSession = currentSession) } returns
            ProjectCompletionResult.Completed
        val viewModel = viewModel()
        runCurrent()
        viewModel.completeProject()
        runCurrent()
        assertEquals(originalSession, viewModel.uiState.value.pendingProjectCompletionSession)
        viewModel.completeProjectWithActiveSession(saveOriginalSession, originalSession)
        runCurrent()
        assertTrue(viewModel.uiState.value.workSessionErrorCanRetry)
        sessions.value = currentSession
        runCurrent()

        viewModel.retryWorkSessionAction()
        runCurrent()

        coVerify(exactly = 2) { repository.completeProjectWithSessionChoice(7L, null) }
        coVerify(exactly = 1) {
            repository.completeProjectWithSessionChoice(7L, originalChoice, expectedSession = originalSession)
        }
        coVerify(
            exactly = 0,
        ) { repository.completeProjectWithSessionChoice(7L, newChoice, expectedSession = currentSession) }
        assertEquals(currentSession, viewModel.uiState.value.activeSession)
        assertEquals(currentSession, viewModel.uiState.value.pendingProjectCompletionSession)
        viewModel.completeProjectWithActiveSession(!saveOriginalSession, currentSession)
        runCurrent()

        coVerify(
            exactly = 1,
        ) { repository.completeProjectWithSessionChoice(7L, newChoice, expectedSession = currentSession) }
        assertNull(viewModel.uiState.value.projectId)
    }

    private fun observeSession(session: ActiveWorkSession): MutableStateFlow<ActiveWorkSession?> {
        val sessions = MutableStateFlow<ActiveWorkSession?>(session)
        every { repository.observeActiveSession() } returns sessions
        coEvery { repository.refreshActiveSession() } answers { sessions.value }
        return sessions
    }

    private fun TestScope.selectOtherProject(viewModel: CounterViewModel): CounterUiState {
        val otherProject = CounterProject(id = 8L, name = "Other", count = 23)
        every { repository.observeProject(8L) } returns flowOf(otherProject)
        viewModel.selectProject(otherProject)
        runCurrent()
        assertEquals(8L, viewModel.uiState.value.projectId)
        return viewModel.uiState.value
    }

    private fun assertOtherProjectUnchanged(
        viewModel: CounterViewModel,
        expectedState: CounterUiState,
    ) {
        assertEquals(expectedState, viewModel.uiState.value)
        coVerify(exactly = 0) {
            repository.completeProjectWithSessionChoice(8L, any(), any(), any())
            repository.stopSession(any(), any(), any(), any())
            repository.discardActiveSession(any())
            repository.replaceActiveSession(any(), any(), any())
            repository.applyMainCounterChange(8L, any())
            repository.applyMainCounterChange(8L, any())
        }
    }

    private fun TestScope.viewModel(): CounterViewModel =
        registerViewModel(emptyCounterViewModel(repository, dispatcher))
}
