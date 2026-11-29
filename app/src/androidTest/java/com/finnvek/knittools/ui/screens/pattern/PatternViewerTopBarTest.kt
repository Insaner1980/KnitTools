package com.finnvek.knittools.ui.screens.pattern

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream

class PatternViewerTopBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun backLeavesMarkupBeforeLeavingTheReader() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var exits = 0
        val tool = mutableStateOf(PatternAnnotationTool.BROWSE)
        composeRule.setContent {
            MaterialTheme {
                BackHandler { exits++ }
                val mode = rememberAnnotationModeControls("test-chart.pdf", tool.value) { tool.value = it }
                PatternViewerTopBar(
                    state = topBarState("Chart").copy(canAnnotate = true, annotationMode = mode.active),
                    actions = topBarActions {}.copy(onBack = { exits++ }, onToggleAnnotationMode = mode.toggle),
                )
            }
        }
        val enter = composeRule.onNodeWithText(context.getString(R.string.pattern_mark_up))
        val done = composeRule.onNodeWithText(context.getString(R.string.pattern_mark_up_done))
        val toolbarBack = composeRule.onNodeWithContentDescription(context.getString(R.string.back))

        enter.performClick()
        done.assertIsDisplayed()
        Espresso.pressBack()
        composeRule.onNodeWithText("Chart").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, exits)
            assertEquals(PatternAnnotationTool.BROWSE, tool.value)
        }

        enter.performClick()
        toolbarBack.performClick()
        composeRule.onNodeWithText("Chart").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, exits) }
        Espresso.pressBack()
        composeRule.runOnIdle { assertEquals(1, exits) }
    }

    @Test
    fun longDocumentLabelKeepsBackAndOverflowActionsReachableAtNarrowLargeFont() {
        var documentsOpened = false
        val longLabel = "Main cardigan chart with a deliberately long label"
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp)) {
                        PatternViewerTopBar(
                            state = topBarState(longLabel),
                            actions = topBarActions { documentsOpened = true },
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText(longLabel).assertIsDisplayed().assertIsFocused()
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("More options").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Documents").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(true, documentsOpened) }
        captureScreenshot("viewer-top-bar-long-label")
    }

    private fun topBarState(label: String) =
        TopBarState(
            patternName = label,
            totalPages = 3,
            currentPage = 0,
            currentRow = 1,
            canManageDocuments = true,
            readingLineEnabled = false,
            readingLineFollowCurrentRow = true,
            verticalReadingGuideEnabled = false,
            canManageBookmarks = true,
            hasCurrentRowMarker = false,
            hasPageRowMarkers = false,
        )

    @Test
    fun projectNotesActionDismissesTheMenuAndCanBeOpenedAgain() {
        var opened = 0
        val label =
            InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.pattern_open_project_notes)
        composeRule.setContent {
            MaterialTheme {
                PatternViewerTopBar(
                    state = topBarState("Chart"),
                    actions = topBarActions {}.copy(onOpenProjectNotes = { opened++ }),
                )
            }
        }

        repeat(2) {
            composeRule.onNodeWithContentDescription("More options").performClick()
            composeRule
                .onNodeWithText(label)
                .performScrollTo()
                .assertIsDisplayed()
                .performClick()
            composeRule.onNodeWithText(label).assertDoesNotExist()
        }
        composeRule.runOnIdle { assertEquals(2, opened) }
    }

    @Test
    fun libraryMenuDoesNotOfferProjectNotes() {
        val label =
            InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.pattern_open_project_notes)
        composeRule.setContent {
            MaterialTheme {
                PatternViewerTopBar(
                    state =
                        topBarState("Library chart").copy(
                            currentRow = null,
                            canManageDocuments = false,
                            canManageBookmarks = false,
                        ),
                    actions = topBarActions {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText(label).assertDoesNotExist()
    }

    @Test
    fun readingLineButtonOpensExistingSettingsWithoutChangingThem() {
        var settingsChanges = 0
        var followEnabled = false
        var blocked = false
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val readingLineLabel = context.getString(R.string.pattern_horizontal_reading_line)
        val followLabel = context.getString(R.string.pattern_follow_current_row_on)
        composeRule.setContent {
            MaterialTheme {
                PatternViewerTopBar(
                    state = topBarState("Chart").copy(readingLineFollowCurrentRow = false),
                    actions =
                        topBarActions {}.copy(
                            onReadingLineToggle = { settingsChanges++ },
                            onReadingLineFollowToggle = {
                                settingsChanges++
                                followEnabled = it
                            },
                            onVerticalReadingGuideToggle = { settingsChanges++ },
                        ),
                    onBlockingChanged = { blocked = it },
                )
            }
        }

        composeRule.runOnIdle { assertEquals(false, blocked) }
        composeRule.onNodeWithContentDescription(readingLineLabel).assertIsDisplayed().performClick()
        composeRule.onNodeWithText(followLabel).assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, settingsChanges)
            assertEquals(false, followEnabled)
            assertEquals(true, blocked)
        }
        composeRule.onNodeWithText(followLabel).performClick()
        composeRule.onNodeWithText(followLabel).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1, settingsChanges)
            assertEquals(true, followEnabled)
            assertEquals(false, blocked)
        }
    }

    @Test
    fun libraryKeepsGuideOptionsAndMarkupUsesHistoryActions() {
        val state = mutableStateOf(topBarState("Library chart").copy(currentRow = null))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val readingLine = context.getString(R.string.pattern_horizontal_reading_line)
        val undo = context.getString(R.string.pattern_annotation_undo)
        val redo = context.getString(R.string.pattern_annotation_redo)
        val clear = context.getString(R.string.pattern_annotation_clear_page)
        val clearTitle = context.getString(R.string.pattern_annotation_clear_page_title)
        var undoCount = 0
        var cleared = 0
        composeRule.setContent {
            MaterialTheme {
                PatternViewerTopBar(
                    state = state.value,
                    actions =
                        topBarActions {}.copy(
                            onUndoAnnotation = { undoCount++ },
                            onClearAnnotationPage = { cleared++ },
                        ),
                )
            }
        }

        composeRule.onNodeWithContentDescription(readingLine).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.more_options)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.pattern_page_jump)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.pattern_show_reading_line)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.pattern_page_jump)).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("-1")
        composeRule.onNodeWithText(context.getString(R.string.pattern_page_jump_go)).assertIsNotEnabled()
        composeRule.onNodeWithText(context.getString(R.string.cancel)).performClick()
        composeRule.runOnIdle {
            state.value =
                state.value.copy(
                    canAnnotate = true,
                    annotationMode = true,
                    canUndoAnnotation = true,
                    canClearAnnotationPage = true,
                )
        }
        composeRule.onNodeWithContentDescription(readingLine).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.pattern_mark_up)).assertIsDisplayed()
        composeRule.onNodeWithText("Library chart").assertDoesNotExist()
        composeRule.onNodeWithContentDescription(undo).assertIsDisplayed().performClick()
        composeRule.onNodeWithContentDescription(redo).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(context.getString(R.string.more_options)).performClick()
        composeRule.onNodeWithText(clear).performClick()
        composeRule.onNodeWithText(clearTitle).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, cleared) }
        composeRule.onNodeWithText(clear).performClick()
        composeRule.runOnIdle {
            assertEquals(1, undoCount)
            assertEquals(1, cleared)
            state.value = state.value.copy(annotationMode = false)
        }
        composeRule.onNodeWithText("Library chart").assertIsDisplayed()
    }

    private fun topBarActions(onOpenDocuments: () -> Unit) =
        TopBarActions(
            onBack = {},
            onJumpToPage = {},
            onReadingLineToggle = {},
            onReadingLineFollowToggle = {},
            onReturnToCurrentRow = {},
            onVerticalReadingGuideToggle = {},
            onCenterVerticalReadingGuide = {},
            onOpenDocuments = onOpenDocuments,
            onSaveReadingLineAsCurrentRow = {},
            onClearReadingLineRowMarker = {},
            onClearReadingLinePageMarkers = {},
            onStartRowCalibration = {},
        )

    // CPD-OFF: Kuvakaappauksen testiapuri pidetaan testiluokan yhteydessa.
    private fun captureScreenshot(name: String) {
        composeRule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        val targetContext = instrumentation.targetContext
        val outputDir = File(targetContext.cacheDir, SCREENSHOT_DIRECTORY).apply { mkdirs() }
        val output = File(outputDir, "$name.png")
        FileOutputStream(output).use { stream ->
            assertEquals(true, bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        assertArrayEquals(
            PNG_SIGNATURE,
            output.inputStream().use {
                ByteArray(PNG_SIGNATURE.size).also { bytes ->
                    java.io.DataInputStream(it).readFully(bytes)
                }
            },
        )
    }

    private companion object {
        private const val SCREENSHOT_DIRECTORY = "project-document-screenshots"
        private val PNG_SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    }
    // CPD-ON
}
