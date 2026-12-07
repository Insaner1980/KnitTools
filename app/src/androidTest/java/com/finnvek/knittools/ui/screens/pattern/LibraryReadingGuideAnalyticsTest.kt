package com.finnvek.knittools.ui.screens.pattern

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.SavedPatternEntity
import com.finnvek.knittools.data.storage.writeTestPdf
import com.finnvek.knittools.repository.PatternAnnotationLayerRepository
import com.finnvek.knittools.repository.PatternAnnotationRepository
import com.finnvek.knittools.repository.RoomCounterTestFixture
import com.finnvek.knittools.ui.LocalUsageAnalytics
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class LibraryReadingGuideAnalyticsTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun onlyChangesInGuideVisibilityAreTracked() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val pdf = File.createTempFile("qa-library-guides", ".pdf", context.cacheDir)
        val database = Room.inMemoryDatabaseBuilder(context, KnitToolsDatabase::class.java).build()
        val store = ViewModelStore()
        val fixture = RoomCounterTestFixture(database, context)
        val recorded = mutableListOf<Pair<String, Map<String, String>>>()
        val analytics =
            object : UsageAnalytics {
                override fun track(event: UsageEvent) = track(event, *emptyArray<UsageDetail>())

                override fun track(
                    event: UsageEvent,
                    vararg details: UsageDetail,
                ) {
                    recorded += event.eventName to details.associate { it.property to it.value }
                }
            }

        try {
            writeTestPdf(pdf, 100, 100, color = null)
            runBlocking {
                database.savedPatternDao().insert(
                    SavedPatternEntity(id = 1L, name = "QA PDF", designerName = null, source = "LOCAL_FILE"),
                )
            }
            val model =
                composeRule.runOnUiThread {
                    PatternAnnotationViewModel(
                        SavedStateHandle(mapOf(PatternAnnotationViewModel.SAVED_PATTERN_ID_KEY to 1L)),
                        fixture.counterRepository(),
                        PatternAnnotationLayerRepository(
                            database.patternAnnotationLayerDao(),
                            fixture.transactionRunner,
                        ),
                        PatternAnnotationRepository(database.patternAnnotationDao()),
                        fixture.projectDocumentRepository,
                    ).also { store.put("library-guides", it) }
                }
            composeRule.setContent {
                KnitToolsTheme {
                    CompositionLocalProvider(LocalUsageAnalytics provides analytics) {
                        LibraryPatternViewerScreen(pdf.toUri().toString(), "QA PDF", onBack = {}) { model }
                    }
                }
            }

            val menuDescription = context.getString(R.string.pattern_horizontal_reading_line)
            val menu = hasContentDescription(menuDescription) and hasClickAction()
            composeRule.waitUntil(timeoutMillis = 5_000) {
                composeRule.onAllNodes(menu).fetchSemanticsNodes().isNotEmpty()
            }
            val guideActions =
                listOf(
                    R.string.pattern_show_reading_line,
                    R.string.pattern_hide_reading_line,
                    R.string.pattern_show_vertical_guide,
                    R.string.pattern_center_vertical_guide,
                    R.string.pattern_hide_vertical_guide,
                )
            for (action in guideActions) {
                composeRule.onNode(menu).performClick()
                composeRule.onNodeWithText(context.getString(action)).performClick()
            }
            composeRule.onNode(menu).performClick()
            composeRule.onNodeWithText(context.getString(R.string.pattern_show_vertical_guide)).assertExists()
            composeRule.runOnIdle {
                assertEquals(
                    listOf(
                        "reading aid changed" to mapOf("aid" to "horizontal_guide", "setting" to "enabled"),
                        "reading aid changed" to mapOf("aid" to "horizontal_guide", "setting" to "disabled"),
                        "reading aid changed" to mapOf("aid" to "vertical_guide", "setting" to "enabled"),
                        "reading aid changed" to mapOf("aid" to "vertical_guide", "setting" to "disabled"),
                    ),
                    recorded,
                )
            }
        } finally {
            composeRule.runOnUiThread { store.clear() }
            database.close()
            pdf.delete()
        }
    }
}
