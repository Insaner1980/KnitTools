package com.finnvek.knittools.ui.screens.counter

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.ProgressPhotoEntity
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.data.local.RowReminderEntity
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.repository.ProgressPhotoRepository
import com.finnvek.knittools.ui.TestContentSplashRule
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.navigation.shell
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

class NextStepRuntimeTest {
    @get:Rule(order = 0)
    val splash = TestContentSplashRule()

    @get:Rule(order = 1)
    val rule = createEmptyComposeRule()

    private val app: App = ApplicationProvider.getApplicationContext()
    private val database get() = app.database.get()
    private val projects get() = database.counterProjectDao()
    private val repo get() = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
    private var scenario: ActivityScenario<MainActivity>? = null
    private var language = AppLanguage.FINNISH
    private var originalAppearance: AppPreferences? = null
    private val args get() = InstrumentationRegistry.getArguments()
    private val projectName = "Tilkkuneule"
    private val instruction = "Neulo vielä yksi kerros oikein. Vaihda sitten vihreään lankaan."

    @Before
    fun setUp() {
        check(ProPolicyTestControl.isActive && app.packageName == "com.finnvek.knittools.activepolicytest")
        runBlocking(Dispatchers.IO) {
            originalAppearance =
                app.preferencesManager
                    .get()
                    .preferences
                    .first()
            database.clearAllTables()
            app.onboardingStateRepository.get().dismissWelcome()
            app.preferencesManager.get().dismissPrivacyUpdate()
        }
    }

    @After
    fun tearDown() {
        try {
            scenario?.close()
        } finally {
            originalAppearance?.let { appearance ->
                runBlocking(Dispatchers.IO) {
                    val preferences = app.preferencesManager.get()
                    check(preferences.setAppLanguage(appearance.appLanguage))
                    preferences.setThemeMode(appearance.themeMode)
                }
            }
        }
    }

    @Test
    fun nextStepWithRepeatAndStitches() {
        val theme = requestedTheme()
        val tag = args.getString("stage06Language")
        val locale = if (tag == null) AppLanguage.FINNISH else AppLanguage.entries.single { it.languageTag == tag }
        val suffix = if (tag == null) theme.name.lowercase() else "$tag-${theme.name.lowercase()}"
        val id = seed(projectName, nextStep = instruction)
        launch(locale, theme)
        openCounter(projectName)
        val repeat = await(hasText(label(R.string.counter_repeat_label).uppercase())).getUnclippedBoundsInRoot()
        capture("first-$suffix")
        val list = await(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
        val initialStep =
            rule
                .onAllNodes(hasText(instruction))
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.boundsInRoot
        openEditor()
        rotate(true)
        field().performTouchInput { click() }
        rule.waitUntil(10_000) { keyboardVisible() }
        SystemClock.sleep(600)
        rule.waitForIdle()
        field().assertIsDisplayed()
        capture("typing-$suffix")
        field().performTextReplacement("Vaihda lankaa.")
        field().assertIsDisplayed().assertTextContains("Vaihda lankaa.")
        node(R.string.save).assertIsDisplayed().assertIsEnabled()
        rule.waitForIdle()
        capture("typed-$suffix")
        node(R.string.save).performTouchInput { click() }
        await(hasText("Vaihda lankaa."))
        rotate(false)
        capture("saved-$suffix")
        openEditor()
        val longText = (1..35).joinToString("\n") { "Kerros $it. Neulo vielä kaksi silmukkaa oikein." }
        field().performTextReplacement(longText)
        hideKeyboardIfShown()
        node(R.string.save).performClick()
        await(hasText(longText))
        assertEquals(longText, project(id).nextStep)
        await(hasText(label(R.string.show_more))).assertIsDisplayed()
        capture("long-counter-$suffix")
        checkFullInstruction(longText, suffix)
        reopenProjects()
        capture("long-card-$suffix")
        checkFullInstruction(longText)
        if (list.bottom - list.top >= 630.dp &&
            list.right - list.left >= 380.dp &&
            app.resources.configuration.fontScale <= 1f
        ) {
            assertTrue("Repeat above viewport: $repeat / $list", repeat.top >= list.top)
            val density = app.resources.displayMetrics.density
            val gap = list.bottom.value - requireNotNull(initialStep).bottom / density
            assertTrue("Gap below the instruction: $gap dp", gap >= 8.dp.value)
        }
    }

    private fun checkFullInstruction(
        text: String,
        suffix: String? = null,
    ) {
        val more = await(hasText(label(R.string.show_more)))
        more.performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size == 2 }
        if (suffix != null) capture("full-$suffix")
        pressBack()
        rule.waitUntil(10_000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().size == 1 }
    }

    @Test
    fun freeUserCreatesEditsCancelsRetriesAndCompletes() {
        val theme = requestedTheme()
        val suffix = theme.name.lowercase()
        val id = seed(projectName)
        launch(AppLanguage.FINNISH, theme)
        assertFalse(app.proManager.get().hasFeature(ProFeature.UNLIMITED_PROJECTS))
        capture("continue-empty-$suffix")
        openCounter(projectName)
        counterAction(hasText(label(R.string.next_step_add))).assertIsDisplayed()
        capture("counter-empty-$suffix")
        node(R.string.next_step_add).performClick()
        node(R.string.save).assertIsNotEnabled()
        node(R.string.next_step_complete).assertDoesNotExist()
        capture("form-empty-$suffix")

        field().performTextReplacement(" \n ")
        node(R.string.save).assertIsNotEnabled()
        field().performTextReplacement(instruction)
        node(R.string.save).assertIsEnabled()
        hideKeyboardIfShown()
        capture("form-create-$suffix")
        node(R.string.save).performClick()
        counterAction(hasText(instruction)).assertIsDisplayed()
        capture("counter-saved-$suffix")
        reopenProjects()
        await(hasText(instruction)).assertIsDisplayed()
        capture("continue-a-$suffix")

        openCounter(projectName)
        openEditor()
        field().performTextReplacement("Peruuta tämä")
        node(R.string.cancel).performClick()
        assertEquals(instruction, project(id).nextStep)
        openEditor()
        field().performTextReplacement("Peruuta myös tämä")
        hideKeyboardIfShown()
        pressBack()
        await(hasText(instruction)).assertIsDisplayed()
        assertEquals(instruction, project(id).nextStep)

        openEditor()
        node(R.string.save).assertIsEnabled()
        capture("form-edit-$suffix")
        field().performTouchInput { click() }
        rule.waitUntil("Samsung keyboard is visible", 10_000) { keyboardVisible() }
        SystemClock.sleep(600)
        capture("form-keyboard-$suffix")
        hideKeyboardIfShown()

        val revised = "Neulo yksi kerros.\nVaihda siniseen lankaan."
        field().performTextReplacement(revised)
        hideKeyboardIfShown()
        rotate(landscape = true)
        field().assertIsDisplayed().assertTextContains(revised)
        assertEquals(instruction, project(id).nextStep)
        capture("landscape-edit-$suffix")
        node(R.string.save).performClick()
        await(hasText(revised))
        assertEquals(revised, project(id).nextStep)
        counterAction(hasText(revised)).assertIsDisplayed()
        capture("landscape-counter-$suffix")
        rotate(landscape = false)
        await(hasText(revised)).assertIsDisplayed()

        openEditor()
        field().performTextReplacement("Tallennusvirheen aikana säilyvä luonnos")
        hideKeyboardIfShown()
        val sqlite = database.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE TRIGGER stage06_fail_write BEFORE UPDATE OF nextStep ON counter_projects " +
                "BEGIN SELECT RAISE(ABORT, 'test'); END",
        )
        try {
            node(R.string.save).performClick()
            await(hasText(label(R.string.next_step_write_failed)))
            field().assertIsDisplayed()
            assertEquals(revised, project(id).nextStep)
        } finally {
            sqlite.execSQL("DROP TRIGGER IF EXISTS stage06_fail_write")
        }
        node(R.string.save).performClick()
        await(hasText("Tallennusvirheen aikana säilyvä luonnos"))

        scenario?.close()
        startActivity()
        await(hasText("Tallennusvirheen aikana säilyvä luonnos")).assertIsDisplayed()
        openCounter(projectName)
        val clicks =
            listOf(
                R.string.counter_add_row to 87,
                R.string.counter_decrease_row to 86,
                R.string.counter_undo_last_change to 87,
                R.string.counter_undo_last_change to 86,
            )
        for ((action, count) in clicks) {
            await(hasContentDescription(label(action)) and isEnabled()).performClick()
            rule.waitUntil(10_000) { project(id).count == count }
            assertEquals("Tallennusvirheen aikana säilyvä luonnos", project(id).nextStep)
        }
        openEditor()
        field().performTextReplacement("Tätä ei tallenneta")
        hideKeyboardIfShown()
        node(R.string.next_step_complete).performClick()
        counterAction(hasText(label(R.string.next_step_add))).assertIsDisplayed()
        assertNull(project(id).nextStep)
        assertFalse(project(id).isCompleted)
        assertEquals(86, project(id).count)
        reopenProjects()
        await(hasContentDescription(continueLabel(projectName)))
        rule.onNodeWithText("Tallennusvirheen aikana säilyvä luonnos").assertDoesNotExist()
    }

    @Test
    fun continuePhotoUpdatesAndProjectSwitchesWithExistingRemindersAndSession() {
        val theme = requestedTheme()
        val suffix = theme.name.lowercase()
        val id = seed(projectName, nextStep = instruction)
        val crochet = "Virkattu kori"
        val crochetStep = "Virkkaa seuraava kierros ilman lisäyksiä."
        val other = seed(crochet, nextStep = crochetStep, crochet = true, updatedAt = 1)
        launch(AppLanguage.FINNISH, theme)
        val photos = photoRepository()
        val root = app.cacheDir
        val photoTag = rule.onNodeWithTag("continue-project-photo", useUnmergedTree = true)
        photoTag.assertDoesNotExist()
        val files = listOf("portrait.jpg", "landscape.jpg", "square.jpg").map { File(root, "stage06-input/$it") }
        if (args.getString("stage06Photos") == "true") check(files.all(File::isFile))
        if (files.all(File::isFile)) {
            val saved = mutableListOf<Long>()
            for (photo in files) {
                saved += runBlocking { photos.savePhoto(id, photo.toUri(), 86) }
                val latest = runBlocking { photos.getPhotosForProject(id).first().first() }
                assertEquals(saved.last(), latest.id)
                photoTag.assertEventuallyDisplayed()
                if (saved.size == 1) capture("continue-b-$suffix")
            }
            val (corruptFile, _) = ProgressPhotoStorage().createPhotoFile(app, id)
            corruptFile.writeText("This test file is not an image.")
            val broken =
                runBlocking {
                    database.progressPhotoDao().insert(
                        ProgressPhotoEntity(projectId = id, photoUri = corruptFile.toUri().toString(), rowNumber = 86),
                    )
                }
            rule.waitUntil(10_000) { runCatching { photoTag.assertDoesNotExist() }.isSuccess }
            runBlocking { database.progressPhotoDao().delete(broken) }
            check(corruptFile.delete())
            photoTag.assertEventuallyDisplayed()
            for (photoId in saved.asReversed()) {
                runBlocking {
                    photos.deletePhoto(photos.getPhotosForProject(id).first().first { it.id == photoId })
                }
                if (photoId != saved.first()) photoTag.assertEventuallyDisplayed()
            }
            rule.waitUntil(10_000) { runCatching { photoTag.assertDoesNotExist() }.isSuccess }
        }

        val count = project(id).count
        runBlocking {
            database.rowReminderDao().insert(
                RowReminderEntity(projectId = id, targetRow = count, message = "Mittaa työn leveys"),
            )
        }
        openCounter(projectName)
        counterAction(hasText(instruction)).assertIsDisplayed()
        capture("counter-reminder-$suffix")
        reopenProjects()
        val longName = "Pitkä villatakki helmineuleella ja leveällä kauluksella"
        runBlocking {
            projects.updateName(id, longName, System.currentTimeMillis())
            repo.startSession(id)
        }
        await(hasContentDescription(continueLabel(longName)))
        capture("continue-session-$suffix")

        runBlocking { projects.updateCount(other, 24, System.currentTimeMillis() + 1_000) }
        await(hasText(crochetStep)).assertIsDisplayed()
        photoTag.assertDoesNotExist()
        capture("continue-crochet-$suffix")
        openCounter(crochet)
        counterAction(hasText(crochetStep)).assertIsDisplayed()
        capture("counter-no-target-$suffix")
        assertEquals(instruction, project(id).nextStep)
        assertEquals(crochetStep, project(other).nextStep)
    }

    @Test
    fun languageThemeAndOrientationLayout() {
        val requestedLanguage = args.getString("stage06Language")
        val languages =
            AppLanguage.entries.filter {
                it.languageTag != null && (requestedLanguage == null || it.languageTag == requestedLanguage)
            }
        for (locale in languages) {
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                val id = seed(projectName, nextStep = instruction)
                val photo = File(app.cacheDir, "stage06-input/portrait.jpg")
                val withPhoto = photo.isFile && locale in setOf(AppLanguage.GERMAN, AppLanguage.BRAZILIAN_PORTUGUESE)
                if (withPhoto) {
                    assertTrue(runBlocking { photoRepository().savePhoto(id, photo.toUri(), 86) } > 0L)
                }
                launch(locale, theme)
                if (withPhoto) {
                    rule.onNodeWithTag("continue-project-photo", useUnmergedTree = true).assertEventuallyDisplayed()
                }
                await(hasText(instruction)).assertIsDisplayed()
                capture("locale-${locale.languageTag}-${theme.name.lowercase()}-continue")
                openCounter(projectName)
                for (landscape in listOf(false, true)) {
                    rotate(landscape)
                    openEditor()
                    val save = node(R.string.save).assertIsDisplayed().assertIsEnabled()
                    val cancel = node(R.string.cancel).assertIsDisplayed()
                    val complete = node(R.string.next_step_complete).assertIsDisplayed()
                    val saveBounds = save.getUnclippedBoundsInRoot()
                    val completeBounds = complete.getUnclippedBoundsInRoot()
                    val orientation = if (landscape) "landscape" else "portrait"
                    val description = "${locale.languageTag} $theme $orientation"
                    val density = app.resources.displayMetrics.density
                    val minimumPixels = (48.dp.value * density).roundToInt()
                    val saveHeight = ((saveBounds.bottom - saveBounds.top).value * density).roundToInt()
                    val completeHeight = ((completeBounds.bottom - completeBounds.top).value * density).roundToInt()
                    val cancelBounds = cancel.getUnclippedBoundsInRoot()
                    assertTrue("$description cancel and save", cancelBounds.right <= saveBounds.left)
                    assertTrue("$description save and complete", saveBounds.bottom <= completeBounds.top)
                    assertTrue("$description save height $saveHeight px", saveHeight >= minimumPixels)
                    assertTrue("$description complete height $completeHeight px", completeHeight >= minimumPixels)
                    capture("locale-${locale.languageTag}-${theme.name.lowercase()}-$orientation")
                    cancel.performClick()
                }
                scenario?.close()
                scenario = null
                runBlocking { repo.deleteProject(id) }
            }
        }
    }

    private fun photoRepository(): ProgressPhotoRepository =
        ProgressPhotoRepository(
            database.progressPhotoDao(),
            ProgressPhotoStorage(),
            app,
            Dispatchers.IO,
            RoomDatabaseTransactionRunner(database),
        )

    private fun seed(
        name: String,
        nextStep: String? = null,
        crochet: Boolean = false,
        updatedAt: Long = System.currentTimeMillis(),
    ): Long =
        runBlocking {
            projects.insert(
                CounterProjectEntity(
                    name = name,
                    count = if (crochet) 24 else 86,
                    targetRows = if (crochet) null else 152,
                    nextStep = nextStep,
                    updatedAt = updatedAt,
                    secondaryCount = if (crochet) 0 else 2,
                    secondaryCounterUsed = !crochet,
                    stitchTrackingEnabled = !crochet,
                    stitchCount = if (crochet) null else 80,
                    craftType = if (crochet) CraftType.CROCHET.persistedValue else CraftType.KNITTING.persistedValue,
                    mainCounterLabelType =
                        if (crochet) {
                            MainCounterLabelType.ROUNDS.persistedValue
                        } else {
                            MainCounterLabelType.ROWS.persistedValue
                        },
                ),
            )
        }

    private fun launch(
        locale: AppLanguage,
        theme: ThemeMode,
    ) {
        language = locale
        runBlocking(Dispatchers.IO) {
            app.preferencesManager.get().setAppLanguage(locale)
            app.preferencesManager.get().setThemeMode(theme)
        }
        startActivity()
        rotate(false)
    }

    private fun startActivity() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        await(hasContentDescription(continueLabel(projectName)))
    }

    private fun rotate(landscape: Boolean) {
        val direction =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val configuration = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        requireNotNull(scenario).onActivity { it.requestedOrientation = direction }
        rule.waitUntil(10_000) {
            var matches = false
            requireNotNull(scenario).onActivity { matches = it.resources.configuration.orientation == configuration }
            matches
        }
        rule.waitForIdle()
    }

    private fun openCounter(name: String) {
        await(hasContentDescription(continueLabel(name))).performClick()
        await(hasScrollToIndexAction())
    }

    private fun openEditor() {
        counterAction(hasContentDescription(label(R.string.next_step_edit))).performClick()
        await(hasSetTextAction()).assertIsDisplayed()
    }

    private fun reopenProjects() {
        pressBack()
        await(hasContentDescription(continueLabel(projectName)))
    }

    private fun counterAction(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        val node = rule.onNode(matcher)
        val list = await(hasScrollToIndexAction())
        repeat(2) {
            if (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
                list.performTouchInput { swipeUp(startY = height * 0.85f, endY = height * 0.58f, durationMillis = 500) }
            }
        }
        if (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) {
            list.performScrollToKey("counter-hero-reveal-gap")
        }
        return await(matcher).performScrollTo()
    }

    private fun await(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        rule.waitUntil(10_000) { rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        return rule.onNode(matcher)
    }

    private fun SemanticsNodeInteraction.assertEventuallyDisplayed() {
        rule.waitUntil(10_000) { runCatching { assertIsDisplayed() }.isSuccess }
    }

    private fun keyboardVisible(): Boolean = shell("dumpsys input_method").contains("mInputShown=true")

    private fun hideKeyboardIfShown() {
        if (keyboardVisible()) {
            pressBack()
            rule.waitUntil(5_000) { !keyboardVisible() }
        }
    }

    private fun field() = await(hasSetTextAction())

    private fun node(id: Int) = rule.onNodeWithText(label(id))

    private fun label(id: Int) = app.localizedTestContext(requireNotNull(language.languageTag)).getString(id)

    private fun continueLabel(name: String) =
        app
            .localizedTestContext(requireNotNull(language.languageTag))
            .getString(R.string.project_continue_content_description, name)

    private fun project(id: Long) = runBlocking { requireNotNull(projects.getProject(id)) }

    private fun requestedTheme() = args.getString("stage06Theme")?.let(ThemeMode::valueOf) ?: ThemeMode.LIGHT

    private fun capture(name: String) = captureClosedTestingEvidence("stage06-$name")
}
