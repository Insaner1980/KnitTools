package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProFeatureGateSourceTest {
    @Test
    fun `counter gates use feature-specific names`() {
        val viewModel = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val screen = ProjectSourceFiles.read(COUNTER_SCREEN)

        assertTrue(viewModel.contains("ProFeature.SECONDARY_COUNTER"))
        assertTrue(viewModel.contains("ProFeature.MULTIPLE_COUNTERS"))
        assertTrue(viewModel.contains("ProFeature.SHAPING_COUNTER"))
        assertTrue(viewModel.contains("ProFeature.REPEAT_SECTION"))
        assertTrue(viewModel.contains("ProFeature.ROW_REMINDERS"))
        assertTrue(viewModel.contains("ProFeature.PROGRESS_PHOTOS"))
        assertTrue(viewModel.contains("canCreateNotes = proState.hasFeature(ProFeature.NOTES)"))
        assertTrue(viewModel.contains("it.notesCreated || canCreateNotes"))
        assertFalse(screen.contains("if (state.isPro)"))
        assertTrue(screen.contains("state.canUseMultipleCounters"))
        assertFalse(screen.contains("state.canUseProgressPhotos || BuildConfig.DEBUG"))
        assertFalse(viewModel.contains("ProFeature.VOICE_COMMANDS"))
        assertFalse(screen.contains("canUseVoice"))
        assertFalse(screen.contains("canUseVoiceCommands"))
    }

    @Test
    fun `widget gates use widget feature name`() {
        val widget = ProjectSourceFiles.read(COUNTER_WIDGET)
        val actions = ProjectSourceFiles.read(COUNTER_WIDGET_ACTIONS)

        assertTrue(widget.contains("featureAccessAfterInitialLoad(ProFeature.WIDGET)"))
        assertTrue(actions.contains("hasFeatureAfterInitialLoad(ProFeature.WIDGET)"))
    }

    @Test
    fun `locked widget opens contextual pro prompt instead of counter`() {
        val widget = ProjectSourceFiles.read(COUNTER_WIDGET)
        val mainActivity = ProjectSourceFiles.read(MAIN_ACTIVITY)
        val navGraph = ProjectSourceFiles.read(NAV_GRAPH)

        assertTrue(widget.contains("openProUpgrade = !unknown"))
        assertTrue(widget.contains("MainActivity.createWidgetProPromptLaunchIntent(context)"))
        assertTrue(mainActivity.contains("fun createWidgetProPromptLaunchIntent(context: Context)"))
        assertTrue(
            mainActivity.contains(
                "openWidgetProPromptRequest = intent?.action == ACTION_OPEN_WIDGET_PRO_PROMPT",
            ),
        )
        assertTrue(navGraph.contains("if (!requests.openWidgetProPrompt) return@LaunchedEffect"))
        assertTrue(navGraph.contains("source = ProPromptSource.Widget"))
    }

    @Test
    fun `existing notes and photos routes stay open without feature gates`() {
        val navGraph = ProjectSourceFiles.read(NAV_GRAPH)
        val overview = ProjectSourceFiles.read(PROJECT_OVERVIEW)
        val libraryViewModel = ProjectSourceFiles.read(LIBRARY_VIEW_MODEL)
        val libraryScreen = ProjectSourceFiles.read(LIBRARY_SCREEN)
        val notesEditorViewModel = ProjectSourceFiles.read(NOTES_EDITOR_VIEW_MODEL)

        assertTrue(overview.contains("ProjectOverviewPhoto(state, projectId, actions.onPhotoGallery)"))
        assertTrue(overview.contains("ProjectOverviewNotes(state) { actions.onNotesEditor(projectId) }"))
        assertFalse(overview.contains("canUseProgressPhotos"))
        assertFalse(overview.contains("canUseNotes"))
        assertTrue(navGraph.contains("navController.openPhotoGallery(originBackStackEntryId)"))
        assertTrue(navGraph.contains("navController.navigateSingleTopTo(Screen.NotesEditor(projectId).route)"))
        assertFalse(navGraph.contains("if (!state.canUseProgressPhotos)"))
        assertFalse(navGraph.contains("if (!state.canUseNotes)"))
        assertFalse(libraryViewModel.contains("hasFeatureFlow(ProFeature.PROGRESS_PHOTOS)"))
        assertFalse(libraryScreen.contains("canUseProgressPhotos"))
        assertTrue(notesEditorViewModel.contains("project.notesCreated ||"))
        assertTrue(notesEditorViewModel.contains("proManager.hasFeature(ProFeature.NOTES) ||"))
        assertTrue(notesEditorViewModel.contains("NOTES_CREATION_AUTHORIZED_KEY"))
    }

    @Test
    fun `existing counters and reminders stay usable while creation remains gated`() {
        val viewModel = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val workspaceSections = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val screen = ProjectSourceFiles.read(COUNTER_SCREEN)
        val yarnManagementSheet = ProjectSourceFiles.read(YARN_MANAGEMENT_SHEET)

        assertTrue(viewModel.contains("private fun canUseProjectCounter(counter: ProjectCounter)"))
        assertTrue(viewModel.contains("if (!canUseProjectCounter(counter)) return"))
        assertTrue(viewModel.contains("if (!canUseProjectCounter(counterId)) return"))
        assertFalse(viewModel.contains("if (!canUseRepeatSectionCounters())"))
        assertTrue(workspaceSections.contains("if (state.projectCounters.isNotEmpty())"))
        val activeReminder =
            workspaceSections
                .substringAfter("state.activeAlert?.let { reminder ->", missingDelimiterValue = "")
                .substringBefore("actions.onEditNextStep")
        assertTrue(activeReminder.contains("ReminderAlertCard("))
        assertTrue(activeReminder.contains("onDismiss = actions.onDismissReminder"))
        assertFalse(activeReminder.contains("ProFeature.ROW_REMINDERS"))
        assertTrue(screen.contains("showSheet = showCountersListSheet"))

        assertTrue(viewModel.contains("canUseYarnCards = proState.hasFeature(ProFeature.UNLIMITED_YARN)"))
        assertTrue(viewModel.contains("runProjectYarnNoteSaveIfAllowed("))
        assertTrue(viewModel.contains("canUseYarnCards = proManager.hasFeature(ProFeature.UNLIMITED_YARN)"))
        assertFalse(yarnManagementSheet.contains("canSaveToMyYarn: Boolean"))
        // Tallennettu muistiinpano näyttää tilamerkin, joten tallennustoiminto näkyy vain tallentamattomalle.
        assertTrue(yarnManagementSheet.contains("if (note.savedYarnCardId == null) {"))
        assertTrue(yarnManagementSheet.contains("proActionAccess(proState, proAccessReady, ProFeature.UNLIMITED_YARN)"))
        assertTrue(yarnManagementSheet.contains("ProMarker(access = yarnAccess)"))

        assertTrue(viewModel.contains("fun addReminder("))
        assertTrue(viewModel.contains("if (!proManager.hasFeature(ProFeature.ROW_REMINDERS)) return"))
        assertFalse(
            viewModel
                .substringAfter("fun updateReminder(")
                .substringBefore("fun dismissReminder(")
                .contains("ProFeature.ROW_REMINDERS"),
        )
    }

    @Test
    fun `my yarn creation and streak use feature-specific gates`() {
        val libraryViewModel = ProjectSourceFiles.read(LIBRARY_VIEW_MODEL)
        val myYarnScreen = ProjectSourceFiles.read(MY_YARN_SCREEN)
        val navGraph = ProjectSourceFiles.read(NAV_GRAPH)
        val insightsViewModel = ProjectSourceFiles.read(INSIGHTS_VIEW_MODEL)
        val insightsSections = ProjectSourceFiles.read(INSIGHTS_SECTIONS)

        assertTrue(libraryViewModel.contains("hasFeatureFlow(ProFeature.UNLIMITED_YARN)"))
        assertTrue(libraryViewModel.contains("if (!canUseYarnCards.value) return"))
        assertTrue(myYarnScreen.contains("canCreateYarnCard: Boolean"))
        assertTrue(myYarnScreen.contains("if (state.canCreateYarnCard)"))
        assertTrue(navGraph.contains("canCreateYarnCard = canUseYarnCards"))
        assertTrue(navGraph.contains("onUpgradeToPro = {"))

        assertTrue(insightsViewModel.contains("hasFeatureFlow(ProFeature.STREAK)"))
        assertTrue(insightsViewModel.contains("canUseStreak"))
        assertTrue(insightsViewModel.contains("val canUseStreak: Boolean"))
        assertTrue(insightsSections.contains("state.canUseStreak &&"))
    }

    @Test
    fun `debug pro override is documented and centralized in ProState`() {
        val proState = ProjectSourceFiles.read(PRO_STATE)
        val proManager = ProjectSourceFiles.read(PRO_MANAGER)
        val billingManager = ProjectSourceFiles.read(BILLING_MANAGER)
        val agents = ProjectSourceFiles.read(AGENTS)
        val codex = ProjectSourceFiles.read(CODEX)

        assertTrue(proState.contains("debugUnlockAllFeatures: Boolean = BuildConfig.DEBUG"))
        assertTrue(proState.contains("debugUnlockAllFeatures || isPro"))
        assertTrue(
            proManager.contains(
                "fun hasFeature(feature: ProFeature): Boolean = _proState.value.hasFeature(feature)",
            ),
        )
        assertFalse(proManager.contains("BuildConfig.DEBUG"))
        assertFalse(billingManager.contains("BuildConfig.DEBUG"))
        assertTrue(agents.contains("Debug-only Pro override"))
        assertTrue(codex.contains("Debug-only Pro override"))
    }

    @Test
    fun `pro upgrade copy lists only implemented feature groups`() {
        val upgradeScreen = ProjectSourceFiles.read(PRO_FEATURE_SECTIONS)
        val strings = ProjectSourceFiles.read(STRINGS) + ProjectSourceFiles.read(ONBOARDING_STRINGS)

        listOf(
            "onboarding_pro_group_projects_title",
            "onboarding_pro_group_projects_body",
            "onboarding_pro_group_workflow_title",
            "onboarding_pro_group_workflow_body",
            "onboarding_pro_group_insights_title",
            "onboarding_pro_group_insights_body",
        ).forEach { key ->
            assertTrue(upgradeScreen.contains("R.string.$key"))
            assertTrue(strings.contains("""<string name="$key">"""))
        }

        assertFalse(upgradeScreen.contains("R.string.pro_feature_voice_commands"))
        assertFalse(strings.contains("""<string name="pro_feature_voice_commands">"""))
        assertFalse(upgradeScreen.contains("full_history"))
    }

    @Test
    fun `trial end notice waits for loaded state and yields to explicit launch requests`() {
        val mainActivity = ProjectSourceFiles.read(MAIN_ACTIVITY)

        assertTrue(mainActivity.contains("noticeDataReady = proStateReady && currentTrialFacts != null"))
        assertTrue(
            mainActivity.contains("if (noticeCanClaim && checkedResumeGeneration != trialNoticeResumeGeneration)"),
        )
        assertTrue(mainActivity.contains("ProStatus.TRIAL_EXPIRED -> {"))
        assertTrue(mainActivity.contains("trialManager.claimTrialEndNotice()"))
        val expiredNotice = "showTrialEndedNotice && proState.status == ProStatus.TRIAL_EXPIRED"
        val noticeGate = "if ((trialEnded || trialEndingSoon) && noticeDataReady && noticeSurfaceReady)"
        val retentionBody = "if (endingSoon) R.string.journey_keep_content else R.string.pro_trial_ended_body"
        assertTrue(mainActivity.contains(expiredNotice))
        assertTrue(mainActivity.contains(noticeGate))
        assertTrue(mainActivity.contains(retentionBody))
        assertTrue(mainActivity.contains("openProUpgradeRequest ||"))
        assertTrue(mainActivity.contains("openWidgetProPromptRequest ||"))
        assertTrue(mainActivity.contains("isShareImport ||"))
        assertTrue(mainActivity.contains("counterLaunchRequest != null"))
    }

    private companion object {
        const val COUNTER_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt"
        const val COUNTER_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt"
        const val COUNTER_WORKSPACE_SECTIONS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterWorkspaceSections.kt"
        const val YARN_MANAGEMENT_SHEET =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/YarnManagementSheet.kt"
        const val COUNTER_WIDGET =
            "app/src/main/java/com/finnvek/knittools/widget/CounterWidget.kt"
        const val COUNTER_WIDGET_ACTIONS =
            "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetActions.kt"
        const val MAIN_ACTIVITY = "app/src/main/java/com/finnvek/knittools/MainActivity.kt"
        const val LIBRARY_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/library/LibraryViewModel.kt"
        const val LIBRARY_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/library/LibraryScreen.kt"
        const val MY_YARN_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/library/MyYarnScreen.kt"
        const val PROJECT_OVERVIEW =
            "app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectOverviewScreen.kt"
        const val NOTES_EDITOR_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModel.kt"
        const val NAV_GRAPH =
            "app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt"
        const val INSIGHTS_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsViewModel.kt"
        const val INSIGHTS_SECTIONS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSections.kt"
        const val PRO_STATE =
            "app/src/main/java/com/finnvek/knittools/pro/ProState.kt"
        const val PRO_MANAGER =
            "app/src/main/java/com/finnvek/knittools/pro/ProManager.kt"
        const val BILLING_MANAGER =
            "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt"
        const val PRO_FEATURE_SECTIONS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pro/ProFeatureSections.kt"
        const val STRINGS = "app/src/main/res/values/strings.xml"
        const val ONBOARDING_STRINGS = "app/src/main/res/values/strings_onboarding.xml"
        const val AGENTS = "AGENTS.md"
        const val CODEX = "CODEX.md"
    }
}
