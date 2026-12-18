package com.finnvek.knittools.ui.screens.counterhistory

import androidx.lifecycle.SavedStateHandle
import com.finnvek.knittools.domain.model.CountCorrectionSource
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.repository.CountRecoverySnapshot
import com.finnvek.knittools.repository.CounterRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class CountRecoveryViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val repository = mockk<CounterRepository>()
    private val format = CounterHistoryFormat(Locale.US, ZoneId.of("UTC"), "yyyy-MM-dd", "HH:mm")

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun missingZeroNegativeAndMalformedIdsNeverQueryRepositories() =
        runTest {
            for (id in listOf(null, 0L, -1L, "malformed")) {
                val viewModel = viewModel(id)
                backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }
                assertEquals(CountRecoveryUiState.ProjectMissing, viewModel.uiState.value)
            }
            verify(exactly = 0) { repository.observeCountRecovery(any()) }
        }

    @Test
    fun waitsForPhotosAndClosesOpenPhotoWhenPhotoOrProjectDisappears() =
        runTest {
            val project = CounterProject(id = 7, name = "Project")
            val photo = ProgressPhoto(id = 4, projectId = 7, photoUri = "private", rowNumber = 42)
            val snapshots = MutableSharedFlow<CountRecoverySnapshot?>(replay = 1)
            every { repository.observeCountRecovery(7) } returns snapshots

            val viewModel = viewModel(7L)
            viewModel.setFormat(format)
            backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }
            assertEquals(CountRecoveryUiState.Loading, viewModel.uiState.value)
            snapshots.emit(CountRecoverySnapshot(project, emptyList(), listOf(photo), null, null))
            viewModel.selectPhoto(photo.id)
            assertEquals(photo, (viewModel.uiState.value as CountRecoveryUiState.Ready).openedPhoto)
            snapshots.emit(CountRecoverySnapshot(project, emptyList(), emptyList(), null, null))
            assertEquals(null, (viewModel.uiState.value as CountRecoveryUiState.Ready).openedPhoto)
            snapshots.emit(null)
            assertEquals(CountRecoveryUiState.ProjectMissing, viewModel.uiState.value)
        }

    @Test
    fun onlyAnExplicitSaveWritesAndAStaleSaveClosesTheDraft() =
        runTest {
            val snapshots = MutableSharedFlow<CountRecoverySnapshot?>(replay = 1)
            every { repository.observeCountRecovery(7) } returns snapshots
            val source =
                CountCorrectionSource(
                    7,
                    4,
                    "private",
                    42,
                    10,
                    45,
                    5,
                    MainCounterLabelType.ROWS,
                    null,
                    0,
                    emptyList(),
                )
            val viewModel = viewModel(7L)
            viewModel.openCorrection(source)
            viewModel.saveCorrection(source, 45)
            viewModel.dismissCorrection()
            viewModel.saveCorrection(source, 47)
            coVerify(exactly = 0) { repository.correctMainCounter(any(), any()) }

            coEvery { repository.correctMainCounter(source, 47) } returns false
            viewModel.openCorrection(source)
            viewModel.saveCorrection(source, 47)
            assertEquals(null, viewModel.editorSource.value)
            assertEquals(CorrectionFeedback.Changed, viewModel.feedback.value)
            coVerify(exactly = 1) { repository.correctMainCounter(source, 47) }
        }

    private fun viewModel(id: Any?) =
        CountRecoveryViewModel(SavedStateHandle(mapOf("projectId" to id)), repository, dispatcher)
}
