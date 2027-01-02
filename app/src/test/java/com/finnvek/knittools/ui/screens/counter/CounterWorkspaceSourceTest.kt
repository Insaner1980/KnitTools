package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.ProjectSourceFiles
import com.finnvek.knittools.ui.navigation.Screen
import com.finnvek.knittools.ui.navigation.showsTopLevelNavigation
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CounterWorkspaceSourceTest {
    private val heroLayout: String
        get() = ProjectSourceFiles.read(COUNTER_HERO_LAYOUT)

    @Test
    fun `counter content is implemented as one workspace lazy column`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)
        val workspaceFile = ProjectSourceFiles.file(COUNTER_WORKSPACE_SECTIONS)

        assertTrue("CounterWorkspaceSections.kt is missing", Files.exists(workspaceFile))

        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        assertTrue(counterScreen.contains("CounterWorkspace("))
        assertFalse(counterScreen.contains("private fun CounterScreenContent("))
        assertTrue(workspace.contains("LazyColumn("))
        assertTrue(workspace.contains("contentPadding ="))
        assertTrue(workspace.contains("PaddingValues("))
        assertTrue(workspace.contains(".padding(scaffoldPadding)"))
        assertFalse(workspace.contains("""key = "project-header""""))
        assertTrue(workspace.contains("""key = "counter-hero""""))
        assertTrue(workspace.contains("layout = heroLayout"))
        assertTrue(workspace.contains(".heightIn(min = layout.minimumBodyHeight)"))
        assertFalse(workspace.contains("""key = "active-work-session""""))
        assertFalse(workspace.contains("fillParentMaxHeight()"))
        assertTrue(workspace.indexOf("""key = "counter-hero"""") in 0 until workspace.indexOf("ProjectContentCards("))
        assertTrue(
            workspace.indexOf("""key = "counter-hero"""") in
                0 until workspace.indexOf("items(items = state.projectCounters"),
        )
        assertTrue(workspace.contains("verticalArrangement = Arrangement.spacedBy"))
        assertTrue(workspace.contains("key = { counter -> counter.id }"))
    }

    @Test
    fun `top bar adds only the readable primary PDF shortcut alongside navigation and more`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)
        val contentCardsFile = ProjectSourceFiles.file(COUNTER_PROJECT_CONTENT_CARDS)

        assertTrue("CounterProjectContentCards.kt is missing", Files.exists(contentCardsFile))

        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val contentCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)
        val strings = ProjectSourceFiles.read(STRINGS)

        assertFalse(counterScreen.contains("canUseProgressPhotos ="))
        assertFalse(counterScreen.contains("showPatternIcon ="))
        assertFalse(counterScreen.contains("Icons.Filled.CameraAlt"))
        assertFalse(counterScreen.contains("Icons.Filled.Description"))
        val topBar =
            counterScreen
                .substringAfter(
                    "internal fun CounterTopBar(",
                ).substringBefore("private fun CounterTopBarTitle(")
        assertTrue(topBar.contains("state.counterPdfShortcutTarget()"))
        assertTrue(topBar.contains("if (pdfTarget != null)"))
        assertTrue(topBar.contains("R.string.project_documents_open_action"))
        assertTrue(topBar.indexOf("Icons.Outlined.PictureAsPdf") in 0 until topBar.indexOf("Icons.Default.MoreVert"))
        assertFalse(workspace.contains("CounterQuickActions("))
        assertFalse(workspace.contains("ProjectInfoSection("))
        assertTrue(workspace.contains("ProjectContentCards("))

        listOf(
            "project_content_add_pattern",
            "project_content_yarn",
            "project_content_notes",
            "project_content_photos",
            "reminders",
        ).forEach { key ->
            assertTrue("Project content string missing: $key", strings.contains("""<string name="$key">"""))
            assertTrue("Project content source does not reference: $key", contentCards.contains("R.string.$key"))
        }
        assertTrue(contentCards.contains("R.string.saved_pattern_detail_open_pattern"))
        assertFalse(contentCards.contains("R.string.project_content_open_pattern"))
        assertFalse(contentCards.contains("R.string.project_content_attach_pattern"))
    }

    @Test
    fun `pattern content card title follows attachment state`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val contentCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)
        val strings = ProjectSourceFiles.read(STRINGS)

        assertTrue(workspace.contains("hasProjectPatternContent("))
        assertTrue(workspace.contains("hasMetadataLink = state.linkedPattern != null"))
        assertTrue(workspace.contains("hasDocuments = state.projectDocuments.isNotEmpty()"))
        assertTrue(contentCards.contains("hasPattern: Boolean"))
        assertTrue(contentCards.contains("titleRes = patternContentTitleRes(hasPattern)"))
        assertTrue(
            contentCards.contains(
                "if (hasPattern) R.string.saved_pattern_detail_open_pattern else R.string.project_content_add_pattern",
            ),
        )
        assertTrue(strings.contains("""<string name="project_content_add_pattern">Add pattern</string>"""))
        assertFalse(contentCards.contains("R.string.project_content_attach_pattern"))
    }

    @Test
    fun `counter header keeps pattern details out of the first viewport`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val contentCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)
        assertTrue(counterScreen.contains("TopAppBar("))
        assertTrue(counterScreen.contains("state.projectName.ifEmpty"))
        assertFalse(workspace.contains("project_content_title"))
        assertFalse(workspace.contains("PatternHeaderRow"))
        assertFalse(workspace.contains("project_header_pattern_attached"))
        assertFalse(workspace.contains("text = attachedPatternName,"))
        assertFalse(contentCards.contains("two_sleeves_one_promise.pdf"))
        assertFalse(contentCards.contains("Ravelry"))
        assertFalse(contentCards.contains(" · "))
    }

    @Test
    fun `counter hero keeps project hidden and places undo below primary controls`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val dimens = ProjectSourceFiles.read(COUNTER_DIMENS)
        val source = counterSourceFiles(workspace)

        assertHeroRevealOrdering(workspace)
        assertHeroControlStructure(source)
        assertHeroClickAndVisualSemantics(workspace, source)
        assertHeroDimensions(dimens)
        assertFalse(workspace.contains("CounterUndoButton("))
        assertFalse(workspace.contains("Icons.AutoMirrored.Filled.Undo"))
    }

    @Test
    fun `short counter reserves a separate feedback line before fitting the number`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val shortHero =
            workspace
                .substringAfter("private fun ShortCounterHero(")
                .substringBefore("private fun CounterSupportingControls(")
        val feedback = shortHero.indexOf("CounterStepFeedback(")

        assertTrue(feedback in 0 until shortHero.indexOf("CounterMainNumber("))
        assertTrue(shortHero.contains("inlineStepFeedback = false"))
        assertTrue(shortHero.contains("maxLines = 1"))
        assertFalse(shortHero.contains("stepDelta != null"))
    }

    @Test
    fun `counter hero fits and displays the formatted number directly`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val dimens = ProjectSourceFiles.read(COUNTER_DIMENS)
        assertTrue(workspace.contains("import androidx.compose.foundation.layout.BoxWithConstraints"))
        assertTrue(workspace.contains("import androidx.compose.ui.text.rememberTextMeasurer"))
        assertTrue(workspace.contains("val countText = formatIntegerForDisplay(state.counter.count.toLong(), locale)"))
        val number =
            workspace
                .substringAfter("private fun CounterMainNumber(")
                .substringBefore("private fun CounterStepFeedback(")
        assertTrue(Regex("""\bText\(\s*text = countText,""").containsMatchIn(number))
        assertTrue(number.contains("liveRegion = LiveRegionMode.Polite"))
        assertTrue(workspace.contains("BoxWithConstraints("))
        assertTrue(workspace.contains("modifier = Modifier.fillMaxWidth()"))
        assertTrue(workspace.contains("contentAlignment = Alignment.Center"))
        assertTrue(workspace.contains("val textMeasurer = rememberTextMeasurer()"))
        assertTrue(workspace.contains("counterMainNumberFittedFontSize("))
        assertTrue(workspace.contains("maxWidthPx = (constraints.maxWidth -"))
        assertTrue(workspace.contains("maxHeightPx = constraints.maxHeight"))
        assertTrue(workspace.contains("style.copy(fontSize = candidate)"))
        assertTrue(workspace.contains("fontSize = fittedFontSize"))
        assertTrue(workspace.contains("if (fits(maxFontSize))"))
        assertTrue(workspace.contains("repeat(CounterDimens.CounterMainNumberFitIterations)"))
        assertTrue(workspace.contains("if (fits(candidateFontSize))"))
        assertTrue(dimens.contains("CounterMainNumberMinimumFontSize = 48.sp"))
        assertTrue(dimens.contains("CounterMainNumberFitIterations = 8"))
    }

    @Test
    fun `counter hero uses provided undo image below optically adjusted plus and minus buttons`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val dimens = ProjectSourceFiles.read(COUNTER_DIMENS)
        val source = counterSourceFiles(workspace)

        assertTrue(Files.exists(ProjectSourceFiles.file(COUNTER_UNDO_BUTTON_ASSET)))
        assertTrue(source.workspace.contains("onUndo: () -> Unit"))
        assertTrue(source.workspace.contains("imageRes = R.drawable.counter_undo_button"))
        assertTrue(
            source.workspace.contains(
                "contentDescription = stringResource(R.string.counter_undo_last_change)",
            ),
        )
        assertTrue(source.workspace.contains("visualSize = if (undoBetween) betweenUndoSize else metrics.undoSize"))
        assertTrue(source.workspace.contains(".size(metrics.undoSize)"))
        assertTrue(source.workspace.contains(".align(Alignment.BottomCenter)"))
        assertTrue(
            source.workspace.indexOf("imageRes = R.drawable.counter_minus_button") in 0 until
                source.workspace.indexOf("imageRes = R.drawable.counter_undo_button"),
        )
        assertTrue(
            source.workspace.indexOf("imageRes = R.drawable.counter_plus_button") in 0 until
                source.workspace.indexOf("imageRes = R.drawable.counter_undo_button"),
        )
        assertTrue(source.workspace.contains("visualSize = metrics.minusVisualSize"))
        assertTrue(source.workspace.contains("visualOffsetY = CounterDimens.CounterMinusOpticalOffsetY"))
        assertTrue(source.workspace.contains("visualSize = metrics.primaryVisualSize"))
        assertTrue(dimens.contains("CounterMinusVisualSize = 123.dp"))
        assertTrue(dimens.contains("CounterMinusOpticalOffsetY = 1.dp"))
        assertTrue(dimens.contains("CounterUndoVisualSize = 92.dp"))
        assertTrue(dimens.contains("CounterUndoTouchSize = CounterUndoVisualSize"))
        assertTrue(dimens.contains("CounterUndoVerticalSpacing = 16.dp"))
        assertTrue(heroLayout.contains("primaryTouchSize + CounterDimens.CounterUndoVerticalSpacing + undoSize"))
    }

    @Test
    fun `counter hero shows the count once and target progress with the shared bar`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val dimens = ProjectSourceFiles.read(COUNTER_DIMENS)
        // The name replaces the caption only when the user has supplied one.
        assertTrue(
            workspace
                .replace(Regex("""\s+"""), "")
                .replace(",)", ")")
                .contains(
                    "text=state.mainCounterName?:mainCounterLabelText(display.heroTitle.labelType,display.heroTitle.customLabel)",
                ),
        )
        // Tavoite samalla palkilla kuin jatka-kortissa, ei omaa palkkikomponenttia.
        assertTrue(workspace.contains("CounterTargetProgress(targetLine, state.isCompleted, actions)"))
        assertTrue(workspace.contains("ProjectProgressBar(fraction)"))
        assertTrue(workspace.contains("counterTargetLabels(targetLine, status, showCompletion)"))
        assertTrue(heroLayout.contains("R.string.counter_target_of_format"))
        assertTrue(heroLayout.contains("R.string.counter_mark_complete"))
        assertFalse(workspace.contains("CounterTargetProgressBar("))
        assertFalse(workspace.contains("CounterProgressHeight"))
        assertFalse(workspace.contains("CounterProgressCornerRadius"))
        assertTrue(dimens.contains("HeroButtonSpacing = 64.dp"))
        assertTrue(dimens.contains("HeroButtonCompactSpacing = 8.dp"))
    }

    @Test
    fun `counter card model does not expose preview fields or nested lazy grids`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val contentCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)

        listOf(
            "bodyText",
            "bodyRes",
            "photoCount",
            "reminderRow",
            "reminderMessage",
            "project_content_open_pattern",
            "project_content_attach_pattern",
            "project_content_next_reminder",
            "project_content_reminder_body",
            "KeyboardArrowRight",
            "LazyVerticalGrid",
        ).forEach { forbidden ->
            assertFalse("Counter project cards should not contain $forbidden", contentCards.contains(forbidden))
        }
        assertTrue(contentCards.contains("aspectRatio(1f)"))
        assertTrue(contentCards.contains("cards.chunked(columns)"))
        assertFalse(contentCards.contains("if (rowCards.size == 1)"))
        assertTrue(contentCards.contains("Alignment.CenterHorizontally"))
        assertTrue(contentCards.contains("onClickLabel = title"))
        assertTrue(contentCards.contains("role = Role.Button"))
        assertFalse(workspace.contains("""key = "counter-buttons""""))
        assertTrue(
            workspace.indexOf("items(items = state.projectCounters") in 0 until workspace.indexOf("CounterNextStep("),
        )
        assertTrue(
            workspace.indexOf("CounterNextStep(") in 0 until workspace.indexOf("ProjectContentCards("),
        )
        assertFalse(workspace.contains("""key = "stitch-tracker""""))
    }

    @Test
    fun `pattern card opens canonical primary or document recovery without preview UI`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val contentCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)
        val navGraph = ProjectSourceFiles.read(NAV_GRAPH)

        assertTrue(workspace.contains("projectPatternCardAction("))
        assertTrue(workspace.contains("ProjectPatternCardAction.OpenPrimaryDocument -> onOpenPattern()"))
        assertTrue(workspace.contains("ProjectPatternCardAction.OpenDocumentRecovery -> onShowDocuments()"))
        assertTrue(workspace.contains("ProjectPatternCardAction.OpenMetadataDetail -> onOpenSavedPatternDetail()"))
        assertTrue(workspace.contains("ProjectPatternCardAction.OpenPicker -> onShowPatternPicker()"))
        assertFalse(workspace.contains("onShowPatternInfo"))
        assertTrue(counterScreen.contains("onSavedPatternDetail: (Long) -> Unit = {}"))
        assertTrue(
            counterScreen.contains(
                "state.linkedPattern?.id?.let(onSavedPatternDetail)",
            ),
        )
        assertFalse(counterScreen.contains("PatternInfoSheet("))
        assertTrue(navGraph.contains("onSavedPatternDetail = { savedPatternId ->"))
        assertTrue(navGraph.contains("navController.navigateToTopLevel(TopLevelDestination.Library)"))
        assertTrue(
            navGraph.contains(
                "navController.navigateSingleTopTo(" +
                    "Screen.SavedPatternDetail(savedPatternId).route)",
            ),
        )
        assertFalse(contentCards.contains("patternName"))
        assertFalse(contentCards.contains("linkedPattern"))
    }

    @Test
    fun `counter route keeps shared navigation visible`() {
        assertTrue(showsTopLevelNavigation(Screen.Counter.route))
    }

    @Test
    fun `counter launch resolves requested project before rendering and rejects stale target`() {
        val navGraph = ProjectSourceFiles.read(NAV_GRAPH)
        val destination = ProjectSourceFiles.read(COUNTER_DESTINATION)

        assertTrue(navGraph.contains("CounterDestination("))
        assertTrue(destination.contains("counterLaunchRequest.projectId != counterState.projectId"))
        assertTrue(destination.contains("canSelect = canSelect"))
        assertTrue(destination.contains("currentLaunchRequest?.requestId == launchRequest.requestId"))
        assertTrue(destination.contains("navController.currentBackStackEntry?.id == backStackEntry.id"))
        assertTrue(destination.contains("loadedLaunchId = launchRequest.requestId.takeIf { loaded }"))
        assertTrue(
            destination.contains(
                "if (!loaded || launchRequest.journeyAction == null) " +
                    "onCounterLaunchHandled(launchRequest.requestId)",
            ),
        )
        assertTrue(destination.contains("currentLaunchRequest?.requestId == requestId"))
        assertTrue(destination.contains("unavailableLaunchId = launchRequest.requestId.takeUnless { loaded }"))
        assertTrue(destination.contains("if (counterState.shouldLeaveCounter)"))
        assertTrue(
            destination.indexOf("if (entryProjectId != null && counterState.projectId != entryProjectId) return") in
                0 until destination.indexOf("ProjectContentHost("),
        )
        assertTrue(
            destination.indexOf("loadedLaunchId != counterLaunchRequest.requestId") in 0 until
                destination.indexOf("ProjectContentHost("),
        )
    }

    @Test
    fun `counter keep awake flag follows route lifecycle and project changes`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)

        assertTrue(
            counterScreen.contains(
                "KeepScreenAwake(enabled = state.keepScreenAwake, projectId = state.projectId)",
            ),
        )
        assertTrue(counterScreen.contains("val lifecycleOwner = LocalLifecycleOwner.current"))
        assertTrue(counterScreen.contains("DisposableEffect(view, lifecycleOwner, projectId)"))
        assertTrue(counterScreen.contains("Lifecycle.Event.ON_START"))
        assertTrue(counterScreen.contains("Lifecycle.Event.ON_STOP"))
        assertTrue(counterScreen.contains("window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)"))
    }

    @Test
    fun `localized strings no longer carry counter preview card copy`() {
        STRING_FILES.forEach { stringsFile ->
            val strings = ProjectSourceFiles.read(stringsFile)
            assertTrue(
                "Add-pattern card label missing in $stringsFile",
                strings.contains("""<string name="project_content_add_pattern">"""),
            )
            assertFalse(strings.contains("""<string name="project_content_pattern">"""))
            assertFalse(strings.contains("""<string name="project_content_open_pattern">"""))
            assertFalse(strings.contains("""<string name="project_content_attach_pattern">"""))
            assertFalse(strings.contains("""<string name="project_content_attach_pattern_body">"""))
            assertFalse(strings.contains("""<string name="project_content_add_yarn_body">"""))
            assertFalse(strings.contains("""<string name="project_content_add_note_body">"""))
            assertFalse(strings.contains("""<string name="project_content_add_photo_body">"""))
            assertFalse(strings.contains("""<string name="project_content_next_reminder">"""))
            assertFalse(strings.contains("""<string name="project_content_reminder_body">"""))
        }
    }

    private fun counterSourceFiles(workspace: String): CounterSourceFiles =
        CounterSourceFiles(
            workspace = workspace,
            imageButton = ProjectSourceFiles.read(COUNTER_IMAGE_BUTTON),
        )

    private fun assertHeroRevealOrdering(workspace: String) {
        assertTrue(workspace.contains("""key = "counter-hero-reveal-gap""""))
        assertTrue(
            workspace.indexOf("""key = "counter-hero"""") in 0 until
                workspace.indexOf("""key = "counter-hero-reveal-gap""""),
        )
        assertTrue(
            workspace.indexOf("""key = "counter-hero-reveal-gap"""") in 0 until
                workspace.indexOf("ProjectContentCards("),
        )
    }

    private fun assertHeroControlStructure(source: CounterSourceFiles) {
        val stackedHero = source.workspace.substringAfter("private fun CounterHero(")
        val repeatRow = stackedHero.indexOf("CompactPatternRepeatRow(")
        val spacing = stackedHero.indexOf("Modifier.height(counterRepeatToRowSpacing(compactSpacing))")
        val rowLabel = stackedHero.indexOf("CounterRowLabel(")
        assertTrue(repeatRow in 0 until spacing && spacing < rowLabel)
        assertTrue(source.workspace.contains("onUndo = actions.onUndo"))
        assertTrue(source.workspace.contains("onUndo: () -> Unit"))
        assertFalse(source.workspace.contains("CounterUndoButton("))
        assertTrue(source.workspace.contains("onClick = onUndo"))
        assertTrue(source.workspace.contains("metrics.controlsMaxWidth"))
        assertTrue(
            source.workspace.contains(".height(if (undoBetween) primaryHeight else metrics.controlsHeight)"),
        )
        assertTrue(source.workspace.contains("Modifier.align(Alignment.BottomCenter).size(metrics.undoSize)"))
        assertTrue(source.workspace.contains(".align(Alignment.TopStart)"))
        assertTrue(source.workspace.contains(".align(Alignment.TopEnd)"))
        val controls = source.workspace.substringAfter("private fun CounterButtons(")
        assertTrue(
            controls.indexOf(".widthIn(max = maxControlsWidth)") in 0 until
                controls.indexOf(".fillMaxWidth()"),
        )
    }

    private fun assertHeroClickAndVisualSemantics(
        workspace: String,
        source: CounterSourceFiles,
    ) {
        assertTrue(workspace.contains("counterClickWithoutIndication("))
        assertTrue(source.workspace.contains(".counterClickWithoutIndication(actions.onSurfaceIncrement)"))
        assertFalse(source.workspace.contains(".clickable(onClick = actions.onSurfaceIncrement)"))
        assertFalse(source.workspace.contains(".clickable(onClick = onDecrement)"))
        assertFalse(source.workspace.contains(".clickable(onClick = onIncrement)"))
        assertFalse(source.workspace.contains(".clickable(onClick = onUndo)"))
        assertTrue(source.workspace.contains("CounterImageButton("))
        assertTrue(Regex("CounterImageButton\\(").findAll(source.workspace).count() == 3)
        assertTrue(source.workspace.contains("imageRes = R.drawable.counter_minus_button"))
        assertTrue(source.workspace.contains("imageRes = R.drawable.counter_plus_button"))
        assertTrue(source.workspace.contains("imageRes = R.drawable.counter_undo_button"))
        assertFalse(source.workspace.contains("CounterCraftButton("))
        assertFalse(source.workspace.contains("CounterCraftButtonSymbol"))
        assertFalse(source.workspace.contains("CounterCraftButtonTone"))
        assertFalse(source.workspace.contains("minusContentColor"))
        assertFalse(source.workspace.contains("LightCounterMinusIcon"))
        listOf(
            "collectIsPressedAsState()",
            "enabled: Boolean = true",
            "Role.Button",
            "indication = null",
            "AsyncImage(",
            "model = imageRes",
            "contentDescription = contentDescription",
        ).forEach { required -> assertTrue(source.imageButton.contains(required)) }
        assertTrue(
            source.workspace
                .contains(".counterClickWithoutIndication(onClick = onClick, enabled = enabled)"),
        )
        assertFalse(source.workspace.contains(".clickable(onClick = onClick)"))
        assertTrue(workspace.contains("indication = null"))
        listOf(
            "CroppedWood",
            "R.drawable.plus_button",
            "R.drawable.minus_button",
            "ImageBitmap.imageResource",
            "drawImage(",
        ).forEach { forbidden -> assertFalse(workspace.contains(forbidden)) }
    }

    private fun assertHeroDimensions(dimens: String) {
        assertTrue(dimens.contains("CounterProjectRevealGap = 48.dp"))
        assertTrue(dimens.contains("HeroButtonSpacing = 64.dp"))
        assertTrue(dimens.contains("CounterControlsMaxWidth = 360.dp"))
        assertTrue(heroLayout.contains("primaryTouchSize + CounterDimens.CounterUndoVerticalSpacing + undoSize"))
        assertTrue(dimens.contains("CounterPrimaryTouchSize = 144.dp"))
        assertTrue(dimens.contains("CounterPrimaryVisualSize = 125.dp"))
        assertFalse(dimens.contains("CounterPrimaryIconSize"))
        assertFalse(dimens.contains("CounterPrimaryShadowElevation"))
        assertFalse(dimens.contains("CounterActionButton"))
        assertTrue(dimens.contains("CounterMinusTouchSize = 144.dp"))
        assertTrue(dimens.contains("CounterMinusVisualSize = 123.dp"))
        assertTrue(dimens.contains("CounterMinusOpticalOffsetY = 1.dp"))
        assertFalse(dimens.contains("CounterMinusIconSize"))
        assertFalse(dimens.contains("CounterMinusShadowElevation"))
        assertTrue(dimens.contains("CounterUndoTouchSize = CounterUndoVisualSize"))
        assertTrue(dimens.contains("CounterUndoVisualSize = 92.dp"))
        assertTrue(dimens.contains("CounterControlsToStitchTrackerSpacing = 72.dp"))
    }

    private data class CounterSourceFiles(
        val workspace: String,
        val imageButton: String,
    )

    private companion object {
        private const val COUNTER_HERO_LAYOUT =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterHeroLayout.kt"
        private const val COUNTER_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt"
        private const val COUNTER_WORKSPACE_SECTIONS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterWorkspaceSections.kt"
        private const val COUNTER_PROJECT_CONTENT_CARDS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterProjectContentCards.kt"
        private const val NAV_GRAPH =
            "app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt"
        private const val COUNTER_DESTINATION =
            "app/src/main/java/com/finnvek/knittools/ui/navigation/CounterDestination.kt"
        private const val COUNTER_DIMENS =
            "app/src/main/java/com/finnvek/knittools/ui/theme/CounterDimens.kt"
        private const val COUNTER_IMAGE_BUTTON =
            "app/src/main/java/com/finnvek/knittools/ui/components/CounterImageButton.kt"
        private const val COUNTER_UNDO_BUTTON_ASSET =
            "app/src/main/res/drawable-nodpi/counter_undo_button.webp"
        private const val STRINGS = "app/src/main/res/values/strings.xml"
        private val STRING_FILES =
            listOf(
                STRINGS,
                "app/src/main/res/values-da/strings.xml",
                "app/src/main/res/values-de/strings.xml",
                "app/src/main/res/values-es/strings.xml",
                "app/src/main/res/values-fi/strings.xml",
                "app/src/main/res/values-fr/strings.xml",
                "app/src/main/res/values-it/strings.xml",
                "app/src/main/res/values-nb/strings.xml",
                "app/src/main/res/values-nl/strings.xml",
                "app/src/main/res/values-ja/strings.xml",
                "app/src/main/res/values-ko/strings.xml",
                "app/src/main/res/values-pt/strings.xml",
                "app/src/main/res/values-pt-rBR/strings.xml",
                "app/src/main/res/values-sv/strings.xml",
            )
    }
}
