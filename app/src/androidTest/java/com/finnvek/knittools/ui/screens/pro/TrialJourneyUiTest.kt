package com.finnvek.knittools.ui.screens.pro

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.R
import com.finnvek.knittools.pro.ProDemoAccess
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.TrialJourneyAction
import com.finnvek.knittools.pro.TrialJourneyStep
import com.finnvek.knittools.pro.TrialManager
import com.finnvek.knittools.pro.TrialStartResult
import com.finnvek.knittools.pro.setTestProStatus
import com.finnvek.knittools.ui.components.ProPromptRequest
import com.finnvek.knittools.ui.components.ProPromptSheet
import com.finnvek.knittools.ui.components.ProPromptSource
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

class TrialJourneyUiTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<App>()
    private val manager get() = app.proManager.get()
    private val store = ViewModelStore()
    private val testScope = MainScope()

    @Before
    fun setUp() {
        org.junit.Assume.assumeTrue(ProPolicyTestControl.isActive)
        ProPolicyTestControl.reset()
        setTestProStatus(ProStatus.TRIAL_NOT_STARTED)
        resetDemo()
    }

    @After
    fun tearDown() {
        testScope.cancel()
        store.clear()
        if (ProPolicyTestControl.isActive) {
            try {
                resetDemo()
            } finally {
                ProPolicyTestControl.reset()
            }
        }
    }

    private fun resetDemo() {
        assertTrue(runBlocking { manager.deactivateDemo() })
        compose.waitUntil(5_000) { manager.proState.value.status != ProStatus.DEMO }
    }

    @Test
    fun editingPendingDemoCodeIgnoresStaleErrorsButStillClosesOnSuccess() {
        val rejected = CompletableDeferred<Boolean>()
        val accepted = CompletableDeferred<Boolean>()
        compose.setContent {
            KnitToolsTheme {
                ProDemoControl(
                    status = ProStatus.TRIAL_NOT_STARTED,
                    activate = { if (it == "1") rejected else accepted },
                    deactivate = { error("Unexpected deactivation") },
                )
            }
        }
        compose.onNodeWithText(app.getString(R.string.pro_demo_code)).performClick()
        val input = compose.onNode(hasSetTextAction())
        val confirm = compose.onNodeWithText(app.getString(R.string.confirm))
        input.performTextInput("1")
        confirm.performClick()
        input.performTextClearance()
        rejected.complete(false)
        compose.onNodeWithText(app.getString(R.string.pro_demo_failed)).assertDoesNotExist()
        input.performTextInput("2")
        confirm.performClick()
        input.performTextClearance()
        accepted.complete(true)
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test
    fun demoCodeUnlocksRealFeaturesAndExitsWithoutRecordingAPurchase() {
        val codeFile = File(app.noBackupFilesDir, "test-demo-code")
        org.junit.Assume.assumeTrue("Run with a private demo credential fixture", codeFile.isFile)
        val code = codeFile.readText().trim()
        assertTrue(codeFile.delete())
        val viewModel = ProUpgradeViewModel(manager, app.billingManager.get(), TrialJourneyCoordinator())
        store.put("upgrade", viewModel)
        compose.setContent {
            KnitToolsTheme {
                ProUpgradeScreen(
                    onBack = {},
                    onPurchase = { _, _ -> error("Unexpected purchase") },
                    viewModelProvider = { viewModel },
                )
            }
        }
        compose.onNodeWithText(app.getString(R.string.pro_demo_code)).performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("0".repeat(32))
        compose.onNodeWithText(app.getString(R.string.confirm)).performClick()
        compose.onNodeWithText(app.getString(R.string.pro_demo_failed)).assertExists()
        assertTrue(!manager.isPro())
        compose.onNode(hasSetTextAction()).performTextClearance()
        compose.onNode(hasSetTextAction()).performTextInput(code)
        compose.onNodeWithText(app.getString(R.string.confirm)).performClick()
        compose.waitUntil(5_000) { manager.proState.value.status == ProStatus.DEMO }
        assertTrue(ProFeature.entries.all(manager::hasFeature))
        assertTrue(kotlinx.coroutines.runBlocking { ProDemoAccess(app).active.first() })
        compose.onNodeWithText(app.getString(R.string.pro_demo_exit)).performScrollTo().performClick()
        compose.waitUntil(5_000) { manager.proState.value.status == ProStatus.TRIAL_NOT_STARTED }
        assertTrue(!manager.hasFeature(ProFeature.WIDGET))
    }

    @Test
    fun promptQueuesStartedJourneyBeforeResumingItsPendingActionOnce() {
        val coordinator = TrialJourneyCoordinator()
        val trialManager = TrialManager(app, Dispatchers.IO, applicationScope = testScope)
        val billingManager = app.billingManager.get()
        val delayedManager = ProManager(trialManager, billingManager, ProDemoAccess(app), testScope)
        val viewModel = ProPromptViewModel(delayedManager, trialManager, coordinator, billingManager)
        store.put("prompt", viewModel)
        val visible = mutableStateOf(true)
        var resumed = 0
        ProPolicyTestControl.setTrialStartResult(TrialStartResult.Started)
        compose.setContent {
            KnitToolsTheme {
                if (visible.value) {
                    ProPromptSheet(
                        request = ProPromptRequest(ProPromptSource.Notes),
                        onDismiss = { visible.value = false },
                        onTrialStarted = {
                            assertTrue(coordinator.pending.value)
                            assertTrue(delayedManager.hasFeature(ProFeature.NOTES))
                            resumed++
                            visible.value = false
                        },
                        onSeePro = {},
                        viewModelProvider = { viewModel },
                    )
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_notes_title)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_retention_notes)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.pro_start_free_trial)).performScrollTo().performClick()
        compose.waitUntil(5_000) { coordinator.pending.value && !viewModel.isStartingTrial.value }
        compose.runOnIdle {
            assertEquals(0, resumed)
            delayedManager.initialize()
        }
        compose.waitUntil(5_000) { resumed == 1 }
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_notes_title)).assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, resumed) }
    }

    @Test
    fun sharedJourneyShowsProgressAndAllowsMultipleActionsUntilDismissedInBothThemes() {
        val dark = mutableStateOf(false)
        val visible = mutableStateOf(true)
        val events = mutableListOf<String>()
        val steps = TrialJourneyAction.entries.map { TrialJourneyStep(it, it == TrialJourneyAction.Widget) }
        setTestProStatus(ProStatus.TRIAL_ACTIVE)
        compose.waitUntil(5_000) {
            manager.initialStateReady.value &&
                manager.proState.value.status == ProStatus.TRIAL_ACTIVE
        }
        compose.setContent {
            KnitToolsTheme(isDarkTheme = dark.value) {
                if (visible.value) {
                    TrialJourneySheet(
                        steps = steps,
                        onDismiss = {
                            events += "dismiss"
                            visible.value = false
                        },
                        onAction = { events += it.name },
                    )
                }
            }
        }
        compose.onNodeWithText(app.getString(R.string.trial_started_screen_title)).assertIsDisplayed()
        // Edistyminen on tekstinä; kudottu StitchProgressRow ja sen edistymispalkkisemantiikka poistettiin.
        compose.onNodeWithText(app.getString(R.string.trial_journey_progress, 1, steps.size)).assertExists()
        compose.onNodeWithText(app.getString(R.string.trial_action_widget)).assertHasNoClickAction()
        captureIfRequested("phase9-journey-light", dialog = true)
        compose.runOnIdle { dark.value = true }
        captureIfRequested("phase9-journey-dark", dialog = true)
        compose.onNodeWithText(app.getString(R.string.trial_action_counter)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("RepeatCounter"), events) }
        compose.onNodeWithText(app.getString(R.string.trial_started_screen_title)).assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.trial_action_project)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("RepeatCounter", "AnotherProject"), events) }
        compose.onNodeWithText(app.getString(R.string.completed_close)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf("RepeatCounter", "AnotherProject", "dismiss"), events) }
        compose.onNodeWithText(app.getString(R.string.trial_started_screen_title)).assertDoesNotExist()
    }

    @Test
    fun editorialProPageSharesJourneyAndKeepsTrialPurchaseSectionInBothThemes() {
        val dark = mutableStateOf(false)
        val viewModel = ProUpgradeViewModel(manager, app.billingManager.get(), TrialJourneyCoordinator())
        store.put("upgrade", viewModel)
        val steps = mutableStateOf(emptyList<TrialJourneyStep>())
        val actions = mutableListOf<TrialJourneyAction>()
        compose.waitUntil(5_000) {
            manager.initialStateReady.value &&
                manager.proState.value.status == ProStatus.TRIAL_NOT_STARTED
        }
        compose.setContent {
            KnitToolsTheme(isDarkTheme = dark.value) {
                ProUpgradeScreen(
                    onBack = {},
                    onPurchase = { _, _ -> },
                    viewModelProvider = { viewModel },
                    personalLine = "You have 3 projects in progress.",
                    journeySteps = steps.value,
                    onJourneyAction = { actions += it },
                )
            }
        }
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_intro)).assertIsDisplayed()
        compose.onNodeWithText("You have 3 projects in progress.").assertIsDisplayed()
        captureIfRequested("phase9-pro-light")
        compose.runOnIdle { dark.value = true }
        captureIfRequested("phase9-pro-dark")
        // Free Forever on tiivis rivi: lista avautuu vasta Show all -painikkeesta.
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_free_show_all)).performScrollTo().performClick()
        compose.onNodeWithText(app.getString(R.string.onboarding_pro_free_backup)).performScrollTo().assertIsDisplayed()
        compose
            .onNodeWithText(
                app.getString(R.string.onboarding_pro_group_projects_title),
            ).performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.pro_start_14_day_trial)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.one_time_purchase)).performScrollTo().assertIsDisplayed()
        setTestProStatus(ProStatus.TRIAL_ACTIVE)
        compose.waitUntil(5_000) { viewModel.proState.value.status == ProStatus.TRIAL_ACTIVE }
        compose.runOnIdle { steps.value = TrialJourneyAction.entries.map { TrialJourneyStep(it, false) } }
        compose.onNodeWithText(app.getString(R.string.trial_action_project)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(TrialJourneyAction.AnotherProject), actions) }
        captureIfRequested("phase9-pro-dark-journey")
        compose.runOnIdle { dark.value = false }
        captureIfRequested("phase9-pro-light-journey")
        setTestProStatus(ProStatus.TRIAL_NOT_STARTED)
        compose.waitUntil(5_000) { viewModel.proState.value.status == ProStatus.TRIAL_NOT_STARTED }
        compose.runOnIdle { steps.value = emptyList() }
        compose.onNodeWithText(app.getString(R.string.pro_start_14_day_trial)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.getString(R.string.one_time_purchase)).performScrollTo().assertIsDisplayed()
    }

    private fun captureIfRequested(
        name: String,
        dialog: Boolean = false,
    ) {
        if (InstrumentationRegistry.getArguments().getString("onboardingScreenshots") != "true") return
        compose.waitForIdle()
        val directory = File(app.filesDir, "onboarding-evidence")
        assertTrue(directory.exists() || directory.mkdirs())
        val target = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val screenshot = target.captureToImage().asAndroidBitmap()
        try {
            File(directory, "$name.png").outputStream().use { output ->
                assertTrue(screenshot.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        } finally {
            screenshot.recycle()
        }
    }
}
