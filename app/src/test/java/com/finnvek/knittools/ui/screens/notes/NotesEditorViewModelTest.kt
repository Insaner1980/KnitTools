package com.finnvek.knittools.ui.screens.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.data.storage.NotesDraft
import com.finnvek.knittools.data.storage.NotesDraftStorage
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.repository.CancelledNotesMerge
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.ProjectNotesSaveResult
import com.finnvek.knittools.repository.mergeProjectNotes
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@OptIn(ExperimentalCoroutinesApi::class)
abstract class NotesEditorTestFixture {
    private val testDispatcher = StandardTestDispatcher()
    private val editors = mutableListOf<NotesEditorViewModel>()
    protected val applicationScope = CoroutineScope(testDispatcher)
    protected lateinit var repository: CounterRepository
    protected lateinit var proManager: ProManager

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        proManager = mockk()
        every { proManager.proState } returns MutableStateFlow(ProState())
        every { proManager.hasFeature(ProFeature.NOTES) } returns true
        coEvery {
            repository.saveProjectNotes(any(), any(), any(), any())
        } returns ProjectNotesSaveResult.PersistenceFailure
    }

    @After
    fun tearDown() {
        editors.forEach { it.viewModelScope.cancel() }
        applicationScope.cancel()
        Dispatchers.resetMain()
    }

    protected fun vm(
        notes: String = "",
        notesCreated: Boolean = notes.isNotBlank(),
    ): NotesEditorViewModel {
        val project =
            CounterProject(
                id = 1L,
                name = "Test",
                notes = notes,
                notesCreated = notesCreated,
            )
        every { repository.observeProject(1L) } returns flowOf(project)
        coEvery { repository.saveProjectNotes(1L, any(), any(), any()) } answers {
            ProjectNotesSaveResult.Saved(project.copy(notes = arg(2)))
        }
        return createEditor()
    }

    protected fun createEditor(
        savedStateHandle: SavedStateHandle = SavedStateHandle(mapOf("projectId" to 1L)),
        draftStorage: NotesDraftStorage = mockk(relaxed = true),
        recoverableId: UUID? = null,
    ): NotesEditorViewModel {
        coEvery { draftStorage.claimRecoverable(1L, any()) } returns recoverableId
        return NotesEditorViewModel(repository, proManager, applicationScope, savedStateHandle, draftStorage)
            .also(editors::add)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesEditorViewModelTest : NotesEditorTestFixture() {
    @Test
    fun `initial state loads project notes and Pro flag`() =
        runTest {
            val viewModel = vm(notes = "hello")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals("Test", state.projectName)
            assertEquals("hello", state.notes)
            assertTrue(state.isLoaded)
            assertTrue(state.canEditNotes)
            assertFalse(state.isMissingProject)
        }

    @Test
    fun `missing project marks editor for fallback and skips saves`() =
        runTest {
            every { repository.observeProject(1L) } returns flowOf(null)
            val viewModel = createEditor()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isMissingProject)

            viewModel.onNotesChanged("Should not persist")
            viewModel.saveImmediately()
            advanceUntilIdle()

            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `observed external notes do not overwrite local note edits`() =
        runTest {
            val emitExternal = CompletableDeferred<Unit>()
            every { repository.observeProject(1L) } returns
                flow {
                    emit(CounterProject(id = 1L, name = "Test", notes = "Base"))
                    emitExternal.await()
                    emit(CounterProject(id = 1L, name = "Test", notes = "External edit"))
                }
            coEvery { repository.saveProjectNotes(1L, any(), any(), any()) } answers {
                ProjectNotesSaveResult.Saved(CounterProject(id = 1L, name = "Test", notes = arg(2)))
            }
            val viewModel = createEditor()
            advanceUntilIdle()

            viewModel.onNotesChanged("Local edit")
            emitExternal.complete(Unit)
            runCurrent()

            assertEquals("Local edit", viewModel.uiState.value.notes)
            viewModel.saveImmediately()
            advanceUntilIdle()
        }

    @Test
    fun `saveImmediately saves without waiting for the debounce`() =
        runTest {
            val viewModel = vm(notes = "Base")
            runCurrent()

            viewModel.onNotesChanged("Local edit")
            viewModel.saveImmediately(exitAfterSave = true)
            runCurrent()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Local edit", false) }
            assertTrue(viewModel.consumeExitRequest())
        }

    @Test
    fun `repeated immediate saves join the in-flight write and exit once`() =
        runTest {
            val viewModel = vm(notes = "Base")
            val result = CompletableDeferred<ProjectNotesSaveResult>()
            coEvery { repository.saveProjectNotes(1L, "Base", "Local edit", false) } coAnswers { result.await() }
            runCurrent()

            viewModel.onNotesChanged("Local edit")
            advanceTimeBy(1_000)
            runCurrent()
            repeat(2) {
                viewModel.saveImmediately(exitAfterSave = true)
                runCurrent()
            }
            viewModel.saveImmediately()
            runCurrent()
            assertFalse(viewModel.consumeExitRequest())
            result.complete(ProjectNotesSaveResult.Saved(CounterProject(id = 1L, name = "Test", notes = "Local edit")))
            runCurrent()

            coVerify(exactly = 1) { repository.saveProjectNotes(any(), any(), any(), any()) }
            assertTrue(viewModel.consumeExitRequest())
            assertFalse(viewModel.consumeExitRequest())
        }

    @Test
    fun `debounced save uses original persisted notes as merge base`() =
        runTest {
            coEvery {
                repository.saveProjectNotes(1L, "Base", "Local edit", false)
            } returns ProjectNotesSaveResult.Saved(CounterProject(id = 1L, name = "Test", notes = "Local edit"))
            val viewModel = vm(notes = "Base")
            advanceUntilIdle()

            viewModel.onNotesChanged("Earlier edit")
            runCurrent()
            advanceTimeBy(600)
            viewModel.onNotesChanged("Local edit")
            runCurrent()
            advanceTimeBy(999)
            runCurrent()
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }

            advanceTimeBy(1)
            runCurrent()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Local edit", false) }
        }

    @Test
    fun `local edit is stored as a saved state draft during debounce`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base")
            val savedStateHandle = SavedStateHandle(mapOf("projectId" to 1L))
            every { repository.observeProject(1L) } returns flowOf(project)
            val viewModel = createEditor(savedStateHandle)
            runCurrent()

            viewModel.onNotesChanged("Local edit")

            assertEquals("Local edit", savedStateHandle.get<String>("notesDraft"))
            assertEquals("Base", savedStateHandle.get<String>("notesDraftBase"))
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `reconstructed saved state restores the draft and autosaves it`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "External edit")
            val mergedNotes = "Local edit\n\n---\n\nExternal edit"
            every { repository.observeProject(1L) } returns flowOf(project)
            coEvery {
                repository.saveProjectNotes(1L, "Base", "Local edit", false)
            } returns ProjectNotesSaveResult.Saved(project.copy(notes = mergedNotes))
            val savedStateHandle =
                SavedStateHandle(
                    mapOf(
                        "projectId" to 1L,
                        "notesDraft" to "Local edit",
                        "notesDraftBase" to "Base",
                    ),
                )
            val viewModel = createEditor(savedStateHandle)

            runCurrent()

            assertEquals("Local edit", viewModel.uiState.value.notes)
            assertEquals("Base", savedStateHandle.get<String>("notesDraftBase"))
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }

            advanceTimeBy(1_000)
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Local edit", false) }
            assertEquals(mergedNotes, viewModel.uiState.value.notes)
            assertNull(savedStateHandle.get<String>("notesDraft"))
            assertNull(savedStateHandle.get<String>("notesDraftBase"))
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesEditorSaveRecoveryTest : NotesEditorTestFixture() {
    @Test
    fun `correcting a word during a committed save does not restore the old word`() =
        runTest {
            val project = observeProjectWithBaseNotes()
            var storedNotes = project.notes
            val committedSaveResponse = CompletableDeferred<Unit>()
            coEvery { repository.getProject(1L) } coAnswers { project.copy(notes = storedNotes) }
            coEvery { repository.saveProjectNotes(1L, any(), any(), false) } coAnswers {
                val requestedNotes = arg<String>(2)
                storedNotes = mergeProjectNotes(arg(1), requestedNotes, storedNotes)
                if (requestedNotes == "Base red") committedSaveResponse.await()
                ProjectNotesSaveResult.Saved(project.copy(notes = storedNotes))
            }
            val viewModel = createEditor()
            runCurrent()

            viewModel.onNotesChanged("Base red")
            viewModel.saveImmediately()
            runCurrent()
            assertEquals("Base red", storedNotes)

            viewModel.onNotesChanged("Base blue")
            committedSaveResponse.complete(Unit)
            advanceUntilIdle()

            assertEquals("Base blue", storedNotes)
            assertEquals("Base blue", viewModel.uiState.value.notes)
        }

    @Test
    fun `replaying an interrupted merge does not restore text deleted after the commit`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val projects = MutableStateFlow(project)
            every { repository.observeProject(1L) } returns projects
            val merged = "Base independent red"
            coEvery { repository.saveProjectNotes(1L, "Base", "Base red", false) } coAnswers {
                try {
                    awaitCancellation()
                } catch (cancelled: CancellationException) {
                    throw CancelledNotesMerge("Base independent", merged, cancelled)
                }
            }
            val finishRead = CompletableDeferred<Unit>()
            coEvery { repository.getProject(1L) } coAnswers {
                finishRead.await()
                project
            }
            coEvery { repository.saveProjectNotes(1L, "Base", "Base blue", false) } returns
                ProjectNotesSaveResult.Saved(project.copy(notes = "Base blue"))
            val viewModel = createEditor()
            runCurrent()
            viewModel.onNotesChanged("Base red")
            viewModel.saveImmediately()
            runCurrent()
            viewModel.onNotesChanged("Base blue")
            viewModel.saveImmediately(exitAfterSave = true)
            runCurrent()

            // The observer is still delivering the earlier merge; the database already holds the deletion.
            projects.value = project.copy(notes = merged)
            runCurrent()
            finishRead.complete(Unit)
            advanceUntilIdle()

            assertTrue(viewModel.consumeExitRequest())
            assertEquals("Base blue", viewModel.uiState.value.notes)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Base blue", false) }
        }

    @Test
    fun `missing project after interrupted autosave prevents another write`() =
        runTest {
            observeProjectWithBaseNotes()
            val obsoleteResult = CompletableDeferred<ProjectNotesSaveResult>()
            coEvery { repository.saveProjectNotes(1L, "Base", "Original edit", false) } coAnswers {
                obsoleteResult.await()
            }
            coEvery { repository.getProject(1L) } returns null
            val viewModel = createEditor()
            runCurrent()

            viewModel.onNotesChanged("Original edit")
            viewModel.saveImmediately()
            runCurrent()
            viewModel.onNotesChanged("Newer edit")
            viewModel.saveImmediately(exitAfterSave = true)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.isMissingProject)
            assertFalse(viewModel.uiState.value.exitRequested)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, any(), any(), false) }
        }

    @Test
    fun `late merged save preserves both newer typing and the external addition`() =
        runTest {
            val project = observeProjectWithBaseNotes()
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            var completeFirstSave: ((ProjectNotesSaveResult) -> Unit)? = null
            coEvery { repository.saveProjectNotes(1L, "Base", "Draft A", false) } coAnswers {
                suspendCoroutine { continuation -> completeFirstSave = { continuation.resume(it) } }
            }
            val firstMerge = "Draft A\nExternal addition"
            val secondMerge = "Draft B\nExternal addition"
            coEvery { repository.saveProjectNotes(1L, firstMerge, secondMerge, false) } returns
                ProjectNotesSaveResult.Saved(project.copy(notes = secondMerge))
            val viewModel = createEditor(handle)
            runCurrent()

            viewModel.onNotesChanged("Draft A")
            advanceTimeBy(1_000)
            runCurrent()
            viewModel.onNotesChanged("Draft B")
            runCurrent()
            requireNotNull(completeFirstSave)(ProjectNotesSaveResult.Saved(project.copy(notes = firstMerge)))
            runCurrent()

            assertEquals(secondMerge, viewModel.uiState.value.notes)
            assertEquals(secondMerge, handle.get<String>("notesDraft"))
            assertEquals(firstMerge, handle.get<String>("notesDraftBase"))

            advanceTimeBy(1_000)
            runCurrent()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, firstMerge, secondMerge, false) }
            assertEquals(secondMerge, viewModel.uiState.value.notes)
            assertNull(handle.get<String>("notesDraft"))
            assertNull(handle.get<String>("notesDraftBase"))
        }

    @Test
    fun `failed immediate save keeps editor open and draft available`() =
        runTest {
            val savedStateHandle = SavedStateHandle(mapOf("projectId" to 1L))
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true))
            coEvery {
                repository.saveProjectNotes(1L, "Base", "Local edit", false)
            } returns ProjectNotesSaveResult.PersistenceFailure
            val viewModel = createEditor(savedStateHandle)
            advanceUntilIdle()
            viewModel.onNotesChanged("Local edit")
            viewModel.saveImmediately(exitAfterSave = true)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.exitRequested)
            assertEquals("Local edit", viewModel.uiState.value.notes)
            assertEquals("Local edit", savedStateHandle.get<String>("notesDraft"))
        }

    @Test
    fun `autosave failure is visible and retry preserves the merge base and clears the error`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val projects = MutableStateFlow(project)
            every { repository.observeProject(1L) } returns projects
            val viewModel = createEditor(handle)
            runCurrent()
            viewModel.onNotesChanged("Local edit")
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.saveFailed)
            assertEquals("Local edit", handle.get<String>("notesDraft"))
            projects.value = project.copy(notes = "External edit")
            runCurrent()
            assertEquals("Local edit", viewModel.uiState.value.notes)
            coEvery { repository.saveProjectNotes(1L, "Base", "Local edit", false) } returns
                ProjectNotesSaveResult.Saved(project.copy(notes = "External edit\n\nLocal edit"))
            viewModel.saveImmediately(exitAfterSave = true)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.exitRequested)
            assertFalse(viewModel.uiState.value.saveFailed)
            assertEquals("External edit\n\nLocal edit", viewModel.uiState.value.notes)
            assertNull(handle.get<String>("notesDraft"))
            assertNull(handle.get<String>("notesDraftBase"))
        }

    @Test
    fun `discard serializes deletion behind old draft write without touching the new draft file`() =
        runTest {
            observeProjectWithBaseNotes()
            val storage = mockk<NotesDraftStorage>()
            val files = mutableMapOf<UUID, NotesDraft>()
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val old = "a".repeat(17_000)
            val newer = "b".repeat(17_000)
            var finishOldWrite: (() -> Unit)? = null
            var oldId: UUID? = null
            coEvery { storage.write(1L, any(), any()) } coAnswers {
                val id = secondArg<UUID>()
                val draft = thirdArg<NotesDraft>()
                if (draft.notes == old) {
                    oldId = id
                    suspendCoroutine { continuation -> finishOldWrite = { continuation.resume(Unit) } }
                }
                files[id] = draft
                true
            }
            coEvery { storage.delete(1L, any()) } answers {
                files.remove(secondArg<UUID>())
            }
            val vm = createEditor(handle, storage)
            runCurrent()
            vm.onNotesChanged("Recoverable inline draft")
            vm.onNotesChanged(old)
            runCurrent()
            assertEquals(requireNotNull(oldId).toString(), handle.get<String>("notesDraftFileId"))
            assertEquals("Recoverable inline draft", handle.get<String>("notesDraft"))

            vm.discardChanges()
            vm.onNotesChanged(newer)
            runCurrent()
            val newId = UUID.fromString(handle.get<String>("notesDraftFileId"))
            assertTrue(oldId != newId)
            requireNotNull(finishOldWrite).invoke()
            runCurrent()

            assertEquals(setOf(newId), files.keys)
            assertEquals(newer, files[newId]?.notes)
            assertEquals("Base", files[newId]?.baseNotes)
            assertEquals(newId.toString(), handle.get<String>("notesDraftFileId"))
        }

    @Test
    fun `explicit discard cancels debounce and prevents the final persistence flush`() =
        runTest {
            observeProjectWithBaseNotes()
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val viewModel = createEditor(handle)
            runCurrent()
            viewModel.onNotesChanged("Failed edit")
            viewModel.saveImmediately()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.saveFailed)
            viewModel.onNotesChanged("Later edit")
            viewModel.discardChanges()
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", viewModel)
            store.clear()
            advanceUntilIdle()
            assertNull(handle.get<String>("notesDraft"))
            assertNull(handle.get<String>("notesDraftBase"))
            assertFalse(viewModel.uiState.value.saveFailed)
            coVerify(exactly = 1) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `clearing the editor retains the latest long draft when final save fails`() =
        runTest {
            observeProjectWithBaseNotes()
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val storage = mockk<NotesDraftStorage>()
            val files = mutableMapOf<UUID, NotesDraft>()
            val notes = "Latest notes. ".repeat(1500)
            coEvery { storage.write(1L, any(), any()) } answers {
                files[secondArg<UUID>()] = thirdArg<NotesDraft>()
                true
            }
            coEvery { repository.saveProjectNotes(1L, "Base", notes, false) } returns
                ProjectNotesSaveResult.PersistenceFailure
            val viewModel = createEditor(handle, storage)
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", viewModel)
            runCurrent()
            viewModel.onNotesChanged(notes)
            val fileId = UUID.fromString(requireNotNull(handle.get<String>("notesDraftFileId")))
            store.clear()
            advanceUntilIdle()

            assertEquals(notes, files[fileId]?.notes)
            assertEquals("Base", files[fileId]?.baseNotes)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", notes, false) }
        }

    @Test
    fun `closing during a committed autosave does not append the same edit twice`() =
        runTest {
            val project = observeProjectWithBaseNotes()
            var storedNotes = "Base external"
            coEvery { repository.getProject(1L) } coAnswers { project.copy(notes = storedNotes) }
            coEvery { repository.saveProjectNotes(1L, any(), any(), false) } coAnswers {
                val previous = storedNotes
                storedNotes = mergeProjectNotes(arg(1), arg(2), previous)
                if (previous == "Base external") {
                    try {
                        awaitCancellation()
                    } catch (cancelled: CancellationException) {
                        throw CancelledNotesMerge(previous, storedNotes, cancelled)
                    }
                }
                ProjectNotesSaveResult.Saved(project.copy(notes = storedNotes))
            }
            val editor = createEditor()
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", editor)
            runCurrent()
            editor.onNotesChanged("Base local")
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals("Base external local", storedNotes)

            store.clear()
            advanceUntilIdle()

            assertEquals("Base external local", storedNotes)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, any(), any(), false) }
        }

    @Test
    fun `a failed shutdown reconciliation read leaves the last long edit recoverable`() =
        runTest {
            val project = observeProjectWithBaseNotes()
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val storage = mockk<NotesDraftStorage>(relaxUnitFun = true)
            val files = mutableMapOf<UUID, NotesDraft>()
            coEvery { storage.write(1L, any(), any()) } answers {
                files[secondArg<UUID>()] = thirdArg<NotesDraft>()
                true
            }
            coEvery { storage.read(1L, any()) } answers { files[secondArg<UUID>()] }
            coEvery { repository.saveProjectNotes(1L, "Base", "First edit", false) } coAnswers { awaitCancellation() }
            coEvery { repository.getProject(1L) } throws IOException("Read failed")
            val viewModel = createEditor(handle, storage)
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", viewModel)
            runCurrent()
            viewModel.onNotesChanged("First edit")
            viewModel.saveImmediately()
            runCurrent()

            val notes = "Base" + " long edit".repeat(2_000)
            viewModel.onNotesChanged(notes)
            store.clear()
            advanceUntilIdle()

            val fileId = UUID.fromString(requireNotNull(handle.get<String>("notesDraftFileId")))
            assertEquals(notes, files[fileId]?.notes)
            assertEquals("Base", files[fileId]?.baseNotes)
            // Both the draft cleanup check and the shutdown reconciliation can fail independently.
            coVerify(exactly = 2) { repository.getProject(1L) }
            val external = "Base external"
            every { repository.observeProject(1L) } returns flowOf(project.copy(notes = external))
            coEvery { repository.saveProjectNotes(1L, "Base", notes, false) } answers {
                ProjectNotesSaveResult.Saved(project.copy(notes = mergeProjectNotes(arg(1), arg(2), external)))
            }
            val restored = createEditor(handle, storage)
            runCurrent()
            assertEquals(notes, restored.uiState.value.notes)
            advanceUntilIdle()
            assertEquals(external + notes.removePrefix("Base"), restored.uiState.value.notes)
        }

    @Test
    fun `typing the previous text replaces an edit observed during its save`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val projects = MutableStateFlow(project)
            every { repository.observeProject(1L) } returns projects
            coEvery { repository.getProject(1L) } coAnswers { projects.value }
            coEvery { repository.saveProjectNotes(1L, "Base", "Earlier edit", false) } coAnswers {
                projects.value = project.copy(notes = "Earlier edit")
                kotlinx.coroutines.awaitCancellation()
            }
            coEvery { repository.saveProjectNotes(1L, "Earlier edit", "Base", false) } returns
                ProjectNotesSaveResult.Saved(project)
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val viewModel = createEditor(handle)
            runCurrent()
            viewModel.onNotesChanged("Earlier edit")
            viewModel.saveImmediately()
            runCurrent()

            viewModel.onNotesChanged("Base")
            assertEquals("Base", viewModel.uiState.value.notes)
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Earlier edit", "Base", false) }
            assertEquals("Base", viewModel.uiState.value.notes)
        }

    @Test
    fun `discard retains an acknowledged save before its observation arrives`() =
        runTest {
            val viewModel = vm(notes = "Base")
            runCurrent()
            viewModel.onNotesChanged("Saved text")
            viewModel.saveImmediately()
            runCurrent()

            viewModel.onNotesChanged("Abandoned edit")
            viewModel.discardChanges()
            advanceUntilIdle()

            assertEquals("Saved text", viewModel.uiState.value.notes)
            coVerify(exactly = 1) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    private fun observeProjectWithBaseNotes(): CounterProject {
        val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
        every { repository.observeProject(1L) } returns flowOf(project)
        return project
    }

    @Test
    fun `discard preserves an observation newer than the pending save result`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val projects = MutableStateFlow(project)
            val result = CompletableDeferred<ProjectNotesSaveResult>()
            every { repository.observeProject(1L) } returns projects
            coEvery { repository.getProject(1L) } coAnswers { projects.value }
            coEvery { repository.saveProjectNotes(any(), any(), any(), any()) } coAnswers { result.await() }
            val viewModel = createEditor()
            runCurrent()
            viewModel.onNotesChanged("Saved earlier")
            viewModel.saveImmediately()
            runCurrent()
            projects.value = project.copy(notes = "Saved later by another editor")
            runCurrent()
            result.complete(ProjectNotesSaveResult.Saved(project.copy(notes = "Saved earlier")))
            runCurrent()
            assertEquals("Saved later by another editor", viewModel.uiState.value.notes)

            viewModel.onNotesChanged("Abandoned edit")
            viewModel.discardChanges()
            advanceUntilIdle()

            assertEquals("Saved later by another editor", viewModel.uiState.value.notes)
            coVerify(exactly = 1) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `cancelled post-save read does not repeat an already committed notes edit`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val observations = MutableStateFlow(project)
            val saved = CompletableDeferred<ProjectNotesSaveResult>()
            val committed = project.copy(notes = "Base external local")
            every { repository.observeProject(1L) } returns observations
            coEvery { repository.saveProjectNotes(1L, any(), any(), false) } coAnswers { saved.await() }
            var reads = 0
            coEvery { repository.getProject(1L) } coAnswers {
                if (++reads == 1) awaitCancellation()
                committed
            }
            val editor = createEditor()
            val store = ViewModelStore().apply { put("editor", editor) }
            runCurrent()
            editor.onNotesChanged("Base local")
            editor.saveImmediately()
            runCurrent()
            observations.value = project.copy(notes = "Base earlier observation")
            runCurrent()
            saved.complete(ProjectNotesSaveResult.Saved(committed))
            runCurrent()
            assertEquals(1, reads)

            editor.viewModelScope.cancel()
            runCurrent()
            store.clear()
            advanceUntilIdle()

            assertEquals(2, reads)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, any(), any(), false) }
        }

    @Test
    fun `failed post-save read preserves the draft until retry reads the committed notes`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val observations = MutableStateFlow(project)
            val saved = CompletableDeferred<ProjectNotesSaveResult>()
            every { repository.observeProject(1L) } returns observations
            coEvery { repository.saveProjectNotes(any(), any(), any(), any()) } coAnswers { saved.await() }
            coEvery { repository.getProject(1L) } throws IllegalStateException("read failed")
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val editor = createEditor(handle)
            runCurrent()
            editor.onNotesChanged("Local")
            editor.saveImmediately(exitAfterSave = true)
            runCurrent()
            observations.value = project.copy(notes = "Earlier observation")
            runCurrent()
            val committed = project.copy(notes = "Merged notes")
            saved.complete(ProjectNotesSaveResult.Saved(committed))
            runCurrent()
            assertTrue(editor.uiState.value.saveFailed)
            assertFalse(editor.consumeExitRequest())
            assertEquals("Local", editor.uiState.value.notes)
            assertEquals("Local", handle.get<String>("notesDraft"))
            assertEquals("Base", handle.get<String>("notesDraftBase"))
            coEvery { repository.getProject(1L) } returns committed
            editor.saveImmediately()
            advanceUntilIdle()
            assertEquals(committed.notes, editor.uiState.value.notes)
            assertFalse(editor.uiState.value.saveFailed)
            assertNull(handle.get<String>("notesDraft"))
            assertNull(handle.get<String>("notesDraftBase"))
            coVerify(exactly = 1) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `typing into the displayed buffer preserves a concurrent line merged by the last save`() =
        runTest {
            val editor = vm(notes = "Base")
            val displayed = "Base\nFirst edit"
            val merged = "$displayed\nConcurrent line"
            val savedProject = CounterProject(id = 1L, name = "Test", notes = merged, notesCreated = true)
            coEvery { repository.saveProjectNotes(1L, "Base", displayed, false) } returns
                ProjectNotesSaveResult.Saved(savedProject)
            runCurrent()
            editor.onNotesChanged(displayed)
            editor.saveImmediately()
            runCurrent()
            assertEquals(merged, editor.uiState.value.notes)

            editor.onNotesChanged("$displayed\nSecond edit", displayedNotes = displayed)
            advanceUntilIdle()

            coVerify(exactly = 1) {
                repository.saveProjectNotes(1L, merged, match { "Concurrent line" in it && "Second edit" in it }, false)
            }
        }

    @Test
    fun `missing recovery text does not retry by saving the current stored notes`() =
        runTest {
            vm(notes = "Stored notes")
            val handle = SavedStateHandle(mapOf("projectId" to 1L, "notesDraftPatch" to ""))
            val editor = createEditor(handle)
            advanceUntilIdle()
            assertTrue(editor.uiState.value.draftRecoveryFailed)
            assertEquals("Stored notes", editor.uiState.value.notes)

            editor.saveImmediately()
            advanceUntilIdle()

            assertTrue(editor.uiState.value.draftRecoveryFailed)
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `discard adopts the latest observed notes without saving the abandoned draft`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
            val projects = MutableStateFlow(project)
            every { repository.observeProject(1L) } returns projects
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val viewModel = createEditor(handle)
            runCurrent()

            viewModel.onNotesChanged("Abandoned local edit")
            projects.value = project.copy(notes = "Saved by another editor")
            runCurrent()
            assertEquals("Abandoned local edit", viewModel.uiState.value.notes)

            viewModel.discardChanges()
            advanceUntilIdle()

            assertEquals("Saved by another editor", viewModel.uiState.value.notes)
            assertNull(handle.get<String>("notesDraft"))
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }

            viewModel.onNotesChanged("Saved by another editor\nNew edit")
            viewModel.saveImmediately()
            advanceUntilIdle()
            coVerify(exactly = 1) {
                repository.saveProjectNotes(1L, "Saved by another editor", "Saved by another editor\nNew edit", false)
            }
        }

    @Test
    fun `final persistence propagates repository cancellation`() =
        runTest {
            val viewModel = vm(notes = "Base")
            runCurrent()
            viewModel.onNotesChanged("Unsaved edit")
            val cancellation = CancellationException("Cancelled persistence")
            coEvery { repository.saveProjectNotes(1L, "Base", "Unsaved edit", false) } throws cancellation
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", viewModel)

            store.clear()
            val flush = applicationScope.coroutineContext[Job]?.children?.single()
            var completionCause: Throwable? = null
            checkNotNull(flush).invokeOnCompletion { completionCause = it }
            runCurrent()

            assertTrue(flush.isCancelled)
            assertEquals(cancellation, completionCause)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Unsaved edit", false) }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesEditorDraftRecoveryTest : NotesEditorTestFixture() {
    @Test
    fun `long note edit survives saved state restoration when both writes fail`() =
        runTest {
            val stored = "Existing text. ".repeat(1500)
            val edited = stored + "Latest edit."
            val project = CounterProject(id = 1L, name = "Test", notes = stored, notesCreated = true)
            every { repository.observeProject(1L) } returns flowOf(project)
            val storage = mockk<NotesDraftStorage>()
            coEvery { storage.write(1L, any(), any()) } returns false
            coEvery { storage.read(1L, any()) } returns null
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val editor = createEditor(handle, storage)
            runCurrent()

            editor.onNotesChanged(edited)
            advanceUntilIdle()
            assertTrue(editor.uiState.value.saveFailed)

            val restoredHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
            val restored = createEditor(restoredHandle, storage)
            runCurrent()

            assertEquals(edited, restored.uiState.value.notes)
        }

    @Test
    fun `newer patch can recover against the disk base when another editor changed the project`() =
        runTest {
            val fileId = UUID.randomUUID()
            val handle =
                SavedStateHandle(
                    mapOf(
                        "projectId" to 1L,
                        "notesDraftFileId" to fileId.toString(),
                        "notesDraftRevision" to 2L,
                        "notesDraftPatch" to requireNotNull(encodeNotesDraftPatch("Base", "Newest edit", 16_384)),
                    ),
                )
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notes = "External edit", notesCreated = true))
            val storage = mockk<NotesDraftStorage>(relaxed = true)
            coEvery { storage.read(1L, fileId) } returns NotesDraft("Older edit", "Base", revision = 1L)
            val editor = createEditor(handle, storage)
            advanceUntilIdle()

            assertEquals("Newest edit", editor.uiState.value.notes)
            assertTrue(editor.uiState.value.saveFailed)
        }

    @Test
    fun `failed draft read keeps the patch read only through retry and editor shutdown`() =
        runTest {
            val fileId = UUID.randomUUID()
            val handle =
                SavedStateHandle(
                    mapOf(
                        "projectId" to 1L,
                        "notesDraftFileId" to fileId.toString(),
                        "notesDraftRevision" to 2L,
                        "notesDraftPatch" to requireNotNull(encodeNotesDraftPatch("Base", "Base and edit", 16_384)),
                    ),
                )
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true))
            val storage = mockk<NotesDraftStorage>(relaxed = true)
            coEvery { storage.read(1L, fileId) } throws IOException("Temporary failure")
            val editor = createEditor(handle, storage)
            advanceUntilIdle()

            assertEquals("Base and edit", editor.uiState.value.notes)
            assertTrue(editor.uiState.value.saveFailed)
            assertTrue(editor.uiState.value.draftReadFailed)
            assertFalse(editor.uiState.value.draftRecoveryFailed)

            editor.onNotesChanged("Replacement")
            editor.saveImmediately(exitAfterSave = true)
            editor.saveImmediately()
            advanceUntilIdle()
            assertFalse(editor.uiState.value.exitRequested)
            assertEquals("Base and edit", editor.uiState.value.notes)
            coVerify(exactly = 2) { storage.read(1L, fileId) }

            val store = ViewModelStore()
            store.put("editor", editor)
            store.clear()
            advanceUntilIdle()
            assertEquals(fileId.toString(), handle.get<String>("notesDraftFileId"))
            assertTrue(handle.contains("notesDraftPatch"))
            coVerify(exactly = 0) { storage.write(1L, fileId, any()) }
            coVerify(exactly = 0) { storage.delete(1L, fileId) }
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun diskDraftSurvivesFailedReadAndCanBeRetried() =
        runTest {
            val fileId = java.util.UUID.randomUUID()
            val handle = SavedStateHandle(mapOf("projectId" to 1L, "notesDraftFileId" to fileId.toString()))
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true))
            val storage = mockk<NotesDraftStorage>(relaxed = true)
            coEvery { storage.read(1L, fileId) } throws java.io.IOException("Temporary failure")
            val editor = createEditor(handle, storage)
            runCurrent()
            assertTrue(editor.uiState.value.draftReadFailed)
            editor.onNotesChanged("Do not overwrite draft")
            assertEquals(fileId.toString(), handle.get<String>("notesDraftFileId"))
            coEvery { storage.read(1L, fileId) } returns NotesDraft("Recovered", "Base", 1)
            editor.saveImmediately()
            runCurrent()
            assertEquals("Recovered", editor.uiState.value.notes)
            assertFalse(editor.uiState.value.draftReadFailed)
        }

    @Test
    fun discardWhileRetryReadsTheDraftPreventsAutosaveAndTheFinalFlush() =
        runTest {
            val fileId = UUID.randomUUID()
            val handle = SavedStateHandle(mapOf("projectId" to 1L, "notesDraftFileId" to fileId.toString()))
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true))
            val storage = mockk<NotesDraftStorage>(relaxed = true)
            coEvery { storage.read(1L, fileId) } throws IOException("Temporary failure")
            val editor = createEditor(handle, storage)
            runCurrent()
            assertTrue(editor.uiState.value.draftReadFailed)

            val pendingRead = CompletableDeferred<NotesDraft>()
            coEvery { storage.read(1L, fileId) } coAnswers { pendingRead.await() }
            editor.saveImmediately()
            runCurrent()
            coVerify(exactly = 2) { storage.read(1L, fileId) }
            editor.discardChanges()
            pendingRead.complete(NotesDraft("Discarded", "Base", 1))
            runCurrent()

            assertEquals("Base", editor.uiState.value.notes)
            assertFalse(editor.uiState.value.saveFailed)
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", editor)
            store.clear()
            advanceUntilIdle()
            assertNull(handle.get<String>("notesDraftFileId"))
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `retry after a read failure saves the newer disk draft over the older saved state patch`() =
        runTest {
            val base = "Existing notes. ".repeat(1_500)
            val newest = base + "Newest edit"
            val project = CounterProject(id = 1L, name = "Test", notes = base, notesCreated = true)
            every { repository.observeProject(1L) } returns flowOf(project)
            coEvery { repository.saveProjectNotes(1L, base, newest, false) } returns
                ProjectNotesSaveResult.Saved(project.copy(notes = newest))
            val storage = mockk<NotesDraftStorage>(relaxed = true)
            val disk = mutableMapOf<java.util.UUID, NotesDraft>()
            var writable = false
            var readable = true
            coEvery { storage.read(1L, any()) } answers {
                if (!readable) throw IOException("Temporary failure")
                disk[secondArg()]
            }
            coEvery { storage.write(1L, any(), any()) } answers {
                if (writable) disk[secondArg()] = thirdArg()
                writable
            }
            val handle = SavedStateHandle(mapOf("projectId" to 1L))
            val editor = createEditor(handle, storage)
            runCurrent()
            editor.onNotesChanged(base + "First edit")
            runCurrent()
            val oldSnapshot = SavedStateHandle(handle.keys().associateWith { handle.get<Any>(it) })
            assertTrue(oldSnapshot.contains("notesDraftPatch"))
            writable = true
            editor.onNotesChanged(newest)
            runCurrent()
            editor.viewModelScope.cancel()
            readable = false
            val restored = createEditor(oldSnapshot, storage)
            runCurrent()
            assertEquals(base + "First edit", restored.uiState.value.notes)
            assertTrue(restored.uiState.value.draftReadFailed)

            readable = true
            restored.saveImmediately()
            runCurrent()
            assertEquals(newest, restored.uiState.value.notes)
            assertFalse(restored.uiState.value.draftReadFailed)
            advanceUntilIdle()
            assertFalse(restored.uiState.value.saveFailed)
            assertNull(oldSnapshot.get<String>("notesDraftFileId"))
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, base, newest, false) }
            coVerify(exactly = 0) { repository.saveProjectNotes(1L, base, base + "First edit", false) }
        }

    @Test
    fun `failed final save restores a reconciled draft that grew too large for saved state`() =
        verifyRestoredCorrection("Base" + " external".repeat(2_000))

    @Test
    fun `failed final save restores a reconciled draft that still fits inline`() =
        verifyRestoredCorrection("Base external")

    @Test
    fun `failed file and database writes restore the correction against the stored note`() =
        verifyRestoredCorrection("Base" + " external".repeat(2_000), fileWriteSucceeds = false)

    @Test
    fun `a recovery patch applies only to the matching note and recognizes an already saved result`() {
        val base = "Header red footer"
        val edited = "Header blue footer"
        val patch = requireNotNull(encodeNotesDraftPatch(base, edited, 512))
        assertEquals(NotesDraft(edited, base), restoreNotesDraftPatch(patch, base))
        assertEquals(NotesDraft(edited, edited), restoreNotesDraftPatch(patch, edited))
        assertNull(restoreNotesDraftPatch(patch, "Header new footer"))
        assertNull(restoreNotesDraftPatch("invalid", base))
        assertNull(encodeNotesDraftPatch(base, "x".repeat(513), 512))
    }

    @Test
    fun `a recovery patch with a changed database base requires an explicit retry`() =
        runTest {
            val project = CounterProject(id = 1L, name = "Test", notes = "Changed independently", notesCreated = true)
            every { repository.observeProject(1L) } returns flowOf(project)
            val patch = requireNotNull(encodeNotesDraftPatch("Base external red", "Base external blue", 512))
            val handle =
                SavedStateHandle(
                    mapOf(
                        "projectId" to 1L,
                        "notesDraft" to "Base blue",
                        "notesDraftBase" to "Base",
                        "notesDraftPatch" to patch,
                    ),
                )
            val editor = createEditor(handle)
            advanceUntilIdle()
            assertEquals("Base blue", editor.uiState.value.notes)
            assertTrue(editor.uiState.value.saveFailed)
            val store = androidx.lifecycle.ViewModelStore()
            store.put("editor", editor)
            store.clear()
            advanceUntilIdle()
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }

            val reopened = createEditor(handle)
            advanceUntilIdle()
            reopened.saveImmediately()
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Base blue", false) }
        }

    private fun verifyRestoredCorrection(
        external: String,
        fileWriteSucceeds: Boolean = true,
    ) = runTest {
        val project = CounterProject(id = 1L, name = "Test", notes = "Base", notesCreated = true)
        val stored = "$external red"
        val corrected = "$external blue"
        every { repository.observeProject(1L) } returns flowOf(project)
        coEvery { repository.getProject(1L) } returns project.copy(notes = stored)
        coEvery { repository.saveProjectNotes(1L, "Base", "Base red", false) } coAnswers {
            try {
                awaitCancellation()
            } catch (cancelled: CancellationException) {
                throw CancelledNotesMerge(external, stored, cancelled)
            }
        }
        val storage = mockk<NotesDraftStorage>(relaxUnitFun = true)
        val files = mutableMapOf<UUID, NotesDraft>()
        coEvery { storage.write(1L, any(), any()) } answers {
            if (fileWriteSucceeds) files[secondArg<UUID>()] = thirdArg<NotesDraft>()
            fileWriteSucceeds
        }
        coEvery { storage.read(1L, any()) } answers { files[secondArg<UUID>()] }
        val handle = SavedStateHandle(mapOf("projectId" to 1L))
        val editor = createEditor(handle, storage)
        val store = androidx.lifecycle.ViewModelStore()
        store.put("editor", editor)
        runCurrent()
        editor.onNotesChanged("Base red")
        editor.saveImmediately()
        runCurrent()
        editor.onNotesChanged("Base blue")
        assertNull(handle.get<String>("notesDraftFileId"))
        store.clear()
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.saveProjectNotes(1L, stored, corrected, false) }
        val fileId = requireNotNull(handle.get<String>("notesDraftFileId"))
        if (fileWriteSucceeds) {
            val persisted = files.getValue(UUID.fromString(fileId))
            assertTrue(persisted.recoverable)
            assertEquals(corrected, persisted.notes)
            assertEquals(stored, persisted.baseNotes)
            assertNull(handle.get<String>("notesDraft"))
        } else {
            assertTrue(files.isEmpty())
            assertTrue(requireNotNull(handle.get<String>("notesDraftPatch")).length < stored.length)
        }
        every { repository.observeProject(1L) } returns flowOf(project.copy(notes = stored))
        coEvery { repository.saveProjectNotes(1L, stored, corrected, false) } returns
            ProjectNotesSaveResult.Saved(project.copy(notes = corrected))
        val snapshot = if (fileWriteSucceeds) setOf("projectId") else handle.keys()
        val restoredHandle = SavedStateHandle(snapshot.associateWith { handle.get<Any>(it) })
        val restored = createEditor(restoredHandle, storage, files.keys.singleOrNull())
        runCurrent()
        assertEquals(corrected, restored.uiState.value.notes)
        advanceUntilIdle()
        coVerify(exactly = 2) { repository.saveProjectNotes(1L, stored, corrected, false) }
        assertNull(restoredHandle.get<String>("notesDraftPatch"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NotesEditorAccessTest : NotesEditorTestFixture() {
    @Test
    fun `late entitlement unlocks first notes and preserves the draft across access changes`() =
        runTest {
            val entitlement = MutableStateFlow(ProState())
            every { proManager.proState } returns entitlement
            every { proManager.hasFeature(ProFeature.NOTES) } answers {
                entitlement.value.hasFeature(ProFeature.NOTES, debugUnlockAllFeatures = false)
            }
            val handle =
                SavedStateHandle(
                    mapOf("projectId" to 1L, "notesDraft" to "Restored draft", "notesDraftBase" to ""),
                )
            every { repository.observeProject(1L) } returns
                flowOf(CounterProject(id = 1L, name = "Test", notesCreated = false))
            val viewModel = createEditor(handle)
            runCurrent()
            assertFalse(viewModel.uiState.value.canEditNotes)

            entitlement.value = ProState(status = ProStatus.TRIAL_ACTIVE)
            runCurrent()
            assertTrue(viewModel.uiState.value.canEditNotes)
            assertEquals("Restored draft", viewModel.uiState.value.notes)
            viewModel.onNotesChanged("Edited draft")

            entitlement.value = ProState(status = ProStatus.TRIAL_EXPIRED)
            runCurrent()
            assertFalse(viewModel.uiState.value.canEditNotes)
            assertEquals("Edited draft", viewModel.uiState.value.notes)
            assertEquals("Edited draft", handle.get<String>("notesDraft"))

            entitlement.value = ProState(status = ProStatus.PRO_PURCHASED)
            runCurrent()
            assertTrue(viewModel.uiState.value.canEditNotes)
            assertEquals("Edited draft", viewModel.uiState.value.notes)
            coEvery { repository.saveProjectNotes(1L, "", "Edited draft", false) } returns
                ProjectNotesSaveResult.Saved(
                    CounterProject(id = 1L, name = "Test", notes = "Edited draft", notesCreated = true),
                )
            viewModel.saveImmediately()
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "", "Edited draft", false) }
            assertNull(handle.get<String>("notesDraft"))
        }

    @Test
    fun `non-pro editor can edit previously created notes`() =
        runTest {
            every { proManager.hasFeature(ProFeature.NOTES) } returns false
            val viewModel = vm(notes = "Base")
            advanceUntilIdle()

            viewModel.onNotesChanged("Local edit")
            viewModel.saveImmediately()
            advanceUntilIdle()

            assertEquals("Local edit", viewModel.uiState.value.notes)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "Base", "Local edit", false) }
        }

    @Test
    fun `non-pro editor cannot create first notes without authorization`() =
        runTest {
            every { proManager.hasFeature(ProFeature.NOTES) } returns false
            val viewModel = vm(notesCreated = false)
            advanceUntilIdle()

            viewModel.onNotesChanged("First notes")
            viewModel.saveImmediately()
            advanceUntilIdle()

            assertEquals("", viewModel.uiState.value.notes)
            assertFalse(viewModel.uiState.value.canEditNotes)
            coVerify(exactly = 0) { repository.saveProjectNotes(any(), any(), any(), any()) }
        }

    @Test
    fun `production trial access allows first notes without a reader entitlement gate`() =
        runTest {
            val entitlement = ProState(status = ProStatus.TRIAL_ACTIVE)
            every { proManager.hasFeature(ProFeature.NOTES) } returns
                entitlement.hasFeature(ProFeature.NOTES, debugUnlockAllFeatures = false)
            val viewModel = vm()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.canEditNotes)
            viewModel.onNotesChanged("First project notes")
            viewModel.saveImmediately()
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "", "First project notes", false) }
        }

    @Test
    fun `expired access preserves a previously used but now empty notes surface`() =
        runTest {
            val entitlement = ProState(status = ProStatus.TRIAL_EXPIRED)
            every { proManager.hasFeature(ProFeature.NOTES) } returns
                entitlement.hasFeature(ProFeature.NOTES, debugUnlockAllFeatures = false)
            val viewModel = vm(notes = "", notesCreated = true)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.canEditNotes)
            assertTrue(viewModel.uiState.value.notesCreated)
            viewModel.onNotesChanged("New text in existing notes")
            viewModel.saveImmediately()
            advanceUntilIdle()

            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "", "New text in existing notes", false) }
        }

    @Test
    fun `contextual authorization and cancellation stay with the initiating project`() =
        runTest {
            every { proManager.hasFeature(ProFeature.NOTES) } returns false
            val first = vm(notesCreated = false)
            every { repository.observeProject(2L) } returns
                flowOf(CounterProject(id = 2L, name = "Other project"))
            val other = createEditor(SavedStateHandle(mapOf("projectId" to 2L)))
            advanceUntilIdle()

            first.cancelFirstNotesCreation()
            assertFalse(first.uiState.value.canEditNotes)
            first.authorizeFirstNotesCreation()
            first.cancelFirstNotesCreation()
            assertFalse(first.uiState.value.canEditNotes)
            first.authorizeFirstNotesCreation()
            first.authorizeFirstNotesCreation()
            first.onNotesChanged("Authorized first notes")
            first.saveImmediately()
            advanceUntilIdle()

            assertFalse(other.uiState.value.canEditNotes)
            coVerify(exactly = 1) { repository.saveProjectNotes(1L, "", "Authorized first notes", true) }
            coVerify(exactly = 0) { repository.saveProjectNotes(2L, any(), any(), any()) }
        }
}
