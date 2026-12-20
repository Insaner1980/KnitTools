package com.finnvek.knittools.ui.screens.pattern

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.PatternBookmarkEntity
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.domain.calculator.RowMarker
import com.finnvek.knittools.domain.calculator.parseMapping
import com.finnvek.knittools.domain.calculator.serializeMapping
import com.finnvek.knittools.domain.model.ProjectDocument
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.PatternAnnotationLayerRepository
import com.finnvek.knittools.repository.ProjectDocumentFileAvailability
import com.finnvek.knittools.repository.ProjectDocumentMutationResult
import com.finnvek.knittools.repository.ProjectDocumentRepository
import com.finnvek.knittools.repository.SavedPatternRepository
import com.finnvek.knittools.repository.StartSessionResult
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PatternNotesNavigationRuntimeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private lateinit var app: App
    private lateinit var database: KnitToolsDatabase
    private lateinit var repository: CounterRepository
    private lateinit var documents: ProjectDocumentRepository
    private lateinit var savedPatterns: SavedPatternRepository
    private var scenario: ActivityScenario<MainActivity>? = null
    private val projectIds = mutableListOf<Long>()
    private val fixtureFiles = mutableListOf<File>()
    private val savedPatternIds = mutableSetOf<Long>()
    private val suffix = UUID.randomUUID().toString().take(8)
    private val firstName = "Notes cardigan $suffix"
    private val secondName = "Notes pullover $suffix"
    private val primaryLabel = "Main instructions $suffix"
    private val secondaryLabel = "Sleeve chart $suffix"
    private val isNarrowLayout =
        InstrumentationRegistry.getArguments().getString("notesLayout") == "fi-320dp-font2"
    private lateinit var primary: ProjectDocument
    private lateinit var secondary: ProjectDocument
    private var previousTheme: ThemeMode? = null

    @Before
    fun setUp() {
        // Puhelimella sallitaan vain erillinen verkkoluvaton testipaketti.
        app = ApplicationProvider.getApplicationContext()
        if (app.packageName == "com.finnvek.knittools.notestest" ||
            app.packageName == "com.finnvek.knittools.activepolicytest"
        ) {
            check(
                app.checkSelfPermission(android.Manifest.permission.INTERNET) ==
                    android.content.pm.PackageManager.PERMISSION_DENIED,
            )
            check(
                app.checkSelfPermission("com.android.vending.BILLING") ==
                    android.content.pm.PackageManager.PERMISSION_DENIED,
            )
        } else {
            check(InstrumentationRegistry.getArguments().getString("notesNavigationIsolated") == "true")
            check(shell("getprop ro.kernel.qemu").trim() == "1")
            check(app.getSystemService(ConnectivityManager::class.java).activeNetwork == null)
        }
        database = app.database.get()
        repository = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val transactions = RoomDatabaseTransactionRunner(database)
        savedPatterns =
            SavedPatternRepository(
                database.savedPatternDao(),
                app,
                database.counterProjectDao(),
                transactions,
                Dispatchers.IO,
                database.projectDocumentDao(),
            )
        documents =
            ProjectDocumentRepository(
                database.projectDocumentDao(),
                database.counterProjectDao(),
                savedPatterns,
                PatternAnnotationLayerRepository(database.patternAnnotationLayerDao(), transactions),
                transactions,
                ProjectDocumentFileAvailability(app, Dispatchers.IO),
            )
        runBlocking(Dispatchers.IO) {
            val active = database.sessionDao().getActiveSession()
            check(active == null) { "Unexpected active session for project ${active?.projectId}" }
            InstrumentationRegistry.getArguments().getString("readerTheme")?.let { theme ->
                previousTheme =
                    app.preferencesManager
                        .get()
                        .preferences
                        .first()
                        .themeMode
                app.preferencesManager.get().setThemeMode(ThemeMode.valueOf(theme))
            }
            projectIds +=
                database.counterProjectDao().insert(
                    CounterProjectEntity(name = firstName, count = 72, notes = FIRST_NOTES, notesCreated = true),
                )
            projectIds +=
                database.counterProjectDao().insert(
                    CounterProjectEntity(name = secondName, count = 9, notes = SECOND_NOTES, notesCreated = true),
                )
            val sharedPdf = createPdf("sleeve")
            primary = addPdf(projectIds.first(), createPdf("main"), primaryLabel)
            secondary = addPdf(projectIds.first(), sharedPdf, secondaryLabel)
            addPdf(projectIds.last(), sharedPdf, secondaryLabel)
            documents.updateViewerState(
                projectIds.first(),
                secondary.id,
                if (isNarrowLayout) 2 else 0,
                "[]",
                true,
                0.63f,
                false,
                true,
                0.37f,
            )
            database.patternBookmarkDao().insert(
                PatternBookmarkEntity(
                    projectId = projectIds.first(),
                    documentKey = secondary.documentKey,
                    name = "Continue sleeve",
                    pageIndex = 2,
                    yFraction = 0.63f,
                    createdAt = 1L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        try {
            scenario?.close()
        } finally {
            try {
                if (::repository.isInitialized) {
                    runBlocking(Dispatchers.IO) {
                        try {
                            val active = database.sessionDao().getActiveSession()
                            if (active?.projectId in projectIds) {
                                repository.discardActiveSession(checkNotNull(active).sessionToken)
                            }
                            projectIds.forEach { repository.deleteProject(it) }
                            savedPatternIds.forEach { savedPatterns.deleteById(it) }
                        } finally {
                            previousTheme?.let { app.preferencesManager.get().setThemeMode(it) }
                        }
                    }
                }
            } finally {
                fixtureFiles.forEach { it.delete() }
            }
        }
    }

    @Test
    fun secondaryPdfReturnsAfterEditingRecreationAndRepeatedVisitsWithoutSharingNotes() {
        runBlocking(Dispatchers.IO) {
            assertTrue(repository.startSession(projectIds.first()) is StartSessionResult.Started)
        }
        launchAndOpenSecondary()
        val before = snapshot()
        openNotes(repeatActivation = true)
        assertEquals(FIRST_NOTES, editable().text.toString())
        setNotes(EDITED_NOTES)
        capture("editor")
        checkNotNull(scenario).recreate()
        waitUntil("restored note draft") { find { it.isEditable }?.text?.toString() == EDITED_NOTES }
        assertTrue(editable().performAction(AccessibilityNodeInfo.ACTION_CLICK))
        waitUntil("soft keyboard visible") { shell("dumpsys input_method").contains("mInputShown=true") }
        capture("editor-ime")

        // Ensimmäinen järjestelmän Back saa sulkea näppäimistön poistumatta editorista.
        systemBackFromEditor()
        assertSecondaryPage()
        assertEquals(EDITED_NOTES, persistedNotes(projectIds.first()))
        assertEquals(SECOND_NOTES, persistedNotes(projectIds.last()))
        assertPreserved(before)
        capture("returned-after-recreation")

        repeat(2) {
            openNotes()
            assertEquals(EDITED_NOTES, editable().text.toString())
            clickDescription(text(R.string.back))
            assertSecondaryPage()
            assertPreserved(before)
        }
        // Yksi Back riittää takaisin projektinäkymään: editorikohteita ei saa jäädä pinoon.
        clickDescription(text(R.string.back))
        waitFor { it.contentDescription?.toString() == text(R.string.project_actions_title) }
        clickDescription(text(R.string.back))
        openProjectDocument(secondName, secondaryLabel)
        openNotes(secondName)
        assertEquals(SECOND_NOTES, editable().text.toString())
        assertEquals(EDITED_NOTES, persistedNotes(projectIds.first()))
    }

    @Test
    fun calibrationRejectsTheSamePositionAndKeepsTheDraftUntilItIsCorrected() {
        val oldMapping = serializeMapping(listOf(RowMarker(1, 2, 0.9f), RowMarker(2, 2, 0.8f)))
        runBlocking(Dispatchers.IO) {
            val document = checkNotNull(documents.getDocument(secondary.id))
            assertTrue(documents.updateViewerStateInTransaction(document.copy(rowMapping = oldMapping)))
        }
        launchAndOpenSecondary()
        val before = calibrationDocument()
        val save = text(R.string.save)
        val success = text(R.string.pattern_calibration_saved_inactive)

        startCalibration("10")
        setNotes("10")
        clickText(save)
        waitForText(text(R.string.pattern_calibration_invalid_row))
        setNotes("20")
        clickText(save)
        val positionError = text(R.string.pattern_calibration_same_row_position)
        waitForText(positionError)
        assertNull(find { hasText(it, success) })
        assertEquals(before, calibrationDocument().copy(updatedAt = before.updatedAt))

        checkNotNull(scenario).recreate()
        waitForText(positionError)
        assertEquals("20", editable().text.toString())
        waitForText(text(R.string.pattern_calibration_last_row))
        val moveUp = text(R.string.pattern_reading_line_move_up)
        val handle = waitFor { node -> node.actionList.any { it.label?.toString() == moveUp } }
        assertTrue(handle.performAction(handle.actionList.first { it.label?.toString() == moveUp }.id))
        waitUntil("position error cleared after moving") { find { hasText(it, positionError) } == null }
        assertEquals(oldMapping, calibrationDocument().rowMapping)
        assertEquals("20", editable().text.toString())

        clickText(save)
        waitForText(success)
        val saved = calibrationDocument()
        assertEquals(
            listOf(
                RowMarker(10, before.currentPage, before.readingLineYFraction),
                RowMarker(20, saved.currentPage, saved.readingLineYFraction),
            ),
            parseMapping(saved.rowMapping).filter { it.row == 10 || it.row == 20 },
        )
        assertTrue(saved.readingLineYFraction < before.readingLineYFraction)
        assertTrue(!saved.readingLineFollowCurrentRow)

        startCalibration("30")
        setNotes("40")
        clickText(save)
        waitForText(positionError)
        clickText(text(R.string.cancel))
        assertNull(find { it.isEditable })
        assertEquals(saved.rowMapping, calibrationDocument().rowMapping)
        val count = runBlocking(Dispatchers.IO) { database.counterProjectDao().getProject(projectIds.first())?.count }
        assertEquals(72, count)
    }

    @Test
    fun calibrationAcceptsTheSameNormalizedPositionOnTwoPages() {
        launchAndOpenSecondary()
        val before = calibrationDocument()
        startCalibration("10")
        clickDescription(text(R.string.pattern_next_page))
        waitForPage(4)
        assertEquals(before.readingLineYFraction, calibrationDocument().readingLineYFraction)
        setNotes("20")
        clickText(text(R.string.save))
        waitForText(text(R.string.pattern_calibration_saved_inactive))
        assertEquals(
            listOf(
                RowMarker(10, before.currentPage, before.readingLineYFraction),
                RowMarker(20, before.currentPage + 1, before.readingLineYFraction),
            ),
            parseMapping(calibrationDocument().rowMapping),
        )
    }

    @Test
    fun landscapeCalibrationKeepsBothPointsAcrossKeyboardBackAndRotation() {
        launchAndOpenSecondary()
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        waitForPage(3)
        val before = calibrationDocument()
        openCalibration()
        val enterNumber = text(R.string.pattern_calibration_enter_number)
        waitForText(text(R.string.pattern_calibration_landscape_first))
        assertNull(find { it.isEditable })
        val pageButton = text(R.string.pattern_next_page)
        waitFor { it.contentDescription?.toString() == pageButton }

        clickText(enterNumber)
        waitUntil("numeric keyboard shown") { keyboardShown() }
        waitUntil("page controls hidden by the numeric keyboard") {
            find { it.contentDescription?.toString() == pageButton } == null
        }
        setNotes("10")
        shell("input keyevent KEYCODE_BACK")
        waitUntil("numeric keyboard dismissed") { !keyboardShown() }
        assertEquals("10", editable().text.toString())
        assertEquals(before.readingLineYFraction, calibrationDocument().readingLineYFraction)
        clickText(text(R.string.pattern_calibration_next))
        waitForText(text(R.string.pattern_calibration_landscape_second))
        waitFor { it.contentDescription?.toString() == pageButton }

        clickText(enterNumber)
        waitUntil("second numeric keyboard shown") { keyboardShown() }
        setNotes("10")
        clickText(text(R.string.save))
        waitForText(text(R.string.pattern_calibration_invalid_row))
        setNotes("20")
        clickText(text(R.string.save))
        val positionError = text(R.string.pattern_calibration_same_row_position)
        val retained = text(R.string.pattern_calibration_retained_row, "20")
        waitForText(positionError)
        waitForText(retained)
        waitForText(text(R.string.pattern_calibration_edit_number))
        assertNull(find { it.isEditable })
        assertEquals(before.rowMapping, calibrationDocument().rowMapping)

        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        waitForText(positionError)
        assertEquals("20", editable().text.toString())
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        waitForText(positionError)
        clickDescription(pageButton)
        waitForPage(4)
        waitForText(retained)
        waitUntil("position error clears after page change") { find { hasText(it, positionError) } == null }
        clickText(text(R.string.save))
        waitForText(text(R.string.pattern_calibration_saved_inactive))
        assertNull(find { hasText(it, retained) })
        assertEquals(
            listOf(
                RowMarker(10, before.currentPage, before.readingLineYFraction),
                RowMarker(20, before.currentPage + 1, before.readingLineYFraction),
            ),
            parseMapping(calibrationDocument().rowMapping),
        )
    }

    @Test
    fun landscapeCalibrationEditsTheRetainedNumberWithoutLosingTheFirstPoint() {
        launchAndOpenSecondary()
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        waitForPage(3)
        val before = calibrationDocument()
        val enter = text(R.string.pattern_calibration_enter_number)
        val edit = text(R.string.pattern_calibration_edit_number)
        val save = text(R.string.save)

        openCalibration()
        clickText(enter)
        setNotes("10")
        clickText(text(R.string.pattern_calibration_next))
        clickText(enter)
        setNotes("20")
        clickText(save)
        waitForText(text(R.string.pattern_calibration_retained_row, "20"))
        assertEquals(before.rowMapping, calibrationDocument().rowMapping)
        val evidence = InstrumentationRegistry.getArguments().getString("readerTheme") != null
        if (evidence) recordReaderLayout("position-error")

        clickDescription(text(R.string.pattern_next_page))
        waitForPage(4)
        if (evidence) recordReaderLayout("position-corrected")
        clickText(edit)
        waitUntil("numeric keyboard shown for editing") { keyboardShown() }
        assertEquals("20", editable().text.toString())
        if (evidence) recordReaderLayout("retained-number")
        setNotes("24")
        clickText(save)
        waitForText(text(R.string.pattern_calibration_saved_inactive))
        assertEquals(
            listOf(
                RowMarker(10, before.currentPage, before.readingLineYFraction),
                RowMarker(24, before.currentPage + 1, before.readingLineYFraction),
            ),
            parseMapping(calibrationDocument().rowMapping),
        )
        val count = runBlocking(Dispatchers.IO) { database.counterProjectDao().getProject(projectIds.first())?.count }
        assertEquals(72, count)

        openCalibration()
        waitForText(enter)
        assertNull(find { hasText(it, edit) })
        assertNull(find { hasText(it, text(R.string.pattern_calibration_retained_row, "24")) })
        clickText(text(R.string.cancel))
    }

    @Test
    fun landscapeCalibrationEditsLongNumbersAndSavesTheLatestText() {
        launchAndOpenSecondary()
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        openCalibration()
        val enter = text(R.string.pattern_calibration_enter_number)
        val next = text(R.string.pattern_calibration_next)
        val evidence = InstrumentationRegistry.getArguments().getString("readerTheme") != null
        if (evidence) recordReaderLayout("numeric-position")
        clickText(enter)
        waitUntil("numeric keyboard shown") { keyboardShown() }
        if (evidence) {
            automation.waitForIdle(500, 5_000)
            recordReaderLayout("numeric-focus")
        }

        fun select(
            start: Int,
            end: Int,
        ) {
            val selection =
                Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, start)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, end)
                }
            assertTrue(editable().performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection))
        }

        fun assertInput(value: String) {
            waitUntil("number $value") { editable().text?.toString().orEmpty() == value }
        }

        shell("input keyevent KEYCODE_DEL")
        assertInput("")
        shell("input text 0")
        assertInput("0")
        select(0, 1)
        shell("input text 123")
        assertInput("123")
        select(1, 1)
        shell("input text 9")
        assertInput("1923")
        shell("input keyevent KEYCODE_DEL")
        assertInput("123")
        select(1, 3)
        shell("input text 7")
        assertInput("17")
        setNotes("2147483648")
        setNotes("20a")
        select(0, 3)
        shell("input text 2147483647")
        assertInput("2147483647")
        select(2, 4)
        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        assertInput("2147483647")
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        assertInput("2147483647")
        val fieldBounds = Rect().also(editable()::getBoundsInScreen)
        shell("input tap ${fieldBounds.centerX()} ${fieldBounds.centerY()}")
        waitUntil("numeric keyboard reopened") { keyboardShown() }
        if (evidence) recordReaderLayout("numeric-maximum")
        clickText(next)
        clickDescription(text(R.string.pattern_next_page))
        waitForPage(4)
        clickText(enter)
        waitUntil("second numeric keyboard shown") { keyboardShown() }
        shell("input text 0")
        clickText(text(R.string.save))
        waitForText(text(R.string.pattern_calibration_saved_inactive))
        assertEquals(listOf(Int.MAX_VALUE, 0), parseMapping(calibrationDocument().rowMapping).map { it.row })
        val count = runBlocking(Dispatchers.IO) { database.counterProjectDao().getProject(projectIds.first())?.count }
        assertEquals(72, count)
    }

    private fun rotate(
        requested: Int,
        expected: Int,
    ) {
        checkNotNull(scenario).onActivity { it.requestedOrientation = requested }
        waitUntil("orientation $expected") {
            var orientation = Configuration.ORIENTATION_UNDEFINED
            checkNotNull(scenario).onActivity { orientation = it.resources.configuration.orientation }
            orientation == expected
        }
    }

    private fun keyboardShown(): Boolean = shell("dumpsys input_method").contains("mInputShown=true")

    private fun startCalibration(firstNumber: String) {
        openCalibration()
        setNotes(firstNumber)
        clickText(text(R.string.pattern_calibration_next))
    }

    private fun openCalibration() {
        val readingLineLabel = text(R.string.pattern_horizontal_reading_line)
        val handleAction = text(R.string.pattern_reading_line_move_up)
        click { node ->
            node.contentDescription?.toString() == readingLineLabel &&
                node.actionList.none { it.label?.toString() == handleAction }
        }
        clickText(text(R.string.pattern_calibrate_rows))
    }

    private fun calibrationDocument(): ProjectDocument =
        runBlocking(Dispatchers.IO) { checkNotNull(documents.getDocument(secondary.id)) }

    @Test
    fun libraryReaderOfTheSharedPdfDoesNotOfferProjectNotes() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        val before = snapshot()
        clickText(text(R.string.tab_library))
        clickText(text(R.string.saved_patterns_title))
        scrollToText(secondaryLabel)
        clickText(secondaryLabel)
        scrollToText(text(R.string.saved_pattern_detail_open_pattern))
        clickText(text(R.string.saved_pattern_detail_open_pattern))
        waitForText(secondaryLabel)
        clickDescription(text(R.string.more_options))
        assertNull(find(visibleOnly = false) { hasText(it, text(R.string.pattern_open_project_notes)) })
        capture("library-menu")
        assertPreserved(before)
    }

    @Test
    fun deletedSecondaryDocumentFallsBackWithoutRecreatingItOrStartingASession() {
        launchAndOpenSecondary()
        assertNull(runBlocking(Dispatchers.IO) { database.sessionDao().getActiveSession() })
        openNotes()
        runBlocking(Dispatchers.IO) {
            assertTrue(documents.remove(projectIds.first(), secondary.id) is ProjectDocumentMutationResult.Removed)
        }
        clickDescription(text(R.string.back))
        waitForText(primaryLabel)
        runBlocking(Dispatchers.IO) {
            assertNull(documents.getDocument(secondary.id))
            assertEquals(primary.id, documents.getPrimary(projectIds.first())?.id)
            assertEquals(72, database.counterProjectDao().getProject(projectIds.first())?.count)
            assertNull(database.sessionDao().getActiveSession())
        }
    }

    @Test
    fun deletedInitiatingProjectLeavesEditorWithoutWritingToTheOtherProject() {
        launchAndOpenSecondary()
        openNotes()
        runBlocking(Dispatchers.IO) { repository.deleteProject(projectIds.first()) }
        waitUntil("missing project editor closed") { find { it.isEditable } == null }
        assertEquals(SECOND_NOTES, persistedNotes(projectIds.last()))
        runBlocking(Dispatchers.IO) {
            assertNull(database.counterProjectDao().getProject(projectIds.first()))
            assertNull(database.sessionDao().getActiveSession())
        }
    }

    @Test
    fun visibleProjectPageControlsWorkBeforeAndAfterNotes() {
        assumeFalse("Page controls scenario starts on the first page", isNarrowLayout)
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        openProjectDocument(firstName, secondaryLabel)
        waitForPage(1)
        recordReaderLayout("project-first")
        physicalPageChange(next = true, expectedPage = 2)
        physicalPageChange(next = true, expectedPage = 3)
        assertReadablePdf()
        val before = snapshot()
        assertNull(before.activeToken)
        recordReaderLayout("project-third")
        openNotes()
        setNotes(EDITED_NOTES)
        physicalTapDescription(text(R.string.back))
        assertSecondaryPage()
        assertEquals(EDITED_NOTES, persistedNotes(projectIds.first()))
        assertPreserved(before)
        assertReadablePdf()
        recordReaderLayout("project-returned")
        physicalPageChange(next = true, expectedPage = 4)
        physicalPageChange(next = false, expectedPage = 3)
        physicalPageChange(next = false, expectedPage = 2)
        physicalPageChange(next = true, expectedPage = 3)
        // Sivunvaihdot päivittävät dokumentin aikaleiman normaalisti.
        assertPreserved(before, pageControlsUsed = true)
        // Työkalut näkyvät vain merkintätilassa, joka avataan yläpalkin Merkitse-toiminnosta.
        clickText(text(R.string.pattern_mark_up))
        scrollToText(text(R.string.pattern_annotation_tool_pen))
        assertReadablePdf()
        recordReaderLayout("project-tools-scrolled")
    }

    @Test
    fun visibleLibraryPageControlsKeepPdfUsable() {
        // CPD-OFF: Keep the complete Library navigation sequence beside this independent navigation assertion.
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        clickText(text(R.string.tab_library))
        clickText(text(R.string.saved_patterns_title))
        scrollToText(secondaryLabel)
        clickText(secondaryLabel)
        scrollToText(text(R.string.saved_pattern_detail_open_pattern))
        clickText(text(R.string.saved_pattern_detail_open_pattern))
        waitForPage(1)
        // CPD-ON
        recordReaderLayout("library-first")
        physicalPageChange(next = true, expectedPage = 2)
        physicalPageChange(next = true, expectedPage = 3)
        assertReadablePdf()
        recordReaderLayout("library-third")
        physicalPageChange(next = false, expectedPage = 2)
        assertNull(find { it.contentDescription?.toString() == text(R.string.counter_increase) })
        clickDescription(text(R.string.more_options))
        assertNull(find(visibleOnly = false) { hasText(it, text(R.string.pattern_open_project_notes)) })
    }

    private fun physicalPageChange(
        next: Boolean,
        expectedPage: Int,
    ) {
        physicalTapDescription(text(if (next) R.string.pattern_next_page else R.string.pattern_previous_page))
        waitForPage(expectedPage)
    }

    private fun physicalTapDescription(description: String) {
        var node: AccessibilityNodeInfo? = waitFor { it.contentDescription?.toString() == description }
        while (node != null && !node.isClickable) node = node.parent
        val target = checkNotNull(node)
        assertTrue(target.isEnabled)
        val bounds = Rect().also(target::getBoundsInScreen)
        val usable = usableWindowBounds()
        assertTrue("Control outside usable window: $description $bounds / $usable", usable.contains(bounds))
        val density = app.resources.displayMetrics.density
        assertTrue(
            "Touch target too small: $description $bounds",
            bounds.width() >= 47 * density && bounds.height() >= 47 * density,
        )
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEachIndexed { index, action ->
            val event =
                MotionEvent.obtain(
                    time,
                    time + index * 50L,
                    action,
                    bounds.exactCenterX(),
                    bounds.exactCenterY(),
                    0,
                )
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
        automation.waitForIdle(500, 5_000)
    }

    private fun usableWindowBounds(): Rect {
        var bounds = Rect()
        checkNotNull(scenario).onActivity { activity ->
            val decor = activity.window.decorView
            val origin = IntArray(2).also(decor::getLocationOnScreen)
            val insets =
                androidx.core.view.ViewCompat
                    .getRootWindowInsets(decor)
                    ?.getInsets(
                        androidx.core.view.WindowInsetsCompat.Type
                            .systemBars(),
                    )
            bounds = Rect(origin[0], origin[1], origin[0] + decor.width, origin[1] + decor.height)
            if (insets != null) {
                bounds.left += insets.left
                bounds.top += insets.top
                bounds.right -= insets.right
                bounds.bottom -= insets.bottom
            }
        }
        return bounds
    }

    private fun assertReadablePdf() {
        val pdf =
            waitFor {
                it.contentDescription?.toString() == secondaryLabel &&
                    it.className == "android.widget.ImageView"
            }
        val visible = Rect().also(pdf::getBoundsInScreen)
        assertTrue(visible.intersect(usableWindowBounds()))
        assertTrue(
            "PDF viewport is too short: $visible",
            visible.height() >= 120 * app.resources.displayMetrics.density,
        )
    }

    private fun recordReaderLayout(name: String) {
        capture(name)
        val layout = InstrumentationRegistry.getArguments().getString("notesLayout", "default")
        val folder = File(app.cacheDir, "pattern-notes-navigation")
        checkNotNull(scenario).onActivity { activity ->
            val config = activity.resources.configuration
            val decor = activity.window.decorView
            val origin = IntArray(2).also(decor::getLocationOnScreen)
            val windowBounds = Rect(origin[0], origin[1], origin[0] + decor.width, origin[1] + decor.height)
            val insets =
                androidx.core.view.ViewCompat
                    .getRootWindowInsets(decor)
                    ?.getInsets(
                        androidx.core.view.WindowInsetsCompat.Type
                            .systemBars(),
                    )
            File(folder, "$layout-$name.txt").writeText(
                "windowPx=$windowBounds; screenDp=${config.screenWidthDp}x${config.screenHeightDp}; " +
                    "density=${activity.resources.displayMetrics.density}; densityDpi=${config.densityDpi}; " +
                    "fontScale=${config.fontScale}; locale=${config.locales.toLanguageTags()}; " +
                    "systemInsetsPx=$insets; theme=${InstrumentationRegistry.getArguments().getString("readerTheme")}",
            )
        }
    }

    private fun launchAndOpenSecondary() {
        scenario = ActivityScenario.launch(Intent(app, MainActivity::class.java))
        openProjectDocument(firstName, secondaryLabel)
        if (!isNarrowLayout) {
            waitForPage(1)
            repeat(2) { index ->
                clickDescription(text(R.string.pattern_next_page))
                waitForPage(index + 2)
            }
        }
        assertSecondaryPage()
    }

    private fun openProjectDocument(
        projectName: String,
        documentLabel: String,
    ) {
        scrollToText(projectName)
        clickText(projectName)
        // Projektikortti avaa projektinäkymän, jonka Ohje ja dokumentit -osiossa dokumenttivalikko on.
        scrollToText(text(R.string.project_documents_manage))
        clickText(text(R.string.project_documents_manage))
        clickText(documentLabel)
        waitForText(documentLabel)
        waitFor { it.contentDescription?.toString() == text(R.string.more_options) }
    }

    private fun openNotes(
        projectName: String = firstName,
        repeatActivation: Boolean = false,
    ) {
        clickDescription(text(R.string.more_options))
        scrollToText(text(R.string.pattern_open_project_notes))
        capture("reader-menu")
        click(repeatActivation) { hasText(it, text(R.string.pattern_open_project_notes)) }
        // Projektin nimi on editorissa osiomerkkinä alkuperäisessä kirjoitusasussaan, yläpalkissa pelkkä Notes.
        waitForText(projectName)
        editable()
    }

    private fun systemBackFromEditor() {
        val keyboardVisible = shell("dumpsys input_method").contains("mInputShown=true")
        shell("input keyevent KEYCODE_BACK")
        if (keyboardVisible) {
            waitUntil("keyboard hidden") { !shell("dumpsys input_method").contains("mInputShown=true") }
            editable()
            shell("input keyevent KEYCODE_BACK")
        }
    }

    private fun assertSecondaryPage() {
        waitForText(secondaryLabel)
        waitForPage(3)
        assertNull(find { it.isEditable })
        assertEquals(2, runBlocking(Dispatchers.IO) { documents.getDocument(secondary.id)?.currentPage })
    }

    private fun persistedNotes(id: Long): String? =
        runBlocking(Dispatchers.IO) { database.counterProjectDao().getProject(id)?.notes }

    private data class Snapshot(
        val documents: List<ProjectDocument>,
        val activeToken: String?,
        val sessionCount: Long,
        val bookmarkAndAnnotationRows: List<List<String?>>,
    )

    private fun snapshot(): Snapshot =
        runBlocking(Dispatchers.IO) {
            Snapshot(
                documents.getDocuments(projectIds.first()),
                database.sessionDao().getActiveSession()?.sessionToken,
                database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM sessions").use {
                    check(it.moveToFirst())
                    it.getLong(0)
                },
                listOf("pattern_bookmarks", "pattern_annotations").flatMap { table ->
                    database.openHelper.readableDatabase.query("SELECT * FROM $table ORDER BY id").use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add((0 until cursor.columnCount).map(cursor::getString))
                        }
                    }
                },
            )
        }

    private fun assertPreserved(
        before: Snapshot,
        pageControlsUsed: Boolean = false,
    ) {
        val after = snapshot()
        val expected =
            if (pageControlsUsed) {
                before.copy(
                    documents =
                        before.documents.map { document ->
                            document.copy(updatedAt = after.documents.single { it.id == document.id }.updatedAt)
                        },
                )
            } else {
                before
            }
        assertEquals(expected, after)
        runBlocking(Dispatchers.IO) {
            assertEquals(primary.id, documents.getPrimary(projectIds.first())?.id)
            assertEquals(72, database.counterProjectDao().getProject(projectIds.first())?.count)
            assertEquals(9, database.counterProjectDao().getProject(projectIds.last())?.count)
        }
    }

    private suspend fun addPdf(
        projectId: Long,
        file: File,
        label: String,
    ): ProjectDocument {
        val result = documents.addImportedPdf(projectId, Uri.fromFile(file).toString(), label)
        val document = (result as ProjectDocumentMutationResult.Added).document
        document.savedPatternId?.let(savedPatternIds::add)
        return document
    }

    private fun createPdf(name: String): File {
        val file = File(app.filesDir, "pattern_pdfs/notes-navigation-$suffix-$name.pdf")
        check(file.parentFile?.mkdirs() == true || file.parentFile?.isDirectory == true)
        val pdf = PdfDocument()
        try {
            repeat(4) { index ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(600, 800, index + 1).create())
                page.canvas.drawText("$name page ${index + 1}", 40f, 100f, Paint().apply { textSize = 24f })
                pdf.finishPage(page)
            }
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
        fixtureFiles += file
        return file
    }

    private fun editable(): AccessibilityNodeInfo = waitFor { it.isEditable }

    private fun setNotes(value: String) {
        val arguments =
            Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
        assertTrue(editable().performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments))
        waitUntil("edited notes") { find { it.isEditable }?.text?.toString() == value }
    }

    private fun text(
        id: Int,
        vararg arguments: Any,
    ): String = app.getString(id, *arguments)

    private fun hasText(
        node: AccessibilityNodeInfo,
        value: String,
    ): Boolean =
        node.text
            ?.toString()
            ?.lineSequence()
            ?.any { it.equals(value, ignoreCase = true) } == true

    private fun waitForText(value: String) = waitFor { hasText(it, value) }

    private fun waitForPage(page: Int) {
        val label = text(R.string.pattern_page_indicator, page, 4)
        waitFor { hasText(it, label) || it.contentDescription?.toString() == label }
    }

    private fun clickText(value: String) = click { hasText(it, value) }

    private fun clickDescription(value: String) = click { it.contentDescription?.toString() == value }

    private fun click(
        repeatActivation: Boolean = false,
        matches: (AccessibilityNodeInfo) -> Boolean,
    ) {
        var node: AccessibilityNodeInfo? = waitFor(matches)
        while (node != null && !node.isClickable) node = node.parent
        assertTrue(checkNotNull(node).performAction(AccessibilityNodeInfo.ACTION_CLICK))
        if (repeatActivation) node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        automation.waitForIdle(500, 5_000)
    }

    private fun scrollToText(value: String) {
        automation.waitForIdle(500, 5_000)
        var direction = AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        waitUntil("scroll to $value") {
            if (find { hasText(it, value) } != null) {
                true
            } else {
                val scrollable = find { it.isScrollable }
                if (scrollable != null && scrollable.actionList.none { it.id == direction }) {
                    direction =
                        if (direction == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) {
                            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                        } else {
                            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                        }
                }
                scrollable?.performAction(direction)
                automation.waitForIdle(500, 5_000)
                false
            }
        }
    }

    private fun waitFor(matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        var result: AccessibilityNodeInfo? = null
        waitUntil("visible UI node") {
            result = find(matches = matches)
            result != null
        }
        return checkNotNull(result)
    }

    private fun find(
        visibleOnly: Boolean = true,
        matches: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            automation.clearCache()
        }
        val root = automation.rootInActiveWindow ?: return null

        fun visit(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if ((!visibleOnly || node.isVisibleToUser) && matches(node)) return node
            repeat(node.childCount) { index ->
                node.getChild(index)?.let { child -> visit(child)?.let { return it } }
            }
            return null
        }
        root.refresh()
        return visit(root)
    }

    private fun waitUntil(
        description: String,
        condition: () -> Boolean,
    ) {
        val deadline = SystemClock.uptimeMillis() + 10_000
        while (SystemClock.uptimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(50)
        }
        val root = automation.rootInActiveWindow
        val visibleText =
            buildList {
                fun collect(node: AccessibilityNodeInfo) {
                    if (node.packageName?.toString() != app.packageName) return
                    node.text?.let { add(it.toString()) }
                    node.contentDescription?.let { add(it.toString()) }
                    repeat(node.childCount) { node.getChild(it)?.let(::collect) }
                }
                root?.let(::collect)
            }
        if (root?.packageName?.toString() == app.packageName) capture("failure")
        throw AssertionError("Timed out: $description; visible: $visibleText")
    }

    private fun shell(command: String): String =
        automation.executeShellCommand(command).use {
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(it)
                .bufferedReader()
                .use { reader -> reader.readText() }
        }

    private fun capture(name: String) {
        val layout = InstrumentationRegistry.getArguments().getString("notesLayout", "default")
        val folder = File(app.cacheDir, "pattern-notes-navigation").apply { mkdirs() }
        val bitmap = checkNotNull(automation.takeScreenshot())
        File(folder, "$layout-$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    private companion object {
        const val FIRST_NOTES = "Left front: 72 rows finished. Next: chart row 5. Check armhole before continuing."
        const val SECOND_NOTES = "This project uses the same PDF but has its own notes."
        const val EDITED_NOTES = "Left front checked. Continue chart row 5 with the smaller needle."
    }
}
