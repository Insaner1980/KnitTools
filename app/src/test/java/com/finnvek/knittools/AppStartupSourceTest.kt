package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStartupSourceTest {
    @Test
    fun `app startup applies stored language without blocking main thread`() {
        val app = ProjectSourceFiles.read(APP)

        assertFalse(app.contains("import kotlinx.coroutines.runBlocking"))
        assertFalse(app.contains("runBlocking {"))
        assertTrue(
            app.contains(
                "@ApplicationScope\n" +
                    "    lateinit var applicationScope: CoroutineScope",
            ),
        )
        assertTrue(
            app.contains(
                "applicationScope.launch {\n" +
                    "            preferencesManager.get().applyStoredAppLanguage()\n" +
                    "        }",
            ),
        )
    }

    @Test
    fun `first composition waits until stored language application completes`() {
        val preferencesManager = ProjectSourceFiles.read(PREFERENCES_MANAGER)
        val mainActivity = ProjectSourceFiles.read(MAIN_ACTIVITY)

        assertTrue(
            preferencesManager.contains(
                "val storedAppLanguageApplied: StateFlow<Boolean> = " +
                    "_storedAppLanguageApplied.asStateFlow()",
            ),
        )
        assertTrue(preferencesManager.contains("_storedAppLanguageApplied.value = true"))
        assertTrue(
            mainActivity.contains(
                "preferencesManager.storedAppLanguageApplied.collectAsStateWithLifecycle()",
            ),
        )
        assertTrue(mainActivity.contains("val languageReady = languageApplied || languageFallback"))
        assertTrue(mainActivity.contains("if (!languageReady) return"))
        assertTrue(preferencesManager.contains("if (attempts == 3) _startupLanguageFallback.value = true"))
        assertTrue(
            preferencesManager
                .substringAfter("if (applied) {")
                .substringBefore("return")
                .contains("_storedAppLanguageApplied.value = true"),
        )
    }

    @Test
    fun `app startup recovers interrupted restores before yarn photo cleanup`() {
        val app = ProjectSourceFiles.read(APP)

        assertTrue(app.contains("import com.finnvek.knittools.repository.YarnCardRepository"))
        assertTrue(app.contains("lateinit var yarnCardRepository: dagger.Lazy<YarnCardRepository>"))
        assertTrue(
            app.contains(
                "applicationScope.launch {\n" +
                    "            try {\n" +
                    "                if (!backupRepository.get().recoverInterruptedOperations()) return@launch\n" +
                    "                val preserved = backupRepository.get().preservedAttachmentUris()\n" +
                    "                yarnCardRepository.get().pruneUnreferencedPhotoFiles(preserved)",
            ),
        )
        // Unfinished onboarding drafts still own their staged PDF.
        val onboardingPdfAssignment =
            "val onboardingPdf = onboardingStateRepository.get().draft.first()?.takeUnless { it.completed }?.pdfUri"
        assertTrue(app.filterNot(Char::isWhitespace).contains(onboardingPdfAssignment.filterNot(Char::isWhitespace)))
        val onboardingPdfKeep = "pruneUnreferencedStagedPdfs(keepUris=setOfNotNull(onboardingPdf"
        assertTrue(app.filterNot(Char::isWhitespace).contains(onboardingPdfKeep))
        assertTrue(app.contains("Lankakuvien best-effort-siivous ei saa kaataa sovellusta."))
    }

    @Test
    fun `startup PDF pruning keeps the restored share draft as well as the onboarding draft`() {
        val app = ProjectSourceFiles.read(APP).filterNot(Char::isWhitespace)
        val activity = ProjectSourceFiles.read(MAIN_ACTIVITY).filterNot(Char::isWhitespace)

        assertTrue(activity.contains("onIncomingPdfStateRestored(incomingPdfViewModel.pending.value?.localUri)"))
        val keptDrafts = "keepUris=setOfNotNull(onboardingPdf,pendingSharedPdfAtStartup.await())+preserved"
        assertTrue(app.contains("pruneUnreferencedStagedPdfs($keptDrafts"))
    }

    @Test
    fun `app startup schedules stale pattern capture cleanup without blocking main thread`() {
        val app = ProjectSourceFiles.read(APP)

        assertTrue(app.contains("import com.finnvek.knittools.data.storage.PatternDocumentStorage"))
        assertTrue(app.contains("lateinit var patternDocumentStorage: dagger.Lazy<PatternDocumentStorage>"))
        assertTrue(
            app.contains(
                "applicationScope.launch(ioDispatcher) {\n" +
                    "            try {\n" +
                    "                patternDocumentStorage.get().pruneStaleCaptureImages(this@App)",
            ),
        )
        assertTrue(app.contains("PatternPdfExporter.pruneAbandonedExports(this@App)"))
        assertTrue(app.contains("Kaavakuvien best-effort-siivous ei saa kaataa sovellusta."))
    }

    @Test
    fun `widget pro gates wait for initial pro state before failing closed`() {
        val billingManager = ProjectSourceFiles.read(BILLING_MANAGER)
        val proManager = ProjectSourceFiles.read(PRO_MANAGER)
        val widget = ProjectSourceFiles.read(COUNTER_WIDGET)
        val actions = ProjectSourceFiles.read(COUNTER_WIDGET_ACTIONS)

        assertTrue(
            billingManager.contains(
                "val purchaseStateReady: StateFlow<Boolean> = _purchaseStateReady.asStateFlow()",
            ),
        )
        assertTrue(proManager.contains("suspend fun hasFeatureAfterInitialLoad(feature: ProFeature): Boolean"))
        assertTrue(proManager.contains("purchaseStateReady(billingManager.purchaseStateReady).first { it }"))
        assertTrue(proManager.contains("currentPurchased(billingManager.isProPurchased.value)"))
        assertTrue(proManager.contains("ProActionAccess.Locked, ProActionAccess.Unknown -> false"))
        assertTrue(widget.contains("featureAccessAfterInitialLoad(ProFeature.WIDGET)"))
        assertTrue(actions.contains("hasFeatureAfterInitialLoad(ProFeature.WIDGET)"))
        assertFalse(widget.contains("hasFeature(ProFeature.WIDGET)"))
        assertFalse(actions.contains("hasFeature(ProFeature.WIDGET)"))
        assertFalse(actions.contains("android.util.Log"))
        assertFalse(actions.contains("Log."))
    }

    @Test
    fun `release-visible logging paths do not call Android Log`() {
        listOf(PRO_MANAGER, IN_APP_UPDATE_MANAGER, PREFERENCES_DATA_STORE_SAFETY).forEach { path ->
            val source = ProjectSourceFiles.read(path)

            assertFalse(source.contains("android.util.Log"))
            assertFalse(source.contains("Log."))
        }
    }

    @Test
    fun `widget access changes refresh placed widgets including unresolved ownership`() {
        val app = ProjectSourceFiles.read(APP)
        val widgetState = ProjectSourceFiles.read(COUNTER_WIDGET_STATE)

        assertTrue(app.contains("import com.finnvek.knittools.pro.ProFeature"))
        assertTrue(app.contains("import com.finnvek.knittools.widget.CounterWidgetState"))
        assertFalse(app.contains("manager.initialStateReady.first { it }"))
        assertTrue(app.contains(".featureAccessFlow(ProFeature.WIDGET)"))
        assertTrue(app.contains("CounterWidgetState.refreshAll(this@App)"))
        assertTrue(app.contains("catch (e: CancellationException)"))
        assertTrue(widgetState.contains("suspend fun refreshAll(context: Context)"))
        assertTrue(widgetState.contains("widget.update(context, glanceId)"))
    }

    private companion object {
        const val APP = "app/src/main/java/com/finnvek/knittools/App.kt"
        const val MAIN_ACTIVITY = "app/src/main/java/com/finnvek/knittools/MainActivity.kt"
        const val BILLING_MANAGER = "app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt"
        const val PRO_MANAGER = "app/src/main/java/com/finnvek/knittools/pro/ProManager.kt"
        const val PREFERENCES_MANAGER =
            "app/src/main/java/com/finnvek/knittools/data/datastore/PreferencesManager.kt"
        const val IN_APP_UPDATE_MANAGER = "app/src/main/java/com/finnvek/knittools/pro/InAppUpdateManager.kt"
        const val PREFERENCES_DATA_STORE_SAFETY =
            "app/src/main/java/com/finnvek/knittools/data/datastore/PreferencesDataStoreSafety.kt"
        const val COUNTER_WIDGET = "app/src/main/java/com/finnvek/knittools/widget/CounterWidget.kt"
        const val COUNTER_WIDGET_ACTIONS = "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetActions.kt"
        const val COUNTER_WIDGET_STATE = "app/src/main/java/com/finnvek/knittools/widget/CounterWidgetState.kt"
    }
}
