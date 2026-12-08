package com.finnvek.knittools.ui.screens.onboarding

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.ui.TestContentSplashRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class PrivacyUpgradeRuntimeTest {
    @get:Rule(order = 0)
    val splash = TestContentSplashRule()

    @get:Rule(order = 1)
    val rule = createEmptyComposeRule()

    @Test fun returningProjectOpensPrivacyOnceAndKeepsUsageChoice() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("privacyUpgradeProbe") == "true")
        val app = ApplicationProvider.getApplicationContext<App>()
        check(app.packageName == "com.finnvek.knittools.activepolicytest")
        val preferences = app.preferencesManager.get()
        runBlocking {
            check(preferences.showPrivacyUpdate.first())
            check(preferences.setUsageAnalyticsEnabled(true))
            app.database
                .get()
                .counterProjectDao()
                .insert(CounterProjectEntity(name = "Privacy fixture", count = 1))
        }
        val notice = app.getString(R.string.projects_privacy_update)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
            val grid = rule.onNode(hasScrollToIndexAction())
            rule.waitUntil(conditionDescription = "Privacy notice in Projects", timeoutMillis = 15_000) {
                try {
                    grid.performScrollToNode(hasText(notice))
                    true
                } catch (_: AssertionError) {
                    false
                }
            }
            val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
            val settingsAction = rule.onNode(hasText(app.getString(R.string.settings)) and button)
            settingsAction.performScrollTo()
            val listBounds = rule.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot
            val createButton = rule.onNodeWithContentDescription(app.getString(R.string.new_project))
            val createBounds = createButton.fetchSemanticsNode().boundsInRoot
            assertTrue("The project list overlaps New Project", !listBounds.overlaps(createBounds))
            settingsAction.performClick()
            rule.waitUntil(15_000) {
                rule.onAllNodesWithText(app.getString(R.string.crash_reports)).fetchSemanticsNodes().isNotEmpty()
            }
            val crash = rule.onNodeWithText(app.getString(R.string.crash_reports))
            crash.performScrollTo().assertIsOff()
            runBlocking {
                val choices = withTimeout(5_000) { preferences.privacyChoices.first { it?.updateDismissed == true } }
                assertEquals(true, choices?.usage)
                assertEquals(null, choices?.crash)
            }
            crash.performClick()
            runBlocking {
                val granted = withTimeout(5_000) { preferences.privacyChoices.first { it?.crash == true } }
                assertEquals(true, granted?.usage)
            }
            crash.assertIsOn().performClick()
            runBlocking {
                val withdrawn = withTimeout(5_000) { preferences.privacyChoices.first { it?.crash == false } }
                assertEquals(true, withdrawn?.usage)
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(15_000) { rule.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
            val grid = rule.onNode(hasScrollToIndexAction())
            rule.onNodeWithText("Privacy fixture").assertExists()
            val foundNotice =
                try {
                    grid.performScrollToNode(hasText(notice))
                    true
                } catch (_: AssertionError) {
                    false
                }
            assertTrue("The privacy notice should stay absent across the project grid", !foundNotice)
            rule.onNodeWithText(notice).assertDoesNotExist()
            assertTrue(rule.onAllNodesWithTag("onboarding").fetchSemanticsNodes().isEmpty())
        }
    }
}
