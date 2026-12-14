package com.finnvek.knittools.ui.screens.counter

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.ProjectYarnNote
import com.finnvek.knittools.domain.model.ProjectYarnUsage
import com.finnvek.knittools.domain.model.ProjectYarnUsageItem
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageSource
import com.finnvek.knittools.domain.model.YarnUsageSourceStatus
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.repository.ProjectYarnNoteEditResult
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
class ProjectYarnCardPresentationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val arguments = InstrumentationRegistry.getArguments()
    private val context by lazy { rule.activity.localizedTestContext(arguments.getString("yarnLocale", "fi")) }
    private val dark = arguments.getString("yarnDark", "false").toBoolean()
    private val note =
        ProjectYarnNote(
            id = 4,
            projectId = 1,
            name = NOTE_NAME,
            description = "Natural cream for cuffs and button band",
            quantity = 2,
            notes =
                "Keep one skein unopened until the cuffs, neckline and button band are finished. " +
                    "The remaining yarn is reserved for mending and any later adjustments.",
        )
    private val linkedSource = YarnUsageSource(yarnCardId = 2L)
    private val noteSource = YarnUsageSource(projectYarnNoteId = note.id)
    private val contrastSource = YarnUsageSource(yarnCardId = 3L)
    private val trackedNote = note.copy(id = 5, name = "Sunday Mohair")
    private val trackedNoteSource = YarnUsageSource(projectYarnNoteId = trackedNote.id)

    @Test
    fun captureUnsavedCard() {
        mount()
        cardAction(text(R.string.yarn_usage_track_named, NOTE_NAME)).performScrollTo().assertIsDisplayed()
        capture("unsaved")
    }

    @Test
    fun captureSavedCardAndTrackedYarn() {
        mount(saved = true)
        rule
            .onNodeWithText(text(R.string.saved_to_my_yarn).uppercase(context.resources.configuration.locales[0]))
            .performScrollTo()
            .assertIsDisplayed()
        capture("stored")
    }

    @Test
    fun yarnCardsHaveReadableTextAndKeepTheFullNoteInTheEditor() {
        mount()
        val name = textLayout(NOTE_NAME)
        assertEquals(18.sp, name.layoutInput.style.fontSize)
        assertEquals(16.sp, textLayout(LINKED_COLOR).layoutInput.style.fontSize)
        assertEquals(16.sp, textLayout(note.description).layoutInput.style.fontSize)
        val quantity = context.getString(R.string.project_yarn_quantity_format, 2)
        assertEquals(16.sp, textLayout(quantity).layoutInput.style.fontSize)
        assertEquals(16.sp, textLayout(text(R.string.yarn_usage_used_format, "50 m")).layoutInput.style.fontSize)
        assertEquals(16.sp, textLayout(text(R.string.yarn_usage_remaining_format, "150 m")).layoutInput.style.fontSize)
        val explanation = textLayout(text(R.string.save_to_my_yarn_explanation))
        assertEquals(16.sp, explanation.layoutInput.style.fontSize)
        assertFalse(explanation.didOverflowHeight)
        val preview = textLayout(note.notes)
        assertEquals(16.sp, preview.layoutInput.style.fontSize)
        assertTrue(preview.lineCount <= 2)

        rule.onNodeWithTag("project-yarn-actions-${note.id}").performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.project_overview_edit)).performClick()
        val editor = rule.onNodeWithTag("project-yarn-notes").performScrollTo().assertIsDisplayed()
        assertEquals(note.notes, editor.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    @Test
    fun trackAndSaveActionsShareTheSameStartAndLabelInset() {
        mount()
        val linkedTrack = cardAction(text(R.string.yarn_usage_track_named, LINKED_NAME))
        val noteTrack = cardAction(text(R.string.yarn_usage_track_named, NOTE_NAME))
        val save = rule.onNodeWithText(text(R.string.save_to_my_yarn))
        noteTrack.performScrollTo()
        val actions = listOf(linkedTrack, save, noteTrack)
        val starts = actions.map { startX(it.assertIsDisplayed()) }
        assertTrue("Start edges in pixels: $starts", starts.max() - starts.min() <= 1f)
        val linkedCardStart = startX(rule.onNodeWithTag("linked-yarn-card-2"))
        val noteCardStart = startX(rule.onNodeWithTag("project-yarn-note-card-${note.id}"))
        val expectedInset = 14f * context.resources.displayMetrics.density
        assertEquals(expectedInset, starts[0] - linkedCardStart, 1f)
        assertEquals(expectedInset, starts[1] - noteCardStart, 1f)
        assertEquals(expectedInset, starts[2] - noteCardStart, 1f)

        val trackLabels =
            actions.filterIndexed { index, _ -> index != 1 }.map { button ->
                val node = button.fetchSemanticsNode()
                val label =
                    rule
                        .onAllNodesWithText(text(R.string.yarn_usage_track), useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .single { it.boundsInRoot.center.y in node.boundsInRoot.top..node.boundsInRoot.bottom }
                label.boundsInRoot.left - node.boundsInRoot.left
            }
        val saveLabel = rule.onNodeWithText(text(R.string.save_to_my_yarn), useUnmergedTree = true)
        val saveLabelInset = startX(saveLabel) - starts[1]
        assertEquals(trackLabels.first(), trackLabels.last(), 1f)
        assertEquals(trackLabels.first(), saveLabelInset, 1f)
        val minHeight = 48f * context.resources.displayMetrics.density
        actions.forEach { action ->
            val node = action.performScrollTo().fetchSemanticsNode()
            val height = node.touchBoundsInRoot.height
            assertTrue("Touch height $height px, expected at least $minHeight px", height >= minHeight - 1f)
        }
    }

    @Test
    fun editingEitherSourceAlignsWithTrackAndSaveAndOpensItsOwnUsage() {
        val requests = mutableListOf<YarnUsageOpenRequest>()
        mount(includeTrackedNote = true, onUsage = { requests += it })
        val track = text(R.string.yarn_usage_track)
        val edit = text(R.string.yarn_usage_edit)
        val save = text(R.string.save_to_my_yarn)
        val noteSave = rule.onNode(hasText(save) and hasAnyAncestor(hasTestTag("project-yarn-note-card-${note.id}")))
        val linkedEdit = cardAction(text(R.string.yarn_usage_edit_named, LINKED_NAME))
        val noteEdit = cardAction(text(R.string.yarn_usage_edit_named, trackedNote.name))
        val buttons =
            listOf(
                cardAction(text(R.string.yarn_usage_track_named, LINKED_NAME)) to track,
                linkedEdit to edit,
                noteSave to save,
                cardAction(text(R.string.yarn_usage_track_named, NOTE_NAME)) to track,
                noteEdit to edit,
            )
        val positions =
            buttons.map { (button, label) ->
                val node = button.performScrollTo().assertIsDisplayed().fetchSemanticsNode()
                val bounds = node.boundsInRoot
                val textNode =
                    rule
                        .onAllNodesWithText(label, useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .single { it.boundsInRoot.center.y in bounds.top..bounds.bottom }
                val icon =
                    rule
                        .onAllNodesWithTag("yarn-card-action-icon", useUnmergedTree = true)
                        .fetchSemanticsNodes()
                        .single { it.boundsInRoot.center.y in bounds.top..bounds.bottom }
                val density = context.resources.displayMetrics.density
                assertEquals(20f * density, icon.boundsInRoot.width, 1f)
                assertEquals(8f * density, textNode.boundsInRoot.left - icon.boundsInRoot.right, 1f)
                assertTrue(node.touchBoundsInRoot.height >= 48f * density - 1f)
                Triple(bounds.left, icon.boundsInRoot.left, textNode.boundsInRoot.left)
            }
        for ((edge, icon, label) in positions) {
            assertEquals(positions.first().first, edge, 1f)
            assertEquals(positions.first().second, icon, 1f)
            assertEquals(positions.first().third, label, 1f)
        }
        linkedEdit.performScrollTo()
        capture("aligned-linked-edit")
        linkedEdit.performClick()
        noteEdit.performScrollTo()
        capture("aligned-note-edit")
        noteEdit.performClick()
        rule.runOnIdle {
            assertEquals(listOf(contrastSource, trackedNoteSource), requests.map { it.item.source })
        }
    }

    @Test
    fun saveActionKeepsTheAccessibleTrialMarker() {
        mount(proStatus = ProStatus.TRIAL_ACTIVE)
        val label = text(R.string.save_to_my_yarn)
        val markerDescription = text(R.string.pro_badge_trial_description)
        val labelNode = rule.onNodeWithText(label, useUnmergedTree = true)
        val marker = rule.onNodeWithContentDescription(markerDescription, useUnmergedTree = true)
        labelNode.performScrollTo().assertIsDisplayed()
        marker.assertIsDisplayed()
        val layout = textLayout(label)
        assertFalse(layout.didOverflowHeight)
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        repeat(layout.lineCount) { line ->
            assertTrue("Label line $line exceeds its width", layout.getLineRight(line) <= layout.size.width + 1f)
        }
        val labelBounds = labelNode.fetchSemanticsNode().boundsInRoot
        val markerBounds = marker.fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Label and trial marker overlap",
            labelBounds.right <= markerBounds.left || labelBounds.bottom <= markerBounds.top,
        )
    }

    @Test
    fun reopenedSheetFocusesTheTrackedYarnAction() {
        mount(returningFromUsage = true)
        val description = text(R.string.yarn_usage_edit_named, LINKED_NAME)
        rule.waitUntil("focus on $description", 5_000) {
            rule
                .onAllNodes(hasContentDescription(description) and isFocused())
                .fetchSemanticsNodes()
                .size == 1
        }
        cardAction(description).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun sectionHeadingsFollowVisibleSourcesAndTheEmptyMessage() {
        val linked = LinkedYarnSummary(2L, LINKED_NAME, LINKED_COLOR)
        val contrast = LinkedYarnSummary(3L, "Contrast Willow", "Metsä nro 044, Erä 068538")
        val cases =
            listOf(
                YarnHeadingFixture(),
                YarnHeadingFixture(linked = listOf(linked)),
                YarnHeadingFixture(notes = listOf(note)),
                YarnHeadingFixture(linked = listOf(linked, contrast), notes = listOf(note), usage = listOf(trackItem)),
                YarnHeadingFixture(usage = listOf(trackItem.copy(status = YarnUsageSourceStatus.UNLINKED))),
                YarnHeadingFixture(usage = listOf(trackItem.copy(status = YarnUsageSourceStatus.UNAVAILABLE))),
                YarnHeadingFixture(linked = listOf(linked, contrast)),
                YarnHeadingFixture(notes = listOf(note, trackedNote)),
            )
        var fixture by mutableStateOf(cases.first())
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources,
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    YarnManagementSheet(
                        linkedYarns = fixture.linked,
                        projectYarnNotes = fixture.notes,
                        proState = ProState(status = ProStatus.PRO_PURCHASED),
                        proAccessReady = true,
                        actions = actions,
                        usageItems = fixture.usage,
                        sheetState =
                            rememberBottomSheetState(
                                initialValue = SheetValue.Hidden,
                                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                            ),
                    )
                }
            }
        }
        val locale = context.resources.configuration.locales[0]
        for ((index, state) in cases.withIndex()) {
            rule.runOnIdle { fixture = state }
            rule.onNodeWithTag("yarn_management_heading").performScrollTo().assertIsDisplayed()
            val linkedHeading = rule.onNodeWithText(text(R.string.linked_yarn_title).uppercase(locale))
            val noteHeading = rule.onNodeWithText(text(R.string.project_yarn_notes_title).uppercase(locale))
            val empty = rule.onNodeWithText(text(R.string.no_linked_yarn))
            if (index == 0 || state.linked.isNotEmpty()) {
                linkedHeading.assertIsDisplayed()
            } else {
                linkedHeading.assertDoesNotExist()
            }
            if (state.notes.isNotEmpty()) noteHeading.assertIsDisplayed() else noteHeading.assertDoesNotExist()
            if (index == 0) empty.assertIsDisplayed() else empty.assertDoesNotExist()
            if (index == 2) capture("notes-only")
            if (index == 4 || index == 5) {
                val status = if (index == 4) R.string.yarn_usage_unlinked else R.string.yarn_usage_unavailable
                rule.onNodeWithText(text(status)).assertIsDisplayed()
                cardAction(text(R.string.yarn_usage_edit_named, LINKED_NAME)).performScrollTo().assertIsDisplayed()
            }
            rule.onNodeWithText(text(R.string.choose_from_my_yarn)).performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(text(R.string.add_yarn_to_project)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun standaloneTrackingKeepsKnownZeroOverageAndUnknownReadable() {
        var amounts by mutableStateOf(YarnUsageAmounts())
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources,
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    YarnManagementSheet(
                        linkedYarns = emptyList(),
                        projectYarnNotes = emptyList(),
                        proState = ProState(status = ProStatus.PRO_PURCHASED),
                        proAccessReady = true,
                        actions = actions,
                        usageItems =
                            listOf(
                                trackItem.copy(
                                    status = YarnUsageSourceStatus.UNLINKED,
                                    usage = trackedUsage.copy(amounts = amounts),
                                ),
                            ),
                    )
                }
            }
        }

        fun assertReadable(
            label: String,
            size: TextUnit,
        ) {
            val layout = textLayout(label)
            assertEquals(size, layout.layoutInput.style.fontSize)
            assertFalse(layout.didOverflowHeight)
            assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        }

        fun meters(value: String) = text(R.string.yarn_usage_meters_format, value)

        assertReadable(text(R.string.yarn_usage_unlinked), 14.sp)
        assertReadable(text(R.string.yarn_usage_remaining_unknown), 16.sp)
        rule.onNodeWithText(text(R.string.yarn_usage_used_format, meters("0"))).assertDoesNotExist()
        rule.runOnIdle { amounts = YarnUsageAmounts(plannedMeters = 200.0, allocatedMeters = 0.0, usedMeters = 0.0) }
        assertReadable(text(R.string.yarn_usage_used_format, meters("0")), 16.sp)
        assertReadable(text(R.string.yarn_usage_remaining_format, meters("0")), 16.sp)
        rule.runOnIdle { amounts = amounts.copy(allocatedMeters = 50.0, usedMeters = 75.0) }
        assertReadable(text(R.string.yarn_usage_used_format, meters("75")), 16.sp)
        assertReadable(text(R.string.yarn_usage_over_format, meters("25")), 16.sp)
        capture("standalone-usage")
    }

    private data class YarnHeadingFixture(
        val linked: List<LinkedYarnSummary> = emptyList(),
        val notes: List<ProjectYarnNote> = emptyList(),
        val usage: List<ProjectYarnUsageItem> = emptyList(),
    )

    private fun mount(
        saved: Boolean = false,
        proStatus: ProStatus = ProStatus.PRO_PURCHASED,
        returningFromUsage: Boolean = false,
        includeTrackedNote: Boolean = false,
        onUsage: (YarnUsageOpenRequest) -> Unit = {},
    ) {
        val notes = listOf(if (saved) note.copy(savedYarnCardId = 4L) else note)
        val items =
            listOf(
                ProjectYarnUsageItem(linkedSource, LINKED_NAME),
                trackItem,
                ProjectYarnUsageItem(noteSource, NOTE_NAME),
            )
        val trackedNoteItem =
            ProjectYarnUsageItem(
                trackedNoteSource,
                trackedNote.name,
                trackedUsage.copy(id = 5L, source = trackedNoteSource, sourceNameSnapshot = trackedNote.name),
            )
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources,
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    YarnManagementSheet(
                        linkedYarns =
                            listOf(
                                LinkedYarnSummary(2L, LINKED_NAME, LINKED_COLOR),
                                LinkedYarnSummary(3L, LINKED_NAME, "Metsä nro 044, Erä 068538"),
                            ),
                        projectYarnNotes = if (includeTrackedNote) notes + trackedNote else notes,
                        proState = ProState(status = proStatus, trialDaysRemaining = 7),
                        proAccessReady = true,
                        actions = actions,
                        focusKey = trackItem.key.takeIf { returningFromUsage },
                        usageItems = if (includeTrackedNote) items + trackedNoteItem else items,
                        onUsage = onUsage,
                        sheetState =
                            rememberBottomSheetState(
                                initialValue = SheetValue.Hidden,
                                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                            ),
                    )
                }
            }
        }
        rule.onNodeWithTag("yarn_management_heading").assertIsDisplayed()
    }

    private val trackedUsage =
        ProjectYarnUsage(
            id = 3,
            projectId = 1,
            source = contrastSource,
            sourceNameSnapshot = LINKED_NAME,
            amounts = YarnUsageAmounts(allocatedMeters = 200.0, usedMeters = 50.0),
            createdAt = 1,
            updatedAt = 1,
        )

    private val trackItem = ProjectYarnUsageItem(contrastSource, LINKED_NAME, trackedUsage)

    private val actions =
        YarnManagementSheetActions(
            onUnlinkYarn = {},
            onAddYarn = {},
            onSaveProjectYarnNote = { _, _, _, _ -> CompletableDeferred(ProjectYarnNoteEditResult.Saved) },
            onDeleteProjectYarnNote = {},
            onSaveProjectYarnNoteToMyYarn = {},
            onDismiss = {},
        )

    private fun textLayout(value: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithText(value, useUnmergedTree = true)
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        return layouts.single()
    }

    private fun cardAction(description: String): SemanticsNodeInteraction =
        rule.onNodeWithContentDescription(description)

    private fun startX(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot.left

    private fun text(id: Int) = context.getString(id)

    private fun text(
        id: Int,
        name: String,
    ) = context.getString(id, name)

    private fun capture(state: String) {
        if (arguments.getString("closedTestingEvidence") != "true") return
        rule.waitForIdle()
        val device = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap = device.takeScreenshot()
        val directory = File(context.getExternalFilesDir(null), "closed-testing-evidence").apply { mkdirs() }
        try {
            File(directory, "project-yarn-$state.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val LINKED_NAME = "Willow DK"
        const val LINKED_COLOR = "Metsä nro 044, Erä 068537"
        const val NOTE_NAME = "Hilla Mohair"
    }
}
