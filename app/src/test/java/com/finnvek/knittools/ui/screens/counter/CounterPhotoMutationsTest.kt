package com.finnvek.knittools.ui.screens.counter

import android.net.Uri
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class CounterPhotoMutationsTest : CounterViewModelFixture() {
    private val photoPro: ProManager = mockk(relaxed = true)

    @Test
    fun `new progress photo admission rejects a stale active entitlement`() =
        runTest {
            val viewModel = photoViewModel()
            advanceUntilIdle()
            every { photoPro.hasFeature(ProFeature.PROGRESS_PHOTOS) } returns true
            val callbacks = mutableListOf<PhotoCaptureTarget?>()

            assertFalse(viewModel.authorizeProgressPhotoCreation(7L))
            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()

            assertEquals(listOf<PhotoCaptureTarget?>(null), callbacks)
            assertFalse(viewModel.savePhoto(mockk(), 7L))
            coVerify(exactly = 0) { photoRepository.createPhotoCaptureTarget(any()) }
            coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
        }

    @Test
    fun `capture target failure reports once without writes and permits authorized retry`() =
        runTest {
            val viewModel = photoViewModel()
            viewModel.allPhotos.launchIn(backgroundScope)
            runCurrent()
            val errors = collectErrors(viewModel.photoErrors)
            advanceUntilIdle()
            val stateBefore = viewModel.uiState.value
            val photosBefore = viewModel.allPhotos.value
            val callbacks = mutableListOf<PhotoCaptureTarget?>()
            coEvery { photoRepository.createPhotoCaptureTarget(7L) } throws IOException("synthetic target failure")
            admitPhoto(viewModel)

            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()

            assertEquals(listOf<PhotoCaptureTarget?>(null), callbacks)
            assertEquals(1, errors.size)
            assertEquals(stateBefore, viewModel.uiState.value)
            assertEquals(photosBefore, viewModel.allPhotos.value)
            coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
            coVerify(exactly = 0) { photoRepository.deletePendingPhotoFile(any()) }
            coVerify(exactly = 0) { photoRepository.deletePhoto(any()) }
            coVerify(exactly = 0) { photoRepository.updatePhotoNote(any(), any()) }

            viewModel.cancelProgressPhotoCreation()
            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()
            assertEquals(listOf<PhotoCaptureTarget?>(null, null), callbacks)
            coVerify(exactly = 1) { photoRepository.createPhotoCaptureTarget(any()) }

            val uri = mockk<Uri>()
            val file = File("retry.jpg")
            coEvery { photoRepository.createPhotoCaptureTarget(7L) } returns (file to uri)
            admitPhoto(viewModel)
            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()

            assertEquals(listOf(null, null, PhotoCaptureTarget(uri, file.absolutePath)), callbacks)
            assertEquals(1, errors.size)
            coVerify(exactly = 2) { photoRepository.createPhotoCaptureTarget(7L) }
            coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
        }

    @Test
    fun `missing or wrong capture owner is refused without error or storage work`() =
        runTest {
            val viewModel = photoViewModel()
            val errors = collectErrors(viewModel.photoErrors)
            val callbacks = mutableListOf<PhotoCaptureTarget?>()
            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()

            admitPhoto(viewModel)
            viewModel.createPhotoCaptureTarget(8L) { callbacks += it }
            advanceUntilIdle()

            assertEquals(listOf<PhotoCaptureTarget?>(null, null), callbacks)
            assertTrue(errors.isEmpty())
            coVerify(exactly = 0) { photoRepository.createPhotoCaptureTarget(any()) }
            coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
        }

    @Test
    fun `delayed capture target failure stays quiet on another project`() =
        runTest { assertStaleCaptureFailure(returnToOwner = false) }

    @Test
    fun `delayed capture target failure stays quiet after returning to the same project`() =
        runTest { assertStaleCaptureFailure(returnToOwner = true) }

    @Test
    fun `capture target cancellation propagates without feedback or callback`() =
        runTest {
            val viewModel = photoViewModel()
            val errors = collectErrors(viewModel.photoErrors)
            advanceUntilIdle()
            val cancellation = CancellationException("synthetic target cancellation")
            var completionCause: Throwable? = null
            coEvery { photoRepository.createPhotoCaptureTarget(7L) } coAnswers {
                currentCoroutineContext().job.invokeOnCompletion { completionCause = it }
                throw cancellation
            }
            val callbacks = mutableListOf<PhotoCaptureTarget?>()
            admitPhoto(viewModel)

            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            advanceUntilIdle()

            assertSame(cancellation, completionCause)
            assertTrue(callbacks.isEmpty())
            assertTrue(errors.isEmpty())
            coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
            coVerify(exactly = 0) { photoRepository.deletePendingPhotoFile(any()) }
        }

    @Test
    fun `camera result cannot save under a different selected project`() =
        runTest {
            val viewModel = photoViewModel()
            advanceUntilIdle()
            val uri = mockk<Uri>()
            coEvery { photoRepository.createPhotoCaptureTarget(7L) } returns (File("capture.jpg") to uri)
            admitPhoto(viewModel)
            viewModel.createPhotoCaptureTarget(7L) {}
            advanceUntilIdle()
            selectOtherProject(viewModel)

            every { photoPro.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS) } returns true
            assertFalse(viewModel.authorizeProgressPhotoCreation(7L))
            every { photoPro.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS) } returns false
            assertFalse(viewModel.savePhoto(uri, 8L))
            assertFalse(viewModel.savePhoto(uri))
            advanceUntilIdle()

            coVerify(exactly = 0) { photoRepository.savePhoto(any(), uri, any(), any()) }
        }

    @Test
    fun `late capture target is cleaned without launching the departed owner`() =
        runTest {
            val viewModel = photoViewModel()
            advanceUntilIdle()
            val uri = mockk<Uri>()
            val file = File("capture.jpg")
            val reply = CompletableDeferred<Pair<File, Uri>>()
            coEvery { photoRepository.createPhotoCaptureTarget(7L) } coAnswers { reply.await() }
            coEvery { photoRepository.deletePendingPhotoFile(file.absolutePath) } returns Unit
            val callbacks = mutableListOf<PhotoCaptureTarget?>()
            admitPhoto(viewModel)
            viewModel.createPhotoCaptureTarget(7L) { callbacks += it }
            runCurrent()
            selectOtherProject(viewModel)
            reply.complete(file to uri)
            advanceUntilIdle()

            assertTrue(callbacks.isEmpty())
            coVerify(exactly = 1) { photoRepository.deletePendingPhotoFile(file.absolutePath) }
        }

    @Test
    fun `project switch clears old gallery and overview photos before new photos load`() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()
            val oldPhoto = ProgressPhoto(id = 1L, projectId = 7L, photoUri = "file:///old.jpg", rowNumber = 42)
            val oldPhotos = MutableStateFlow(listOf(oldPhoto))
            val newPhotos = MutableSharedFlow<List<ProgressPhoto>>()
            every { photoRepository.getLatestPhotos(7L) } returns oldPhotos
            coEvery { photoRepository.canDisplayComparisonPhoto(oldPhoto) } returns true
            every { photoRepository.getPhotosForProject(7L) } returns oldPhotos
            every { photoRepository.getLatestPhotos(8L) } returns newPhotos
            every { photoRepository.getPhotosForProject(8L) } returns newPhotos
            val other = CounterProject(id = 8L, name = "Other")
            every { repository.observeProject(8L) } returns MutableStateFlow(other)
            viewModel.selectProject(observedProject.value)
            viewModel.allPhotos.launchIn(backgroundScope)
            runCurrent()
            advanceUntilIdle()
            assertEquals(listOf(oldPhoto), viewModel.allPhotos.value)
            assertEquals(listOf(oldPhoto), viewModel.uiState.value.latestPhotos)
            assertTrue(viewModel.uiState.value.showCountRecoveryHint)

            viewModel.selectProject(other)
            advanceUntilIdle()

            assertEquals(8L, viewModel.uiState.value.projectId)
            assertNull(viewModel.allPhotos.value)
            assertFalse(viewModel.uiState.value.showCountRecoveryHint)
            assertTrue(
                viewModel.uiState.value.latestPhotos
                    .isEmpty(),
            )
            val newPhoto = oldPhoto.copy(id = 2L, projectId = 8L, photoUri = "file:///new.jpg")
            newPhotos.emit(listOf(newPhoto))
            advanceUntilIdle()
            assertEquals(listOf(newPhoto), viewModel.allPhotos.value)
            assertEquals(listOf(newPhoto), viewModel.uiState.value.latestPhotos)
            assertFalse(viewModel.uiState.value.showCountRecoveryHint)
        }

    @Test
    fun `the hint waits for the selected image and ignores a cancelled decode`() =
        runTest {
            val viewModel = viewModel()
            advanceUntilIdle()
            val photo = ProgressPhoto(id = 5L, projectId = 7L, photoUri = "file:///valid.jpg", rowNumber = 42)
            val replacement = photo.copy(id = 6L, photoUri = "file:///corrupt.jpg")
            val photos = MutableStateFlow(listOf(photo))
            val decode = CompletableDeferred<Boolean>()
            every { photoRepository.getLatestPhotos(7L) } returns photos
            var cancelled = false
            coEvery { photoRepository.canDisplayComparisonPhoto(photo) } coAnswers {
                try {
                    decode.await()
                } catch (failure: kotlinx.coroutines.CancellationException) {
                    cancelled = true
                    throw failure
                }
            }
            viewModel.selectProject(observedProject.value)
            advanceUntilIdle()
            assertEquals(listOf(photo), viewModel.uiState.value.latestPhotos)
            assertFalse(viewModel.uiState.value.showCountRecoveryHint)

            photos.value = listOf(replacement, photo)
            advanceUntilIdle()
            assertTrue(cancelled)
            decode.complete(true)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showCountRecoveryHint)
            photos.value = listOf(photo)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showCountRecoveryHint)
            photos.value = listOf(photo.copy(note = "Caption"))
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.showCountRecoveryHint)
            coVerify(exactly = 2) { photoRepository.canDisplayComparisonPhoto(photo) }
        }

    @Test
    fun `save failure does not crash and permits retry`() =
        runTest {
            assertPhotoSaveRetry { uri ->
                coEvery { photoRepository.savePhoto(7L, uri, any(), any()) } throws
                    IOException("synthetic save failure")
            }
        }

    @Test
    fun `delete failure does not crash and permits retry`() =
        runTest {
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.photoErrors)
            advanceUntilIdle()
            val photo = ProgressPhoto(id = 1L, projectId = 7L, photoUri = "", rowNumber = 0)
            coEvery { photoRepository.deletePhoto(photo) } throws IOException("synthetic delete failure")

            viewModel.deletePhoto(photo)
            advanceUntilIdle()
            coEvery { photoRepository.deletePhoto(photo) } returns Unit
            viewModel.deletePhoto(photo)
            advanceUntilIdle()

            coVerify(exactly = 2) { photoRepository.deletePhoto(photo) }
            assertEquals(1, errors.size)
        }

    @Test
    fun `note failure does not crash and permits retry`() =
        runTest {
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.photoErrors)
            advanceUntilIdle()
            coEvery { photoRepository.updatePhotoNote(1L, "Note") } throws IOException("synthetic note failure")

            viewModel.updatePhotoNote(1L, "Note")
            advanceUntilIdle()
            coEvery { photoRepository.updatePhotoNote(1L, "Note") } returns Unit
            viewModel.updatePhotoNote(1L, "Note")
            advanceUntilIdle()

            coVerify(exactly = 2) { photoRepository.updatePhotoNote(1L, "Note") }
            assertEquals(1, errors.size)
        }

    @Test
    fun `failed photo compression reports failure and keeps creation authorized for retry`() =
        runTest {
            assertPhotoSaveRetry { uri ->
                coEvery { photoRepository.savePhoto(7L, uri, any(), any()) } returns 0L
            }
        }

    @Test
    fun `cancelled photo mutation is not reported as a write failure`() =
        runTest {
            val viewModel = viewModel()
            val errors = collectErrors(viewModel.photoErrors)
            coEvery { photoRepository.updatePhotoNote(1L, "Note") } throws CancellationException("cancelled")

            viewModel.updatePhotoNote(1L, "Note")
            advanceUntilIdle()

            coVerify(exactly = 1) { photoRepository.updatePhotoNote(1L, "Note") }
            assertEquals(0, errors.size)
        }

    private fun TestScope.selectOtherProject(viewModel: CounterViewModel) {
        val other = CounterProject(id = 8L, name = "Other")
        every { repository.observeProject(8L) } returns MutableStateFlow(other)
        viewModel.selectProject(other)
        advanceUntilIdle()
    }

    private fun TestScope.assertStaleCaptureFailure(returnToOwner: Boolean) {
        val viewModel = photoViewModel()
        val errors = collectErrors(viewModel.photoErrors)
        advanceUntilIdle()
        val reply = CompletableDeferred<Pair<File, Uri>>()
        coEvery { photoRepository.createPhotoCaptureTarget(7L) } coAnswers { reply.await() }
        val callbacks = mutableListOf<PhotoCaptureTarget?>()
        admitPhoto(viewModel)
        var discarded = 0
        viewModel.createPhotoCaptureTarget(7L, { discarded++ }) { callbacks += it }
        runCurrent()

        selectOtherProject(viewModel)
        if (returnToOwner) {
            viewModel.selectProject(observedProject.value)
            advanceUntilIdle()
        }
        admitPhoto(viewModel)
        val selectedProjectId = if (returnToOwner) 7L else 8L
        val stateBefore = viewModel.uiState.value
        reply.completeExceptionally(IOException("delayed target failure"))
        advanceUntilIdle()

        assertEquals(1, discarded)
        assertTrue(callbacks.isEmpty())
        assertTrue(errors.isEmpty())
        assertEquals(stateBefore, viewModel.uiState.value)
        coVerify(exactly = 0) { photoRepository.savePhoto(any(), any(), any(), any()) }
        coVerify(exactly = 0) { photoRepository.deletePendingPhotoFile(any()) }

        val uri = mockk<Uri>()
        val file = File("current-owner.jpg")
        coEvery { photoRepository.createPhotoCaptureTarget(selectedProjectId) } returns (file to uri)
        viewModel.createPhotoCaptureTarget(selectedProjectId) { callbacks += it }
        advanceUntilIdle()

        assertEquals(listOf(PhotoCaptureTarget(uri, file.absolutePath)), callbacks)
        assertTrue(errors.isEmpty())
        coVerify(exactly = 2) { photoRepository.createPhotoCaptureTarget(any()) }
    }

    private fun TestScope.assertPhotoSaveRetry(stubFailure: (Uri) -> Unit) {
        val viewModel = photoViewModel()
        val errors = collectErrors(viewModel.photoErrors)
        advanceUntilIdle()
        val uri = mockk<Uri>()
        admitPhoto(viewModel)
        stubFailure(uri)

        viewModel.savePhoto(uri)
        advanceUntilIdle()
        coEvery { photoRepository.savePhoto(7L, uri, any(), any()) } returns 1L
        viewModel.savePhoto(uri)
        advanceUntilIdle()

        coVerify(exactly = 2) { photoRepository.savePhoto(7L, uri, any(), any()) }
        assertEquals(1, errors.size)
    }

    private fun TestScope.photoViewModel(): CounterViewModel {
        every { photoPro.proState } returns MutableStateFlow(ProState())
        return viewModel(proManagerOverride = photoPro)
    }

    private fun admitPhoto(viewModel: CounterViewModel) {
        every { photoPro.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS) } returns true
        viewModel.authorizeProgressPhotoCreation(viewModel.uiState.value.projectId ?: 7L)
        every { photoPro.hasCurrentFeature(ProFeature.PROGRESS_PHOTOS) } returns false
    }
}
