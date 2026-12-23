package com.finnvek.knittools.ui.screens.counterhistory

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.icu.text.BreakIterator
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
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
import com.finnvek.knittools.data.local.ActiveSessionEntity
import com.finnvek.knittools.data.local.CounterHistoryEntity
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.ProgressPhotoEntity
import com.finnvek.knittools.data.local.ProjectCounterEntity
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterChange
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.repository.ActiveSessionCompletionChoice
import com.finnvek.knittools.repository.ProgressPhotoRepository
import com.finnvek.knittools.repository.ProjectCompletionResult
import com.finnvek.knittools.ui.TestContentSplashRule
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date
import kotlin.math.abs

class CountRecoveryRuntimeTest {
    @get:Rule(order = 0)
    val splash = TestContentSplashRule()

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    private val app: App = ApplicationProvider.getApplicationContext()
    private val database get() = app.database.get()
    private val projects get() = database.counterProjectDao()
    private val photos get() = database.progressPhotoDao()
    private val repository get() =
        EntryPointAccessors
            .fromApplication(
                app,
                WidgetEntryPoint::class.java,
            ).counterRepository()
    private val photoRepository
        get() =
            ProgressPhotoRepository(
                photos,
                ProgressPhotoStorage(),
                app,
                Dispatchers.IO,
                RoomDatabaseTransactionRunner(database),
            )
    private val fixtureFiles = mutableListOf<File>()
    private var generatedInput: File? = null
    private val input by lazy {
        val supplied = args.getString("photoFixture")
        if (supplied != null) {
            File(app.cacheDir, supplied).also { check(it.isFile) { "Photo fixture missing: $supplied" } }
        } else {
            File(app.cacheDir, "stage07b-input.jpg").takeIf(File::isFile) ?: generatePhotoFixture()
        }
    }
    private val args get() = InstrumentationRegistry.getArguments()
    private var scenario: ActivityScenario<MainActivity>? = null
    private var language = AppLanguage.FINNISH
    private var originalAppearance: AppPreferences? = null
    private val zone get() = ZoneId.systemDefault()
    private val name = "Syysneule"
    private val caption = "Hihan kavennukset alkavat"

    @Before
    fun setUp() {
        check(ProPolicyTestControl.isActive && app.packageName == "com.finnvek.knittools.activepolicytest")
        runBlocking(Dispatchers.IO) {
            originalAppearance =
                app.preferencesManager
                    .get()
                    .preferences
                    .first()
            ProPolicyTestControl.reset()
            database.clearAllTables()
            app.onboardingStateRepository.get().dismissWelcome()
            app.preferencesManager.get().dismissPrivacyUpdate()
        }
    }

    @After
    fun closeActivity() {
        try {
            scenario?.close()
        } finally {
            try {
                originalAppearance?.let { appearance ->
                    runBlocking(Dispatchers.IO) {
                        val sessions = database.sessionDao()
                        sessions.getActiveSession()?.let { sessions.deleteActiveSession(it.sessionToken) }
                        val preferences = app.preferencesManager.get()
                        check(preferences.setAppLanguage(appearance.appLanguage))
                        preferences.setThemeMode(appearance.themeMode)
                    }
                }
            } finally {
                fixtureFiles.forEach { file -> if (file.exists()) check(file.delete()) }
                generatedInput?.let { check(it.delete()) }
            }
        }
    }

    private fun generatePhotoFixture(): File {
        val file = File.createTempFile("count-recovery-", ".jpg", app.cacheDir)
        generatedInput = file
        val width = 360
        val height = 480
        val pixels =
            IntArray(width * height) { index ->
                val x = index % width
                val y = index / width
                Color.rgb(x * 255 / width, y * 255 / height, (x / 24 * 31 + y / 32 * 19) % 256)
            }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    @Test
    fun historyMenuEvidence() {
        val theme = args.getString("stage08aTheme")?.let(ThemeMode::valueOf) ?: ThemeMode.LIGHT
        val suffix = theme.name.lowercase()
        val id = seed(name, 45)
        val taken = at(17, 18, 36)
        fixturePhoto(id, 42, caption, taken)
        runBlocking(Dispatchers.IO) {
            repeat(3) { index -> event(id, 42 + index, 43 + index, at(17, 18, 42 + index)) }
        }
        val otherName = "Toinen neule"
        seed(otherName, 900, updatedAt = System.currentTimeMillis() - 60_000)
        launch(AppLanguage.FINNISH, theme)
        openCounter(name)
        captureHistoryMenu("counter-$suffix")
        val before = snapshot(id)
        description(R.string.project_actions_title).performClick()
        await(hasText(label(R.string.counter_history_title))).performScrollTo().assertHasClickAction()
        val hint = await(hasText(recoveryHintLabel()), unmerged = true)
        captureHistoryMenu("menu-$suffix")
        hint.performTouchInput { doubleClick() }
        await(hasText(label(R.string.count_recovery_title)))
        await(hasText(name)).assertIsDisplayed()
        captureHistoryMenu("history-$suffix")
        openComparison()
        assertCount(45)
        await(hasText(label(R.string.photo_count_label_format, number(42)))).assertIsDisplayed()
        await(hasText(caption)).assertIsDisplayed()
        await(hasContentDescription(label(R.string.count_recovery_open_photo))).assertIsDisplayed()
        captureHistoryMenu("comparison-$suffix")
        pressBack()
        await(hasText(label(R.string.count_recovery_title)))
        pressBack()
        await(hasContentDescription(label(R.string.project_actions_title)))
        await(hasText(name)).assertIsDisplayed()
        captureHistoryMenu("return-$suffix")
        assertEquals(before, snapshot(id))

        pressBack()
        openCounter(otherName)
        description(R.string.project_actions_title).performClick()
        await(hasText(label(R.string.counter_history_title))).performScrollTo().assertHasClickAction()
        compose.onNode(hasText(recoveryHintLabel())).assertDoesNotExist()
        captureHistoryMenu("no-photo-$suffix")
        pressBack()
        await(hasContentDescription(label(R.string.project_actions_title)))
        pressBack()
        await(hasContentDescription(label(R.string.project_continue_content_description, otherName)))
        pressBack()
        openCounter(name)
        description(R.string.project_actions_title).performClick()
        await(hasText(recoveryHintLabel()))
        await(hasText(label(R.string.counter_history_title)), unmerged = true).performTouchInput { click() }
        await(hasText(label(R.string.count_recovery_title)))
    }

    private fun recoveryHintLabel(): String = label(R.string.counter_history_recovery_hint)

    private fun captureHistoryMenu(name: String) {
        captureClosedTestingEvidence("stage08a-$name")
        if (args.getString("stage08aRecording") == "true") SystemClock.sleep(1_300)
    }

    @Test
    fun historyMenuHintFollowsTheActualComparisonPhoto() {
        val id = seed(name, 45)
        launch(AppLanguage.FINNISH, ThemeMode.LIGHT)
        openCounter(name)
        description(R.string.project_actions_title).performClick()
        await(hasText(label(R.string.counter_history_title))).assertHasClickAction()
        assertMenuHint(false)

        val taken = at(17, 18, 36)
        val equalReading = fixturePhoto(id, 45, null, taken)
        assertMenuHint(true)
        val higherReading = fixturePhoto(id, 50, caption, taken + 1)
        assertMenuHint(true)
        val zero = fixturePhoto(id, 0, null, taken + 2)
        assertMenuHint(false)
        runBlocking(Dispatchers.IO) { photos.delete(zero) }
        assertMenuHint(true)

        val corrupt = fixturePhoto(id, 42, caption, taken + 3, broken = true)
        assertMenuHint(false)
        pressBack()
        openHistoryFromCounter()
        openComparison()
        text(R.string.count_recovery_image_unavailable).assertIsDisplayed()
        pressBack()
        pressBack()
        runBlocking(Dispatchers.IO) { photos.delete(corrupt) }
        description(R.string.project_actions_title).performClick()
        assertMenuHint(true)

        val missing =
            runBlocking(Dispatchers.IO) {
                List(6) { index ->
                    photos.insert(
                        ProgressPhotoEntity(
                            projectId = id,
                            photoUri = File(app.cacheDir, "stage08a-missing-$index.jpg").toUri().toString(),
                            rowNumber = 42,
                            createdAt = taken + 100 + index,
                        ),
                    )
                }
            }
        runBlocking(Dispatchers.IO) { assertEquals(higherReading, photoRepository.findLatestComparisonPhoto(id)?.id) }
        assertMenuHint(true)
        await(hasText(label(R.string.counter_history_title))).performClick()
        await(hasText(label(R.string.count_recovery_title)))
        openComparison()
        await(hasContentDescription(label(R.string.count_recovery_open_photo))).assertIsDisplayed()
        text(R.string.photo_count_label_format, number(50)).assertIsDisplayed()
        pressBack()
        pressBack()
        description(R.string.project_actions_title).performClick()
        runBlocking(Dispatchers.IO) {
            photos.deleteByIds(listOf(equalReading, higherReading))
        }
        assertMenuHint(false)
        await(hasText(label(R.string.counter_history_title))).assertHasClickAction()
        runBlocking(Dispatchers.IO) { assertEquals(missing.toSet(), photos.getAllPhotosOnce().map { it.id }.toSet()) }
    }

    private fun assertMenuHint(visible: Boolean) {
        val hint = hasText(recoveryHintLabel())
        compose.waitUntil(10_000) { compose.onAllNodes(hint).fetchSemanticsNodes().isNotEmpty() == visible }
    }

    @Test
    fun historyMenuLayoutInTwelveLanguagesTwoThemesAndBothOrientations() {
        val id = seed(name, 45)
        fixturePhoto(id, 42, caption, at(17, 18, 36))
        for (locale in AppLanguage.entries.filter { it.languageTag != null }) {
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                launch(locale, theme)
                openCounter(name)
                for (landscape in listOf(false, true)) {
                    rotate(landscape)
                    description(R.string.project_actions_title).performClick()
                    val orientation = if (landscape) "landscape" else "portrait"
                    val suffix = "${locale.languageTag}-${theme.name.lowercase()}-$orientation"
                    verifyHistoryMenuLayout(suffix)
                    if (locale in listOf(AppLanguage.FINNISH, AppLanguage.GERMAN, AppLanguage.BRAZILIAN_PORTUGUESE) &&
                        (landscape || locale != AppLanguage.FINNISH)
                    ) {
                        captureClosedTestingEvidence("stage08a-menu-$suffix")
                    }
                    val session = await(hasText(label(R.string.work_session_start))).performScrollTo()
                    session.assertIsDisplayed().assertHasClickAction()
                    if (locale == AppLanguage.FINNISH && landscape) {
                        captureClosedTestingEvidence("stage08a-end-$suffix")
                    }
                    pressBack()
                }
                scenario?.close()
                scenario = null
            }
        }
    }

    private fun verifyHistoryMenuLayout(suffix: String) {
        val titleLabel = label(R.string.counter_history_title)
        val hintLabel = recoveryHintLabel()
        val row = await(hasText(titleLabel) and hasText(hintLabel)).performScrollTo().assertHasClickAction()
        val title = await(hasText(titleLabel), unmerged = true)
        val hint = await(hasText(hintLabel), unmerged = true)
        val chevron = compose.onNodeWithTag("counter-history-chevron", useUnmergedTree = true)
        val neighboringRow = await(hasText(label(R.string.counters)), unmerged = true)
        assertTextLayout(title)
        assertTextLayout(hint)
        val titleBounds = title.getUnclippedBoundsInRoot()
        val hintBounds = hint.getUnclippedBoundsInRoot()
        val arrow = chevron.getUnclippedBoundsInRoot()
        assertEquals(suffix, titleBounds.left.value, hintBounds.left.value, 1f)
        assertEquals(suffix, neighboringRow.getUnclippedBoundsInRoot().left.value, titleBounds.left.value, 1f)
        assertTrue(suffix, titleBounds.bottom <= hintBounds.top)
        assertTrue(suffix, hintBounds.right <= arrow.left)
        assertTrue(suffix, abs((arrow.top + arrow.bottom - titleBounds.top - hintBounds.bottom).value) <= 2f)
        assertFalse(hint.fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
        assertEquals(1, compose.onAllNodes(hasText(hintLabel) and hasClickAction()).fetchSemanticsNodes().size)
        val rowBounds = row.getUnclippedBoundsInRoot()
        assertTrue(rowBounds.bottom - rowBounds.top >= 48.dp)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            2,
            Bundle().apply {
                putString("stage08aLayout", suffix)
                putString("stage08aBoundsDp", "row=$rowBounds; title=$titleBounds; hint=$hintBounds; chevron=$arrow")
            },
        )
    }

    @Test
    fun demoShowsExactEventsAndEnlargesSameImage() {
        val theme = args.getString("stage07bTheme")?.let(ThemeMode::valueOf) ?: ThemeMode.LIGHT
        val suffix = theme.name.lowercase()
        val id = seed(name, 45)
        val taken = at(17, 18, 36)
        fixturePhoto(id, 42, caption, taken)
        runBlocking(Dispatchers.IO) {
            listOf(16, 24, 32, 42, 48, 55).forEachIndexed { index, minute ->
                event(id, 39 + index, 40 + index, at(17, 18, minute))
            }
        }
        launch(AppLanguage.FINNISH, theme)
        openCounter(name)
        openHistoryFromCounter()
        val source = list()
        val before = visibleEventDescriptions()
        capture("history-$suffix")
        openComparison()
        assertCount(45)
        text(R.string.photo_count_label_format, number(42)).assertIsDisplayed()
        await(hasText(caption)).assertIsDisplayed()
        text(R.string.count_recovery_increase, "3").assertIsDisplayed()
        val order = visibleEventDescriptions()
        assertEquals(3, order.size)
        for ((index, minute) in listOf(42, 48, 55).withIndex()) {
            assertTrue(order[index].contains("18.$minute") || order[index].contains("18:$minute"))
            assertTrue(order[index].contains((42 + index).toString()) && order[index].contains((43 + index).toString()))
        }
        await(hasContentDescription(label(R.string.count_recovery_open_photo))).assertIsDisplayed()
        capture("comparison-$suffix")

        openPhoto()
        val viewport = compose.onNodeWithTag("photo-viewport")
        compose.waitUntil(10_000) { sample(viewport.captureToImage()).distinct().size > 20 }
        val fitted = sample(viewport.captureToImage())
        capture("viewer-$suffix")
        assertNoGalleryActions()
        repeat(3) {
            viewport.performTouchInput {
                pinch(
                    start0 = center - Offset(width * 0.07f, 0f),
                    end0 = center - Offset(width * 0.44f, 0f),
                    start1 = center + Offset(width * 0.07f, 0f),
                    end1 = center + Offset(width * 0.44f, 0f),
                )
            }
        }
        assertTrue(fitted != sample(viewport.captureToImage()))
        val corners = mutableSetOf<List<Int>>()
        for (point in listOf(Offset(1f, 1f), Offset(-1f, 1f), Offset(-1f, -1f), Offset(1f, -1f))) {
            repeat(5) {
                viewport.performTouchInput {
                    val movement = Offset(width * 0.43f * point.x, height * 0.43f * point.y)
                    down(center - movement)
                    moveTo(center + movement)
                    up()
                }
            }
            corners += sample(viewport.captureToImage())
        }
        assertEquals(4, corners.size)
        viewport.performTouchInput { doubleClick() }
        assertEquals(fitted, sample(viewport.captureToImage()))
        rotate(true)
        description(R.string.count_recovery_close_photo).assertIsDisplayed()
        compose
            .onNode(
                hasText(label(R.string.photo_count_label_format, number(42))) and hasAnyAncestor(isDialog()),
            ).assertIsDisplayed()
        capture("viewer-landscape-$suffix")
        pressBack()
        assertCount(45)
        capture("comparison-landscape-$suffix")
        rotate(false)
        openPhoto()
        description(R.string.count_recovery_close_photo).performClick()
        assertCount(45)
        pressBack()
        await(hasText(label(R.string.counter_history_title)))
        source.assertIsDisplayed()
        assertEquals(before, visibleEventDescriptions())
        description(R.string.back).performClick()
        await(hasContentDescription(label(R.string.counter_add_row)))
    }

    @Test
    fun correctionDemoSavesAndUndoesThroughTheRealScreen() {
        val theme = args.getString("stage07cTheme")?.let(ThemeMode::valueOf) ?: ThemeMode.LIGHT
        val suffix = theme.name.lowercase()
        val id = seed(name, 45)
        val other = seed("Toinen työ", 900, updatedAt = System.currentTimeMillis() - 60_000)
        val now = ZonedDateTime.now(zone)
        val sampleHour =
            if (now.toLocalTime() > LocalTime.of(18, 56)) now.withHour(18) else now.minusHours(1)
        val times =
            listOf(32, 36, 42, 48, 55).map { minute ->
                sampleHour
                    .withMinute(minute)
                    .withSecond(0)
                    .withNano(0)
                    .toInstant()
                    .toEpochMilli()
            }
        fixturePhoto(id, 42, caption, times[1])
        fixturePhoto(other, 899, "Toisen työn kuva", System.currentTimeMillis())
        runBlocking(Dispatchers.IO) {
            repository.updateProjectStepSize(id, 3)
            linkedCounter(id, "Hiha", 8)
            linkedCounter(id, "Raita", 2)
            linkedCounter(id, "Erillinen", 80, linked = false)
            event(id, 41, 42, times[0])
            times.drop(2).forEachIndexed { index, time -> event(id, 42 + index, 43 + index, time) }
        }
        val before = snapshot(id)
        val otherBefore = snapshot(other)
        launch(AppLanguage.FINNISH, theme)
        ProPolicyTestControl.setPurchased(false)
        val policy = app.proManager.get()
        compose.waitUntil(15_000) { policy.initialStateReady.value }
        assertFalse(policy.proState.value.isPro)
        assertFalse(policy.hasFeature(ProFeature.UNLIMITED_PROJECTS))
        openCounter(name)
        openHistoryFromCounter()
        if (args.getString("stage07cRecording") == "true") {
            correctionRecordingSignal("start")
            android.os.SystemClock.sleep(1_500)
        }
        openComparison()
        assertCount(45)
        openPhoto()
        assertNoGalleryActions()
        pressBack()
        val edit = label(R.string.count_correction_title)
        showText(edit).assertIsDisplayed()
        captureCorrection("entry-$suffix")
        if (args.getString("stage07cRecording") != "true") {
            showText(edit).performClick()
            correctionField().performClick().performTextReplacement("")
            text(R.string.save).assertIsNotEnabled()
            correctionField().performTextReplacement("40")
            rotate(true)
            correctionField().performScrollTo().performClick()
            compose.waitForIdle()
            android.os.SystemClock.sleep(1_000)
            captureCorrection("keyboard-$suffix")
            text(R.string.save).assertIsDisplayed()
            text(R.string.cancel).assertIsDisplayed()
            val clamped = label(R.string.counter_history_transition, number(2), number(0))
            await(hasText(clamped)).performScrollTo().assertIsDisplayed()
            text(R.string.save).assertIsDisplayed()
            text(R.string.cancel).assertIsDisplayed()
            captureCorrection("keyboard-review-$suffix")
            pressBack()
            rotate(false)
            await(hasText(clamped)).performScrollTo().assertIsDisplayed()
            captureCorrection("clamp-$suffix")
            text(R.string.cancel).performClick()
            assertEquals(before, snapshot(id))
        }

        showText(edit).performClick()
        description(R.string.count_correction_plus).performClick()
        description(R.string.count_correction_plus).performClick()
        description(R.string.count_correction_minus).performClick()
        text(R.string.counter_history_transition, number(45), number(46)).assertIsDisplayed()
        description(R.string.count_correction_plus).performClick()
        text(R.string.counter_history_transition, number(45), number(47)).assertIsDisplayed()
        text(R.string.counter_history_transition, number(8), number(10)).assertIsDisplayed()
        text(R.string.counter_history_transition, number(2), number(4)).assertIsDisplayed()
        captureCorrection("preview-$suffix")
        text(R.string.save).performClick()
        waitForCorrectionWrite(id, 47)
        val undo = label(R.string.count_correction_undo)
        showText(undo).assertIsDisplayed()
        showText(label(R.string.count_correction_saved)).assertIsDisplayed()
        assertCount(47)
        showText(undo).assertIsDisplayed()
        captureCorrection("saved-$suffix")
        val saved = snapshot(id)
        assertEquals(47, saved.project?.count)
        assertEquals(3, saved.project?.stepSize)
        assertEquals(listOf(10, 4, 80), saved.counters.map { it.count })
        assertEquals(before.history, saved.history.filter { it.action != "correction" })
        val correction = saved.history.single { it.action == "correction" }
        assertEquals(45, correction.previousValue)
        assertEquals(47, correction.newValue)
        assertEquals(before.photos, saved.photos)
        assertEquals(before.imageHashes, saved.imageHashes)
        assertEquals(otherBefore, snapshot(other))
        openPhoto()
        pressBack()
        showText(undo).performClick()
        waitForCorrectionWrite(id, 45)
        showText(edit).assertIsDisplayed()
        assertCount(45)
        showText(edit).assertIsDisplayed()
        captureCorrection("undone-$suffix")
        correctionRecordingSignal("stop")
        val undone = snapshot(id)
        assertEquals(before.project?.copy(updatedAt = undone.project?.updatedAt ?: 0), undone.project)
        assertEquals(before.copy(project = undone.project), undone)
        assertEquals(otherBefore, snapshot(other))
        InstrumentationRegistry.getInstrumentation().sendStatus(
            2,
            Bundle().apply { putString("stage07cReadback", "45/8/2/42/4 -> 47/10/4/42/5 -> 45/8/2/42/4") },
        )
        pressBack()
        await(hasText(label(R.string.counter_history_title)))
        pressBack()
        await(hasContentDescription(label(R.string.counter_step_increase, 3, label(R.string.main_counter_rows))))
    }

    @Test
    fun undoWarnsBeforeClearingNewStitchesAndRejectsStaleConfirmation() {
        val theme = args.getString("stage07cTheme")?.let(ThemeMode::valueOf) ?: ThemeMode.LIGHT
        val id = seed(name, 45)
        val photo = fixturePhoto(id, 42, caption, System.currentTimeMillis() - 60_000)
        runBlocking(Dispatchers.IO) {
            assertTrue(repository.updateProjectStitchCount(id, 30, enableTracking = true))
            linkedCounter(id, "Hiha", 8)
            val source = requireNotNull(repository.observeCountRecovery(id).first()?.correctionSource)
            assertTrue(repository.correctMainCounter(source, 47))
            repeat(7) { assertTrue(repository.applyStitchChange(id, true)) }
            val history = requireNotNull(projects.getLatestHistory(id))
            assertFalse(repository.undoCountCorrection(id, photo, history.id, 47))
            assertFalse(repository.undoCountCorrection(id, photo, history.id, 47, confirmedStitches = 6))
        }
        val before = snapshot(id)
        assertEquals(7, before.project?.currentStitch)
        assertEquals(47, before.project?.count)
        assertEquals(10, before.counters.single().count)
        launch(AppLanguage.FINNISH, theme)
        openCounter(name)
        openHistoryFromCounter()
        openComparison()
        val undo = label(R.string.count_correction_undo)
        val warning = label(R.string.count_correction_undo_stitches, number(7))
        showText(undo).performClick()
        await(hasText(warning)).assertIsDisplayed()
        captureCorrection("undo-stitches-${theme.name.lowercase()}")
        text(R.string.cancel).performClick()
        compose.waitForIdle()
        assertEquals(before, snapshot(id))
        showText(undo).performClick()
        await(hasText(warning)).assertIsDisplayed()
        pressBack()
        compose.waitForIdle()
        assertEquals(before, snapshot(id))
        showText(undo).performClick()
        await(hasText(warning)).assertIsDisplayed()
        text(R.string.confirm).performClick()
        waitForCorrectionWrite(id, 45)
        showText(label(R.string.count_correction_title)).assertIsDisplayed()
        val after = snapshot(id)
        assertEquals(0, after.project?.currentStitch)
        assertEquals(8, after.counters.single().count)
        assertEquals(before.photos, after.photos)
        assertTrue(after.history.isEmpty())
    }

    @Test
    fun correctionRoomTransactionRejectsStaleInputsAndRollsBackAPartialWrite() {
        runBlocking(Dispatchers.IO) {
            val id =
                projects.insert(
                    CounterProjectEntity(
                        name = "Correction",
                        count = 45,
                        stepSize = 5,
                        targetRows = 30,
                        stitchTrackingEnabled = true,
                        stitchCount = 30,
                        currentStitch = 7,
                        notes = "Keep",
                        nextStep = "Keep this too",
                    ),
                )
            val other = projects.insert(CounterProjectEntity(name = "Correction", count = 45))
            val first = linkedCounter(id, "Same name", 8)
            val second = linkedCounter(id, "Same name", 2)
            linkedCounter(id, "Independent", 11, linked = false)
            database.projectCounterDao().insert(
                ProjectCounterEntity(
                    projectId = id,
                    name = "Repeat",
                    sortOrder = 99,
                    counterType = ProjectCounterType.REPEAT_SECTION.persistedValue,
                    repeatStartRow = 1,
                    repeatEndRow = 10,
                    totalRepeats = 8,
                ),
            )
            fixturePhoto(id, 0, null, System.currentTimeMillis() - 60_000)
            val photo = fixturePhoto(id, 42, caption, System.currentTimeMillis() - 30_000)
            assertTrue(repository.applyWidgetCountChange(id, true))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            projects.updateCurrentStitch(id, 7, System.currentTimeMillis())

            suspend fun current() = requireNotNull(repository.observeCountRecovery(id).first()?.correctionSource)
            val outdated = current()
            database.projectCounterDao().updateCount(second, 3)
            assertFalse(repository.correctMainCounter(outdated, 40))
            database.projectCounterDao().updateCount(second, 2)
            assertFalse(repository.correctMainCounter(outdated.copy(projectId = other), 40))
            assertFalse(repository.correctMainCounter(outdated, 45))
            assertFalse(repository.correctMainCounter(outdated, -1))

            val db: SupportSQLiteDatabase = database.openHelper.writableDatabase
            repository.startSession(other)
            db.execSQL("UPDATE active_sessions SET startZoneId = 'Invalid/Zone'")
            val otherSession = requireNotNull(database.sessionDao().getActiveSession())
            assertTrue(repository.correctMainCounter(current(), 46))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertEquals(otherSession, database.sessionDao().getActiveSession())
            database.sessionDao().deleteActiveSession(otherSession.sessionToken)

            projects.updateCurrentStitch(id, 7, System.currentTimeMillis())
            repository.startSession(id)
            val source = current()
            val before = snapshot(id)
            db.execSQL(
                "CREATE TRIGGER correction_test_failure BEFORE INSERT ON counter_history " +
                    "WHEN NEW.action = 'correction' BEGIN SELECT RAISE(ABORT, 'fixture failure'); END",
            )
            try {
                repository.correctMainCounter(source, 40)
                fail("The injected database failure was not raised")
            } catch (failure: android.database.sqlite.SQLiteException) {
                assertTrue(failure.message.orEmpty().contains("fixture failure"))
            } finally {
                db.execSQL("DROP TRIGGER correction_test_failure")
            }
            assertEquals(before, snapshot(id))
            assertEquals(listOf(3, 0), source.linkedPreview(40))
            assertTrue(repository.correctMainCounter(source, 40))
            assertFalse(repository.correctMainCounter(source, 40))
            assertEquals(3, database.projectCounterDao().getCounter(first)?.count)
            assertEquals(0, database.projectCounterDao().getCounter(second)?.count)
            assertEquals(0, projects.getProject(id)?.currentStitch)
            val correction = requireNotNull(projects.getLatestHistory(id))
            assertEquals("correction", correction.action)
            val newlyLinked = linkedCounter(id, "New", 17)
            assertTrue(repository.undoCountCorrection(id, photo, correction.id, 40))
            assertFalse(repository.undoCountCorrection(id, photo, correction.id, 40))
            assertEquals(8, database.projectCounterDao().getCounter(first)?.count)
            assertEquals(2, database.projectCounterDao().getCounter(second)?.count)
            assertEquals(17, database.projectCounterDao().getCounter(newlyLinked)?.count)

            assertTrue(repository.correctMainCounter(current(), 47))
            val older = requireNotNull(projects.getLatestHistory(id))
            assertTrue(repository.applyWidgetCountChange(id, true))
            assertTrue(repository.applyWidgetCountChange(id, false))
            assertFalse(repository.undoCountCorrection(id, photo, older.id, 47))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertEquals(45, projects.getProject(id)?.count)
            assertEquals(45, projects.getProject(other)?.count)

            assertTrue(repository.correctMainCounter(current(), 0))
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertEquals(45, projects.getProject(id)?.count)
            database.projectCounterDao().updateCount(first, Int.MAX_VALUE - 1)
            assertTrue(repository.correctMainCounter(current(), Int.MAX_VALUE))
            assertEquals(Int.MAX_VALUE, database.projectCounterDao().getCounter(first)?.count)
            assertTrue(repository.applyMainCounterChange(id, MainCounterChange.Undo))
            assertEquals(Int.MAX_VALUE - 1, database.projectCounterDao().getCounter(first)?.count)
            val stale = current()
            photos.delete(photo)
            assertFalse(repository.correctMainCounter(stale, 47))
            val archivedTarget = current()
            assertEquals(0, archivedTarget.photoReading)
            val pending =
                repository.completeProjectWithSessionChoice(
                    projectId = id,
                    choice = null,
                ) as ProjectCompletionResult.NeedsActiveSessionChoice
            val completion =
                repository.completeProjectWithSessionChoice(
                    projectId = id,
                    choice = ActiveSessionCompletionChoice.DISCARD,
                    expectedSession = pending.session,
                )
            assertTrue(completion is ProjectCompletionResult.CompletedNow)
            assertFalse(repository.correctMainCounter(archivedTarget, 47))
        }
    }

    @Test
    fun correctionLayoutsAcrossLanguagesThemesAndOrientations() {
        val longName = "Pitkä tilkkupeitto isoäidinneliöistä ja leveästä reunuksesta"
        val id = seed(longName, 2_000_000_008, custom = true)
        val taken = System.currentTimeMillis() - 60_000
        fixturePhoto(id, 2_000_000_001, caption, taken)
        runBlocking(Dispatchers.IO) {
            linkedCounter(id, "Hihansuun ja olkapään pitkät kavennukset", 2_000_000_002)
            linkedCounter(id, "Raita", 2)
            event(id, 2_000_000_001, 2_000_000_008, taken + 30_000)
        }
        val filter = args.getString("stage07cLanguage")
        val languages =
            AppLanguage.entries.filter {
                it.languageTag != null &&
                    (filter == null || it.languageTag == filter)
            }
        for (locale in languages) {
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                launch(locale, theme)
                openCounter(longName)
                openHistoryFromCounter()
                for (landscape in listOf(false, true)) {
                    rotate(landscape)
                    openComparison()
                    openPhoto()
                    pressBack()
                    val orientation = if (landscape) "landscape" else "portrait"
                    val suffix = "${locale.languageTag}-${theme.name.lowercase()}-$orientation"
                    val edit = label(R.string.count_correction_title)
                    val action = showText(edit).assertHasClickAction()
                    val bounds = action.getUnclippedBoundsInRoot()
                    assertTrue(bounds.bottom - bounds.top >= 48.dp)
                    assertTextLayout(compose.onNode(hasText(edit), useUnmergedTree = true))
                    action.performClick()
                    description(R.string.count_correction_plus).performScrollTo().performClick()
                    val count = label(R.string.counter_history_transition, number(2_000_000_008), number(2_000_000_009))
                    assertTextLayout(await(hasText(count)).performScrollTo(), singleLine = true)
                    val longLabel = "Hihansuun ja olkapään pitkät kavennukset"
                    assertTextLayout(await(hasText(longLabel)).performScrollTo())
                    if (locale in listOf(AppLanguage.GERMAN, AppLanguage.BRAZILIAN_PORTUGUESE)) {
                        captureCorrection("layout-$suffix")
                    }
                    text(R.string.save).performClick()
                    waitForCorrectionWrite(id, 2_000_000_009)
                    val undo = label(R.string.count_correction_undo)
                    showText(undo).assertHasClickAction()
                    assertTextLayout(compose.onNode(hasText(undo), useUnmergedTree = true))
                    showText(undo).performClick()
                    waitForCorrectionWrite(id, 2_000_000_008)
                    showText(edit).assertIsDisplayed()
                    pressBack()
                    await(hasText(label(R.string.counter_history_title)))
                    InstrumentationRegistry.getInstrumentation().sendStatus(
                        2,
                        Bundle().apply { putString("stage07cLayout", suffix) },
                    )
                }
                scenario?.close()
                scenario = null
            }
        }
    }

    private fun waitForCorrectionWrite(
        id: Long,
        count: Int,
    ) {
        compose.waitUntil(10_000) { runBlocking(Dispatchers.IO) { projects.getProject(id)?.count == count } }
        compose.waitUntil(10_000) { compose.onAllNodes(hasText(label(R.string.save))).fetchSemanticsNodes().isEmpty() }
    }

    private fun correctionRecordingSignal(state: String) {
        if (args.getString("stage07cRecording") == "true") {
            InstrumentationRegistry.getInstrumentation().sendStatus(
                2,
                Bundle().apply { putString("stage07cRecording", state) },
            )
        }
    }

    private fun correctionField() = await(hasContentDescription(label(R.string.count_correction_new_reading)))

    private fun captureCorrection(name: String) = captureClosedTestingEvidence("stage07c-$name")

    private suspend fun linkedCounter(
        id: Long,
        name: String,
        count: Int,
        linked: Boolean = true,
    ): Long =
        database.projectCounterDao().insert(
            ProjectCounterEntity(projectId = id, name = name, count = count, linkedToMainCounter = linked),
        )

    @Test
    fun freeUserFollowsRealCounterWritesAndReadingDoesNotMutateData() {
        val id = seed(name, 42)
        val otherName = "Toinen neule"
        val other = seed(otherName, 900, updatedAt = System.currentTimeMillis() - 60_000)
        launch(AppLanguage.FINNISH, ThemeMode.LIGHT)
        ProPolicyTestControl.setPurchased(false)
        val policy = app.proManager.get()
        compose.waitUntil(15_000) { policy.initialStateReady.value }
        assertFalse(policy.proState.value.isPro)
        assertFalse(policy.hasFeature(ProFeature.UNLIMITED_PROJECTS))
        openCounter(name)
        openHistoryFromCounter()
        openComparison()
        text(R.string.count_recovery_no_photo).assertIsDisplayed()
        capture("no-photo")
        pressBack()
        pressBack()
        val saved = runBlocking(Dispatchers.IO) { photoRepository.savePhoto(id, input.toUri(), 42, caption) }
        assertTrue(saved > 0)
        runBlocking(Dispatchers.IO) { repository.startSession(id) }
        openHistoryFromCounter()
        openComparison()
        text(R.string.count_recovery_no_events).assertIsDisplayed()
        capture("no-history")
        pressBack()
        pressBack()

        repeat(3) {
            description(R.string.counter_add_row).performClick()
            val count = 43 + it
            compose.waitUntil(10_000) { runBlocking(Dispatchers.IO) { projects.getProject(id)?.count == count } }
        }
        fixturePhoto(other, 899, caption, System.currentTimeMillis() + 30_000)
        runBlocking(Dispatchers.IO) { event(other, 899, 900, System.currentTimeMillis() + 60_000) }
        val before = snapshot(id)
        assertNotNull(before.activeSession)
        assertEquals(3, before.history.size)
        openHistoryFromCounter()
        openComparison()
        assertCount(45)
        openPhoto()
        pressBack()
        pressBack()
        description(R.string.back).performClick()
        assertEquals(before, snapshot(id))
        pressBack()
        showText(otherName).performClick()
        description(R.string.project_actions_title).assertIsDisplayed()
        runBlocking(Dispatchers.IO) { repository.archiveProject(other, 900) }
        showText(label(R.string.counter_history_title)).performClick()
        openComparison()
        assertCount(900)
        text(R.string.photo_count_label_format, number(899)).assertIsDisplayed()
        text(R.string.count_correction_title).assertDoesNotExist()
        captureCorrection("completed-read-only")
        openPhoto()
        runBlocking(
            Dispatchers.IO,
        ) { photoRepository.deletePhoto(photoRepository.getPhotosForProject(other).first().single()) }
        await(hasText(label(R.string.count_recovery_no_photo))).performScrollTo().assertIsDisplayed()
        description(R.string.count_recovery_close_photo).assertDoesNotExist()
        runBlocking(Dispatchers.IO) { repository.deleteProject(other) }
        await(hasText(label(R.string.all_projects)))
        assertEquals(before, snapshot(id))
    }

    @Test
    fun blankLongAndUndecodablePhotosAcrossDates() {
        val id = seed(name, 0, custom = true)
        val taken = at(17, 18, 36)
        val zeroId = fixturePhoto(id, 0, "  ", taken)
        val longCaption = (1..22).joinToString("\n") { "$it. Tarkista hihan molemmat kavennukset." }
        runBlocking(Dispatchers.IO) {
            event(id, 15, 30, at(18, 18, 42), "manual")
            event(id, 30, 0, at(19, 18, 42), "reset")
        }
        launch(AppLanguage.FINNISH, ThemeMode.LIGHT)
        openCounter(name)
        openHistoryFromCounter()
        openComparison()
        assertCount(0)
        openPhoto()
        text(R.string.photo_count_label_format, number(0)).assertDoesNotExist()
        pressBack()
        showText(label(R.string.counter_history_reset), unmerged = true).assertIsDisplayed()
        val date = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale(), "yMMMd"), locale())
        showText(date.format(Date(at(19, 18, 42)))).assertIsDisplayed()
        val bad = fixturePhoto(id, 200, caption, taken + 200, broken = true)
        list().performScrollToIndex(0)
        showText(label(R.string.count_recovery_image_unavailable)).assertIsDisplayed()
        description(R.string.count_recovery_open_photo).assertDoesNotExist()
        text(R.string.photo_count_label_format, number(200)).assertIsDisplayed()
        text(R.string.count_correction_title).assertDoesNotExist()
        capture("unavailable")
        runBlocking(Dispatchers.IO) { photos.delete(bad) }
        val longId = fixturePhoto(id, 42, longCaption, taken + 300)
        openPhoto()
        rotate(true)
        val captionScroll = await(hasText(longCaption) and hasAnyAncestor(isDialog()), unmerged = true)
        assertWholeVisibleCaption(captionScroll)
        capture("long-caption-landscape")
        val range = captionScroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(range.maxValue() > 0f)
        captionScroll.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            assertTrue(scroll(0f, range.maxValue()))
        }
        compose.waitUntil(5_000) { range.value() >= range.maxValue() - 1f }
        description(R.string.count_recovery_close_photo).assertIsDisplayed()
        capture("long-caption-end")
        runBlocking(Dispatchers.IO) { photos.delete(longId) }
        val close = hasContentDescription(label(R.string.count_recovery_close_photo))
        compose.waitUntil(10_000) { compose.onAllNodes(close).fetchSemanticsNodes().isEmpty() }
        rotate(false)
        openPhoto()
        runBlocking(Dispatchers.IO) { photos.delete(zeroId) }
        await(hasText(label(R.string.count_recovery_no_photo))).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun comparisonAvailabilityDoesNotDeleteMissingPhotoMetadata() {
        runBlocking(Dispatchers.IO) {
            val local = Room.inMemoryDatabaseBuilder(app, KnitToolsDatabase::class.java).build()
            try {
                val id = local.counterProjectDao().insert(CounterProjectEntity(name = name, count = 42))
                val dao = local.progressPhotoDao()
                val repo =
                    ProgressPhotoRepository(
                        dao,
                        ProgressPhotoStorage(),
                        app,
                        Dispatchers.IO,
                        RoomDatabaseTransactionRunner(local),
                    )
                val missing = File(app.cacheDir, "stage07b-missing.jpg")
                check(!missing.exists())
                val photoId =
                    dao.insert(
                        ProgressPhotoEntity(
                            projectId = id,
                            photoUri = missing.toUri().toString(),
                            rowNumber = 42,
                            createdAt = at(17, 18, 36),
                        ),
                    )
                assertTrue(repo.observeComparisonPhotos(id).first().isEmpty())
                assertEquals(photoId, dao.getAllPhotosOnce().single().id)
            } finally {
                local.close()
            }
        }
    }

    @Test
    fun textLayoutOnSamsungInTwelveLanguagesTwoThemesAndBothOrientations() {
        val filter = args.getString("stage07bLanguage")
        val name = "Pitkä tilkkupeitto isoäidinneliöistä ja leveästä reunuksesta"
        val id = seed(name, 2_000_000_008, crochet = true)
        val taken = at(17, 18, 36)
        fixturePhoto(id, 2_000_000_001, caption, taken)
        val historyId =
            runBlocking(Dispatchers.IO) {
                event(id, 2_000_000_001, 2_000_000_008, at(18, 18, 42))
                projects
                    .observeCounterHistory(id)
                    .first()
                    .single()
                    .id
            }
        for (locale in AppLanguage.entries.filter {
            it.languageTag != null &&
                (filter == null || it.languageTag == filter)
        }) {
            for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                launch(locale, theme)
                openCounter(name)
                openHistoryFromCounter()
                for (landscape in listOf(false, true)) {
                    rotate(landscape)
                    val orientation = if (landscape) "landscape" else "portrait"
                    val suffix = "${locale.languageTag}-${theme.name.lowercase()}-$orientation"
                    val button = showText(label(R.string.count_recovery_title)).assertHasClickAction()
                    val buttonBounds = button.getUnclippedBoundsInRoot()
                    assertTrue(buttonBounds.bottom - buttonBounds.top >= 48.dp)
                    assertTextLayout(
                        compose.onNode(hasText(label(R.string.count_recovery_title)), useUnmergedTree = true),
                    )
                    if (locale == AppLanguage.GERMAN ||
                        locale == AppLanguage.BRAZILIAN_PORTUGUESE
                    ) {
                        capture("action-$suffix")
                    }
                    button.performClick()
                    val count = number(2_000_000_008)
                    assertTextLayout(showText(count), singleLine = true)
                    assertTextLayout(showText(name))
                    assertTextLayout(showText(caption))
                    assertTextLayout(showText(label(R.string.photo_count_label_format, number(2_000_000_001))))
                    if (locale == AppLanguage.GERMAN ||
                        locale == AppLanguage.BRAZILIAN_PORTUGUESE
                    ) {
                        capture("layout-$suffix")
                    }
                    val transition = label(R.string.counter_history_transition, number(2_000_000_001), count)
                    list().performScrollToKey(historyId)
                    assertTextLayout(showText(transition, unmerged = true), singleLine = true)
                    assertTextLayout(showText(label(R.string.count_recovery_compare_crochet)))
                    InstrumentationRegistry.getInstrumentation().sendStatus(
                        2,
                        Bundle().apply { putString("stage07bLayout", suffix) },
                    )
                    pressBack()
                    await(hasText(label(R.string.counter_history_title)))
                }
                scenario?.close()
                scenario = null
            }
        }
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
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        rotate(false)
    }

    private fun rotate(landscape: Boolean) {
        val direction =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val configuration = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        requireNotNull(scenario).onActivity {
            it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            it.requestedOrientation = direction
        }
        compose.waitUntil(10_000) {
            var matches = false
            requireNotNull(scenario).onActivity { matches = it.resources.configuration.orientation == configuration }
            matches
        }
        requireNotNull(scenario).onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        compose.waitForIdle()
    }

    private fun openCounter(projectName: String) {
        val continueAction = hasContentDescription(label(R.string.project_continue_content_description, projectName))
        await(continueAction or hasText(projectName))
        if (compose.onAllNodes(continueAction).fetchSemanticsNodes().isEmpty()) {
            showText(projectName).performClick()
        }
        await(continueAction).performScrollTo().performClick()
        await(hasContentDescription(label(R.string.project_actions_title)))
    }

    private fun openHistoryFromCounter() {
        description(R.string.project_actions_title).performClick()
        await(hasText(label(R.string.counter_history_title))).performClick()
        await(hasText(label(R.string.count_recovery_title)))
    }

    private fun openComparison() {
        showText(label(R.string.count_recovery_title)).performClick()
        await(hasText(label(R.string.count_recovery_current)))
    }

    private fun openPhoto() {
        val matcher = hasContentDescription(label(R.string.count_recovery_open_photo))
        list().performScrollToNode(hasText(label(R.string.count_recovery_latest_photo).uppercase(locale())))
        await(matcher).performScrollTo().performClick()
        await(hasContentDescription(label(R.string.count_recovery_close_photo))).assertIsDisplayed()
    }

    private fun assertNoGalleryActions() {
        text(R.string.share_photo).assertDoesNotExist()
        text(R.string.delete_photo).assertDoesNotExist()
    }

    private fun assertCount(count: Int) = showText(number(count)).assertIsDisplayed()

    private fun label(
        res: Int,
        vararg arguments: Any,
    ) = app.localizedTestContext(requireNotNull(language.languageTag)).getString(res, *arguments)

    private fun locale() = java.util.Locale.forLanguageTag(requireNotNull(language.languageTag))

    private fun number(count: Int) = NumberFormat.getIntegerInstance(locale()).format(count)

    private fun description(res: Int) = compose.onNode(hasContentDescription(label(res)))

    private fun text(
        res: Int,
        vararg args: Any,
    ) = compose.onNode(hasText(label(res, *args)))

    private fun list() = await(hasScrollToIndexAction())

    private fun showText(
        value: String,
        unmerged: Boolean = false,
    ): SemanticsNodeInteraction {
        val matcher = hasText(value)
        val result = compose.onNode(matcher, useUnmergedTree = unmerged)
        if (compose.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isEmpty()) {
            list().performScrollToNode(matcher)
        }
        return result.performScrollTo()
    }

    private fun await(
        matcher: SemanticsMatcher,
        unmerged: Boolean = false,
    ): SemanticsNodeInteraction {
        compose.waitUntil(
            10_000,
        ) { compose.onAllNodes(matcher, useUnmergedTree = unmerged).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNode(matcher, useUnmergedTree = unmerged)
    }

    private fun visibleEventDescriptions(): List<String> =
        compose
            .onAllNodes(
                SemanticsMatcher("history event") {
                    it.config
                        .getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
                        .any { description -> description.startsWith(label(R.string.counter_history_increase) + ".") }
                },
            ).fetchSemanticsNodes()
            .sortedBy { it.boundsInRoot.top }
            .flatMap {
                it.config[SemanticsProperties.ContentDescription]
            }

    private fun assertTextLayout(
        node: SemanticsNodeInteraction,
        singleLine: Boolean = false,
    ) {
        node.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val text = layout.layoutInput.text.text
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val offset =
            if (layout.layoutInput.style.textAlign == TextAlign.Center) {
                (layout.multiParagraph.width - layout.size.width) / 2f
            } else {
                0f
            }
        val detail = "${language.languageTag}: $text in $bounds, layout ${layout.size}"
        assertFalse(detail, layout.multiParagraph.didExceedMaxLines)
        assertEquals(detail, text.trimEnd().length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        if (singleLine) assertEquals(detail, 1, layout.lineCount)
        val lineBreaks = BreakIterator.getLineInstance(locale()).apply { setText(text) }
        for (line in 0 until layout.lineCount) {
            assertFalse(detail, layout.isLineEllipsized(line))
            assertTrue(detail, layout.getLineLeft(line) - offset >= -1f)
            assertTrue(detail, layout.getLineRight(line) - offset <= bounds.width + 1f)
            assertTrue(detail, layout.getLineBottom(line) <= bounds.height + 1f)
            val lineEnd = layout.getLineEnd(line)
            assertTrue("$detail, invalid line break at $lineEnd", lineBreaks.isBoundary(lineEnd))
        }
    }

    private fun assertWholeVisibleCaption(node: SemanticsNodeInteraction) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val height = node.fetchSemanticsNode().boundsInRoot.height
        assertTrue((0 until layout.lineCount).any { kotlin.math.abs(layout.getLineBottom(it) - height) <= 2f })
    }

    private fun capture(name: String) = captureClosedTestingEvidence("stage07b-$name")

    private fun sample(image: ImageBitmap): List<Int> {
        val pixels = image.toPixelMap()
        return (1..8).flatMap { x ->
            (1..8).map { y -> pixels[image.width * x / 9, image.height * y / 9].hashCode() }
        }
    }

    private fun at(
        day: Int,
        hour: Int,
        minute: Int,
    ): Long =
        LocalDate
            .of(2026, 12, day)
            .atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()

    private fun seed(
        name: String,
        count: Int,
        custom: Boolean = false,
        crochet: Boolean = false,
        updatedAt: Long = System.currentTimeMillis(),
    ): Long =
        runBlocking(Dispatchers.IO) {
            projects.insert(
                CounterProjectEntity(
                    name = name,
                    count = count,
                    notes = "Test notes",
                    nextStep = "Test next step",
                    updatedAt = updatedAt,
                    currentPatternPage = 2,
                    readingLineFollowCurrentRow = false,
                    craftType = if (crochet) CraftType.CROCHET.persistedValue else CraftType.KNITTING.persistedValue,
                    mainCounterLabelType =
                        when {
                            custom -> MainCounterLabelType.CUSTOM
                            crochet -> MainCounterLabelType.ROUNDS
                            else -> MainCounterLabelType.ROWS
                        }.persistedValue,
                    mainCounterCustomLabel = if (custom) "Raportit" else null,
                ),
            )
        }

    private fun fixturePhoto(
        id: Long,
        count: Int,
        caption: String?,
        taken: Long,
        broken: Boolean = false,
    ): Long =
        runBlocking(Dispatchers.IO) {
            val (file, _) = ProgressPhotoStorage().createPhotoFile(app, id)
            fixtureFiles += file
            if (broken) file.writeText("Not an image") else input.copyTo(file, overwrite = true)
            photos.insert(
                ProgressPhotoEntity(
                    projectId = id,
                    photoUri = file.toUri().toString(),
                    rowNumber = count,
                    note = caption,
                    createdAt = taken,
                ),
            )
        }

    private suspend fun event(
        id: Long,
        before: Int,
        after: Int,
        time: Long,
        action: String = "increment",
    ) = projects.insertHistory(
        CounterHistoryEntity(
            projectId = id,
            action = action,
            previousValue = before,
            newValue = after,
            timestamp = time,
        ),
    )

    private fun snapshot(id: Long) =
        runBlocking(Dispatchers.IO) {
            val images = photoRepository.getPhotosForProject(id).first()
            ReadSnapshot(
                project = projects.getProject(id),
                history = projects.observeCounterHistory(id).first(),
                counters = database.projectCounterDao().getCountersForProject(id).first(),
                activeSession = database.sessionDao().getActiveSession(),
                photos = images,
                imageHashes =
                    images.map {
                        val file = File(requireNotNull(it.photoUri.toUri().path))
                        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).toList()
                    },
            )
        }

    private data class ReadSnapshot(
        val project: CounterProjectEntity?,
        val history: List<CounterHistoryEntity>,
        val counters: List<ProjectCounterEntity>,
        val activeSession: ActiveSessionEntity?,
        val photos: List<ProgressPhoto>,
        val imageHashes: List<List<Byte>>,
    )
}
