package com.finnvek.knittools.ui.screens.counter

import android.content.Intent
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.ProjectCounterEntity
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.ui.TestContentSplashRule
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.localizedTestContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SockCountersRuntimeTest {
    @get:Rule(order = 0)
    val splash = TestContentSplashRule()

    @get:Rule(order = 1)
    val rule = createEmptyComposeRule()

    private val app: App = ApplicationProvider.getApplicationContext()
    private val db get() = app.database.get()
    private val name = "My Wool Socks"

    @Test
    fun twoSocksFromEmptyListToReopen() {
        check(app.packageName == "com.finnvek.knittools.activepolicytest" && ProPolicyTestControl.isActive)
        val theme = InstrumentationRegistry.getArguments().getString("sockTheme") ?: "LIGHT"
        val preferences = app.preferencesManager.get()
        val before = runBlocking { preferences.preferences.first() }
        ProPolicyTestControl.setPurchased(true)
        try {
            val id =
                runBlocking(Dispatchers.IO) {
                    db.clearAllTables()
                    app.onboardingStateRepository.get().dismissWelcome()
                    preferences.dismissPrivacyUpdate()
                    preferences.setAppLanguage(AppLanguage.ENGLISH)
                    preferences.setThemeMode(ThemeMode.valueOf(theme))
                    db.counterProjectDao().insert(
                        CounterProjectEntity(
                            name = name,
                            count = 42,
                            targetRows = 120,
                            mainCounterLabelType = "ROUNDS",
                        ),
                    )
                }

            fun extra() =
                runBlocking {
                    db
                        .projectCounterDao()
                        .getCountersForProject(id)
                        .first()
                        .singleOrNull()
                }

            fun main() = runBlocking { requireNotNull(db.counterProjectDao().getProject(id)) }
            launch().use { scenario ->
                openCounter()
                openList()
                await(hasText("Main counter", substring = true)).assertIsDisplayed()
                await(hasText("Main counter", substring = true)).performClick()
                await(hasText("Edit main counter")).assertIsDisplayed()
                field(0, "Sock 1")
                field(2, "100000")
                await(hasText("Save")).assertIsNotEnabled()
                field(2, "99999")
                await(hasText("Save")).assertIsEnabled()
                field(2, "120")
                Espresso.closeSoftKeyboard()
                scenario.recreate()
                await(hasText("Edit main counter")).assertIsDisplayed()
                await(hasText("Sock 1") and hasSetTextAction()).assertExists()
                rule.waitForIdle()
                captureClosedTestingEvidence("edit-$theme")
                await(hasText("Save")).performClick()
                rule.waitUntil(10_000) { main().mainCounterName == "Sock 1" }
                await(hasText("Add counter")).performClick()
                await(hasText("Starting value")).performScrollTo()
                field(0, "Sock 2")
                field(1, "36")
                field(2, "0")
                await(hasText("Save")).assertIsNotEnabled()
                field(2, "120")
                await(hasText("Save")).assertIsEnabled()
                Espresso.closeSoftKeyboard()
                await(hasText("Add counter")).performScrollTo()
                rule.waitForIdle()
                captureClosedTestingEvidence("add-$theme")
                await(hasText("Save")).performClick()
                rule.waitUntil(10_000) { extra()?.count == 36 }
                await(hasText("78 rounds left")).assertIsDisplayed()
                rule.onNodeWithTag("main-counter-value", useUnmergedTree = true).assertIsDisplayed()
                if (app.resources.configuration.fontScale > 1.2f) {
                    captureClosedTestingEvidence("large-main-$theme")
                    await(hasScrollToIndexAction()).performScrollToKey(requireNotNull(extra()).id)
                }
                await(hasText("84 rounds left")).assertIsDisplayed()
                val increase = hasContentDescription("Increase Sock 2")
                await(increase).assertIsDisplayed()
                captureClosedTestingEvidence("socks-$theme")
                openList()
                await(hasText("Independent", substring = true)).assertIsDisplayed()
                captureClosedTestingEvidence("manage-$theme")
                await(hasText("Independent", substring = true)).performClick()
                await(hasText("Edit counter")).assertIsDisplayed()
                field(2, "")
                Espresso.closeSoftKeyboard()
                scenario.recreate()
                await(hasText("Edit counter")).assertIsDisplayed()
                await(hasText("Save")).performClick()
                rule.waitUntil(10_000) { extra()?.target == null }
                await(hasText("Independent", substring = true)).performClick()
                await(hasText("Edit counter")).assertIsDisplayed()
                field(2, "120")
                await(hasText("Save")).performClick()
                rule.waitUntil(10_000) { extra()?.target == 120 }
                Espresso.pressBack()
                await(increase).performClick()
                rule.waitUntil(10_000) { extra()?.count == 37 }
                assertEquals(42, main().count)
            }
            launch().use {
                openCounter()
                await(hasText("78 rounds left")).assertIsDisplayed()
                if (app.resources.configuration.fontScale > 1.2f) {
                    await(hasScrollToIndexAction()).performScrollToKey(requireNotNull(extra()).id)
                }
                await(hasText("83 rounds left")).assertIsDisplayed()
                assertEquals("Sock 1", main().mainCounterName)
                assertEquals("ROUNDS", extra()?.unitType)
                assertEquals(false, extra()?.linkedToMainCounter)
                assertEquals(1, extra()?.stepSize)
            }
        } finally {
            ProPolicyTestControl.reset()
            runBlocking(Dispatchers.IO) {
                preferences.setAppLanguage(before.appLanguage)
                preferences.setThemeMode(before.themeMode)
            }
        }
    }

    @Test
    fun twoAndSeveralExtraCountersStayInOrderAndKeepTheirOwnValues() {
        check(app.packageName == "com.finnvek.knittools.activepolicytest" && ProPolicyTestControl.isActive)
        val preferences = app.preferencesManager.get()
        val before = runBlocking { preferences.preferences.first() }
        ProPolicyTestControl.setPurchased(true)
        try {
            val id =
                runBlocking(Dispatchers.IO) {
                    db.clearAllTables()
                    app.onboardingStateRepository.get().dismissWelcome()
                    preferences.dismissPrivacyUpdate()
                    preferences.setAppLanguage(AppLanguage.ENGLISH)
                    db.counterProjectDao().insert(CounterProjectEntity(name = name, count = 42))
                }

            fun add(index: Int) =
                runBlocking {
                    db.projectCounterDao().insert(
                        ProjectCounterEntity(
                            projectId = id,
                            name = "Section $index",
                            count = index,
                            sortOrder = index,
                            linkedToMainCounter = index == 2,
                        ),
                    )
                }
            add(1)
            val linked = add(2)
            launch().use {
                openCounter()
                val list = await(hasScrollToIndexAction())
                list.performScrollToKey(linked)
                await(hasText("Section 2")).assertIsDisplayed()
                await(hasText("Linked")).assertIsDisplayed()
                openList()
                await(hasText("Section 1") and hasText("Count up, Independent")).assertIsDisplayed()
                await(hasText("Section 2") and hasText("Count up, Linked")).assertIsDisplayed()
                Espresso.pressBack()
                add(3)
                add(4)
                val last = add(5)
                rule.waitUntil(10_000) {
                    runCatching { list.performScrollToKey(last) }.isSuccess
                }
                await(hasContentDescription("Increase Section 5")).performClick()
                rule.waitUntil(10_000) { runBlocking { db.projectCounterDao().getCounter(last)?.count } == 6 }
                await(hasContentDescription("Section 5 actions")).performClick()
                await(hasText("Delete")).performClick()
                await(hasText("Delete counter?")).assertIsDisplayed()
                await(hasText("Delete")).performClick()
                rule.waitUntil(10_000) { runBlocking { db.projectCounterDao().getCounter(last) == null } }
                assertEquals(2, runBlocking { db.projectCounterDao().getCounter(linked)?.count })
                assertEquals(42, runBlocking { db.counterProjectDao().getProject(id)?.count })
            }
        } finally {
            ProPolicyTestControl.reset()
            runBlocking(Dispatchers.IO) { preferences.setAppLanguage(before.appLanguage) }
        }
    }

    private fun launch() = ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java))

    private fun openCounter() {
        val label = app.localizedTestContext("en").getString(R.string.project_continue_content_description, name)
        await(hasContentDescription(label)).performClick()
        await(hasContentDescription("Project actions"))
    }

    private fun openList() {
        await(hasContentDescription("Project actions")).performClick()
        await(hasText("Counters")).performScrollTo().performClick()
    }

    private fun field(
        index: Int,
        text: String,
    ) {
        rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement(text)
    }

    private fun await(matcher: SemanticsMatcher) =
        rule.onNode(matcher).also {
            rule.waitUntil(20_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().size == 1 }
        }
}
