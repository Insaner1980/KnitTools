package com.finnvek.knittools.ui.screens.pattern

import android.content.ClipData
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.RowMarker
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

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
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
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
        composeRule.onNodeWithContentDescription(resources.getString(R.string.back)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(
                resources.getString(R.string.more_options),
            ).assertIsDisplayed()
            .performClick()
        composeRule
            .onNodeWithText(
                resources.getString(R.string.project_documents_title),
            ).assertIsDisplayed()
            .performClick()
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
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            MaterialTheme {
                PatternViewerTopBar(
                    state = topBarState("Chart"),
                    actions = topBarActions {}.copy(onOpenProjectNotes = { opened++ }),
                )
            }
        }

        assertRenderedLocale(resources)
        val label = resources.getString(R.string.pattern_open_project_notes)
        repeat(2) {
            composeRule.onNodeWithContentDescription(resources.getString(R.string.more_options)).performClick()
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
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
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
        assertRenderedLocale(resources)
        val label = resources.getString(R.string.pattern_open_project_notes)
        composeRule.onNodeWithContentDescription(resources.getString(R.string.more_options)).performClick()
        composeRule.onNodeWithText(label).assertDoesNotExist()
        Espresso.pressBack()
        composeRule
            .onNodeWithContentDescription(resources.getString(R.string.pattern_horizontal_reading_line))
            .performClick()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_show_reading_line)).assertIsDisplayed()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_follow_explanation)).assertDoesNotExist()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_calibrate_explanation)).assertDoesNotExist()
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
        composeRule.onNodeWithText(context.getString(R.string.pattern_follow_explanation)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.pattern_row_following_inactive)).assertIsDisplayed()
        composeRule.onNodeWithText(followLabel).assertIsDisplayed().assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                context.getString(R.string.pattern_row_following_inactive),
            ),
        )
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
    fun toolbarReportsVisibleFollowingAndMenuOffersResumeOnlyAfterKnownPause() {
        val state = mutableStateOf(topBarState("Chart").copy(readingLineEnabled = true))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tool = composeRule.onNodeWithContentDescription(context.getString(R.string.pattern_horizontal_reading_line))
        composeRule.setContent {
            MaterialTheme {
                PatternViewerTopBar(state = state.value, actions = topBarActions {})
            }
        }

        tool.assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.StateDescription,
                context.getString(R.string.pattern_row_following_active),
            ),
        )
        composeRule.runOnIdle {
            state.value = state.value.copy(readingLineFollowCurrentRow = false, followingPaused = true)
        }
        tool.performClick()
        composeRule.onNodeWithText(context.getString(R.string.pattern_follow_resume)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.pattern_follow_current_row_on)).assertDoesNotExist()
    }

    @Test
    fun readingMenuWrapsLocalizedCopyAndUsesTheCounterUnit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = mutableStateOf(context.resources)
        val state =
            mutableStateOf(topBarState("Chart").copy(readingLineEnabled = true, readingLineFollowCurrentRow = false))
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides resources.value) {
                KnitToolsTheme(isDarkTheme = false) {
                    PatternViewerTopBar(state = state.value, actions = topBarActions {})
                }
            }
        }

        languages.forEach { language ->
            val locale = Locale.forLanguageTag(language)
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localized = context.createConfigurationContext(config).resources
            composeRule.runOnIdle { resources.value = localized }
            composeRule
                .onNodeWithContentDescription(localized.getString(R.string.pattern_horizontal_reading_line))
                .performClick()
            listOf(
                R.string.pattern_horizontal_reading_line,
                R.string.pattern_row_following_inactive,
                R.string.pattern_follow_explanation,
                R.string.pattern_follow_current_row_on,
                R.string.pattern_calibrate_rows,
                R.string.pattern_calibrate_explanation,
            ).forEach { assertTextFits(localized.getString(it), language) }
            composeRule.runOnIdle { state.value = state.value.copy(countLabelType = MainCounterLabelType.ROUNDS) }
            assertTextFits(localized.getString(R.string.pattern_align_rounds), language)
            composeRule.runOnIdle { state.value = state.value.copy(countLabelType = MainCounterLabelType.REPEATS) }
            assertTextFits(localized.getString(R.string.pattern_align_counts), language)
            composeRule.runOnIdle {
                state.value = state.value.copy(countLabelType = MainCounterLabelType.CUSTOM, countCustomLabel = "Cable")
            }
            assertTextFits(localized.getString(R.string.pattern_align_counts), language)
            composeRule.runOnIdle { state.value = state.value.copy(countLabelType = MainCounterLabelType.ROWS) }
            Espresso.pressBack()
        }
    }

    @Test
    fun calibrationPanelFitsBothStepsForAllLocalizedCounterLabels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resources = mutableStateOf(context.resources)
        val state = mutableStateOf(RowCalibrationState(documentId = 1, numberField = TextFieldState("10")))
        val slot = mutableStateOf(MainCounterCountSlot(2, MainCounterLabelType.ROWS))
        val showPositionError = mutableStateOf(false)
        val customLabel = "Cable and lace section counter"
        val countSlot = mutableStateOf(MainCounterCountSlot(2, MainCounterLabelType.CUSTOM, customLabel))
        val samePosition = mutableStateOf(true)
        val captureLabels = InstrumentationRegistry.getArguments().getString("calibrationLabelEvidence") == "true"
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides resources.value) {
                KnitToolsTheme(isDarkTheme = false) {
                    RowCalibrationPanel(state.value, slot.value, {}, {}, {}, {}, showPositionError.value)
                }
            }
        }

        val labels =
            mapOf(
                MainCounterLabelType.ROWS to
                    (R.string.pattern_calibration_first_row to R.string.pattern_calibration_last_row),
                MainCounterLabelType.ROUNDS to
                    (R.string.pattern_calibration_first_round to R.string.pattern_calibration_last_round),
                MainCounterLabelType.REPEATS to
                    (R.string.pattern_calibration_first_repeat to R.string.pattern_calibration_last_repeat),
                MainCounterLabelType.CUSTOM to
                    (R.string.pattern_calibration_first_custom to R.string.pattern_calibration_last_custom),
            )
        val instructions =
            mapOf(
                MainCounterLabelType.ROWS to
                    (R.string.pattern_calibration_step_first to R.string.pattern_calibration_step_last),
                MainCounterLabelType.ROUNDS to
                    (R.string.pattern_calibration_step_first_round to R.string.pattern_calibration_step_last_round),
            )
        val genericSteps =
            R.string.pattern_calibration_step_first_position to R.string.pattern_calibration_step_last_position
        languages.forEach { language ->
            val locale = Locale.forLanguageTag(language)
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localized = context.createConfigurationContext(config).resources
            labels.forEach { (type, pair) ->
                val steps = instructions[type] ?: genericSteps
                val labelName = customLabel.takeIf { type == MainCounterLabelType.CUSTOM }
                composeRule.runOnIdle {
                    resources.value = localized
                    slot.value = MainCounterCountSlot(2, type, labelName)
                    state.value = state.value.copy(firstMarker = null)
                    showPositionError.value = false
                }
                assertTextFits(localized.getString(steps.first), language)
                assertTextFits(localized.getString(pair.first, customLabel), language)
                composeRule.onNodeWithText(localized.getString(R.string.pattern_calibration_next)).assertIsDisplayed()
                composeRule.runOnIdle { state.value = state.value.copy(firstMarker = RowMarker(10, 0, 0.5f)) }
                assertTextFits(localized.getString(steps.second), language)
                assertTextFits(localized.getString(pair.second, customLabel), language)
                composeRule.onNodeWithText(localized.getString(R.string.save)).assertIsDisplayed()
                val captureType = type == MainCounterLabelType.REPEATS || type == MainCounterLabelType.CUSTOM
                if (captureLabels && language == "fi" && captureType) {
                    captureScreenshot("calibration-${type.persistedValue.lowercase(Locale.ROOT)}")
                }
                composeRule.runOnIdle { showPositionError.value = true }
                val error =
                    when (type) {
                        MainCounterLabelType.ROWS -> R.string.pattern_calibration_same_row_position
                        MainCounterLabelType.ROUNDS -> R.string.pattern_calibration_same_round_position
                        else -> R.string.pattern_calibration_same_position
                    }
                assertTextFits(localized.getString(error), language)
            }
        }
    }

    @Test
    fun landscapeCalibrationFitsInstructionsAndLongCustomLabelsInEveryLanguage() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val resources = mutableStateOf(context.resources)
        val state = mutableStateOf(RowCalibrationState(documentId = 1, numberField = TextFieldState("20")))
        val customLabel = "Cable and lace section counter"
        val countSlot = mutableStateOf(MainCounterCountSlot(2, MainCounterLabelType.CUSTOM, customLabel))
        val samePosition = mutableStateOf(true)
        val captureLabels = InstrumentationRegistry.getArguments().getString("calibrationLabelEvidence") == "true"
        val actions = RowCalibrationActions({}, {}, {})
        composeRule.setContent {
            CompositionLocalProvider(LocalResources provides resources.value) {
                KnitToolsTheme(isDarkTheme = false) {
                    LandscapeRowCalibrationBar(
                        state = state.value,
                        countSlot = countSlot.value,
                        samePosition = samePosition.value,
                        actions = actions,
                        requestInputFocus = false,
                        onInputFocusRequested = {},
                        onEnterNumber = {},
                    )
                }
            }
        }
        languages.forEach { language ->
            val locale = Locale.forLanguageTag(language)
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localized = context.createConfigurationContext(config).resources
            val enterNumber = localized.getString(R.string.pattern_calibration_enter_number)
            val editNumber = localized.getString(R.string.pattern_calibration_edit_number)
            val next = localized.getString(R.string.pattern_calibration_next)
            val save = localized.getString(R.string.save)
            composeRule.runOnIdle {
                resources.value = localized
                countSlot.value = MainCounterCountSlot(2, MainCounterLabelType.CUSTOM, customLabel)
                state.value = state.value.copy(firstMarker = null, enteringNumber = false, showPositionError = false)
                samePosition.value = true
            }
            assertTextFits(localized.getString(R.string.pattern_calibration_position_point), language)
            assertTextFits(localized.getString(R.string.pattern_calibration_counter_unchanged), language)
            assertTextFits(enterNumber, language)
            assertCalibrationActionTouchBounds(enterNumber)
            composeRule.runOnIdle { state.value = state.value.copy(enteringNumber = true) }
            assertTextFits(localized.getString(R.string.pattern_calibration_first_custom, customLabel), language)
            assertTextFits(next, language)
            assertCalibrationActionTouchBounds(next)
            composeRule.runOnIdle {
                state.value = state.value.copy(firstMarker = RowMarker(10, 0, 0.5f), enteringNumber = false)
            }
            assertTextFits(localized.getString(R.string.pattern_calibration_position_other_point), language)
            assertCalibrationActionTouchBounds(enterNumber)
            composeRule.runOnIdle { state.value = state.value.copy(enteringNumber = true) }
            assertTextFits(localized.getString(R.string.pattern_calibration_last_custom, customLabel), language)
            assertTextFits(save, language)
            assertCalibrationActionTouchBounds(save)
            if (captureLabels && language == "fi") captureScreenshot("landscape-calibration-custom")
            composeRule.runOnIdle {
                state.value = state.value.copy(enteringNumber = false, showPositionError = true)
            }
            assertTextFits(localized.getString(R.string.pattern_calibration_same_position), language)
            assertTextFits(
                localized.getString(R.string.pattern_calibration_retained_custom, customLabel, "20"),
                language,
            )
            assertTextFits(editNumber, language)
            assertCalibrationActionTouchBounds(editNumber)
            composeRule.onNodeWithText(save).assertIsNotEnabled()
            composeRule.runOnIdle { samePosition.value = false }
            composeRule.onNodeWithText(save).assertIsEnabled()
            mapOf(
                MainCounterLabelType.ROWS to R.string.pattern_calibration_retained_row,
                MainCounterLabelType.ROUNDS to R.string.pattern_calibration_retained_round,
                MainCounterLabelType.REPEATS to R.string.pattern_calibration_retained_repeat,
            ).forEach { (type, resource) ->
                composeRule.runOnIdle { countSlot.value = MainCounterCountSlot(2, type) }
                assertTextFits(localized.getString(resource, "20"), language)
            }
        }
    }

    @Test
    fun landscapeCalibrationValidatesPastedNumbersWithoutChangingTheDraft() {
        val state = RowCalibrationState(documentId = 1, numberField = TextFieldState("72"), enteringNumber = true)
        val countSlot = MainCounterCountSlot(72, MainCounterLabelType.ROWS)
        lateinit var resources: Resources
        var clip: ClipEntry? = null
        val clipboard =
            object : Clipboard {
                override suspend fun getClipEntry(): ClipEntry? = clip

                override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                    clip = clipEntry
                }
            }
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                KnitToolsTheme(isDarkTheme = false) {
                    LandscapeRowCalibrationBar(
                        state,
                        countSlot,
                        false,
                        RowCalibrationActions({}, {}, {}),
                        false,
                        {},
                        {},
                    )
                }
            }
        }
        val field = composeRule.onNode(hasSetTextAction()).performClick()
        val next = composeRule.onNodeWithText(resources.getString(R.string.pattern_calibration_next))
        field.performTextReplacement("")
        next.assertIsNotEnabled()

        fun paste(text: String) {
            field.performTextInputSelection(TextRange(0, state.rowInput.length))
            composeRule.runOnIdle { clip = ClipEntry(ClipData.newPlainText("Calibration fixture", text)) }
            field.performSemanticsAction(SemanticsActions.PasteText)
            composeRule.runOnIdle { assertEquals(text, state.rowInput) }
        }

        paste("2147483648")
        next.assertIsNotEnabled()
        paste("20a")
        next.assertIsNotEnabled()
        paste("2147483647")
        next.assertIsEnabled()
        paste("0")
        next.assertIsEnabled()
    }

    private fun assertCalibrationActionTouchBounds(label: String) {
        val bounds =
            composeRule
                .onNodeWithText(label)
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .touchBoundsInRoot
        val minPixels = with(composeRule.density) { 48.dp.roundToPx() }
        assertTrue("$label touch bounds: $bounds", bounds.width >= minPixels && bounds.height >= minPixels)
    }

    private fun assertTextFits(
        text: String,
        language: String,
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        val label = composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val node = label.fetchSemanticsNode()
        assertTrue(
            "Clipped label in $language",
            node.boundsInRoot.height >= node.size.height - 1 &&
                node.boundsInRoot.width >= node.size.width - 1,
        )
        assertTrue("No text layout for $language: $text", layouts.isNotEmpty())
        layouts.forEach { layout ->
            val details = "$language: $text, size=${layout.size}"
            assertFalse("Text clipped vertically in $details", layout.didOverflowHeight)
            assertEquals(details, text.length, layout.getLineEnd(layout.lineCount - 1))
            for (line in 0 until layout.lineCount) {
                assertFalse("Text ellipsized in $details", layout.isLineEllipsized(line))
                assertTrue("Text extends past the left edge in $details", layout.getLineLeft(line) >= -1f)
                assertTrue(
                    "Text extends past the right edge in $details",
                    layout.getLineRight(line) <= layout.size.width + 1f,
                )
            }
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
        private val languages =
            listOf("en", "fi", "da", "de", "es", "fr", "it", "ja", "ko", "nb", "nl", "pt", "pt-BR", "sv")
        private const val SCREENSHOT_DIRECTORY = "project-document-screenshots"
        private val PNG_SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
    }
    // CPD-ON
}
