package com.finnvek.knittools.ui.screens.project

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.formatIntegerForDisplay
import com.finnvek.knittools.domain.calculator.formatPercentForDisplay
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.domain.model.RowReminder
import com.finnvek.knittools.domain.model.YarnUsageUnit
import com.finnvek.knittools.ui.components.ContinueProjectCard
import com.finnvek.knittools.ui.components.ProjectCard
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.screens.counter.CounterScreenActions
import com.finnvek.knittools.ui.screens.counter.CounterUiState
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.ProjectListDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.text.DecimalFormatSymbols

class ProjectOverviewScreenTest {
    @get:Rule
    val rule = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun text(id: Int) = context.getString(id)

    @Test
    fun projectListShowsPercentBesideProgressBarOnlyWithATarget() {
        val project = mutableStateOf(CounterProject(id = 8, name = "Cowl", count = 12, targetRows = 48))
        val hero = mutableStateOf(false)
        val listPercent = mutableStateOf(true)
        rule.setContent {
            KnitToolsTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    if (hero.value) {
                        ContinueProjectCard(project.value, null, {}, null, {}, showProgressPercent = listPercent.value)
                    } else {
                        ProjectCard(project.value, onClick = {})
                    }
                }
            }
        }
        val locale = context.resources.configuration.locales[0]
        val percentSign = DecimalFormatSymbols.getInstance(locale).percent.toString()

        fun assertPercent(fraction: Double) {
            val current = project.value
            val count = context.getString(R.string.counter_value_of_target_format, current.count, current.targetRows)
            val countBounds = rule.onNodeWithText(count, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val percent = formatPercentForDisplay(fraction, locale)
            val label = rule.onNodeWithText(percent, useUnmergedTree = true).assertIsDisplayed()
            val percentBounds = label.fetchSemanticsNode().boundsInRoot
            val trackNode = rule.onNodeWithTag("project-progress-track", useUnmergedTree = true)
            val track = trackNode.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Percent $percentBounds must precede track $track below count $countBounds",
                percentBounds.top >= countBounds.bottom && percentBounds.right < track.left &&
                    track.center.y in percentBounds.top..percentBounds.bottom,
            )
            if (!current.isCompleted) {
                val remainingCount = formatIntegerForDisplay(36, locale)
                val remaining = context.getString(R.string.counter_target_remaining_format, remainingCount)
                val status = rule.onNodeWithText(remaining, useUnmergedTree = true)
                val layouts = mutableListOf<TextLayoutResult>()
                status.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val textRight = status.fetchSemanticsNode().boundsInRoot.left + layouts.single().getLineRight(0)
                assertEquals("Remaining count should end at the track edge", track.right, textRight, 1f)
            }
        }
        for (isHero in listOf(false, true)) {
            rule.runOnIdle {
                hero.value = isHero
                project.value = project.value.copy(targetRows = 48)
            }
            assertPercent(0.25)
            rule.runOnIdle { project.value = project.value.copy(targetRows = null) }
            rule.onNodeWithText(percentSign, substring = true, useUnmergedTree = true).assertDoesNotExist()
        }
        rule.runOnIdle {
            listPercent.value = false
            project.value = project.value.copy(targetRows = 10)
        }
        rule.onNodeWithText(percentSign, substring = true, useUnmergedTree = true).assertDoesNotExist()
        rule.runOnIdle {
            hero.value = false
            project.value = project.value.copy(isCompleted = true)
        }
        assertPercent(1.0)
    }

    @Test
    fun sessionDurationStaysAtTheEndOfTheRowWhenTheHeadingWraps() {
        val localized = context.localizedTestContext("fr")
        val project = CounterProject(name = "Forest Cardigan")
        val duration = "12:34:56"
        val cardWidth = 240.dp
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalResources provides localized.resources,
                LocalConfiguration provides localized.resources.configuration,
                LocalDensity provides Density(LocalDensity.current.density, 1f),
                LocalLayoutDirection provides LayoutDirection.Ltr,
            ) {
                KnitToolsTheme {
                    ContinueProjectCard(project, duration, {}, null, {}, modifier = Modifier.width(cardWidth))
                }
            }
        }
        val locale = localized.resources.configuration.locales[0]
        val heading = localized.getString(R.string.continue_knitting).uppercase(locale)
        val label = rule.onNodeWithText(heading, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        label.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue(layouts.single().lineCount > 1)
        assertFalse(layouts.single().hasVisualOverflow)
        val title = label.fetchSemanticsNode().boundsInRoot
        val session = rule.onNodeWithText(duration, useUnmergedTree = true).assertIsDisplayed()
        val time = session.fetchSemanticsNode().boundsInRoot
        val rowWidth = with(rule.density) { cardWidth.roundToPx() - 2 * ProjectListDimens.HeroPadding.roundToPx() }
        assertTrue(time.left > title.right)
        assertEquals(title.center.y, time.center.y, 1f)
        assertEquals(title.left + rowWidth, time.right, 1f)
    }

    @Test
    fun remainingCountFitsOneLineOrMovesBelowTheCount() {
        val language = mutableStateOf("pt")
        val scale = mutableStateOf(1f)
        val project = mutableStateOf(CounterProject(name = "Forest Cardigan", count = 108, targetRows = 164))
        rule.setContent {
            val localized = context.localizedTestContext(language.value)
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalResources provides localized.resources,
                LocalConfiguration provides localized.resources.configuration,
                LocalDensity provides Density(LocalDensity.current.density, scale.value),
            ) {
                KnitToolsTheme {
                    ContinueProjectCard(
                        project.value,
                        null,
                        {},
                        null,
                        {},
                        modifier = Modifier.padding(horizontal = ProjectListDimens.ScreenHorizontalPadding),
                        showProgressPercent = true,
                    )
                }
            }
        }
        for (tag in listOf("pt", "pt-BR", "es", "it", "fr", "de")) {
            val resources = context.localizedTestContext(tag).resources
            for (fontScale in listOf(1f, 1.3f)) {
                for ((count, target) in listOf(108 to 164, 1208 to 2400, 1208 to 12400)) {
                    rule.runOnIdle {
                        language.value = tag
                        scale.value = fontScale
                        project.value = project.value.copy(count = count, targetRows = target)
                    }
                    val remaining =
                        formatIntegerForDisplay((target - count).toLong(), resources.configuration.locales[0])
                    val status =
                        rule.onNodeWithText(
                            resources.getString(R.string.counter_target_remaining_format, remaining),
                            useUnmergedTree = true,
                        )
                    val layouts = mutableListOf<TextLayoutResult>()
                    status.assertIsDisplayed().performSemanticsAction(
                        SemanticsActions.GetTextLayoutResult,
                    ) { it(layouts) }
                    assertEquals(1, layouts.single().lineCount)
                    val layout = layouts.single()
                    val diagnostic = "$tag at $fontScale, target $target, text ${layout.layoutInput.text}"
                    assertEquals(diagnostic, layout.layoutInput.text.length, layout.getLineEnd(0, visibleEnd = true))
                    assertTrue(diagnostic, layout.getLineRight(0) <= layout.size.width + 0.5f)
                    val statusBounds = status.fetchSemanticsNode().boundsInRoot
                    val countBounds =
                        rule
                            .onNodeWithText(
                                resources.getString(R.string.counter_value_of_target_format, count, target),
                                useUnmergedTree = true,
                            ).fetchSemanticsNode()
                            .boundsInRoot
                    if (statusBounds.top >= countBounds.bottom) {
                        assertEquals(countBounds.left, statusBounds.left, 1f)
                    } else {
                        assertTrue(statusBounds.left >= countBounds.right)
                    }
                }
            }
        }
    }

    @Test
    fun narrowCardWrapsTheEntireSpanishRemainingCount() {
        val localized = context.localizedTestContext("es")
        val project = CounterProject(name = "Cardigan", count = 1, targetRows = 1234568)
        rule.setContent {
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalResources provides localized.resources,
                LocalConfiguration provides localized.resources.configuration,
                LocalDensity provides Density(LocalDensity.current.density, 1.6f),
            ) {
                KnitToolsTheme {
                    ContinueProjectCard(project, null, {}, null, {}, modifier = Modifier.width(260.dp))
                }
            }
        }
        val remaining = formatIntegerForDisplay(1234567L, localized.resources.configuration.locales[0])
        val status = localized.getString(R.string.counter_target_remaining_format, remaining)
        val layouts = mutableListOf<TextLayoutResult>()
        rule
            .onNodeWithText(status, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue(layout.lineCount > 1)
        assertTrue(!layout.hasVisualOverflow)
        assertEquals(status.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }

    @Test
    fun completedReminderIsNotReportedAsAnEmptyList() {
        val reminder = RowReminder(projectId = 8, targetRow = 1, message = "Turn", isCompleted = true)
        rule.setContent {
            KnitToolsTheme {
                ProjectOverviewReminders(CounterUiState(reminders = listOf(reminder)), contentActions())
            }
        }
        rule.onNodeWithText(text(R.string.section_completed)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.no_reminders)).assertDoesNotExist()
    }

    @Test
    fun overviewUsesExistingActionsAndEmptySections() {
        var counter = 0
        var notes = 0
        var yarn = 0
        rule.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                ProjectOverviewScreen(
                    CounterUiState(
                        proAccessReady = true,
                        projectsLoaded = true,
                        projectId = 8,
                        projectName = "Linen Market Bag",
                        targetRows = 42,
                    ),
                    CounterScreenActions(onOpenCounter = { counter++ }, onNotesEditor = { notes++ }),
                    contentActions(onYarn = { yarn++ }),
                    SnackbarHostState(),
                    emptyList(),
                    YarnUsageUnit.METERS,
                )
            }
        }
        // Projektinäkymän jatka-kortissa on sama kolmiulotteinen jatka-nappi kuin listan herossa.
        rule
            .onNodeWithContentDescription(
                context.getString(R.string.project_continue_content_description, "Linen Market Bag"),
            ).performScrollTo()
            .performClick()
        rule.onNodeWithText(text(R.string.work_session_start)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.project_content_photos)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.project_overview_yarn_empty)).performScrollTo().assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.project_overview_notes_empty)))
        rule.onNodeWithText(text(R.string.project_overview_notes_empty)).assertIsDisplayed()
        assertEquals(1, counter)
        assertEquals(0, notes)
        assertEquals(0, yarn)
    }

    @Test
    fun unreadableLatestPhotoShowsTheClickableFabricPlaceholder() {
        val missingPhoto = File(context.cacheDir, "missing-overview-hero.jpg")
        assertFalse(missingPhoto.exists())
        val photo = ProgressPhoto(projectId = 8, photoUri = missingPhoto.path, rowNumber = 12)
        var openedGallery = false
        rule.setContent {
            KnitToolsTheme {
                ProjectOverviewScreen(
                    CounterUiState(
                        projectId = 8,
                        projectName = "Linen Market Bag",
                        latestPhotos = listOf(photo),
                    ),
                    CounterScreenActions(onPhotoGallery = { openedGallery = true }),
                    contentActions(),
                    SnackbarHostState(),
                    emptyList(),
                    YarnUsageUnit.METERS,
                )
            }
        }

        val label = text(R.string.project_overview_add_photo)
        val placeholder = rule.onNodeWithText(label)
        rule.waitUntil(timeoutMillis = 5_000) { rule.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
        placeholder.assertIsDisplayed().performClick()
        rule.runOnIdle { assertTrue(openedGallery) }
    }

    @Test
    fun completedOverviewOffersReactivationAndNoCounter() {
        var reactivated = 0
        var blocked = true
        val showOverview = mutableStateOf(true)
        rule.setContent {
            KnitToolsTheme(isDarkTheme = true) {
                if (showOverview.value) {
                    ProjectOverviewScreen(
                        CounterUiState(
                            proAccessReady = true,
                            projectsLoaded = true,
                            projectId = 8,
                            projectName = "Linen Market Bag",
                            isCompleted = true,
                        ),
                        CounterScreenActions(),
                        contentActions(onReactivate = { reactivated++ }),
                        SnackbarHostState(),
                        emptyList(),
                        YarnUsageUnit.METERS,
                        onBlockingSurfaceChanged = { blocked = it },
                    )
                }
            }
        }
        rule.runOnIdle { assertFalse(blocked) }
        rule
            .onNodeWithContentDescription(
                context.getString(R.string.project_continue_content_description, "Linen Market Bag"),
            ).assertDoesNotExist()
        rule.onNodeWithContentDescription(text(R.string.project_actions_title)).performClick()
        rule.runOnIdle { assertTrue(blocked) }
        rule.onNodeWithText(text(R.string.reactivate_project)).performClick()
        assertEquals(1, reactivated)
        rule.runOnIdle { assertFalse(blocked) }
        rule.onNodeWithContentDescription(text(R.string.project_actions_title)).performClick()
        rule.runOnIdle {
            assertTrue(blocked)
            showOverview.value = false
        }
        rule.runOnIdle { assertFalse(blocked) }
    }

    @Test
    fun restoredMaximumPageIndexKeepsPositivePageLabelAndDocumentAction() {
        val document =
            ProjectDocument(
                id = 12,
                projectId = 8,
                savedPatternId = null,
                documentKey = "audit-document",
                label = "Pattern",
                localPdfUri = "file:///audit.pdf",
                sortOrder = 0,
                isPrimary = true,
                currentPage = Int.MAX_VALUE,
                rowMapping = null,
                readingLineEnabled = false,
                readingLineYFraction = 0.5f,
                readingLineFollowCurrentRow = false,
                verticalReadingGuideEnabled = false,
                verticalReadingGuideXFraction = 0.5f,
                createdAt = 1,
                updatedAt = 1,
            )
        var opened: Pair<Long, Long?>? = null
        rule.setContent {
            KnitToolsTheme {
                Column {
                    ProjectOverviewPattern(
                        CounterUiState(
                            proAccessReady = true,
                            projectsLoaded = true,
                            projectId = 8,
                            projectDocuments = listOf(document),
                            projectDocumentAvailability = mapOf(12L to true),
                        ),
                        CounterScreenActions(
                            onPatternViewer = { projectId, documentId -> opened = projectId to documentId },
                        ),
                        contentActions(),
                    )
                }
            }
        }
        rule
            .onNodeWithText(context.getString(R.string.project_overview_pdf_page_format, 2_147_483_648L))
            .assertIsDisplayed()
            .performClick()
        assertEquals(8L to 12L, opened)
    }

    @Test
    fun cardOpensOverviewWithoutCounterButtonAtLargeFont() {
        var overview = 0
        val project = CounterProject(id = 8, name = "Linen Market Bag", targetRows = 42, count = 18)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                KnitToolsTheme(isDarkTheme = false) {
                    Box(Modifier.width(320.dp)) {
                        ProjectCard(project, onClick = { overview++ })
                    }
                }
            }
        }
        rule.onNodeWithText(project.name).performClick()
        // Kortissa ei ole omaa laskurinappia: laskuriin vie listalla vain Continue-hero.
        rule
            .onNodeWithContentDescription(
                context.getString(R.string.project_continue_content_description, project.name),
            ).assertDoesNotExist()
        assertEquals(1, overview)
        saveScreenshot("project-card-large-font.png")
    }

    @Test
    fun selectedCardHidesCounterAndTogglesSelection() {
        var selected = 0
        var opened = 0
        rule.setContent {
            KnitToolsTheme {
                ProjectCard(
                    CounterProject(id = 8, name = "Project"),
                    onClick = { opened++ },
                    selected = true,
                    onToggleSelection = { selected++ },
                )
            }
        }
        rule
            .onNodeWithContentDescription(
                context.getString(R.string.project_continue_content_description, "Project"),
            ).assertDoesNotExist()
        rule.onNode(isToggleable()).performClick()
        assertEquals(1, selected)
        assertEquals(0, opened)
    }

    @Test
    fun lightOverviewScreenshot() = screenshotOverview(false)

    @Test
    fun darkOverviewScreenshot() = screenshotOverview(true)

    @Test
    fun zeroMinuteSessionHistory() = assertZeroMinuteSessionHistory(360.dp, 1f)

    @Test
    fun zeroMinuteSessionHistoryAt320Dp() = assertZeroMinuteSessionHistory(320.dp, 1f)

    @Test
    fun zeroMinuteSessionHistoryAt200PercentFont() = assertZeroMinuteSessionHistory(360.dp, 2f)

    @Test
    fun zeroMinuteSessionHistoryAt320DpAnd200PercentFont() = assertZeroMinuteSessionHistory(320.dp, 2f)

    private fun assertZeroMinuteSessionHistory(
        width: Dp,
        fontScale: Float,
    ) {
        val state =
            mutableStateOf(
                CounterUiState(
                    proAccessReady = true,
                    projectsLoaded = true,
                    projectId = 8,
                    projectName = "Linen Market Bag",
                ),
            )
        var openedProject: Long? = null
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                KnitToolsTheme {
                    Box(Modifier.width(width)) {
                        ProjectOverviewScreen(
                            state.value,
                            CounterScreenActions(onSessionHistory = { openedProject = it }),
                            contentActions(),
                            SnackbarHostState(),
                            emptyList(),
                            YarnUsageUnit.METERS,
                        )
                    }
                }
            }
        }
        val history = text(R.string.session_history_title)
        rule.onNodeWithText(history).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(hasSessions = true, totalSessionMinutes = 0) }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(history))
        rule
            .onNodeWithText(history)
            .assertIsDisplayed()
            .performClick()
        assertEquals(8L, openedProject)
        rule.onNodeWithText(text(R.string.project_overview_total_time)).assertDoesNotExist()
        rule.runOnIdle { state.value = state.value.copy(hasSessions = false) }
        rule.onNodeWithText(history).assertDoesNotExist()
    }

    private fun screenshotOverview(dark: Boolean) {
        rule.setContent {
            KnitToolsTheme(isDarkTheme = dark) {
                ProjectOverviewScreen(
                    CounterUiState(
                        proAccessReady = true,
                        projectsLoaded = true,
                        projectId = 8,
                        projectName = "Linen Market Bag",
                        sectionName = "Mesh body",
                        targetRows = 42,
                    ),
                    CounterScreenActions(),
                    contentActions(),
                    SnackbarHostState(),
                    emptyList(),
                    YarnUsageUnit.METERS,
                )
            }
        }
        rule.onNodeWithText("Linen Market Bag").assertIsDisplayed()
        saveScreenshot(if (dark) "project-overview-dark.png" else "project-overview-light.png")
    }

    private fun saveScreenshot(name: String) {
        val image = rule.onRoot().captureToImage().asAndroidBitmap()
        File(context.getExternalFilesDir(null), name).outputStream().use {
            assertTrue("Could not save $name", image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun contentActions(
        onYarn: () -> Unit = {},
        onReactivate: () -> Unit = {},
    ) = ProjectOverviewContentActions(
        onEditDetails = {},
        onMoveToFolder = {},
        onComplete = {},
        onReactivate = onReactivate,
        onDelete = {},
        onYarn = onYarn,
        onDocuments = {},
        onAddPattern = {},
        onReminders = {},
        onAddReminder = {},
    )
}
