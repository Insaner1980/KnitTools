package com.finnvek.knittools.ui.screens.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.OnboardingDraft
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.setTestProStatus
import com.finnvek.knittools.repository.onboardingDataStore
import com.finnvek.knittools.ui.TestContentSplashRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

class OnboardingNavigationTest {
    @get:Rule(order = 0)
    val freshInstall =
        object : ExternalResource() {
            override fun before() {
                val app = ApplicationProvider.getApplicationContext<App>()
                check(ProPolicyTestControl.isActive && app.packageName == "com.finnvek.knittools.activepolicytest")
                runBlocking(Dispatchers.IO) {
                    app.database.get().clearAllTables()
                    app.onboardingDataStore.edit { it.clear() }
                    val preferences = app.preferencesManager.get()
                    val choices = preferences.privacyChoices.first()
                    if (choices?.usage == true) {
                        check(preferences.setUsageAnalyticsEnabled(false))
                    }
                    if (choices?.crash == true) {
                        check(preferences.setCrashReportsEnabled(false))
                    }
                    val onboarding = app.onboardingStateRepository.get()
                    onboarding.initializeIfNeeded(
                        java.time.LocalDate
                            .now()
                            .toEpochDay(),
                    )
                    check(onboarding.saveDraft(OnboardingDraft("navigation-test")))
                }
            }
        }

    @get:Rule(order = 1)
    val splash = TestContentSplashRule()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test fun createThenContinueOpensRealProjectAndDoesNotReturnToOnboarding() {
        check(ProPolicyTestControl.isActive)
        setTestProStatus(ProStatus.TRIAL_NOT_STARTED)
        compose.waitUntil(15_000) {
            compose
                .onAllNodesWithTag(
                    "onboarding_next",
                ).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        nextTo(R.string.journey_craft_title)
        compose.onNodeWithTag("onboarding_craft_knitting").performClick()
        waitForStep(R.string.journey_needs_title)
        nextTo(R.string.journey_counter_title)
        compose.onNodeWithTag("onboarding_demo_plus").performScrollTo().performClick()
        nextTo(R.string.journey_toolbox_title)
        nextTo(R.string.journey_project_title)
        compose.onNodeWithTag("onboarding_next").assertIsNotEnabled()
        compose.onNodeWithTag("onboarding_project_name").performTextInput("Onboarding test")
        compose.onNodeWithTag("onboarding_next").performClick()
        waitForText(R.string.journey_ready_title)
        // Keskeytynyt Ready-vaihe palautuu Readyyn eikä luo projektia uudelleen.
        compose.activityRule.scenario.recreate()
        waitForText(R.string.journey_ready_title)
        // Luonnos latautuu uudelleenluonnin jälkeen; painike on käytössä vasta latauksen jälkeen.
        compose.waitUntil(15_000) {
            compose
                .onAllNodes(hasTestTag("onboarding_next") and isEnabled())
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        compose.onNodeWithTag("onboarding_next").performClick()
        compose.waitUntil(15_000) {
            compose
                .onAllNodes(
                    hasTestTag("onboarding_continue_free") and isEnabled(),
                ).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        compose.onNodeWithTag("onboarding_continue_free").assertIsDisplayed().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("onboarding").fetchSemanticsNodes().isEmpty() }
        val undo = compose.activity.getString(R.string.counter_undo_last_change)
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription(undo).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(undo).assertIsNotEnabled()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.counter_add_row)).performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasContentDescription(undo) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(15_000) {
            compose
                .onAllNodes(
                    hasContentDescription(undo) and isEnabled(),
                ).fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
        compose.onNodeWithContentDescription(undo).performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasContentDescription(undo) and isNotEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodesWithText("Onboarding test").onFirst().assertIsDisplayed()
        compose.onNode(hasText("Onboarding test") and hasClickAction()).performClick()
        val workTime = hasText(compose.activity.getString(R.string.project_setup_session))
        val overviewActions = compose.activity.getString(R.string.project_actions_title)
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription(overviewActions).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("project-setup")
        waitForText(R.string.project_setup_session)
        compose.onNode(workTime).performScrollTo().performClick()
        waitForText(R.string.work_session_start)
        val app = ApplicationProvider.getApplicationContext<App>()
        assertNull(
            runBlocking(Dispatchers.IO) {
                app.database
                    .get()
                    .sessionDao()
                    .getActiveSession()
            },
        )
        Espresso.pressBack()
        Espresso.pressBack()
        compose.onNodeWithTag("onboarding").assertDoesNotExist()
        compose.onAllNodesWithText("Onboarding test").onFirst().assertIsDisplayed()
    }

    @Test fun skipOnWelcomeDiscardsAnUnconfirmedGrantAndSettingsCanGrantThenRevoke() {
        waitForStep(R.string.journey_welcome_title)
        val usage = compose.onNodeWithText(compose.activity.getString(R.string.usage_analytics))
        val crash = compose.onNodeWithText(compose.activity.getString(R.string.crash_reports))
        usage
            .performScrollTo()
            .assertIsOff()
            .performClick()
            .assertIsOn()
        crash
            .performScrollTo()
            .assertIsOff()
            .performClick()
            .assertIsOn()
        skipAndAwaitProjects()
        val app = ApplicationProvider.getApplicationContext<App>()
        runBlocking(Dispatchers.IO) {
            val choices =
                requireNotNull(
                    app.preferencesManager
                        .get()
                        .privacyChoices
                        .first(),
                )
            assertEquals(false, choices.usage)
            assertEquals(false, choices.crash)
            assertEquals(
                0,
                app.database
                    .get()
                    .counterProjectDao()
                    .getActiveProjectCount(),
            )
        }
        compose.onNode(tab(R.string.tab_settings), useUnmergedTree = true).performClick()
        crash.performScrollTo().assertIsOff().performClick()
        val crashGrant =
            runBlocking {
                withTimeout(5_000) {
                    app.preferencesManager
                        .get()
                        .privacyChoices
                        .first { it?.crash == true }
                }
            }
        assertEquals(false, crashGrant?.usage)
        usage.performScrollTo().assertIsOff().performClick()
        runBlocking {
            withTimeout(5_000) {
                app.preferencesManager
                    .get()
                    .privacyChoices
                    .first { it?.usage == true }
            }
        }
        usage.assertIsOn().performClick()
        val afterUsageWithdrawal =
            runBlocking {
                withTimeout(5_000) {
                    app.preferencesManager
                        .get()
                        .privacyChoices
                        .first { it?.usage == false }
                }
            }
        assertEquals(true, afterUsageWithdrawal?.crash)
        crash.performScrollTo().assertIsOn().performClick()
        val afterCrashWithdrawal =
            runBlocking {
                withTimeout(5_000) {
                    app.preferencesManager
                        .get()
                        .privacyChoices
                        .first { it?.crash == false }
                }
            }
        assertEquals(false, afterCrashWithdrawal?.usage)
        crash.assertIsOff()
    }

    @Test fun backToWelcomeRestoresConfirmedGrantAndSkipDiscardsOnlyTheNewEdit() {
        waitForStep(R.string.journey_welcome_title)
        val usage = compose.onNodeWithText(compose.activity.getString(R.string.usage_analytics))
        val crash = compose.onNodeWithText(compose.activity.getString(R.string.crash_reports))
        usage.performScrollTo().assertIsOff().performClick()
        crash.performScrollTo().assertIsOff().performClick()
        nextTo(R.string.journey_craft_title)
        compose.onNodeWithTag("onboarding_back").performClick()
        waitForStep(R.string.journey_welcome_title)
        usage
            .performScrollTo()
            .assertIsOn()
            .performClick()
            .assertIsOff()
        crash
            .performScrollTo()
            .assertIsOn()
            .performClick()
            .assertIsOff()
        skipAndAwaitProjects()
        val app = ApplicationProvider.getApplicationContext<App>()
        runBlocking(Dispatchers.IO) {
            val choices =
                app.preferencesManager
                    .get()
                    .privacyChoices
                    .first()
            assertEquals(true, choices?.usage)
            assertEquals(true, choices?.crash)
        }
    }

    private fun skipAndAwaitProjects() {
        compose.onNodeWithText(compose.activity.getString(R.string.journey_skip)).performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("onboarding").fetchSemanticsNodes().isEmpty() }
        val projects = tab(R.string.tab_projects)
        compose.waitUntil(15_000) {
            compose.onAllNodes(projects, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(projects, useUnmergedTree = true).assertIsSelected()
    }

    private fun tab(label: Int) =
        isSelectable() and hasAnyDescendant(hasText(compose.activity.getString(label).uppercase()))

    private fun nextTo(title: Int) {
        compose.waitUntil(15_000) {
            compose.onAllNodes(hasTestTag("onboarding_next") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("onboarding_next").performClick()
        waitForStep(title)
    }

    private fun waitForText(text: Int) {
        compose.waitUntil(15_000) {
            compose
                .onAllNodesWithText(compose.activity.getString(text))
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    }

    private fun waitForStep(title: Int) {
        if (title == R.string.journey_welcome_title) {
            compose.waitUntil(15_000) {
                compose
                    .onAllNodes(hasText(compose.activity.getString(R.string.usage_analytics)) and isEnabled())
                    .fetchSemanticsNodes(atLeastOneRootRequired = false)
                    .isNotEmpty()
            }
        }
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText(compose.activity.getString(title)).fetchSemanticsNodes().isNotEmpty() &&
                compose
                    .onAllNodes(
                        hasText(compose.activity.getString(R.string.journey_skip)) and isEnabled(),
                    ).fetchSemanticsNodes()
                    .isNotEmpty()
        }
    }
}
