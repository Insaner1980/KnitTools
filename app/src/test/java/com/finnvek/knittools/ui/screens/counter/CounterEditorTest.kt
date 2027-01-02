package com.finnvek.knittools.ui.screens.counter

import androidx.lifecycle.SavedStateHandle
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterDraft
import com.finnvek.knittools.domain.model.mainSettings
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.repository.ProjectCounterMutationResult
import com.finnvek.knittools.repository.ProjectCounterRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CounterEditorTest : CounterViewModelFixture() {
    private val sock = ProjectCounter(id = 19L, projectId = 7L, name = "Sock 2", count = 36, createdAt = 5L)
    private val stored = MutableStateFlow(listOf(sock))
    private val counters =
        mockk<ProjectCounterRepository>().also {
            every { it.getCountersForProject(any()) } returns stored
        }

    @Test
    fun `an open editor survives process recreation with its counter and original values`() =
        runTest {
            val editors =
                listOf(
                    CounterEditor.Main(7L, observedProject.value.mainSettings()),
                    CounterEditor.Extra(sock, changedElsewhere = true),
                )
            for (editor in editors) {
                val handle = SavedStateHandle()
                val first = viewModel(savedStateHandle = handle)
                advanceUntilIdle()
                first.setCounterEditor(editor)

                observedProject.value = observedProject.value.copy(count = observedProject.value.count + 1)
                val restoredHandle = handle.recreated()
                val restored = viewModel(savedStateHandle = restoredHandle)
                advanceUntilIdle()
                assertEquals(editor, restored.counterEditor.value)

                restored.setCounterEditor(null)
                val closed = viewModel(savedStateHandle = restoredHandle.recreated())
                assertNull(closed.counterEditor.value)
            }
        }

    @Test
    fun `a closed editor or another project leaves nothing to restore`() =
        runTest {
            val handle = SavedStateHandle()
            val vm = viewModel(savedStateHandle = handle)
            advanceUntilIdle()
            vm.setCounterEditor(CounterEditor.Extra(sock))
            vm.setCounterEditor(null)
            assertNull(viewModel(savedStateHandle = handle.recreated()).counterEditor.value)

            vm.setCounterEditor(CounterEditor.Extra(sock))
            vm.selectProject(observeOtherProject(count = 3))
            advanceUntilIdle()
            assertNull(vm.counterEditor.value)
            assertNull(viewModel(savedStateHandle = handle.recreated()).counterEditor.value)
        }

    @Test
    fun `every opened editor gets its own form identity`() {
        assertNotEquals(CounterEditor.Extra(sock).token, CounterEditor.Extra(sock).token)
        assertNull(CounterEditor.decode("not an editor"))
    }

    @Test
    fun `a stale main edit keeps the form open and the next save confirms the replacement`() =
        runTest {
            val original = observedProject.value.copy(count = 42)
            observedProject.value = original
            val vm = viewModel()
            val errors = collectErrors(vm.projectContentErrors)
            advanceUntilIdle()
            val editor = CounterEditor.Main(7L, original.mainSettings())
            val draft = editor.original.copy(count = 50)
            val newer = original.copy(count = 44)
            coEvery { repository.editMainCounter(7L, original.mainSettings(), draft) } returns false
            coEvery { repository.editMainCounter(7L, newer.mainSettings(), draft) } returns true
            coEvery { repository.getProject(7L) } returns newer
            vm.setCounterEditor(editor)

            vm.editMainCounter(editor, draft)
            advanceUntilIdle()
            val refreshed = editor.copy(original = newer.mainSettings(), changedElsewhere = true)
            assertEquals(refreshed, vm.counterEditor.value)
            assertEquals(44, refreshed.currentCount)
            assertTrue(errors.isEmpty())

            vm.editMainCounter(refreshed, draft)
            advanceUntilIdle()
            assertNull(vm.counterEditor.value)
            assertTrue(errors.isEmpty())
        }

    @Test
    fun `a stale extra edit keeps the form open and the next save confirms the replacement`() =
        runTest {
            val vm = viewModel(countersOverride = counters)
            val errors = collectErrors(vm.projectContentErrors)
            advanceUntilIdle()
            val editor = CounterEditor.Extra(sock)
            val draft = observedProject.value.mainSettings().copy(name = "Sock 2", count = 50)
            val newer = sock.copy(count = 37)
            stored.value = listOf(newer)
            coEvery { counters.editCountUp(sock, draft) } returns ProjectCounterMutationResult.StaleAction
            coEvery { counters.editCountUp(newer, draft) } returns ProjectCounterMutationResult.Success(19L)
            vm.setCounterEditor(editor)
            advanceUntilIdle()

            vm.editCountUp(editor, draft)
            advanceUntilIdle()
            val refreshed = editor.copy(original = newer, changedElsewhere = true)
            assertEquals(refreshed, vm.counterEditor.value)
            assertTrue(errors.isEmpty())

            vm.editCountUp(refreshed, draft)
            advanceUntilIdle()
            assertNull(vm.counterEditor.value)
        }

    @Test
    fun `a failed edit without newer values reports the error and keeps the form`() =
        runTest {
            val vm = viewModel(countersOverride = counters)
            val errors = collectErrors(vm.projectContentErrors)
            advanceUntilIdle()
            val editor = CounterEditor.Extra(sock)
            val draft = observedProject.value.mainSettings()
            coEvery { counters.editCountUp(sock, draft) } returns ProjectCounterMutationResult.PersistenceFailure
            vm.setCounterEditor(editor)

            vm.editCountUp(editor, draft)
            advanceUntilIdle()
            assertEquals(editor, vm.counterEditor.value)
            assertEquals(1, errors.size)
        }

    @Test
    fun `a late edit result does not touch a newer form of the same counter`() =
        runTest {
            val vm = viewModel(countersOverride = counters)
            val errors = collectErrors(vm.projectContentErrors)
            advanceUntilIdle()
            val draft = observedProject.value.mainSettings()
            for (late in listOf(ProjectCounterMutationResult.Success(19L), ProjectCounterMutationResult.StaleAction)) {
                stored.value = listOf(sock)
                advanceUntilIdle()
                val reply = CompletableDeferred<ProjectCounterMutationResult>()
                coEvery { counters.editCountUp(sock, draft) } coAnswers { reply.await() }
                val first = CounterEditor.Extra(sock)
                vm.setCounterEditor(first)
                vm.editCountUp(first, draft)
                advanceUntilIdle()
                val second = CounterEditor.Extra(sock)
                vm.setCounterEditor(second)
                stored.value = listOf(sock.copy(count = 37))
                reply.complete(late)
                advanceUntilIdle()
                assertEquals(second, vm.counterEditor.value)
            }
            assertEquals(1, errors.size)
        }

    @Test
    fun `a created counter reports the form that requested it`() =
        runTest {
            val pro = mockk<ProManager>()
            every { pro.proState } returns MutableStateFlow(ProState(status = ProStatus.PRO_PURCHASED))
            every { pro.hasFeature(any()) } returns true
            coEvery { counters.addCounter(any()) } returns ProjectCounterMutationResult.Success(20L)
            val vm = viewModel(countersOverride = counters, proManagerOverride = pro)
            val created = mutableListOf<String>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.projectCounterCreated.collect { created.add(it) }
            }
            advanceUntilIdle()

            assertTrue(vm.addProjectCounter(ProjectCounterDraft("Sock 2", null, 1), "form-a"))
            advanceUntilIdle()
            assertEquals(listOf("form-a"), created)
            coVerify(exactly = 1) { counters.addCounter(any()) }
        }

    @Test
    fun `a trial retry must match the original form and project`() =
        runTest {
            val pro = mockk<ProManager>()
            every { pro.proState } returns MutableStateFlow(ProState())
            every { pro.hasFeature(any()) } returns false
            coEvery { counters.addCounter(any()) } returns ProjectCounterMutationResult.Success(20L)
            val vm = viewModel(countersOverride = counters, proManagerOverride = pro)
            advanceUntilIdle()
            val draft = ProjectCounterDraft("Sock 2", null, 1)
            assertEquals(false, vm.addProjectCounter(draft, "first"))
            every { pro.hasFeature(any()) } returns true
            assertEquals(false, vm.retryAddProjectCounter("second"))
            assertTrue(vm.retryAddProjectCounter("first"))
            advanceUntilIdle()
            every { pro.hasFeature(any()) } returns false
            assertEquals(false, vm.addProjectCounter(draft, "third"))
            vm.selectProject(observeOtherProject(count = 3))
            advanceUntilIdle()
            every { pro.hasFeature(any()) } returns true
            assertEquals(false, vm.retryAddProjectCounter("third"))
            coVerify(exactly = 1) { counters.addCounter(any()) }
        }

    @Test
    fun `a save callback from a closed editor cannot write to the same project`() =
        runTest {
            val vm = viewModel()
            advanceUntilIdle()
            val editor = CounterEditor.Main(7L, observedProject.value.mainSettings())
            vm.setCounterEditor(editor)
            vm.setCounterEditor(editor.copy(token = newFormToken()))
            vm.editMainCounter(editor, editor.original.copy(count = 99))
            advanceUntilIdle()
            coVerify(exactly = 0) { repository.editMainCounter(any(), any(), any()) }
        }

    @Test
    fun `rename reports success only after the name is stored`() =
        runTest {
            val vm = viewModel(countersOverride = counters)
            val errors = collectErrors(vm.projectContentErrors)
            advanceUntilIdle()
            var saved = 0
            coEvery { counters.renameCounter(7L, 19L, "Left") } returns ProjectCounterMutationResult.PersistenceFailure
            vm.renameProjectCounter(19L, "Left") { saved++ }
            advanceUntilIdle()
            assertEquals(0, saved)
            assertEquals(1, errors.size)

            coEvery { counters.renameCounter(7L, 19L, "Left") } returns ProjectCounterMutationResult.Success(19L)
            vm.renameProjectCounter(19L, "Left") { saved++ }
            advanceUntilIdle()
            assertEquals(1, saved)
            assertEquals(1, errors.size)
        }

    /** Uusi kahva samoilla tallennetuilla arvoilla, kuten prosessin palautuksessa. */
    private fun SavedStateHandle.recreated() = SavedStateHandle(keys().associateWith { get<Any?>(it) })
}
