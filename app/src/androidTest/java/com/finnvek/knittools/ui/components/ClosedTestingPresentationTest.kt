package com.finnvek.knittools.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.SavedPatternSource
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.screens.counter.PhotoGalleryActions
import com.finnvek.knittools.ui.screens.counter.PhotoGalleryScreen
import com.finnvek.knittools.ui.screens.library.AllPhotosActions
import com.finnvek.knittools.ui.screens.library.AllPhotosScreen
import com.finnvek.knittools.ui.screens.library.AllPhotosState
import com.finnvek.knittools.ui.screens.pattern.PatternPickerActions
import com.finnvek.knittools.ui.screens.pattern.PatternPickerMode
import com.finnvek.knittools.ui.screens.pattern.PatternPickerSheetContent
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Date

class ClosedTestingPresentationTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun signedCounterDeltasUseProjectUnitsAndPluralQuantities() {
        val resources = context.localizedTestContext("en").resources
        for ((type, singular, plural) in listOf(
            Triple(MainCounterLabelType.ROWS, "row", "rows"),
            Triple(MainCounterLabelType.ROUNDS, "round", "rounds"),
            Triple(MainCounterLabelType.REPEATS, "repeat", "repeats"),
        )) {
            val label = MainCounterLabelSlot(type)
            assertEquals("+1 $singular", resources.mainCounterDeltaText(label, 1))
            assertEquals("-1 $singular", resources.mainCounterDeltaText(label, -1))
            assertEquals("+2 $plural", resources.mainCounterDeltaText(label, 2))
            assertEquals("+0 $plural", resources.mainCounterDeltaText(label, 0))
            assertEquals("+3000000001 $plural", resources.mainCounterDeltaText(label, 3_000_000_001))
        }
        val custom = MainCounterLabelSlot(MainCounterLabelType.CUSTOM, "motifs")
        assertEquals("+5 motifs", resources.mainCounterDeltaText(custom, 5))
    }

    @Test
    fun galleriesAndViewerUseSavedCaptionReadingOrDate() {
        var library by mutableStateOf(false)
        var project by mutableStateOf(
            CounterProject(id = 7L, name = "Moss cowl", mainCounterLabelType = MainCounterLabelType.ROUNDS),
        )
        var photo by mutableStateOf(
            ProgressPhoto(id = 1, projectId = 7, photoUri = "", rowNumber = 0, note = "Choosing the yarn"),
        )
        var gridDate = ""
        var viewerDate = ""
        compose.setContent {
            KnitToolsTheme {
                gridDate = rememberLocaleDateFormat("MMMd").format(Date(photo.createdAt))
                viewerDate = rememberLocaleDateFormat("yMMMd", includeTime = true).format(Date(photo.createdAt))
                if (library) {
                    AllPhotosScreen(
                        AllPhotosState(listOf(photo), listOf(project), false, emptySet()),
                        AllPhotosActions({}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
                    )
                } else {
                    PhotoGalleryScreen(
                        photos = listOf(photo),
                        projectId = project.id,
                        projectName = project.name,
                        canCreatePhoto = true,
                        proState = ProState(),
                        proAccessReady = true,
                        onBack = {},
                        onSeePro = {},
                        actions = PhotoGalleryActions({ false }, {}, { _, _, _ -> }, {}, { _, _ -> false }, {}),
                    )
                }
            }
        }
        for (inLibrary in listOf(false, true)) {
            compose.runOnIdle { library = inLibrary }
            for ((note, count) in listOf("Choosing the yarn" to 0, " " to 5, null to 0)) {
                compose.runOnIdle { photo = photo.copy(note = note, rowNumber = count) }
                compose.waitForIdle()
                val caption =
                    note?.takeIf { it.isNotBlank() }
                        ?: context.getString(R.string.photo_count_label_format, count.toString()).takeIf { count != 0 }
                compose.onAllNodesWithText(gridDate).assertCountEquals(1)
                compose.onNodeWithText(caption ?: gridDate).performClick()
                compose.onNode(hasText(caption ?: viewerDate) and hasAnyAncestor(isDialog())).assertIsDisplayed()
                compose.onAllNodes(hasText(viewerDate) and hasAnyAncestor(isDialog())).assertCountEquals(1)
                compose.onNodeWithText(context.getString(R.string.photo_count_label_format, "0")).assertDoesNotExist()
                compose.onNodeWithContentDescription(context.getString(R.string.cancel)).performClick()
            }
        }
        compose.runOnIdle {
            library = false
            project = CounterProject(id = 9, name = "Harbor socks")
            photo = photo.copy(projectId = project.id)
        }
        compose.onNodeWithText("Harbor socks").assertIsDisplayed()
        compose.onNodeWithText("Moss cowl").assertDoesNotExist()
    }

    @Test
    fun yarnSummaryIncludesOnlyPresentFieldsAndRequestedLot() {
        val resources = context.resources
        val card = YarnCard(colorName = "Forest Moss", colorNumber = "318", dyeLot = "D24-07")
        val number = resources.getString(R.string.yarn_color_number_short, "318")
        val lot = resources.getString(R.string.yarn_dye_lot_short, "D24-07")
        assertEquals("Forest Moss", yarnColorSummary(card.copy(colorNumber = ""), resources))
        assertEquals(number, yarnColorSummary(card.copy(colorName = ""), resources))
        assertEquals("Forest Moss $number", yarnColorSummary(card, resources))
        assertEquals(lot, yarnColorSummary(card.copy(colorName = "", colorNumber = ""), resources, true))
        assertEquals("Forest Moss $number, $lot", yarnColorSummary(card, resources, true))
        assertEquals(null, yarnColorSummary(YarnCard(colorName = " "), resources, true))
        assertEquals(
            "Forest nro 044, Erä 068421",
            yarnColorSummary(
                card.copy(colorName = "Forest", colorNumber = "044", dyeLot = "068421"),
                context.localizedTestContext("fi").resources,
                includeDyeLot = true,
            ),
        )
    }

    @Test
    fun projectPickerDistinguishesLotsAndReturnsTheTappedCard() {
        val first =
            YarnCard(id = 31L, yarnName = "Willow DK", colorName = "Forest", colorNumber = "044", dyeLot = "068421")
        val second = first.copy(id = 32L, dyeLot = "068537")
        val selectedIds = mutableListOf<Long>()
        val number = context.getString(R.string.yarn_color_number_short, "044")
        val firstLot = context.getString(R.string.yarn_dye_lot_short, "068421")
        val secondLot = context.getString(R.string.yarn_dye_lot_short, "068537")
        compose.setContent {
            KnitToolsTheme {
                YarnCardPickerSheet(
                    savedYarnCards = listOf(first, second),
                    onSelect = { selectedIds += it.id },
                    onDismiss = {},
                    includeDyeLot = true,
                )
            }
        }

        compose.onNodeWithText("Forest $number, $firstLot").assertIsDisplayed()
        compose.onNodeWithText("Forest $number, $secondLot").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf(32L), selectedIds) }
    }

    @Test
    fun projectPickerWrapsALongLotAndKeepsTheRowSelectable() {
        val longLot = "D24X08".repeat(12)
        val card =
            YarnCard(id = 31L, yarnName = "Willow DK", colorName = "Forest", colorNumber = "044", dyeLot = longLot)
        var selectedId: Long? = null
        val summary = requireNotNull(yarnColorSummary(card, context.resources, includeDyeLot = true))
        compose.setContent {
            KnitToolsTheme {
                YarnCardPickerSheet(
                    savedYarnCards = listOf(card),
                    onSelect = { selectedId = it.id },
                    onDismiss = {},
                    includeDyeLot = true,
                )
            }
        }

        val layout = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(summary, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
        assertTrue(layout.single().lineCount > 1)
        compose.onNodeWithText(summary).performClick()
        compose.runOnIdle { assertEquals(31L, selectedId) }
    }

    @Test
    fun yarnPickerOmitsLotByDefault() {
        val card =
            YarnCard(id = 31L, yarnName = "Willow DK", colorName = "Forest", colorNumber = "044", dyeLot = "068421")
        val number = context.getString(R.string.yarn_color_number_short, "044")
        compose.setContent {
            KnitToolsTheme {
                YarnCardPickerSheet(savedYarnCards = listOf(card), onSelect = {}, onDismiss = {})
            }
        }

        compose.onNodeWithText("Forest $number").assertIsDisplayed()
        compose.onNodeWithText("068421", substring = true).assertDoesNotExist()
    }

    @Test
    fun patternPickerSeparatesSavedPatternsAndTheActionsForEachMode() {
        val saved = SavedPattern(id = 1, name = "Cowl", designerName = null, source = SavedPatternSource.LocalFile)
        var patterns by mutableStateOf(listOf(saved))
        var mode by mutableStateOf(PatternPickerMode.INITIAL_PROJECT_PATTERN)
        compose.setContent {
            KnitToolsTheme {
                PatternPickerSheetContent(
                    patterns,
                    ProState(),
                    true,
                    1,
                    mode,
                    PatternPickerActions({}, {}, {}, {}, {}, {}, {}, {}, {}),
                    {},
                )
            }
        }
        val locale = context.resources.configuration.locales[0]
        val newLabel = context.getString(R.string.pattern_picker_add_new).uppercase(locale)
        val savedLabel = context.getString(R.string.pattern_picker_saved_patterns).uppercase(locale)
        for (pickerMode in PatternPickerMode.entries) {
            compose.runOnIdle {
                mode = pickerMode
                patterns = listOf(saved)
            }
            val savedTop =
                compose
                    .onNodeWithText(savedLabel)
                    .fetchSemanticsNode()
                    .boundsInRoot.top
            val rowTop =
                compose
                    .onNodeWithText(saved.name)
                    .fetchSemanticsNode()
                    .boundsInRoot.top
            val actionsTop =
                compose
                    .onNodeWithText(newLabel)
                    .fetchSemanticsNode()
                    .boundsInRoot.top
            org.junit.Assert.assertTrue(savedTop < rowTop && rowTop < actionsTop)
            val web = compose.onNodeWithText(context.getString(R.string.web_pattern_add))
            if (mode == PatternPickerMode.INITIAL_PROJECT_PATTERN) web.assertExists() else web.assertDoesNotExist()
            compose.runOnIdle { patterns = emptyList() }
            compose.onNodeWithText(newLabel).assertDoesNotExist()
            compose.onNodeWithText(savedLabel).assertDoesNotExist()
            compose.onNodeWithText(context.getString(R.string.pattern_picker_import_pdf)).assertExists()
        }
    }
}
