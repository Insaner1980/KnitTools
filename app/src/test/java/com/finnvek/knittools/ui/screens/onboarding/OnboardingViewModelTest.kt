package com.finnvek.knittools.ui.screens.onboarding

import androidx.lifecycle.ViewModelStore
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.billing.BillingManager
import com.finnvek.knittools.billing.BillingProductStatus
import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.data.datastore.PrivacyChoices
import com.finnvek.knittools.data.storage.OnboardingPdfStorage
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.OnboardingDraft
import com.finnvek.knittools.domain.model.OnboardingStep
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.TrialManager
import com.finnvek.knittools.pro.TrialStartResult
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.OnboardingCreateTransactionException
import com.finnvek.knittools.repository.OnboardingStateRepository
import com.finnvek.knittools.repository.ProjectCreationResult
import com.finnvek.knittools.repository.SavedPatternRepository
import com.finnvek.knittools.ui.screens.pro.TrialJourneyCoordinator
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

@OptIn(ExperimentalCoroutinesApi::class)
abstract class OnboardingViewModelFixture {
    protected val analytics = mockk<UsageAnalytics>(relaxed = true)
    protected val dispatcher = StandardTestDispatcher()
    protected val store = ViewModelStore()
    protected val state = mockk<OnboardingStateRepository>()
    protected val projects = mockk<CounterRepository>()
    protected val preferences = mockk<PreferencesManager>(relaxed = true)
    protected val pdf = mockk<OnboardingPdfStorage>()
    protected val patterns = mockk<SavedPatternRepository>(relaxed = true)
    protected val pro = mockk<ProManager>()
    protected val billing = mockk<BillingManager>()
    protected val trial = mockk<TrialManager>(relaxed = true)
    protected val coordinator = TrialJourneyCoordinator()
    protected val saved = MutableStateFlow<OnboardingDraft?>(null)

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        every { preferences.preferences } returns MutableStateFlow(AppPreferences())
        every { preferences.privacyChoices } returns MutableStateFlow(PrivacyChoices())
        coEvery { preferences.skipWelcome() } returns true
        every { state.draft } returns saved
        coEvery { state.isWelcomeDismissed() } returns false
        coEvery { state.saveDraft(any()) } coAnswers {
            saved.value = firstArg()
            true
        }
        coEvery { projects.hasAnyProject() } returns false
        coEvery { projects.findOnboardingProject(any()) } returns null
        every { pro.proState } returns MutableStateFlow(ProState())
        every { pro.initialControlsReady } returns MutableStateFlow(true)
        every { pro.hasFeature(any()) } returns false
        every { billing.selectedOffer } returns MutableStateFlow(null)
        every { billing.productStatus } returns MutableStateFlow(BillingProductStatus.Loading)
        every { billing.purchaseFlowInFlight } returns MutableStateFlow(false)
        every { billing.purchasePending } returns MutableStateFlow(false)
        every { billing.purchaseMessages } returns MutableSharedFlow()
    }

    @After fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    protected fun TestScope.viewModel(): OnboardingViewModel =
        OnboardingViewModel(
            state,
            projects,
            preferences,
            pdf,
            patterns,
            pro,
            billing,
            trial,
            coordinator,
            dispatcher,
            backgroundScope,
            analytics,
        ).also {
            store.put("onboarding", it)
            runCurrent()
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest : OnboardingViewModelFixture() {
    @Test
    fun `cancelled draft write still finishes cleanup of the new PDF`() =
        runTest {
            preparePdfReplacement()
            var deleted = false
            val entered = CompletableDeferred<Unit>()
            val outcome = CompletableDeferred<Boolean>()
            coEvery { state.saveDraft(match { it.pdfUri == "copied-uri" }) } coAnswers {
                entered.complete(Unit)
                outcome.await()
            }
            coEvery { patterns.deleteLocalPatternFileIfUnused("copied-uri") } coAnswers {
                delay(1)
                deleted = true
            }
            val vm = viewModel()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()
            assertTrue(entered.isCompleted)
            store.clear()
            outcome.completeExceptionally(CancellationException())
            advanceUntilIdle()
            verify(exactly = 0) { analytics.track(UsageEvent.PDF_IMPORT_FAILED, UsageDetail.SOURCE_ONBOARDING) }
            assertTrue(deleted)
            assertEquals("old-uri", saved.value?.pdfUri)
            coVerify(exactly = 0) { patterns.deleteLocalPatternFileIfUnused("old-uri") }
        }

    @Test
    fun `clearing the ViewModel while DataStore acknowledges a replacement keeps the committed PDF`() =
        runTest {
            preparePdfReplacement()
            val acknowledgeWrite = CompletableDeferred<Unit>()
            coEvery { state.saveDraft(match { it.pdfUri == "copied-uri" }) } coAnswers {
                saved.value = firstArg()
                acknowledgeWrite.await()
                true
            }
            val vm = viewModel()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()
            assertEquals("copied-uri", saved.value?.pdfUri)

            store.clear()
            acknowledgeWrite.complete(Unit)
            advanceUntilIdle()

            coVerify(exactly = 0) { patterns.deleteLocalPatternFileIfUnused("copied-uri") }
            coVerify(exactly = 1) { patterns.deleteLocalPatternFileIfUnused("old-uri") }
        }

    @Test fun `returning Welcome reads a later withdrawal with no screen observer`() =
        runTest {
            val consent = MutableStateFlow(PrivacyChoices(usage = true))
            every { preferences.privacyChoices } returns consent
            val vm = viewModel()
            assertTrue(vm.welcomeUsageAllowed.first())
            consent.value = PrivacyChoices(usage = false, revision = 1)
            assertFalse(vm.welcomeUsageAllowed.first())
        }

    @Test fun `fresh launch creates durable empty draft but existing users are not interrupted`() =
        runTest {
            val vm = viewModel()
            assertTrue(vm.state.value.required == true)
            assertEquals("", saved.value?.name)
            store.clear()
            saved.value = null
            coEvery { projects.hasAnyProject() } returns true
            assertEquals(false, viewModel().state.value.required)
            assertNull(saved.value)
        }

    @Test fun `first Welcome skip exits into Projects without a price step or measurement`() =
        runTest {
            val vm = viewModel()
            vm.skip()
            advanceUntilIdle()
            assertEquals(true, saved.value?.completed)
            assertEquals(false, vm.state.value.required)
            verify(exactly = 0) { analytics.track(any()) }
            verify(exactly = 0) { analytics.track(any(), *anyVararg()) }
            coVerify(exactly = 0) { projects.createOnboardingProject(any(), any()) }
        }

    @Test fun `failed Welcome confirmation retains the step and a successful retry moves once`() =
        runTest {
            val expected = PrivacyChoices()
            coEvery { preferences.confirmWelcome(expected, true, false) } returns false
            val vm = viewModel()
            vm.confirmWelcome(expected, true, false)
            runCurrent()
            assertEquals(OnboardingStep.Welcome, saved.value?.step)
            assertEquals(R.string.journey_save_failed, vm.state.value.messageRes)
            coEvery { preferences.confirmWelcome(expected, true, false) } returns true
            coEvery { state.saveDraft(match { it.step == OnboardingStep.Craft }) } returns false
            vm.confirmWelcome(expected, true, false)
            runCurrent()
            assertEquals(
                OnboardingStep.Welcome,
                vm.state.value.draft
                    ?.step,
            )
            coEvery { state.saveDraft(match { it.step == OnboardingStep.Craft }) } coAnswers {
                saved.value = firstArg()
                true
            }
            vm.confirmWelcome(expected, true, false)
            vm.confirmWelcome(expected, true, false)
            runCurrent()
            assertEquals(OnboardingStep.Craft, saved.value?.step)
            coVerify(exactly = 3) { preferences.confirmWelcome(expected, true, false) }
            verify(exactly = 0) { analytics.track(UsageEvent.ONBOARDING_CONTINUED, UsageDetail.STEP_WELCOME) }
        }

    @Test fun `demo measures only first saved change under existing consent across undo and restore`() =
        runTest {
            val consent = MutableStateFlow(PrivacyChoices(usage = true))
            every { preferences.privacyChoices } returns consent
            saved.value = OnboardingDraft("demo", step = OnboardingStep.Counter)
            val vm = viewModel()
            backgroundScope.launch { vm.privacyChoices.collect() }
            runCurrent()
            vm.edit { it.changeDemo(-1) }
            runCurrent()
            verify(exactly = 0) { analytics.track(UsageEvent.ONBOARDING_DEMO_USED) }
            vm.edit { it.changeDemo(1) }
            vm.edit { it.undoDemo() }
            runCurrent()
            store.clear()
            val resumed = viewModel()
            backgroundScope.launch { resumed.privacyChoices.collect() }
            runCurrent()
            resumed.edit { it.changeDemo(1) }
            runCurrent()
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_DEMO_USED) }
        }

    @Test fun `a failed demo save does not consume the first successful change`() =
        runTest {
            every { preferences.privacyChoices } returns MutableStateFlow(PrivacyChoices(usage = true))
            saved.value = OnboardingDraft("demo", step = OnboardingStep.Counter)
            val vm = viewModel()
            backgroundScope.launch { vm.privacyChoices.collect() }
            runCurrent()
            coEvery { state.saveDraft(match { it.demoCount == 1 }) } returns false
            vm.edit { it.changeDemo(1) }
            runCurrent()
            verify(exactly = 0) { analytics.track(UsageEvent.ONBOARDING_DEMO_USED) }
            vm.edit { it.changeDemo(1) }
            runCurrent()
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_DEMO_USED) }
        }

    @Test fun `grant after first demo use never backfills the interaction`() =
        runTest {
            val consent = MutableStateFlow(PrivacyChoices())
            every { preferences.privacyChoices } returns consent
            saved.value = OnboardingDraft("demo", step = OnboardingStep.Counter)
            val vm = viewModel()
            backgroundScope.launch { vm.privacyChoices.collect() }
            runCurrent()
            vm.edit { it.changeDemo(1) }
            runCurrent()
            consent.value = PrivacyChoices(usage = true)
            runCurrent()
            vm.edit { it.undoDemo() }
            vm.edit { it.changeDemo(1) }
            runCurrent()
            verify(exactly = 0) { analytics.track(UsageEvent.ONBOARDING_DEMO_USED) }
        }

    @Test fun `completion distinguishes guided skipped and ambiguous restored Price`() =
        runTest {
            for (skipped in listOf(false, true, null)) {
                saved.value = OnboardingDraft("path", step = OnboardingStep.Price, skipped = skipped)
                viewModel().finish()
                runCurrent()
                assertEquals(true, saved.value?.completed)
            }
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_COMPLETED, UsageDetail.PATH_GUIDED) }
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_COMPLETED, UsageDetail.PATH_SKIPPED) }
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_COMPLETED) }
        }

    @Test fun `only unsuccessful onboarding creates get an allowlisted failure reason`() =
        runTest {
            saved.value = OnboardingDraft("create", step = OnboardingStep.Project, name = "Socks")
            val vm = viewModel()
            for ((result, reason) in listOf(
                ProjectCreationResult.InvalidProject to UsageDetail.ERROR_INVALID,
                ProjectCreationResult.LimitReached to UsageDetail.LIMIT_REACHED,
            )) {
                coEvery { projects.createOnboardingProject(any(), any()) } returns result
                vm.createProject()
                runCurrent()
                verify(
                    exactly = 1,
                ) { analytics.track(UsageEvent.PROJECT_CREATION_FAILED, UsageDetail.SOURCE_ONBOARDING, reason) }
            }
            coEvery { projects.createOnboardingProject(any(), any()) } throws
                OnboardingCreateTransactionException(IOException())
            vm.createProject()
            runCurrent()
            verify(exactly = 1) {
                analytics.track(
                    UsageEvent.PROJECT_CREATION_FAILED,
                    UsageDetail.SOURCE_ONBOARDING,
                    UsageDetail.ERROR_WRITE,
                )
            }
            coEvery { projects.createOnboardingProject(any(), any()) } throws CancellationException()
            vm.createProject()
            runCurrent()
            coEvery { projects.createOnboardingProject(any(), any()) } throws
                OnboardingCreateTransactionException(IOException())
            coEvery { projects.findOnboardingProject("create") } returns 17L
            vm.createProject()
            runCurrent()
            verify(exactly = 1) {
                analytics.track(
                    UsageEvent.PROJECT_CREATION_FAILED,
                    UsageDetail.SOURCE_ONBOARDING,
                    UsageDetail.ERROR_WRITE,
                )
            }
            assertEquals(17L, saved.value?.projectId)
        }

    @Test fun `project entry with a committed receipt resumes ready without creating another project`() =
        runTest {
            saved.value = OnboardingDraft("same-id", step = OnboardingStep.Project, name = "My socks")
            coEvery { projects.findOnboardingProject("same-id") } returns 7L
            coEvery { projects.hasAnyProject() } returns true
            val vm = viewModel()
            assertEquals(
                OnboardingStep.Ready,
                vm.state.value.draft
                    ?.step,
            )
            assertEquals(
                7L,
                vm.state.value.draft
                    ?.projectId,
            )
            coVerify(exactly = 0) { projects.createOnboardingProject(any(), any()) }
        }

    @Test fun `price entry with a committed receipt stays on price without creating another project`() =
        runTest {
            saved.value = OnboardingDraft("same-id", step = OnboardingStep.Price, name = "My socks")
            coEvery { projects.findOnboardingProject("same-id") } returns 7L
            coEvery { projects.hasAnyProject() } returns true
            val vm = viewModel()
            assertEquals(
                OnboardingStep.Price,
                vm.state.value.draft
                    ?.step,
            )
            assertEquals(
                7L,
                vm.state.value.draft
                    ?.projectId,
            )
            coVerify(exactly = 0) { projects.createOnboardingProject(any(), any()) }
        }

    @Test
    fun `another project abandons the draft and releases its unused PDF`() =
        runTest {
            saved.value =
                OnboardingDraft("abandoned", step = OnboardingStep.Project, pdfUri = "old-uri", pdfName = "Pattern")
            coEvery { projects.hasAnyProject() } returns true
            val vm = viewModel()

            assertEquals(false, vm.state.value.required)
            assertEquals(true, saved.value?.completed)
            assertNull(saved.value?.pdfUri)
            assertNull(saved.value?.pdfName)
            coVerify(exactly = 1) { patterns.deleteLocalPatternFileIfUnused("old-uri") }
            coVerify(exactly = 0) { projects.createOnboardingProject(any(), any()) }
        }

    @Test fun `interrupted ready step resumes ready and continues to price`() =
        runTest {
            saved.value = OnboardingDraft("same-id", step = OnboardingStep.Ready, name = "My socks", projectId = 7)
            coEvery { projects.findOnboardingProject("same-id") } returns 7L
            coEvery { projects.hasAnyProject() } returns true
            val vm = viewModel()
            assertEquals(
                OnboardingStep.Ready,
                vm.state.value.draft
                    ?.step,
            )
            vm.next()
            runCurrent()
            assertEquals(
                OnboardingStep.Price,
                vm.state.value.draft
                    ?.step,
            )
            assertEquals(OnboardingStep.Price, saved.value?.step)
            coVerify(exactly = 0) { projects.createOnboardingProject(any(), any()) }
        }

    @Test fun `double create tap runs one creation and persistence failure leaves retryable draft`() =
        runTest {
            saved.value = OnboardingDraft("same-id", step = OnboardingStep.Project, name = "My socks")
            val result = CompletableDeferred<ProjectCreationResult>()
            coEvery { projects.createOnboardingProject(any(), any()) } coAnswers { result.await() }
            val vm = viewModel()
            vm.createProject()
            vm.createProject()
            runCurrent()
            assertTrue(vm.state.value.busy)
            coEvery { state.saveDraft(match { it.projectId != null }) } returns false
            result.complete(ProjectCreationResult.Created(7))
            runCurrent()
            assertEquals(
                OnboardingStep.Ready,
                vm.state.value.draft
                    ?.step,
            )
            assertEquals(
                7L,
                vm.state.value.draft
                    ?.projectId,
            )
            assertEquals(R.string.journey_save_failed, vm.state.value.messageRes)
            coVerify(exactly = 1) { projects.createOnboardingProject(any(), any()) }
        }

    @Test fun `all trial outcomes preserve the specified destination and sheet rules`() =
        runTest {
            TrialStartResult.entries.forEach { result ->
                saved.value = OnboardingDraft("trial", step = OnboardingStep.Price)
                coordinator.consume()
                val vm = viewModel()
                coEvery { pro.startTrial() } returns result
                vm.startTrial()
                runCurrent()
                val completes = result == TrialStartResult.Started || result == TrialStartResult.AlreadyActive
                assertEquals(!completes, vm.state.value.required)
                assertEquals(result == TrialStartResult.Started, coordinator.pending.value)
                if (result == TrialStartResult.Started) assertTrue(coordinator.fromOnboarding.value)
                if (result == TrialStartResult.AlreadyExpired || result == TrialStartResult.AlreadyTampered) {
                    assertTrue(vm.state.value.trialUnavailable)
                }
                if (result ==
                    TrialStartResult.Failed
                ) {
                    assertEquals(R.string.pro_trial_start_failed, vm.state.value.messageRes)
                }
                store.clear()
            }
        }

    @Test fun cancellingPdfCopyRestoresControlsAndKeepsThePreviousDocument() =
        runTest {
            preparePdfReplacement()
            coEvery { pdf.copy("new-uri") } coAnswers { kotlinx.coroutines.awaitCancellation() }
            val vm = viewModel()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()
            requireNotNull(vm.state.value.cancelPdfCopy).invoke()
            advanceUntilIdle()
            assertFalse(vm.state.value.busy)
            assertNull(vm.state.value.cancelPdfCopy)
            assertEquals("old-uri", saved.value?.pdfUri)
        }

    @Test fun `failed PDF replacement preserves existing attachment and filename`() =
        runTest {
            saved.value = OnboardingDraft("pdf", step = OnboardingStep.Project, pdfUri = "old-uri", pdfName = "old.pdf")
            coEvery { pdf.copy("new-uri") } returns null
            val vm = viewModel()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()
            assertEquals("old-uri", saved.value?.pdfUri)
            assertEquals(
                "old.pdf",
                vm.state.value.draft
                    ?.pdfName,
            )
            assertEquals(R.string.journey_pdf_failed, vm.state.value.messageRes)
            verify(exactly = 1) { analytics.track(UsageEvent.PDF_IMPORT_FAILED, UsageDetail.SOURCE_ONBOARDING) }
            coVerify(exactly = 0) { patterns.deleteLocalPatternFileIfUnused(any()) }
        }

    @Test
    fun `failed PDF draft persistence deletes only the new copy`() =
        runTest {
            preparePdfReplacement()
            coEvery { patterns.deleteLocalPatternFileIfUnused(any()) } returns Unit
            val vm = viewModel()
            coEvery { state.saveDraft(match { it.pdfUri == "copied-uri" }) } returns false

            vm.selectPdf("new-uri", "pdf")
            runCurrent()

            assertEquals("old-uri", saved.value?.pdfUri)
            assertEquals(
                "old.pdf",
                vm.state.value.draft
                    ?.pdfName,
            )
            assertEquals(R.string.journey_save_failed, vm.state.value.messageRes)
            assertFalse(vm.state.value.busy)
            coVerify(exactly = 1) { patterns.deleteLocalPatternFileIfUnused("copied-uri") }
            coVerify(exactly = 0) { patterns.deleteLocalPatternFileIfUnused("old-uri") }
            verify(exactly = 1) { analytics.track(UsageEvent.PDF_IMPORT_FAILED, UsageDetail.SOURCE_ONBOARDING) }
            verify(exactly = 0) { analytics.track(UsageEvent.PDF_IMPORT_SUCCEEDED, UsageDetail.SOURCE_ONBOARDING) }
        }

    @Test
    fun `PDF copy exception reports one failed import without changing the draft`() =
        runTest {
            preparePdfReplacement()
            coEvery { pdf.copy("new-uri") } throws IOException("copy failed")
            val vm = viewModel()

            vm.selectPdf("new-uri", "pdf")
            runCurrent()

            assertEquals("old-uri", saved.value?.pdfUri)
            assertEquals(R.string.journey_save_failed, vm.state.value.messageRes)
            verify(exactly = 1) { analytics.track(UsageEvent.PDF_IMPORT_STARTED, UsageDetail.SOURCE_ONBOARDING) }
            verify(exactly = 1) { analytics.track(UsageEvent.PDF_IMPORT_FAILED, UsageDetail.SOURCE_ONBOARDING) }
            verify(exactly = 0) { analytics.track(UsageEvent.PDF_IMPORT_SUCCEEDED, UsageDetail.SOURCE_ONBOARDING) }
        }

    @Test
    fun `successful PDF replacement deletes only the old copy after persistence`() =
        runTest {
            preparePdfReplacement()
            coEvery { patterns.deleteLocalPatternFileIfUnused("old-uri") } coAnswers {
                assertEquals("copied-uri", saved.value?.pdfUri)
            }
            val vm = viewModel()

            vm.selectPdf("new-uri", "pdf")
            runCurrent()

            assertEquals("copied-uri", saved.value?.pdfUri)
            assertEquals(
                "new.pdf",
                vm.state.value.draft
                    ?.pdfName,
            )
            assertNull(vm.state.value.messageRes)
            coVerify(exactly = 1) { patterns.deleteLocalPatternFileIfUnused("old-uri") }
            coVerify(exactly = 0) { patterns.deleteLocalPatternFileIfUnused("copied-uri") }
        }

    private fun preparePdfReplacement() {
        saved.value = OnboardingDraft("pdf", step = OnboardingStep.Project, pdfUri = "old-uri", pdfName = "old.pdf")
        coEvery { pdf.copy("new-uri") } returns ("copied-uri" to "new.pdf")
    }

    @Test fun `obsolete PDF results cannot change the current or completed draft`() =
        runTest {
            preparePdfReplacement()
            val vm = viewModel()
            vm.selectPdf("new-uri", "old-draft")
            runCurrent()
            vm.skip()
            runCurrent()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()
            vm.finish()
            runCurrent()
            vm.selectPdf("new-uri", "pdf")
            runCurrent()

            coVerify(exactly = 0) { pdf.copy(any()) }
            assertTrue(saved.value?.completed == true)
        }

    @Test fun `ready summary follows the committed project identified by the receipt`() =
        runTest {
            saved.value = OnboardingDraft("ready", step = OnboardingStep.Ready, name = "  Draft  ", projectId = 7)
            coEvery { projects.findOnboardingProject("ready") } returns 7L
            val project = CounterProject(id = 7L, name = "Draft", count = 4, patternName = "Committed.pdf")
            every { projects.observeProject(7L) } returns MutableStateFlow(project)
            val vm = viewModel()
            backgroundScope.launch { vm.readyProject.collect() }
            runCurrent()

            assertEquals(project, vm.readyProject.value)
            assertEquals("  Draft  ", saved.value?.name)
        }

    @Test fun `purchase confirmation requires the active price draft and verified status`() =
        runTest {
            saved.value = OnboardingDraft("price", step = OnboardingStep.Price)
            val proState = MutableStateFlow(ProState())
            every { pro.proState } returns proState
            val vm = viewModel()
            vm.finishWithPro("price")
            runCurrent()
            assertEquals(false, saved.value?.completed)
            proState.value = ProState(status = ProStatus.PRO_PURCHASED)
            vm.finishWithPro("old-price")
            runCurrent()
            assertEquals(false, saved.value?.completed)
            vm.finishWithPro("price")
            runCurrent()
            assertEquals(R.string.journey_pro_active, vm.state.value.completionMessageRes)
            assertEquals(true, saved.value?.completed)
        }

    @Test fun `queued field edits cannot overwrite a later completed draft`() =
        runTest {
            val vm = viewModel()
            vm.edit { it.copy(name = "My socks") }
            vm.skip()
            runCurrent()
            vm.finish()
            runCurrent()
            assertEquals("My socks", saved.value?.name)
            assertTrue(saved.value?.completed == true)
            assertEquals(false, vm.state.value.required)
        }

    @Test
    fun `only a changed saved step records a transition with its originating step`() =
        runTest {
            saved.value = OnboardingDraft("counter", step = OnboardingStep.Counter)
            val vm = viewModel()
            vm.skip()
            runCurrent()
            vm.skip()
            runCurrent()
            vm.previous()
            runCurrent()
            vm.next()
            runCurrent()

            assertEquals(OnboardingStep.Price, saved.value?.step)
            coVerify(exactly = 1) { state.saveDraft(any()) }
            verify(exactly = 1) { analytics.track(UsageEvent.ONBOARDING_SKIPPED, UsageDetail.STEP_COUNTER) }
            verify(exactly = 0) { analytics.track(any(), UsageDetail.STEP_PRICE) }
        }

    @Test fun `exit acknowledgement finishes persistence after ViewModel is cleared`() =
        runTest {
            saved.value = OnboardingDraft("completed", completed = true, exitPending = true, projectId = 7L)
            val vm = viewModel()
            val writeStarted = CompletableDeferred<Unit>()
            val finishWrite = CompletableDeferred<Unit>()
            coEvery { state.saveDraft(match { !it.exitPending }) } coAnswers {
                writeStarted.complete(Unit)
                finishWrite.await()
                saved.value = firstArg()
                true
            }

            vm.acknowledgeExit("old")
            runCurrent()
            assertFalse(writeStarted.isCompleted)
            vm.acknowledgeExit("completed")
            runCurrent()
            assertTrue(writeStarted.isCompleted)
            store.clear()
            finishWrite.complete(Unit)
            runCurrent()

            assertEquals(false, saved.value?.exitPending)
            assertEquals(true, saved.value?.completed)
            assertEquals(7L, saved.value?.projectId)
            coVerify(exactly = 1) { state.saveDraft(match { !it.exitPending }) }
        }

    @Test fun `unread Welcome dismissal keeps startup undecided until retry`() =
        runTest {
            coEvery { state.isWelcomeDismissed() } throws IOException("unavailable")
            val vm = viewModel()
            assertNull(vm.state.value.required)
            assertEquals(R.string.journey_save_failed, vm.state.value.messageRes)
            coEvery { state.isWelcomeDismissed() } returns true
            vm.load()
            runCurrent()
            assertEquals(false, vm.state.value.required)
            coVerify(exactly = 0) { state.saveDraft(any()) }
        }

    @Test fun `read failure never starts a fresh draft`() =
        runTest {
            coEvery { projects.hasAnyProject() } throws IOException("unavailable")
            val vm = viewModel()
            assertNull(vm.state.value.required)
            assertNull(vm.state.value.draft)
            coVerify(exactly = 0) { state.saveDraft(any()) }
        }
}
