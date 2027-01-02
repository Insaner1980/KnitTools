package com.finnvek.knittools.ui.navigation

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import android.webkit.URLUtil
import androidx.core.content.IntentCompat
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.remote.WebPdfDownloader
import com.finnvek.knittools.data.storage.PatternDocumentStorage
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.ProjectCreationResult
import com.finnvek.knittools.repository.ProjectDocumentMutationResult
import com.finnvek.knittools.repository.SavedPatternRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI

@OptIn(ExperimentalCoroutinesApi::class)
class IncomingPdfPickerTest : IncomingPdfTestFixture() {
    @Test
    fun libraryPickerSavesAnEditedTitleWithoutAProject() =
        runTest {
            val source = pickedPdf()
            val resolver = context.contentResolver
            val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
            every { resolver.persistedUriPermissions } returns emptyList()
            every { resolver.takePersistableUriPermission(source, read) } returns Unit
            every { resolver.releasePersistableUriPermission(source, read) } returns Unit
            coEvery { storage.readSharedPdfDisplayName(context, source) } returns "Scarf.pdf"
            coEvery {
                storage.copyPdfToInternal(context, 0L, source, "Scarf.pdf", fromPicker = true)
            } returns NEW_PDF_URI
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, "My scarf") } returns 6L
            val model = viewModel(SavedStateHandle())

            model.receive(source, fromPicker = true)
            runCurrent()
            assertEquals(IncomingPdf(NEW_PDF_URI, "Scarf", UsageDetail.SOURCE_FILE), model.pending.value)
            verify(exactly = 1) { resolver.takePersistableUriPermission(source, read) }
            verify(exactly = 1) { resolver.releasePersistableUriPermission(source, read) }

            model.saveToLibrary("My scarf")
            runCurrent()
            coVerify(exactly = 1) { savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, "My scarf") }
            assertNull(model.pending.value)
        }

    @Test
    fun unreadablePickedPdfKeepsExistingAccessWithoutCreatingARecord() =
        runTest {
            val source = pickedPdf()
            val grant =
                mockk<UriPermission> {
                    every { uri } returns source
                    every { isReadPermission } returns true
                }
            val resolver = context.contentResolver
            every { resolver.persistedUriPermissions } returns listOf(grant)
            every { resolver.takePersistableUriPermission(source, any()) } returns Unit
            coEvery { storage.copyPdfToInternal(context, 0L, source, any(), fromPicker = true) } returns null
            val model = viewModel(SavedStateHandle())

            model.receive(source, fromPicker = true)
            runCurrent()
            assertNull(model.pending.value)
            assertFalse(model.receiving.value)
            verify(exactly = 0) { resolver.releasePersistableUriPermission(any(), any()) }
            coVerify(exactly = 0) { savedPatternRepository.saveImportedPatternIfMissing(any(), any()) }
        }

    @Test
    fun interruptedPickerRestartsOnceAndClosingWithoutSavingDiscardsTheCopy() =
        runTest {
            val uri = pickedPdf()
            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Scarf.pdf", fromPicker = true) } coAnswers {
                awaitCancellation()
            }
            val state = SavedStateHandle()
            val model = viewModel(state)
            model.receive(uri, fromPicker = true)
            runCurrent()
            assertTrue(model.restoreInterruptedReceive(intent = null))
            runCurrent()
            val restoredState = SavedStateHandle(state.keys().associateWith { key -> state.get<Any?>(key) })
            models.clear()
            runCurrent()

            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Scarf.pdf", fromPicker = true) } returns stagedUri
            val restored = viewModel(restoredState)
            assertTrue(restored.restoreInterruptedReceive(intent = null))
            advanceUntilIdle()
            assertEquals(UsageDetail.SOURCE_FILE, restored.pending.value?.source)
            assertFalse(restored.restoreInterruptedReceive(intent = null))
            coVerify(exactly = 2) { storage.copyPdfToInternal(context, 0L, uri, "Scarf.pdf", fromPicker = true) }
            models.clear()
            advanceUntilIdle()
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
        }

    private fun pickedPdf(): Uri =
        mockk {
            every { scheme } returns ContentResolver.SCHEME_CONTENT
            every { authority } returns "synthetic.pdf.provider"
            every { lastPathSegment } returns "Scarf.pdf"
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class IncomingPdfViewModelTest : IncomingPdfTestFixture() {
    @Test
    fun `opaque shared URI uses the provider display name and saves it to the Library`() =
        runTest {
            val source =
                mockk<Uri> {
                    every { scheme } returns ContentResolver.SCHEME_CONTENT
                    every { authority } returns "synthetic.pdf.provider"
                    every { lastPathSegment } returns "msf:22"
                }
            val fileName = "QA-Alpha2-A13-annotated.pdf"
            val suggestedName = "QA-Alpha2-A13-annotated"
            every { context.getString(R.string.pattern_pdf_fallback_name) } returns "Pattern PDF"
            coEvery { storage.copyPdfToInternal(context, 0L, source, any()) } returns NEW_PDF_URI
            coEvery { storage.readSharedPdfDisplayName(context, source) } returns fileName
            val resolver = context.contentResolver
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, suggestedName) } returns 5L
            val model = viewModel(SavedStateHandle())
            val intent = pdfIntent(Intent.ACTION_SEND, "application/pdf")
            mockkStatic(IntentCompat::class)
            try {
                every { IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) } returns source
                assertTrue(model.receiveFromIntent(intent, resolver, dispatcher))
                runCurrent()
                assertEquals(suggestedName, model.pending.value?.suggestedName)

                model.saveToLibrary("")
                runCurrent()
                coVerify(exactly = 1) {
                    savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, suggestedName)
                }
                assertNull(model.pending.value)
            } finally {
                unmockkStatic(IntentCompat::class)
            }
        }

    @Test
    fun `unavailable provider metadata falls back to the PDF filename`() =
        runTest {
            val uri = mockk<Uri> { every { lastPathSegment } returns "Download/Fallback.pdf" }
            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Fallback.pdf") } returns NEW_PDF_URI
            val model = viewModel(SavedStateHandle())

            model.receive(uri)
            runCurrent()

            assertEquals("Fallback", model.pending.value?.suggestedName)
        }

    @Test
    fun `cancellation during provider lookup stops the shared PDF import`() =
        runTest {
            val uri = mockk<Uri>()
            coEvery { storage.readSharedPdfDisplayName(context, uri) } throws CancellationException()
            val model = viewModel(SavedStateHandle())

            model.receive(uri)
            runCurrent()

            assertNull(model.pending.value)
            assertFalse(model.receiving.value)
            coVerify(exactly = 0) { storage.copyPdfToInternal(any(), any(), any(), any()) }
        }

    @Test
    fun `opaque provider document ID uses the localized pattern name`() =
        runTest {
            val uri = mockk<Uri> { every { lastPathSegment } returns "msf:22" }
            every { context.getString(R.string.pattern_pdf_fallback_name) } returns "Pattern PDF"
            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Pattern PDF") } returns NEW_PDF_URI
            val model = viewModel(SavedStateHandle())

            model.receive(uri)
            runCurrent()

            assertEquals("Pattern PDF", model.pending.value?.suggestedName)
        }

    @Test
    fun `only a PDF VIEW or a PDF SEND with a stream starts receipt`() =
        runTest {
            val source =
                mockk<Uri> {
                    every { scheme } returns ContentResolver.SCHEME_CONTENT
                    every { authority } returns "synthetic.pdf.provider"
                    every { lastPathSegment } returns "Chart.pdf"
                }
            val resolver = context.contentResolver
            coEvery { storage.copyPdfToInternal(context, 0L, source, "Chart.pdf") } returns NEW_PDF_URI
            val model = viewModel(SavedStateHandle())
            val missingViewData = pdfIntent(Intent.ACTION_VIEW, "application/pdf")
            val unresolvedView = pdfIntent(Intent.ACTION_VIEW, null, source)
            val missingSendStream = pdfIntent(Intent.ACTION_SEND, "application/pdf")
            val wrongSendMime = pdfIntent(Intent.ACTION_SEND, "text/plain")
            val send = pdfIntent(Intent.ACTION_SEND, "application/pdf")
            mockkStatic(IntentCompat::class)
            try {
                every {
                    IntentCompat.getParcelableExtra(missingSendStream, Intent.EXTRA_STREAM, Uri::class.java)
                } returns null
                every { IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java) } returns source
                assertFalse(model.receiveFromIntent(null, resolver, dispatcher))
                assertFalse(model.receiveFromIntent(missingViewData, resolver, dispatcher))
                every { resolver.getType(source) } returns "text/plain"
                val mimeDispatcher = StandardTestDispatcher(testScheduler)
                val untypedRequest =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        model.receiveFromIntent(unresolvedView, resolver, mimeDispatcher)
                    }
                verify(exactly = 0) { resolver.getType(source) }
                assertFalse(untypedRequest.await())
                assertFalse(model.receiveFromIntent(missingSendStream, resolver, dispatcher))
                assertFalse(model.receiveFromIntent(wrongSendMime, resolver, dispatcher))
                runCurrent()
                assertNull(model.pending.value)
                coVerify(exactly = 0) { storage.copyPdfToInternal(any(), any(), any(), any()) }

                val typedView = pdfIntent(Intent.ACTION_VIEW, "application/pdf", source)
                assertTrue(model.receiveFromIntent(typedView, resolver, dispatcher))
                runCurrent()
                every { resolver.getType(source) } returns "application/pdf"
                val newViewRequest =
                    async(start = CoroutineStart.UNDISPATCHED) {
                        model.receiveFromIntent(unresolvedView, resolver, mimeDispatcher, isNewIntent = true)
                    }
                assertFalse("The new VIEW intent is unconsumed while MIME lookup is pending", model.pdfIntentConsumed)
                assertTrue(newViewRequest.await())
                runCurrent()
                assertTrue(model.receiveFromIntent(send, resolver, dispatcher, isNewIntent = true))
                runCurrent()

                coVerify(exactly = 3) { storage.copyPdfToInternal(context, 0L, source, "Chart.pdf") }
                assertEquals(NEW_PDF_URI, model.pending.value?.localUri)
                verify(exactly = 1) { send.action = Intent.ACTION_MAIN }
                verify(exactly = 1) { send.data = null }
                verify(exactly = 1) { send.type = null }
                verify(exactly = 1) { send.removeExtra(Intent.EXTRA_STREAM) }
            } finally {
                unmockkStatic(IntentCompat::class)
            }
        }

    @Test
    fun `interrupted share restarts once in a fresh owner`() =
        runTest {
            val uri =
                mockk<Uri> {
                    every { scheme } returns ContentResolver.SCHEME_CONTENT
                    every { authority } returns "synthetic.pdf.provider"
                    every { lastPathSegment } returns "Interrupted.pdf"
                }
            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Interrupted.pdf") } coAnswers { awaitCancellation() }
            val state = SavedStateHandle()
            val receiving = viewModel(state)
            receiving.receive(uri)
            runCurrent()

            assertTrue(receiving.restoreInterruptedReceive(intent = null))
            runCurrent()
            coVerify(exactly = 1) { storage.copyPdfToInternal(context, 0L, uri, "Interrupted.pdf") }
            val restoredState = SavedStateHandle(state.keys().associateWith { key -> state.get<Any?>(key) })
            models.clear()
            runCurrent()

            coEvery { storage.copyPdfToInternal(context, 0L, uri, "Interrupted.pdf") } returns NEW_PDF_URI
            val restored = viewModel(restoredState)
            restored.pdfIntentConsumed = true
            assertTrue(restored.restoreInterruptedReceive(intent = null))
            advanceUntilIdle()

            assertEquals(NEW_PDF_URI, restored.pending.value?.localUri)
            assertFalse(restored.receiving.value)
            assertFalse(restored.restoreInterruptedReceive(intent = null))
            coVerify(exactly = 2) { storage.copyPdfToInternal(context, 0L, uri, "Interrupted.pdf") }
        }

    @Test
    fun `PDF choices preserve controls readiness separately from marker readiness`() =
        runTest {
            val controlsReady = MutableStateFlow(false)
            val accessReady = MutableStateFlow(false)
            val pro = ProState(status = ProStatus.TRIAL_ACTIVE, trialDaysRemaining = 5)
            every { proManager.initialControlsReady } returns controlsReady
            every { proManager.initialStateReady } returns accessReady
            every { proManager.proState } returns MutableStateFlow(pro)
            val model = viewModel(SavedStateHandle())
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.choices.collect {} }
            runCurrent()
            assertNull(model.choices.value)

            controlsReady.value = true
            runCurrent()
            val choices = requireNotNull(model.choices.value) { "Controls readiness did not publish PDF choices" }
            assertTrue(choices.canStartProject)
            assertEquals(pro, choices.proState)
            assertFalse(model.proAccessReady.value)

            accessReady.value = true
            assertTrue(model.proAccessReady.value)
            controlsReady.value = false
            runCurrent()
            assertNull(model.choices.value)
        }

    @Test
    fun `project attachment does not split a surrogate pair at the label limit`() =
        runTest {
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } returns
                ProjectDocumentMutationResult.Added(mockk())
            val model = viewModel(handle(stagedUri))

            model.attachToProject(7L, "a".repeat(49) + "\uD83E\uDDF6")
            advanceUntilIdle()

            coVerify(exactly = 1) {
                counterRepository.attachPattern(7L, stagedUri, "a".repeat(49), 0, null)
            }
        }

    @Test
    fun `app staged pending pdf survives recreation`() =
        runTest {
            val pdf = IncomingPdf(stagedUri, "A")

            assertEquals(pdf, viewModel(handle(stagedUri)).pending.value)
        }

    @Test
    fun `private files outside import staging cannot be restored or discarded`() =
        runTest {
            val privateFile = temporaryFolder.newFile("private.pdf")
            val projectFile =
                temporaryFolder.newFolder("pattern_pdfs", "7").resolve("saved.pdf").also { it.writeText("PDF") }
            val invalidUris =
                listOf(
                    privateFile.toURI().toString(),
                    projectFile.toURI().toString(),
                    File(temporaryFolder.root, "pattern_pdfs/0/../../private.pdf").toURI().toString(),
                    File(temporaryFolder.root, "pattern_pdfs/0/missing.pdf").toURI().toString(),
                    "invalid URI",
                )

            invalidUris.forEach { uri ->
                val model = viewModel(handle(uri))
                assertNull(model.pending.value)
                model.discard()
            }
            advanceUntilIdle()

            assertTrue(privateFile.exists())
            assertTrue(projectFile.exists())
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(any()) }
        }

    @Test
    fun `malformed saved state cannot become a pending pdf`() =
        runTest {
            assertNull(viewModel(handle(42L)).pending.value)
            assertNull(viewModel(SavedStateHandle(mapOf("incoming_pdf_local_uri" to stagedUri))).pending.value)
        }

    @Test
    fun `a second shared PDF is rejected until the active receipt finishes`() =
        runTest {
            val older = mockk<Uri> { every { lastPathSegment } returns "Older.pdf" }
            val newer = mockk<Uri> { every { lastPathSegment } returns "Newer.pdf" }
            val olderCopy = CompletableDeferred<String?>()
            val olderUri = "file:///older.pdf"
            val newerUri = "file:///newer.pdf"
            coEvery { storage.copyPdfToInternal(context, 0L, older, "Older.pdf") } coAnswers { olderCopy.await() }
            coEvery { storage.copyPdfToInternal(context, 0L, newer, "Newer.pdf") } returns newerUri
            val model = viewModel(SavedStateHandle())

            model.receive(older)
            runCurrent()
            model.receive(newer)
            runCurrent()
            assertNull(model.pending.value)
            coVerify(exactly = 0) { storage.copyPdfToInternal(context, 0L, newer, "Newer.pdf") }
            olderCopy.complete(olderUri)
            advanceUntilIdle()
            assertEquals(olderUri, model.pending.value?.localUri)

            model.receive(newer)
            advanceUntilIdle()
            assertEquals(olderUri, model.pending.value?.localUri)
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(olderUri) }
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(newerUri) }
        }

    @Test
    fun `a rejected overlapping receipt can start after the active receipt fails`() =
        runTest {
            val older = mockk<Uri> { every { lastPathSegment } returns "Older.pdf" }
            val newer = mockk<Uri> { every { lastPathSegment } returns "Newer.pdf" }
            val olderCopy = CompletableDeferred<String?>()
            coEvery { storage.copyPdfToInternal(context, 0L, older, "Older.pdf") } coAnswers { olderCopy.await() }
            coEvery { storage.copyPdfToInternal(context, 0L, newer, "Newer.pdf") } returns NEW_PDF_URI
            val model = viewModel(SavedStateHandle())
            val outcomes = mutableListOf<IncomingPdfOutcome>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                model.outcomes.collect { outcomes.add(it) }
            }

            model.receive(older)
            runCurrent()
            model.receive(older)
            runCurrent()
            assertTrue(outcomes.isEmpty())
            model.receive(newer)
            runCurrent()
            coVerify(exactly = 0) { storage.copyPdfToInternal(context, 0L, newer, "Newer.pdf") }
            assertEquals(listOf(IncomingPdfOutcome.OpenFailed), outcomes)

            olderCopy.complete(null)
            runCurrent()
            model.receive(newer)
            advanceUntilIdle()

            assertEquals(listOf(IncomingPdfOutcome.OpenFailed, IncomingPdfOutcome.OpenFailed), outcomes)
            assertEquals(NEW_PDF_URI, model.pending.value?.localUri)
            assertFalse(model.receiving.value)
            coVerify(exactly = 1) { storage.copyPdfToInternal(context, 0L, newer, "Newer.pdf") }
        }

    @Test
    fun `stale PDF actions do not affect a replacement pending document`() =
        runTest {
            val model = viewModel(handle(stagedUri))
            val shownUri = requireNotNull(model.pending.value).localUri
            val staleActions =
                listOf(
                    { model.attachToProject(7L, "A", expectedPdfUri = shownUri) },
                    { model.startNewProject("A", expectedPdfUri = shownUri) },
                    { model.saveToLibrary("A", expectedPdfUri = shownUri) },
                    { model.discard(expectedPdfUri = shownUri) },
                )

            model.discard(shownUri)
            advanceUntilIdle()
            receiveNewPdf(model)
            advanceUntilIdle()
            val replacement = requireNotNull(model.pending.value)
            assertEquals(NEW_PDF_URI, replacement.localUri)

            staleActions.forEach { action ->
                action()
                advanceUntilIdle()
                assertEquals(replacement, model.pending.value)
                assertFalse(model.busy.value)
            }

            verifyNoProjectPublication()
            coVerify(exactly = 0) { savedPatternRepository.saveImportedPatternIfMissing(any(), any()) }
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(NEW_PDF_URI) }

            coEvery { savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, "B") } returns 23L
            model.saveToLibrary("B", expectedPdfUri = replacement.localUri)
            advanceUntilIdle()

            assertNull(model.pending.value)
            coVerify(exactly = 1) { savedPatternRepository.saveImportedPatternIfMissing(NEW_PDF_URI, "B") }
        }

    @Test
    fun `new import waits for library save and stays pending afterwards`() =
        runTest {
            val releaseSave = CompletableDeferred<Unit>()
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } coAnswers {
                releaseSave.await()
                11L
            }

            assertReplacementWaitsForSave(releaseSave) { it.saveToLibrary("A") }
        }

    @Test
    fun `new import waits for project attachment and stays pending afterwards`() =
        runTest {
            val releaseSave = CompletableDeferred<Unit>()
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } coAnswers {
                releaseSave.await()
                ProjectDocumentMutationResult.Added(mockk())
            }

            assertReplacementWaitsForSave(releaseSave) { it.attachToProject(7L, "A") }
        }

    @Test
    fun `reopening an imported PDF succeeds without measuring another project creation`() =
        runTest {
            val events = mutableListOf<UsageEvent>()
            val model = viewModel(handle(stagedUri), analytics = UsageAnalytics { events += it })
            coEvery { counterRepository.createProjectWithImportedPdf(any(), any(), stagedUri, any()) } returns
                ProjectCreationResult.Created(7L, alreadyExisted = true)
            model.startNewProject("A")
            advanceUntilIdle()
            assertNull(model.pending.value)
            assertEquals(listOf(UsageEvent.PDF_IMPORT_SUCCEEDED), events)
        }

    @Test
    fun `new import waits for project creation and stays pending afterwards`() =
        runTest {
            val releaseSave = CompletableDeferred<Unit>()
            coEvery { counterRepository.createProjectWithImportedPdf(any(), any(), stagedUri, any()) } coAnswers {
                releaseSave.await()
                ProjectCreationResult.Created(7L)
            }

            assertReplacementWaitsForSave(releaseSave) { it.startNewProject("A") }
        }

    @Test
    fun `failed save retains pending pdf and allows a later retry`() =
        runTest {
            val model = viewModel(handle(stagedUri))
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } throws
                IllegalStateException()

            model.saveToLibrary("A")
            advanceUntilIdle()

            assertEquals(stagedUri, model.pending.value?.localUri)
            assertFalse(model.busy.value)
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(any()) }

            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } returns 11L
            model.saveToLibrary("A")
            advanceUntilIdle()

            assertNull(model.pending.value)
        }

    @Test
    fun `undelivered committed navigation is handled once by the replacement collector`() =
        runTest {
            val model = viewModel(handle(stagedUri))
            val outcomes = mutableListOf<IncomingPdfOutcome>()
            val originalCollector = backgroundScope.launch(dispatcher) { model.outcomes.collect { outcomes.add(it) } }
            runCurrent()
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } coAnswers {
                // Enqueue the stop ahead of the collector's resumption after publication.
                backgroundScope.launch(dispatcher) { originalCollector.cancel() }
                11L
            }

            model.saveToLibrary("A")
            runCurrent()
            assertTrue(outcomes.isEmpty())
            assertNull(model.pending.value)

            val replacementCollector =
                backgroundScope.launch(dispatcher) {
                    model.outcomes.collect { outcomes.add(it) }
                }
            runCurrent()
            replacementCollector.cancel()
            backgroundScope.launch(dispatcher) { model.outcomes.collect { outcomes.add(it) } }
            runCurrent()

            assertEquals(listOf(IncomingPdfOutcome.OpenSavedPattern(11L)), outcomes)
        }

    @Test
    fun `discard uses reference aware cleanup after view model is cleared`() =
        runTest {
            val release = CompletableDeferred<Unit>()
            var completed = false
            coEvery { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) } coAnswers {
                release.await()
                completed = true
            }
            val model = viewModel(handle(stagedUri))
            model.discard()
            runCurrent()
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
            models.clear()
            assertFalse(completed)
            release.complete(Unit)
            advanceUntilIdle()

            assertNull(model.pending.value)
            assertTrue(completed)
        }

    @Test
    fun `cancelled queued import cleans only its new copy`() =
        runTest {
            val releaseSave = CompletableDeferred<Unit>()
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } coAnswers {
                releaseSave.await()
                11L
            }
            val model = viewModel(handle(stagedUri))
            model.saveToLibrary("A")
            runCurrent()
            receiveNewPdf(model)
            runCurrent()

            models.clear()
            advanceUntilIdle()

            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(NEW_PDF_URI) }
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
        }

    @Test
    fun `duplicate library taps publish once and emit one outcome`() =
        runTest { assertDuplicateDelivery(attach = false) }

    @Test
    fun `duplicate attachment taps publish once and emit one outcome`() =
        runTest { assertDuplicateDelivery(attach = true) }

    @Test
    fun `library owner cancellation before and after publication retains the staged file`() =
        runTest { assertOwnerCancellation(attach = false) }

    @Test
    fun `attachment owner cancellation before and after publication retains the staged file`() =
        runTest { assertOwnerCancellation(attach = true) }

    @Test
    fun `failed attachment preserves pending identity and retry opens the initiating project`() =
        runTest {
            val model = viewModel(handle(stagedUri))
            val outcomes = mutableListOf<IncomingPdfOutcome>()
            backgroundScope.launch(
                UnconfinedTestDispatcher(testScheduler),
            ) { model.outcomes.collect { outcomes.add(it) } }
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } throws
                IllegalStateException("Controlled pre-commit failure")
            model.attachToProject(7L, "A")
            advanceUntilIdle()
            assertEquals(listOf(IncomingPdfOutcome.SaveFailed), outcomes)
            assertEquals(stagedUri, model.pending.value?.localUri)
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } returns
                mockk<ProjectDocumentMutationResult.Added>()
            model.attachToProject(7L, "A")
            advanceUntilIdle()
            assertEquals(IncomingPdfOutcome.OpenProject(7L), outcomes.last())
            assertNull(model.pending.value)
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
        }

    @Test
    fun `an already attached pdf opens the requested project and cleans its staged copy`() =
        runTest {
            val model = viewModel(handle(stagedUri))
            val outcomes = mutableListOf<IncomingPdfOutcome>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                model.outcomes.collect { outcomes.add(it) }
            }
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } returns
                ProjectDocumentMutationResult.DuplicateUri

            model.attachToProject(7L, "A")
            advanceUntilIdle()

            assertEquals(listOf(IncomingPdfOutcome.OpenProject(7L)), outcomes)
            assertNull(model.pending.value)
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
        }

    private fun mockPublication(
        attach: Boolean,
        publish: suspend () -> Unit,
    ) {
        if (attach) {
            coEvery { counterRepository.attachPattern(7L, stagedUri, any(), 0, null) } coAnswers {
                publish()
                mockk<ProjectDocumentMutationResult.Added>()
            }
        } else {
            coEvery { savedPatternRepository.saveImportedPatternIfMissing(stagedUri, any()) } coAnswers {
                publish()
                11L
            }
        }
    }

    private suspend fun TestScope.assertDuplicateDelivery(attach: Boolean) {
        val release = CompletableDeferred<Unit>()
        var writes = 0

        suspend fun publish() {
            release.await()
            writes++
        }
        mockPublication(attach, ::publish)
        val model = viewModel(handle(stagedUri))
        val outcomes = mutableListOf<IncomingPdfOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.outcomes.collect { outcomes.add(it) } }

        fun save() = if (attach) model.attachToProject(7L, "A") else model.saveToLibrary("A")
        save()
        runCurrent()
        save()
        model.discard()
        runCurrent()
        assertEquals(0, writes)
        assertTrue(model.busy.value)
        release.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, writes)
        assertEquals(
            listOf(if (attach) IncomingPdfOutcome.OpenProject(7L) else IncomingPdfOutcome.OpenSavedPattern(11L)),
            outcomes,
        )
        assertNull(model.pending.value)
        coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
    }

    private suspend fun TestScope.assertOwnerCancellation(attach: Boolean) {
        for (afterCommit in listOf(false, true)) {
            val release = CompletableDeferred<Unit>()
            var published = false

            suspend fun publish() {
                if (!afterCommit) release.await()
                published = true
                if (afterCommit) release.await()
            }
            mockPublication(attach, ::publish)
            val model = viewModel(handle(stagedUri))
            val outcomes = mutableListOf<IncomingPdfOutcome>()
            val collector =
                backgroundScope.launch(
                    UnconfinedTestDispatcher(testScheduler),
                ) { model.outcomes.collect { outcomes.add(it) } }
            if (attach) model.attachToProject(7L, "A") else model.saveToLibrary("A")
            runCurrent()
            assertEquals(afterCommit, published)
            models.clear()
            release.complete(Unit)
            advanceUntilIdle()
            assertEquals(afterCommit, published)
            assertEquals(stagedUri, model.pending.value?.localUri)
            assertTrue(outcomes.isEmpty())
            assertFalse(model.busy.value)
            assertTrue(File(URI(stagedUri)).isFile)
            collector.cancel()
        }
        coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
    }

    private suspend fun TestScope.assertReplacementWaitsForSave(
        releaseSave: CompletableDeferred<Unit>,
        save: (IncomingPdfViewModel) -> Unit,
    ) {
        val model = viewModel(handle(stagedUri))
        save(model)
        runCurrent()
        receiveNewPdf(model)
        runCurrent()
        model.discard()
        runCurrent()

        assertTrue(model.busy.value)
        assertEquals(stagedUri, model.pending.value?.localUri)
        coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(any()) }

        releaseSave.complete(Unit)
        advanceUntilIdle()

        assertFalse(model.busy.value)
        assertEquals(NEW_PDF_URI, model.pending.value?.localUri)
        coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(any()) }

        model.discard()
        advanceUntilIdle()
        assertNull(model.pending.value)
        coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(NEW_PDF_URI) }
    }

    private fun receiveNewPdf(model: IncomingPdfViewModel) {
        val uri = mockk<Uri> { every { lastPathSegment } returns "B.pdf" }
        coEvery { storage.copyPdfToInternal(context, 0L, uri, "B.pdf") } returns NEW_PDF_URI
        model.receive(uri)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class IncomingPdfIdentityTest : IncomingPdfTestFixture() {
    @Test
    fun `closing an unsaved share releases its staging slot through reference aware cleanup`() =
        runTest {
            val file = File(File(URI(stagedUri)).parentFile, "shared-unused.pdf").apply { writeText("PDF") }
            val uri = file.toURI().toString()
            val model = viewModel(handle(uri))
            assertEquals(uri, model.pending.value?.localUri)
            models.clear()
            advanceUntilIdle()
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(uri) }
        }

    @Test
    fun unknownProviderTypeStillRequiresSuccessfulPdfValidation() =
        runTest {
            val source =
                mockk<Uri> {
                    every { scheme } returns ContentResolver.SCHEME_CONTENT
                    every { authority } returns "unavailable.metadata"
                    every { lastPathSegment } returns "Chart.pdf"
                }
            val resolver = context.contentResolver
            every { resolver.getType(source) } returns null
            coEvery { storage.copyPdfToInternal(context, 0L, source, "Chart.pdf") } returns null
            val model = viewModel(SavedStateHandle())
            assertTrue(model.receiveFromIntent(pdfIntent(Intent.ACTION_VIEW, null, source), resolver, dispatcher))
            advanceUntilIdle()
            coVerify(exactly = 1) { storage.copyPdfToInternal(context, 0L, source, "Chart.pdf") }
            assertNull(model.pending.value)
        }

    @Test
    fun sharedCopyReusesTheExistingDocumentIdentity() =
        runTest {
            val model = viewModel(handle(stagedUri))
            val saved = "file:///saved.pdf"
            coEvery { savedPatternRepository.findReusableImportedPatternUrl(stagedUri, any(), 7L) } returns saved
            coEvery {
                counterRepository.attachPattern(
                    7L,
                    saved,
                    any(),
                    0,
                    null,
                    fallbackPatternUri = stagedUri,
                )
            } returns
                mockk<ProjectDocumentMutationResult.Added>()
            model.attachToProject(7L, "New name")
            advanceUntilIdle()
            assertNull(model.pending.value)
            coVerify(
                exactly = 1,
            ) { counterRepository.attachPattern(7L, saved, any(), 0, null, fallbackPatternUri = stagedUri) }
            coVerify(exactly = 1) { savedPatternRepository.deleteLocalPatternFileIfUnused(stagedUri) }
            coVerify(exactly = 0) { savedPatternRepository.deleteLocalPatternFileIfUnused(saved) }
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
abstract class IncomingPdfTestFixture {
    protected fun verifyNoProjectPublication() {
        coVerify(exactly = 0) { counterRepository.attachPattern(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { counterRepository.createProjectWithImportedPdf(any(), any(), any(), any()) }
    }

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    protected val dispatcher = StandardTestDispatcher()
    protected val models = ViewModelStore()
    protected lateinit var context: Context
    protected lateinit var storage: PatternDocumentStorage
    protected lateinit var counterRepository: CounterRepository
    protected lateinit var savedPatternRepository: SavedPatternRepository
    protected lateinit var proManager: ProManager
    protected lateinit var stagedUri: String

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        context = mockk()
        storage = mockk()
        coEvery { storage.readSharedPdfDisplayName(any(), any()) } returns null
        counterRepository = mockk()
        savedPatternRepository = mockk(relaxed = true)
        coEvery { savedPatternRepository.findReusableImportedPatternUrl(any(), any(), any()) } returns null
        proManager = mockk(relaxed = true)
        every { proManager.initialControlsReady } returns MutableStateFlow(true)
        val resolver = mockk<ContentResolver>()
        every { context.filesDir } returns temporaryFolder.root
        every { context.contentResolver } returns resolver
        every { resolver.query(any(), any(), any(), any(), any()) } returns null
        every { counterRepository.getActiveProjects() } returns flowOf(emptyList())
        every { proManager.proState } returns MutableStateFlow(ProState())
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } answers {
            val parsed = URI(firstArg<String>())
            mockk<Uri> {
                every { scheme } returns parsed.scheme
                every { path } returns if (parsed.scheme == "file") File(parsed).path else parsed.path
            }
        }
        stagedUri =
            temporaryFolder
                .newFolder("pattern_pdfs", "0")
                .resolve("A.pdf")
                .also { it.writeText("PDF") }
                .toURI()
                .toString()
    }

    @After
    fun tearDown() {
        models.clear()
        unmockkStatic(Uri::class)
        unmockkStatic(URLUtil::class)
        Dispatchers.resetMain()
    }

    protected fun TestScope.viewModel(
        handle: SavedStateHandle,
        downloader: WebPdfDownloader = mockk(),
        analytics: UsageAnalytics = UsageAnalytics.NONE,
    ): IncomingPdfViewModel =
        IncomingPdfViewModel(
            savedStateHandle = handle,
            patternDocumentStorage = storage,
            counterRepository = counterRepository,
            savedPatternRepository = savedPatternRepository,
            proManager = proManager,
            webPdfDownloader = downloader,
            context = context,
            ioDispatcher = dispatcher,
            applicationScope = this,
            analytics = analytics,
        ).also { models.put(models.keys().size.toString(), it) }

    protected fun handle(uri: Any): SavedStateHandle =
        SavedStateHandle(mapOf("incoming_pdf_local_uri" to uri, "incoming_pdf_name" to "A"))

    protected fun pdfIntent(
        intentAction: String,
        mimeType: String?,
        source: Uri? = null,
    ): Intent =
        mockk(relaxed = true) {
            every { action } returns intentAction
            every { type } returns mimeType
            every { data } returns source
        }

    companion object {
        const val NEW_PDF_URI = "file:///new.pdf"
    }
}
