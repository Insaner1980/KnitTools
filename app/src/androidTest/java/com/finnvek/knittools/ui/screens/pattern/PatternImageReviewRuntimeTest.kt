package com.finnvek.knittools.ui.screens.pattern

import android.app.Activity
import android.app.Application
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.DEFAULT_ARGS_KEY
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.ProjectDocumentEntity
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.setTestProStatus
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.pinchZoomIn
import com.finnvek.knittools.ui.screens.counter.CounterActivityTestFixture
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.atan2

class PatternImageReviewRuntimeTest : CounterActivityTestFixture() {
    private lateinit var importModel: PatternImageImportViewModel
    private var projectId = 0L
    private val sourceFiles = mutableListOf<File>()
    private var dark by mutableStateOf(false)
    private var language by mutableStateOf<String?>(null)

    @Before
    fun setUp() {
        check(app.packageName.endsWith(".activepolicytest"))
        setTestProStatus(ProStatus.PRO_PURCHASED)
        database = app.database.get()
        repository = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        projectId =
            runBlocking(Dispatchers.IO) {
                database.counterProjectDao().insert(CounterProjectEntity(name = "Pattern image review"))
            }
        val activity = rule.activity
        rule.runOnUiThread { showReview(activity) }
        rule.waitForIdle()
    }

    private fun showReview(activity: MainActivity) {
        activity.setContent {
            val model: PatternImageImportViewModel = hiltViewModel(key = patternImageImportViewModelKey(projectId))
            SideEffect { importModel = model }
            val localized = language?.let(activity::localizedTestContext) ?: activity
            CompositionLocalProvider(
                LocalResources provides localized.resources,
                LocalConfiguration provides localized.resources.configuration,
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    Surface(Modifier.fillMaxSize()) {}
                    PatternPickerSheet(
                        projectId = projectId,
                        savedPatterns = emptyList(),
                        canUseCameraScan = false,
                        proState = ProState(status = ProStatus.PRO_PURCHASED),
                        proAccessReady = true,
                        onSavedPatternSelected = {},
                        onDocumentSelected = { _, _, _ -> },
                        onImportFromRavelry = {},
                        onSeePro = {},
                        onDismiss = {},
                    )
                }
            }
        }
    }

    @After
    fun tearDown() {
        try {
            if (projectId > 0) {
                rule.runOnUiThread { rule.activity.setContent {} }
                runBlocking(Dispatchers.IO) { repository.deleteProject(projectId) }
            }
        } finally {
            sourceFiles.forEach { it.delete() }
            ProPolicyTestControl.reset()
        }
    }

    @Test
    fun visibleOrderAndRemovalDetermineTheRenderedPdfWhileOriginalsSurvive() {
        val green = makeSource(Color.GREEN)
        val red = makeSource(Color.RED, height = 750)
        val blue = makeSource(Color.BLUE, width = 400, height = 300)
        val initialSources = listOf(green, blue, red)
        val originalBytes = initialSources.associateWith(File::readBytes)
        stage(initialSources)

        val initial = pages()
        verifyThreePageControls(initial)
        stage(listOf(makeSource(Color.YELLOW)), expectedCount = 4)
        val list = rule.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(4)
        rule.onNodeWithText(text(R.string.pattern_page_indicator, 4, 4)).assertIsDisplayed()
        moveLater(4).assertIsNotEnabled()
        rule.onNodeWithText(text(R.string.pattern_image_create_pdf)).assertIsDisplayed()
        remove(4).performTouchInput { click() }
        list.performScrollToIndex(0)
        verifyThreePageControls(initial)

        moveLater(2).performTouchInput { click() }
        val ordered = listOf(initial[0], initial[2], initial[1])
        verifyThreePageControls(ordered)
        moveEarlier(3).performTouchInput { click() }
        verifyThreePageControls(initial)
        moveEarlier(3).performTouchInput { click() }
        verifyThreePageControls(ordered)

        openPreview(ordered[1], 2, 3)
        rule.waitUntil(5_000) { frame().contains(Color.RED) }
        closePreview()
        remove(2).performTouchInput { click() }
        viewer.assertDoesNotExist()
        assertEquals(listOf(initial[0], initial[1]), pages())
        rule.onNodeWithText(text(R.string.pattern_page_indicator, 2, 2)).assertIsDisplayed()
        rule.waitUntil(5_000) { !File(initial[2].stagedPath).exists() }

        createAndVerifyPdf(listOf(Color.GREEN, Color.BLUE))
        originalBytes.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
    }

    @Test
    fun reorderedPagesAreWrittenToThePdfInTheirVisibleOrder() {
        val green = makeSource(Color.GREEN)
        val blue = makeSource(Color.BLUE, width = 400, height = 300)
        val red = makeSource(Color.RED, height = 750)
        val initialSources = listOf(green, blue, red)
        val originalBytes = initialSources.associateWith(File::readBytes)
        stage(initialSources)

        val initial = pages()
        assertEquals(initialSources.map { it.toUri().toString() }, initial.map { it.sourceUri })
        verifyThreePageControls(initial)
        rule.onNodeWithText(text(R.string.pattern_image_create_pdf)).assertIsDisplayed().assertIsEnabled()

        moveLater(2).performTouchInput { click() }
        verifyThreePageControls(listOf(initial[0], initial[2], initial[1]))

        createAndVerifyPdf(listOf(Color.GREEN, Color.RED, Color.BLUE))
        originalBytes.forEach { (file, bytes) ->
            assertTrue(file.isFile)
            assertArrayEquals(bytes, file.readBytes())
        }
        assertTrue(initial.none { File(it.stagedPath).exists() })
    }

    @Test
    fun removingTheLastPageReturnsToTheImportChoices() {
        val original = makeSource(Color.GREEN, height = 300)
        stage(listOf(original))
        val staged = pages().single()
        remove(1).performTouchInput { click() }

        rule.waitUntil(10_000) { rule.onNodeWithText(text(R.string.pattern_picker_choose_images)).isDisplayed() }
        assertTrue(pages().isEmpty())
        rule.waitUntil(5_000) { !File(staged.stagedPath).exists() }
        assertTrue(original.exists())
    }

    @Test
    fun inspectingAndReorderingPreservesStagedBytesAndAttachesThePdfInVisibleOrder() {
        rule.runOnIdle { language = "fi" }
        val sources =
            listOf(
                makeChart("Aloitus", 1, Color.GREEN),
                makeChart("Hihat", 3, Color.BLUE),
                makeChart("Kaarroke", 2, Color.RED),
            )
        val originalBytes = sources.associateWith(File::readBytes)
        stage(sources)
        val initial = pages()
        val stagedBytes = initial.associateWith { File(it.stagedPath).readBytes() }
        verifyThreePageControls(initial)

        openPreview(initial[1], 2, 3)
        rule.waitUntil(5_000) { frame().contains(Color.BLUE) }
        val fit = frame()
        val bounds = viewport.getUnclippedBoundsInRoot()
        assertZoom(100)
        zoomOut.assertIsNotEnabled()
        zoomIn.performClick()
        assertZoom(125)
        zoomOut.performClick()
        assertZoom(100)
        repeat(4) { zoomIn.performClick() }
        assertZoom(200)
        assertEquals(bounds, viewport.getUnclippedBoundsInRoot())
        assertNotEquals(fit, frame())
        val zoomed = frame()
        viewport.performTouchInput { swipe(center, center + Offset(-200f, 160f)) }
        val panned = frame()
        assertNotEquals(zoomed, panned)
        viewport.pinchZoomIn()
        assertNotEquals(panned, frame())
        viewport.performTouchInput { doubleClick() }
        assertZoom(100)
        assertEquals(fit, frame())
        closePreview()
        verifyThreePageControls(initial)
        assertTrue(documents().isEmpty())

        moveLater(2).performTouchInput { click() }
        val ordered = listOf(initial[0], initial[2], initial[1])
        verifyThreePageControls(ordered)
        viewer.assertDoesNotExist()
        openPreview(ordered[1], 2, 3)
        rule.waitUntil(5_000) { frame().contains(Color.RED) }
        assertZoom(100)
        val secondFit = frame()
        repeat(4) { zoomIn.performClick() }
        assertZoom(200)
        viewport.performTouchInput { doubleClick() }
        assertZoom(100)
        assertEquals(secondFit, frame())
        pressBack()
        viewer.assertDoesNotExist()
        verifyThreePageControls(ordered)
        assertTrue(documents().isEmpty())
        stagedBytes.forEach { (page, bytes) -> assertArrayEquals(bytes, File(page.stagedPath).readBytes()) }

        createAndVerifyPdf(listOf(Color.GREEN, Color.RED, Color.BLUE), capture = true)
        originalBytes.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        assertTrue(initial.none { File(it.stagedPath).exists() })
    }

    @Test
    fun latePageOpensAfterScrollingAndClosesAtTheSameListPosition() {
        rule.runOnIdle { language = "fi" }
        val sources = List(19) { makeSource(Color.CYAN) } + makeChart("Kaavio", 20, Color.CYAN)
        stage(sources.take(1))
        openPreview(pages().single(), 1, 1)
        rule.waitUntil(5_000) { zoomIn.isDisplayed() && frame().contains(Color.CYAN) }
        assertZoom(100)
        openStraightening()
        adjust(24)
        applyStraightening()
        closePreview()
        stage(sources.drop(1), expectedCount = 20)
        val firstPage = pages().first()
        assertEquals(PatternImageAdjustment(fineTenths = 24), firstPage.adjustment)
        rule.onNodeWithTag("pattern-image-preview-${firstPage.id}").performTouchInput { swipeUp() }
        viewer.assertDoesNotExist()
        val list = rule.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(20)
        viewer.assertDoesNotExist()
        val latePage = pages().last()
        val thumbnail = rule.onNodeWithTag("pattern-image-preview-${latePage.id}")
        val position = thumbnail.getUnclippedBoundsInRoot()
        openPreview(latePage, 20, 20)
        rule.waitUntil(5_000) { frame().contains(Color.CYAN) }
        captureClosedTestingEvidence("16-preview-page-20")
        openStraightening()
        adjust(-35)
        applyStraightening()
        pressBack()
        viewer.assertDoesNotExist()
        assertEquals(position, thumbnail.getUnclippedBoundsInRoot())
        assertEquals(PatternImageAdjustment(fineTenths = -35), pages().last().adjustment)
        createAndVerifyPdf(List(20) { Color.CYAN })
    }

    @Test
    fun cameraResultCanBeInspectedClosedAndRemovedWithoutLaunchingTheCamera() {
        val source = makeSource(Color.CYAN, height = 220)
        val original = source.readBytes()
        val file = stageCameraResult(source)
        openPreview(pages().single(), 1, 1)
        rule.waitUntil(5_000) { frame().contains(Color.CYAN) }
        openStraightening()
        editorAction(R.string.pattern_image_rotate_left).performClick()
        applyStraightening()
        assertEquals(PatternImageAdjustment(3), pages().single().adjustment)
        closePreview()
        assertFalse(importModel.uiState.value.cameraCapturePending)
        remove(1).performTouchInput { click() }
        rule.waitUntil(5_000) { !file.exists() }
        assertTrue(pages().isEmpty())

        val retake = stageCameraResult(source)
        assertNotEquals(file.parentFile, retake.parentFile)
        openPreview(pages().single(), 1, 1)
        openStraightening()
        editorAction(R.string.pattern_image_rotate_left).performClick()
        applyStraightening()
        closePreview()
        createAndVerifyPdf(listOf(Color.CYAN))
        assertFalse(retake.exists())
        assertArrayEquals(original, source.readBytes())
    }

    private fun stageCameraResult(source: File): File {
        var sessionId: String? = null
        rule.runOnIdle { sessionId = importModel.authorizeCameraCapture(projectId) }
        val session = checkNotNull(sessionId)
        val (file, uri) =
            checkNotNull(runBlocking { importModel.createCameraCaptureTarget(projectId, session) })
        source.copyTo(file, overwrite = true)
        rule.runOnIdle { importModel.acceptCameraCapture(projectId, uri, file, session) }
        rule.waitUntil(10_000) { pages().size == 1 && !importModel.uiState.value.isBusy }
        return file
    }

    @Test
    fun fullScreenControlsStayVisibleAndCenteredInBothThemes() {
        rule.runOnIdle { language = "fi" }
        val sources =
            listOf(
                makeChart("Aloitus", 1, Color.rgb(67, 109, 80)),
                makeChart("Hihat", 3, Color.rgb(60, 86, 130)),
                makeChart("Kaarroke", 2, Color.rgb(162, 63, 48)),
            )
        stage(sources)
        val initial = pages()
        val landscape = rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark }
            val theme = if (isDark) "dark" else "light"
            val list = rule.onNode(hasScrollToIndexAction())
            list.performScrollToIndex(0)
            if (landscape) {
                list.performScrollToIndex(2)
            } else {
                captureClosedTestingEvidence(if (isDark) "02-review-three-dark" else "01-review-three-light")
            }
            openPreview(initial[1], 2, 3)
            rule.waitUntil(5_000) { frame().contains(Color.rgb(60, 86, 130)) }
            val fit = frame()
            assertZoom(100)
            val bounds = viewport.getUnclippedBoundsInRoot()
            val zoomBounds = rule.onNodeWithTag("pattern-image-zoom-level").getUnclippedBoundsInRoot()
            val zoomCenter = (zoomOut.getUnclippedBoundsInRoot().left + zoomIn.getUnclippedBoundsInRoot().right) / 2
            assertEquals(zoomCenter.value, ((zoomBounds.left + zoomBounds.right) / 2).value, 1f)
            val straighten = editorAction(R.string.pattern_image_straighten).getUnclippedBoundsInRoot()
            val plus = zoomIn.getUnclippedBoundsInRoot()
            assertTrue(straighten.left >= plus.right)
            assertEquals(((plus.top + plus.bottom) / 2).value, ((straighten.top + straighten.bottom) / 2).value, 2f)
            assertPreviewTouchTargets()
            if (landscape) {
                captureClosedTestingEvidence(if (isDark) "12-preview-landscape-dark" else "11-preview-landscape-light")
            } else {
                captureClosedTestingEvidence(if (isDark) "04-preview-fit-dark" else "03-preview-fit-light")
            }
            repeat(4) { zoomIn.performTouchInput { click() } }
            assertZoom(200)
            viewport.performTouchInput { swipe(center, center + Offset(-200f, 160f)) }
            if (landscape) {
                captureClosedTestingEvidence(
                    if (isDark) "14-preview-landscape-zoom-dark" else "13-preview-landscape-zoom-light",
                )
            } else {
                captureClosedTestingEvidence(if (isDark) "06-preview-200-dark" else "05-preview-200-light")
            }
            assertEquals(bounds, viewport.getUnclippedBoundsInRoot())
            repeat(12) { zoomIn.performClick() }
            assertZoom(500)
            zoomIn.assertIsNotEnabled()
            val middle = frame()
            viewport.performTouchInput { swipe(center, center + Offset(-220f, -250f)) }
            assertNotEquals(middle, frame())
            if (!landscape) {
                captureClosedTestingEvidence(if (isDark) "08-preview-500-dark" else "07-preview-500-light")
            }
            repeat(16) { zoomOut.performClick() }
            assertZoom(100)
            assertEquals(fit, frame())
            zoomOut.assertIsNotEnabled()
            closePreview()
            assertEquals(initial, pages())
        }
        if (!landscape) {
            captureClosedTestingEvidence("18-review-after-close")
            moveLater(2).performTouchInput { click() }
            openPreview(initial[2], 2, 3)
            rule.waitUntil(5_000) { frame().contains(Color.rgb(162, 63, 48)) }
            captureClosedTestingEvidence("15-preview-reordered")
            closePreview()
        }
    }

    @Test
    fun maximumMagnificationCanReachAllFourCornersWithoutMovingPastTheImage() {
        val source =
            makeSource(Color.RED, width = 300, height = 300) { bitmap ->
                val canvas = Canvas(bitmap)
                val paint = Paint()
                paint.color = Color.GREEN
                canvas.drawRect(150f, 0f, 300f, 150f, paint)
                paint.color = Color.BLUE
                canvas.drawRect(0f, 150f, 150f, 300f, paint)
                paint.color = Color.YELLOW
                canvas.drawRect(150f, 150f, 300f, 300f, paint)
            }
        stage(listOf(source))
        openPreview(pages().single(), 1, 1)
        rule.waitUntil(5_000) { frame().contains(Color.RED) }
        val fit = frame()
        repeat(16) { zoomIn.performClick() }
        zoomIn.assertIsNotEnabled()
        val corners =
            listOf(
                Triple(1f, 1f, Color.RED),
                Triple(-1f, 1f, Color.GREEN),
                Triple(-1f, -1f, Color.YELLOW),
                Triple(1f, -1f, Color.BLUE),
            )
        for ((x, y, color) in corners) {
            repeat(10) {
                viewport.performTouchInput {
                    swipe(center, center + Offset(x * center.x * 0.94f, y * center.y * 0.94f))
                }
            }
            assertEquals(setOf(color), frame().toSet())
        }
        viewport.performTouchInput { doubleClick() }
        assertZoom(100)
        assertEquals(fit, frame())
        closePreview()
    }

    @Test
    fun discoverabilityFollowsReviewFromThreePagesToEmpty() =
        withReviewRotation {
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            rule.runOnIdle { language = "fi" }
            val sources = discoverabilityCharts()
            stage(sources)
            val initial = pages()
            verifyThreePageControls(initial)
            captureStraighteningEvidence("stage04-01-review-three-light")
            verifyPreviewHint(pageCount = 3, visibleCards = 3, compact = false)
            rule.runOnIdle { dark = true }
            captureStraighteningEvidence("stage04-02-review-three-dark")
            rule.runOnIdle { dark = false }
            pauseForRecording()

            openPreview(initial[1], 2, 3)
            rule.waitUntil(5_000) { zoomIn.isDisplayed() && frame().contains(Color.rgb(162, 63, 48)) }
            pauseForRecording()
            repeat(4) { zoomIn.performClick() }
            assertZoom(200)
            pauseForRecording()
            openStraightening()
            adjust(-35)
            assertAngle("−3,5°")
            pauseForRecording()
            applyStraightening()
            pauseForRecording()
            closePreview()
            verifyPreviewHint(pageCount = 3, visibleCards = 3, compact = false)
            captureStraighteningEvidence("stage04-07-review-after-straightening-light")
            rule.runOnIdle { dark = true }
            captureStraighteningEvidence("stage04-08-review-after-straightening-dark")
            rule.runOnIdle { dark = false }
            pauseForRecording()

            moveEarlier(2).performClick()
            val corrected = initial[1].copy(adjustment = PatternImageAdjustment(fineTenths = -35))
            verifyThreePageControls(listOf(corrected, initial[0], initial[2]))
            verifyPreviewHint(pageCount = 3, visibleCards = 3, compact = false)
            pauseForRecording()
            remove(3).performClick()
            verifyPreviewHint(pageCount = 2, visibleCards = 2, compact = false)
            pauseForRecording()
            remove(2).performClick()
            verifyPreviewHint(pageCount = 1, visibleCards = 1, compact = false)
            moveEarlier(1).assertDoesNotExist()
            moveLater(1).assertDoesNotExist()
            assertEquals(corrected, pages().single())
            captureStraighteningEvidence("stage04-03-review-single-light")
            pauseForRecording()
            rule.runOnIdle { dark = true }
            captureStraighteningEvidence("stage04-04-review-single-dark")
            rule.runOnIdle { dark = false }
            remove(1).performClick()
            rule.waitUntil(10_000) { rule.onNodeWithText(text(R.string.pattern_picker_choose_images)).isDisplayed() }
            rule.onNodeWithText(text(R.string.pattern_image_preview_hint)).assertDoesNotExist()
            stage(sources)
            verifyPreviewHint(pageCount = 3, visibleCards = 3, compact = false)
            verifyLocalizedReview(compact = false)
        }

    @Test
    fun discoverabilityKeepsFirstCardFullyVisibleInLandscape() {
        rule.runOnIdle { language = "fi" }
        stage(discoverabilityCharts())
        val initial = pages()
        withReviewRotation {
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            rule.waitUntil(10_000) { pages() == initial }
            captureStraighteningEvidence("stage04-05-review-landscape-light")
            verifyPreviewHint(pageCount = 3, visibleCards = 1, compact = true)
            rule.runOnIdle { dark = true }
            verifyPreviewHint(pageCount = 3, visibleCards = 1, compact = true)
            captureStraighteningEvidence("stage04-06-review-landscape-dark")
            verifyLocalizedReview(compact = true)
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        }
    }

    private fun verifyLocalizedReview(compact: Boolean) {
        val orientation = if (compact) "landscape" else "portrait"
        for (locale in AppLanguage.entries.mapNotNull(AppLanguage::languageTag)) {
            for (isDark in listOf(false, true)) {
                rule.runOnIdle {
                    language = locale
                    dark = isDark
                }
                val theme = if (isDark) "dark" else "light"
                val name = "review-$orientation-$locale-$theme"
                captureStraighteningEvidence(name)
                verifyPreviewHint(pageCount = 3, visibleCards = if (compact) 1 else 3, compact = compact)
                for (id in listOf(R.string.pattern_image_add_more, R.string.pattern_image_create_pdf)) {
                    val label = text(id)
                    val layouts = mutableListOf<TextLayoutResult>()
                    rule
                        .onNodeWithText(label, useUnmergedTree = true)
                        .assertIsDisplayed()
                        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                    val layout = layouts.single()
                    assertEquals("$name: $label", 1, layout.lineCount)
                    assertFalse("$name: $label", layout.isLineEllipsized(0))
                    assertEquals("$name: $label", label.length, layout.getLineEnd(0, visibleEnd = true))
                }
            }
        }
    }

    private fun discoverabilityCharts(): List<File> =
        listOf(
            makeChart("Aloitus", 1, Color.rgb(67, 109, 80)),
            makeChart("Kaarroke", 2, Color.rgb(162, 63, 48)),
            makeChart("Hihat", 3, Color.rgb(62, 92, 152)),
        )

    private fun verifyPreviewHint(
        pageCount: Int,
        visibleCards: Int,
        compact: Boolean,
    ) {
        val label = text(R.string.pattern_image_preview_hint)
        rule.onAllNodesWithText(label).assertCountEquals(1)
        val hint = rule.onNodeWithText(label).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        hint.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertEquals("$language: $label in ${layout.size}", 1, layout.lineCount)
        assertFalse(layout.isLineEllipsized(0))
        assertEquals(label.length, layout.getLineEnd(0, visibleEnd = true))
        assertTrue(
            "Hint height: ${layout.getLineBottom(0)} in ${layout.size}",
            layout.getLineBottom(0) <= layout.size.height + 1f,
        )
        assertTrue(
            "Hint width: ${layout.getLineRight(0)} in ${layout.size}",
            layout.getLineRight(0) <= layout.size.width + 1f,
        )
        val countResource =
            if (pageCount == 1) R.plurals.pattern_images_selected else R.plurals.pattern_images_selected_reorder
        val count = testContext.resources.getQuantityString(countResource, pageCount, pageCount)
        val selection = rule.onNodeWithText(count).getUnclippedBoundsInRoot()
        val hintBounds = hint.getUnclippedBoundsInRoot()
        if (compact) {
            assertEquals("$language: $count / $label", selection.top, hintBounds.top)
            assertTrue(selection.right < hintBounds.left)
        } else {
            assertEquals(selection.left, hintBounds.left)
            assertTrue(selection.bottom <= hintBounds.top)
        }

        val list = rule.onNode(hasScrollToIndexAction()).getUnclippedBoundsInRoot()
        val density = rule.activity.resources.displayMetrics.density
        for (page in pages().take(visibleCards)) {
            val thumbnail = rule.onNodeWithTag("pattern-image-preview-${page.id}").assertHeightIsEqualTo(138.dp)
            val bounds = thumbnail.getUnclippedBoundsInRoot()
            assertTrue(
                "$language: page ${page.id} at $bounds in list $list. Selection $count at $selection. Hint $hintBounds.",
                bounds.bottom + 12.dp <= list.bottom + 0.5.dp,
            )
        }
        for (id in listOf(R.string.pattern_image_add_more, R.string.pattern_image_create_pdf, R.string.cancel)) {
            val action = rule.onNodeWithText(text(id)).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(action.top >= list.bottom)
        }
        if (InstrumentationRegistry.getArguments().getString("closedTestingEvidence") == "true") {
            val first = rule.onNodeWithTag("pattern-image-preview-${pages().first().id}").getUnclippedBoundsInRoot()
            val top = rule.onNodeWithText(text(R.string.pattern_image_import_title)).getUnclippedBoundsInRoot().top
            val arrow = if (pageCount > 1) moveLater(1).fetchSemanticsNode().touchBoundsInRoot else null
            val remove = remove(1).fetchSemanticsNode().touchBoundsInRoot
            InstrumentationRegistry.getInstrumentation().sendStatus(
                2,
                Bundle().apply {
                    putString(
                        "PatternReviewMetrics",
                        "pages=$pageCount dark=$dark compact=$compact density=$density " +
                            "header=${hintBounds.bottom - top} count=$selection hint=$hintBounds " +
                            "first=$first list=$list arrowTouchPx=$arrow removeTouchPx=$remove",
                    )
                },
            )
        }
    }

    private fun pauseForRecording() {
        if (InstrumentationRegistry.getArguments().getString("discoverabilityRecording") == "true") {
            SystemClock.sleep(900)
        }
    }

    @Test
    fun rotationKeepsTheSamePreviewAndSelectedPages() {
        rule.runOnIdle { language = "fi" }
        stage(listOf(makeChart("Aloitus", 1, Color.GREEN)))
        val selected = pages().single()
        withReviewRotation {
            openPreview(selected, 1, 1)
            rule.waitUntil(5_000) { frame().contains(Color.GREEN) }
            repeat(4) { zoomIn.performClick() }
            viewport.performTouchInput { swipe(center, center + Offset(-200f, 160f)) }
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            viewer.assertIsDisplayed()
            assertZoom(200)
            zoomOut.assertIsEnabled()
            assertEquals(listOf(selected), pages())

            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            viewer.assertIsDisplayed()
            assertZoom(200)
            openStraightening()
            adjust(-35)
            val grid = rule.onNodeWithText(text(R.string.pattern_image_grid))
            grid.performClick().assertIsOff()
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            assertAngle("−3,5°")
            grid.assertIsOff().performClick().assertIsOn()
            captureStraighteningEvidence("21-editor-landscape-light")
            rule.runOnIdle { dark = true }
            captureStraighteningEvidence("22-editor-landscape-dark")
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            assertAngle("−3,5°")
            grid.assertIsOn()
            editorAction(R.string.cancel).performClick()
            assertZoom(200)
            closePreview()
            assertEquals(listOf(selected), pages())
            stage(listOf(makeWideChart()), expectedCount = 2)
            openPreview(pages().last(), 2, 2)
            openStraightening()
            adjust(-35)
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            assertAngle("−3,5°")
            captureStraighteningEvidence("23-wide-chart-landscape")
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            editorAction(R.string.cancel).performClick()
            closePreview()
        }
    }

    private fun withReviewRotation(block: () -> Unit) {
        val previousOrientation = rule.activity.requestedOrientation
        val callbacks =
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityPostCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {
                    if (activity is MainActivity) showReview(activity)
                }

                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) = Unit

                override fun onActivityStarted(activity: Activity) = Unit

                override fun onActivityResumed(activity: Activity) = Unit

                override fun onActivityPaused(activity: Activity) = Unit

                override fun onActivityStopped(activity: Activity) = Unit

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) = Unit

                override fun onActivityDestroyed(activity: Activity) = Unit
            }
        app.registerActivityLifecycleCallbacks(callbacks)
        try {
            block()
        } finally {
            app.unregisterActivityLifecycleCallbacks(callbacks)
            rule.runOnUiThread { rule.activity.requestedOrientation = previousOrientation }
        }
    }

    private fun rotate(
        requested: Int,
        expected: Int,
    ) {
        rule.runOnUiThread { rule.activity.requestedOrientation = requested }
        rule.waitUntil(10_000) { rule.activity.resources.configuration.orientation == expected }
    }

    @Test
    fun singlePageLabelsAndControlsFitInEveryAppLanguage() {
        stage(listOf(makeChart("Aloitus", 1, Color.rgb(67, 109, 80))))
        val page = pages().single()
        val screenshotLocales = setOf("en", "de", "fr", "es", "pt-BR")
        for (locale in AppLanguage.entries.mapNotNull(AppLanguage::languageTag)) {
            rule.runOnIdle { language = locale }
            openPreview(page, 1, 1)
            rule.waitUntil(5_000) { frame().contains(Color.rgb(67, 109, 80)) }
            assertZoom(100)
            for (id in listOf(R.string.pattern_image_preview_title, R.string.pattern_image_preview_pinch)) {
                assertPreviewTextFits(text(id))
            }
            if (locale in screenshotLocales) captureClosedTestingEvidence("locale-$locale")
            if (locale == "fi") captureClosedTestingEvidence("09-preview-single-light")
            zoomIn.performClick()
            assertPreviewTextFits(text(R.string.pattern_image_preview_reset))
            assertPreviewTextFits(text(R.string.pattern_image_straighten))
            openStraightening()
            val labels =
                listOf(
                    R.string.pattern_image_straighten,
                    R.string.pattern_image_fine_rotation,
                    R.string.pattern_image_grid,
                    R.string.pattern_image_rotate_left,
                    R.string.pattern_image_restore_original,
                    R.string.cancel,
                    R.string.pattern_image_apply_adjustment,
                )
            labels.forEach { assertPreviewTextFits(text(it)) }
            if (locale in screenshotLocales) captureStraighteningEvidence("editor-locale-$locale")
            editorAction(R.string.cancel).performClick()
            closePreview()
        }
        rule.runOnIdle {
            language = "fi"
            dark = true
        }
        openPreview(page, 1, 1)
        rule.waitUntil(5_000) { frame().contains(Color.rgb(67, 109, 80)) }
        captureClosedTestingEvidence("10-preview-single-dark")
        closePreview()
    }

    @Test
    fun corruptViewerImageCanBeDismissedWithoutInvalidatingTheStagedSelection() {
        rule.runOnIdle { language = "fi" }
        val source = makeSource(Color.CYAN)
        stage(listOf(source))
        val page = pages().single()
        val thumbnail = rule.onNodeWithTag("pattern-image-preview-${page.id}")
        rule.waitUntil(5_000) {
            val image = thumbnail.captureToImage()
            val pixels = image.toPixelMap()
            (1..4).any { pixels[image.width * it / 5, image.height / 2].toArgb() == Color.CYAN }
        }
        val staged = File(page.stagedPath)
        val originalBytes = staged.readBytes()
        try {
            staged.writeText("Controlled decoder failure")
            openPreview(page, 1, 1)
            rule.onNodeWithText(text(R.string.pattern_image_preview_unavailable)).assertIsDisplayed()
            zoomIn.assertDoesNotExist()
            captureClosedTestingEvidence("17-preview-error")
            pressBack()
            viewer.assertDoesNotExist()
            assertEquals(listOf(page), pages())
            val state = importModel.uiState.value
            assertTrue(state.invalidPageIds.isEmpty())
            assertArrayEquals(originalBytes, source.readBytes())
        } finally {
            staged.writeBytes(originalBytes)
        }
    }

    @Test
    fun largeJpegPreviewUsesTheSameExifOrientationAsTheThumbnail() {
        val source = File.createTempFile("pattern-exif-", ".jpg", app.cacheDir).also { sourceFiles += it }
        val bitmap = Bitmap.createBitmap(2600, 1700, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.RED)
            val paint = Paint().apply { color = Color.BLUE }
            canvas.drawRect(1300f, 0f, 2600f, 1700f, paint)
            source.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
        } finally {
            bitmap.recycle()
        }
        ExifInterface(source.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        stage(listOf(source))
        val page = pages().single()
        val thumbnail = rule.onNodeWithTag("pattern-image-preview-${page.id}")
        rule.waitUntil(5_000) {
            val image = thumbnail.captureToImage()
            val pixels = image.toPixelMap()
            val red = pixels[image.width / 4, image.height / 4]
            val blue = pixels[image.width / 4, image.height * 3 / 4]
            red.red > 0.9f && red.green < 0.15f && red.blue < 0.15f &&
                blue.blue > 0.9f && blue.red < 0.15f && blue.green < 0.15f
        }
        assertTrue(source.delete())
        openPreview(page, 1, 1)
        rule.waitUntil(5_000) {
            val image = viewport.captureToImage()
            val pixels = image.toPixelMap()
            val red = pixels[image.width / 2, image.height / 3]
            val blue = pixels[image.width / 2, image.height * 2 / 3]
            red.red > 0.9f && red.green < 0.15f && red.blue < 0.15f &&
                blue.blue > 0.9f && blue.red < 0.15f && blue.green < 0.15f
        }
        openStraightening()
        editorAction(R.string.pattern_image_rotate_left).performClick()
        applyStraightening()
        rule.waitUntil(5_000) {
            val image = viewport.captureToImage()
            val pixels = image.toPixelMap()
            val red = pixels[image.width / 4, image.height / 2]
            val blue = pixels[image.width * 3 / 4, image.height / 2]
            red.red > 0.9f && red.green < 0.15f && red.blue < 0.15f &&
                blue.blue > 0.9f && blue.red < 0.15f && blue.green < 0.15f
        }
        closePreview()
        val document = generateChartDocument()
        requireNotNull(app.contentResolver.openFileDescriptor(document.localPdfUri.toUri(), "r")).use {
            PdfRenderer(it).use { renderer ->
                renderer.openPage(0).use { pdfPage ->
                    assertEquals(1800, pdfPage.width)
                    assertTrue(pdfPage.height < pdfPage.width)
                    val rendered = Bitmap.createBitmap(pdfPage.width, pdfPage.height, Bitmap.Config.ARGB_8888)
                    try {
                        pdfPage.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val left = rendered.getPixel(pdfPage.width / 4, pdfPage.height / 2)
                        val right = rendered.getPixel(pdfPage.width * 3 / 4, pdfPage.height / 2)
                        assertTrue(Color.red(left) > 230 && Color.green(left) < 40 && Color.blue(left) < 40)
                        assertTrue(Color.blue(right) > 230 && Color.green(right) < 40 && Color.red(right) < 40)
                    } finally {
                        rendered.recycle()
                    }
                }
            }
        }
    }

    @Test
    fun straighteningUpdatesPreviewAndThumbnailBeforeCreatingOrderedPdf() {
        rule.runOnIdle { language = "fi" }
        val red = Color.rgb(162, 63, 48)
        val sources =
            listOf(
                makeChart("Aloitus", 1, Color.GREEN),
                makeChart("Hihat", 3, Color.BLUE),
                makeChart("Kaarroke", 2, red),
            )
        val originals = sources.map(File::readBytes)
        stage(sources)
        val initial = pages()
        val staged = initial.map { File(it.stagedPath).readBytes() }
        moveLater(2).performClick()
        verifyThreePageControls(listOf(initial[0], initial[2], initial[1]))
        for (isDark in listOf(false, true)) {
            rule.runOnIdle { dark = isDark }
            straightenAndCapture(initial[2], red, isDark)
            if (!isDark) {
                openPreview(initial[2], 2, 3)
                openStraightening()
                editorAction(R.string.pattern_image_restore_original).performClick()
                applyStraightening()
                closePreview()
            }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
        openPreview(initial[1], 3, 3)
        openStraightening()
        editorAction(R.string.pattern_image_rotate_left).performClick()
        applyStraightening()
        closePreview()
        assertEquals(
            listOf(PatternImageAdjustment(), PatternImageAdjustment(fineTenths = -35), PatternImageAdjustment(3)),
            pages().map(StagedPatternPage::adjustment),
        )
        initial.zip(staged).forEach { (page, bytes) -> assertArrayEquals(bytes, File(page.stagedPath).readBytes()) }
        createAndVerifyPdf(listOf(Color.GREEN, red, Color.BLUE), capture = true, prefix = "adjusted")
        sources.zip(originals).forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        assertTrue(initial.none { File(it.stagedPath).exists() })
        showReader(documents().single())
        rule.onNodeWithContentDescription(text(R.string.pattern_next_page)).performClick()
        rule.waitUntil(5_000) { documents().single().currentPage == 1 }
        captureStraighteningEvidence("reader-corrected-middle-page")
    }

    private fun straightenAndCapture(
        page: StagedPatternPage,
        color: Int,
        dark: Boolean,
    ) {
        val offset = if (dark) 1 else 0
        val theme = if (dark) "dark" else "light"

        fun capture(
            index: Int,
            name: String,
        ) {
            captureStraighteningEvidence("${(index + offset).toString().padStart(2, '0')}-$name-$theme")
        }
        if (!dark) captureStraighteningEvidence("review-original")
        openPreview(page, 2, 3)
        rule.waitUntil(5_000) { zoomIn.isDisplayed() && frame().contains(color) }
        capture(1, "preview")
        repeat(4) { zoomIn.performClick() }
        capture(3, "preview-zoom")
        openStraightening()
        assertAngle("0,0°")
        capture(5, "editor-zero")
        slider.performTouchInput { swipe(center, center + Offset(-28f, 0f)) }
        adjust(-36)
        previewAction(R.string.pattern_image_angle_increase).performClick()
        assertAngle("−3,5°")
        assertEquals(PatternImageAdjustment(), pages()[1].adjustment)
        capture(7, "editor-corrected")
        val grid = rule.onNodeWithText(text(R.string.pattern_image_grid))
        grid.assertIsOn().performClick().assertIsOff()
        rule.onNodeWithTag("pattern-straighten-grid").assertDoesNotExist()
        capture(9, "editor-no-grid")
        grid.performClick().assertIsOn()
        applyStraightening()
        assertZoom(100)
        capture(17, "applied-preview")
        repeat(16) { zoomIn.performClick() }
        assertZoom(500)
        val beforePan = frame()
        viewport.performTouchInput { swipe(center, center + Offset(-200f, 160f)) }
        assertNotEquals(beforePan, frame())
        viewport.performTouchInput { doubleClick() }
        assertZoom(100)
        closePreview()
        capture(19, "adjusted-review")
    }

    @Test
    fun straighteningCancelBackRestoreAndQuarterTurnsKeepTheAcceptedBaseline() {
        rule.runOnIdle { language = "fi" }
        stage(listOf(makeChart("Kaarroke", 2, Color.RED)))
        openPreview(pages().single(), 1, 1)
        openStraightening()
        adjust(-35)
        applyStraightening()
        repeat(4) { zoomIn.performClick() }
        val edited = PatternImageAdjustment(fineTenths = -35)
        val cancelActions =
            listOf<() -> Unit>(
                { editorAction(R.string.cancel).performClick() },
                { previewAction(R.string.pattern_image_straighten_close).performClick() },
                { pressBack() },
            )
        cancelActions.forEach { cancel ->
            openStraightening()
            assertAngle("−3,5°")
            adjust(50)
            cancel()
            assertEquals(edited, pages().single().adjustment)
            assertZoom(200)
        }
        openStraightening()
        editorAction(R.string.pattern_image_restore_original).performClick()
        assertAngle("0,0°")
        captureStraighteningEvidence("restore-original")
        editorAction(R.string.cancel).performClick()
        assertEquals(edited, pages().single().adjustment)
        openStraightening()
        adjust(-150)
        previewAction(R.string.pattern_image_angle_decrease).assertIsNotEnabled()
        previewAction(R.string.pattern_image_angle_increase).assertIsEnabled()
        captureStraighteningEvidence("11-editor-minus-15")
        adjust(150)
        previewAction(R.string.pattern_image_angle_increase).assertIsNotEnabled()
        previewAction(R.string.pattern_image_angle_decrease).assertIsEnabled()
        captureStraighteningEvidence("12-editor-plus-15")
        editorAction(R.string.pattern_image_restore_original).performClick()
        repeat(4) { index ->
            editorAction(R.string.pattern_image_rotate_left).performClick()
            if (index < 3) captureStraighteningEvidence("${13 + index}-rotation-${90 * (index + 1)}")
        }
        editorAction(R.string.pattern_image_restore_original).assertIsNotEnabled()
        editorAction(R.string.pattern_image_rotate_left).performClick()
        adjust(-35)
        captureStraighteningEvidence("16-rotation-and-fine-adjustment")
        editorAction(R.string.pattern_image_restore_original).performClick()
        applyStraightening()
        assertEquals(PatternImageAdjustment(), pages().single().adjustment)
        assertZoom(100)
    }

    @Test
    fun movingAStraightenedPageKeepsItsCorrectionInTheRenderedPdf() {
        rule.runOnIdle { language = "fi" }
        stage(listOf(makeSource(Color.GREEN), makeSource(Color.BLUE), makeWideChart()))
        val (first, second, chart) = pages()
        openPreview(chart, 3, 3)
        openStraightening()
        adjust(-35)
        applyStraightening()
        closePreview()

        moveEarlier(3).performTouchInput { click() }
        val corrected = chart.copy(adjustment = PatternImageAdjustment(fineTenths = -35))
        verifyThreePageControls(listOf(first, corrected, second))
        openPreview(corrected, 2, 3)
        openStraightening()
        assertAngle("−3,5°")
        editorAction(R.string.cancel).performClick()
        closePreview()

        createAndVerifyPdf(listOf(Color.GREEN, Color.MAGENTA, Color.BLUE))
        val angle = measureChartRow(documents().single(), "moved-chart", pageIndex = 1)
        assertTrue("Moved chart on PDF page 2 has angle $angle°", abs(angle) <= 0.1)
    }

    @Test
    fun straightenedWideChartAlignsTheMarkedRowInTheRenderedPdf() {
        rule.runOnIdle { language = "fi" }
        val source = makeWideChart()
        stage(listOf(source))
        val before = generateChartDocument()
        val originalAngle = measureChartRow(before, "pdf-chart-before")
        assertTrue("Source row angle $originalAngle", abs(originalAngle - 3.5) <= 0.1)
        showReader(before)
        captureStraighteningEvidence("24-reader-before-straightening")

        rule.runOnUiThread { showReview(rule.activity) }
        stage(listOf(source))
        openPreview(pages().single(), 1, 1)
        openStraightening()
        adjust(-35)
        applyStraightening()
        closePreview()
        val after = generateChartDocument(expectedDocuments = 2)
        val correctedAngle = measureChartRow(after, "pdf-chart-after")
        assertTrue("Corrected row angle $correctedAngle", abs(correctedAngle) <= 0.1)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            2,
            Bundle().apply {
                putString("PatternStraightening", "Chart row before=$originalAngle°, after=$correctedAngle°")
            },
        )
        showReader(after)
        captureStraighteningEvidence("25-reader-after-straightening")
        rule.onNodeWithContentDescription(after.label).pinchZoomIn()
        captureStraighteningEvidence("26-reader-after-straightening-zoom")
    }

    private fun makeWideChart(): File =
        makeSource(Color.LTGRAY, width = 1600, height = 1000) { bitmap ->
            val canvas = Canvas(bitmap)
            val ink = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.rotate(3.5f, 800f, 500f)
            ink.color = Color.rgb(249, 246, 232)
            canvas.drawRect(68f, 80f, 1532f, 920f, ink)
            ink.color = Color.DKGRAY
            ink.textSize = 66f
            canvas.drawText("Kaarroke", 120f, 176f, ink)
            ink.textSize = 34f
            canvas.drawText("Neulo ruudukon mukaan, oikealta vasemmalle.", 120f, 245f, ink)
            canvas.drawText("2", 1440f, 176f, ink)
            for (row in 0 until 17) {
                for (column in 0 until 54) {
                    val x = 124f + 25f * column
                    val y = 288f + 25f * row
                    ink.color = if ((row + column) % 4 == 0) Color.rgb(39, 93, 79) else Color.rgb(232, 223, 199)
                    canvas.drawRect(x, y, x + 24f, y + 24f, ink)
                }
            }
            ink.color = Color.MAGENTA
            canvas.drawRect(124f, 498f, 1473f, 502f, ink)
        }

    private fun generateChartDocument(expectedDocuments: Int = 1): ProjectDocumentEntity {
        rule.onNodeWithText(text(R.string.pattern_image_create_pdf)).performClick()
        rule.waitUntil(20_000) {
            !importModel.uiState.value.isBusy && pages().isEmpty() && documents().size == expectedDocuments
        }
        return documents().maxBy(ProjectDocumentEntity::id)
    }

    private fun measureChartRow(
        document: ProjectDocumentEntity,
        evidence: String,
        pageIndex: Int = 0,
    ): Double {
        val file = requireNotNull(app.contentResolver.openFileDescriptor(document.localPdfUri.toUri(), "r"))
        file.use {
            PdfRenderer(it).use { renderer ->
                renderer.openPage(pageIndex).use { page ->
                    val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    try {
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val left = page.width / 2 - 600
                        val right = page.width / 2 + 600

                        fun markerY(x: Int): Double {
                            val positions =
                                (0 until page.height).filter { y ->
                                    val color = bitmap.getPixel(x, y)
                                    Color.red(color) > 200 && Color.blue(color) > 200 && Color.green(color) < 70
                                }
                            check(positions.isNotEmpty())
                            return positions.average()
                        }
                        savePdfEvidence(bitmap, pageIndex + 1, evidence)
                        return Math.toDegrees(atan2(markerY(right) - markerY(left), (right - left).toDouble()))
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
        }
    }

    private fun showReader(document: ProjectDocumentEntity) {
        runBlocking(Dispatchers.IO) { repository.updateReadingLine(projectId, true, 0.5f, document.id) }
        lateinit var viewer: PatternViewerViewModel
        rule.runOnUiThread {
            val activity = rule.activity
            val extras =
                MutableCreationExtras(activity.defaultViewModelCreationExtras).apply {
                    set(DEFAULT_ARGS_KEY, Bundle().apply { putLong("projectId", projectId) })
                }
            val provider = ViewModelProvider(activity.viewModelStore, activity.defaultViewModelProviderFactory, extras)
            val counter = provider.get("straighten-counter", CounterViewModel::class.java)
            viewer = provider.get("straighten-reader", PatternViewerViewModel::class.java)
            val annotations = provider.get("straighten-annotations", PatternAnnotationViewModel::class.java)
            counter.selectProjectById(projectId)
            val localized = testContext
            activity.setContent {
                CompositionLocalProvider(
                    LocalResources provides localized.resources,
                    LocalConfiguration provides localized.resources.configuration,
                ) {
                    KnitToolsTheme {
                        PatternViewerScreen({}, {}, {}, {}, {}, {}, { counter }, { viewer }, { annotations })
                    }
                }
            }
        }
        rule.waitUntil(10_000) { viewer.documentUiState.value.isAvailable(document.id) }
        rule.runOnUiThread { viewer.selectDocument(document.id) }
        rule.waitUntil(10_000) {
            viewer.documentUiState.value.selectedDocument
                ?.id == document.id &&
                rule.onNodeWithContentDescription(document.label).isDisplayed()
        }
    }

    private val slider get() = rule.onNodeWithTag("pattern-straighten-slider")

    private fun editorAction(id: Int) =
        rule.onNode(hasText(text(id)) and hasAnyAncestor(hasTestTag("pattern-image-viewer")))

    private fun openStraightening() {
        val action = editorAction(R.string.pattern_image_straighten)
        rule.waitUntil(5_000) {
            action.isDisplayed() && !action.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        }
        action.performClick()
        slider.assertIsDisplayed()
    }

    private fun applyStraightening() {
        editorAction(R.string.pattern_image_apply_adjustment).performClick()
        val error = editorAction(R.string.pattern_image_preview_unavailable)
        rule.waitUntil(5_000) { zoomIn.isDisplayed() || error.isDisplayed() }
        error.assertDoesNotExist()
        zoomIn.assertIsDisplayed()
    }

    private fun captureStraighteningEvidence(name: String) {
        rule.waitForIdle()
        captureClosedTestingEvidence(name)
    }

    private fun adjust(tenths: Int) {
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(tenths.toFloat()) }
    }

    private fun assertAngle(angle: String) {
        rule.onNodeWithTag("pattern-straighten-angle").assertIsDisplayed()
        rule.onNodeWithText(angle).assertIsDisplayed()
    }

    private fun assertPreviewTouchTargets() {
        val density = rule.activity.resources.displayMetrics.density
        for (control in listOf(previewAction(R.string.pattern_image_preview_close), zoomIn, zoomOut)) {
            val bounds = control.fetchSemanticsNode().touchBoundsInRoot
            assertTrue(
                "Unexpected touch target: $bounds",
                bounds.width / density >= 47.5f && bounds.height / density >= 47.5f,
            )
        }
    }

    private fun assertPreviewTextFits(label: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        rule
            .onNode(hasText(label) and hasAnyAncestor(hasTestTag("pattern-image-viewer")), useUnmergedTree = true)
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue(
            "Clipped label vertically: $label",
            layout.getLineBottom(layout.lineCount - 1) <= layout.size.height + 1f,
        )
        assertFalse("Ellipsized label: $label", (0 until layout.lineCount).any(layout::isLineEllipsized))
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        // Center-aligned line coordinates are relative to the paragraph's available width.
        val availableWidth = layout.layoutInput.constraints.maxWidth
        for (line in 0 until layout.lineCount) {
            val left = layout.getLineLeft(line)
            val right = layout.getLineRight(line)
            assertTrue("Clipped line in $label: $left..$right", left >= -1f && right <= availableWidth + 1f)
        }
        for (line in 1 until layout.lineCount) {
            val previous = label[layout.getLineStart(line) - 1]
            assertTrue("Unexpected split: $label", previous.isWhitespace() || previous == '-')
        }
    }

    private val viewer get() = rule.onNodeWithTag("pattern-image-viewer")
    private val viewport get() = rule.onNodeWithTag("photo-viewport")
    private val zoomIn get() = previewAction(R.string.pattern_image_preview_zoom_in)
    private val zoomOut get() = previewAction(R.string.pattern_image_preview_zoom_out)

    private fun previewAction(id: Int) = rule.onNodeWithContentDescription(text(id))

    private fun openPreview(
        page: StagedPatternPage,
        number: Int,
        total: Int,
    ) {
        rule.onNodeWithTag("pattern-image-preview-${page.id}").performTouchInput { click() }
        viewer.assertIsDisplayed()
        val indicator = text(R.string.pattern_page_indicator, number, total)
        rule.onNode(hasText(indicator) and hasAnyAncestor(hasTestTag("pattern-image-viewer"))).assertIsDisplayed()
    }

    private fun closePreview() {
        previewAction(R.string.pattern_image_preview_close).performTouchInput { click() }
        viewer.assertDoesNotExist()
    }

    private fun assertZoom(percent: Int) {
        val locale = testContext.resources.configuration.locales[0]
        val display = NumberFormat.getPercentInstance(locale).format(percent / 100.0)
        rule.onNode(hasTestTag("pattern-image-zoom-level") and hasText(display)).assertIsDisplayed()
    }

    private fun frame(): List<Int> {
        val bitmap = viewport.captureToImage()
        val pixels = bitmap.toPixelMap()
        return (1..9).flatMap { x ->
            (1..9).map { y -> pixels[bitmap.width * x / 10, bitmap.height * y / 10].toArgb() }
        }
    }

    private fun createAndVerifyPdf(
        expectedColors: List<Int>,
        capture: Boolean = false,
        prefix: String = "",
    ) {
        assertTrue(documents().isEmpty())
        val adjustments = pages().map(StagedPatternPage::adjustment)
        rule.onNodeWithText(text(R.string.pattern_image_create_pdf)).performTouchInput { click() }
        rule.waitUntil(20_000) {
            !importModel.uiState.value.isBusy && pages().isEmpty() && documents().isNotEmpty()
        }

        val uri = documents().single().localPdfUri.toUri()
        checkNotNull(app.contentResolver.openFileDescriptor(uri, "r")).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertEquals(expectedColors.size, renderer.pageCount)
                expectedColors.forEachIndexed { index, color ->
                    renderer.openPage(index).use { page ->
                        val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                        try {
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val actual = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
                            if (adjustments[index] == PatternImageAdjustment()) {
                                assertEquals("Rendered PDF page ${index + 1}", color, actual)
                            } else {
                                // The rotated chart may put a grid boundary through the center pixel.
                                val samples = -6..6
                                assertTrue(
                                    "Rendered PDF page ${index + 1}, expected $color and found $actual",
                                    samples.any { dy ->
                                        samples.any { dx ->
                                            val sample = bitmap.getPixel(bitmap.width / 2 + dx, bitmap.height / 2 + dy)
                                            abs(Color.red(color) - Color.red(sample)) <= 3 &&
                                                abs(Color.green(color) - Color.green(sample)) <= 3 &&
                                                abs(Color.blue(color) - Color.blue(sample)) <= 3
                                        }
                                    },
                                )
                            }
                            if (capture) savePdfEvidence(bitmap, index + 1, prefix)
                        } finally {
                            bitmap.recycle()
                        }
                    }
                }
            }
        }
    }

    private fun savePdfEvidence(
        bitmap: Bitmap,
        number: Int,
        prefix: String,
    ) {
        if (InstrumentationRegistry.getArguments().getString("closedTestingEvidence") != "true") return
        val directory = File(requireNotNull(app.getExternalFilesDir(null)), "closed-testing-evidence")
        directory.mkdirs()
        val name = if (prefix.isEmpty()) "pdf-page-$number" else "$prefix-pdf-page-$number"
        File(directory, "$name.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private fun stage(
        sources: List<File>,
        expectedCount: Int = sources.size,
    ) {
        rule.runOnIdle {
            val request = checkNotNull(importModel.authorizeGalleryPicker(projectId))
            importModel.onGalleryPickerResult(request, sources.map(File::toUri))
        }
        rule.waitUntil(10_000) { pages().size == expectedCount && !importModel.uiState.value.isBusy }
    }

    private fun verifyThreePageControls(expected: List<StagedPatternPage>) {
        assertEquals(expected, pages())
        val header = testContext.resources.getQuantityString(R.plurals.pattern_images_selected_reorder, 3, 3)
        rule.onNodeWithText(header).assertIsDisplayed()
        var previousPreviewBottom = 0.dp
        val arrowLeft = moveEarlier(1).getUnclippedBoundsInRoot().left
        val density = rule.activity.resources.displayMetrics.density
        expected.forEachIndexed { index, page ->
            val number = index + 1
            val preview = rule.onNodeWithTag("pattern-image-preview-${page.id}").assertIsDisplayed()
            val indicator = rule.onNodeWithText(text(R.string.pattern_page_indicator, number, 3)).assertIsDisplayed()
            val up = moveEarlier(number).assertIsDisplayed()
            val down = moveLater(number).assertIsDisplayed()
            val remove = remove(number).assertIsDisplayed().assertIsEnabled()
            if (index == 0) up.assertIsNotEnabled() else up.assertIsEnabled()
            if (index == expected.lastIndex) down.assertIsNotEnabled() else down.assertIsEnabled()
            val previewBounds = preview.getUnclippedBoundsInRoot()
            assertTrue("Preview ${page.id} at position $number", previewBounds.top >= previousPreviewBottom)
            previousPreviewBottom = previewBounds.bottom
            val indicatorBounds = indicator.getUnclippedBoundsInRoot()
            assertTrue(indicatorBounds.top >= previewBounds.top && indicatorBounds.bottom <= previewBounds.bottom)
            val upBounds = up.getUnclippedBoundsInRoot()
            val downBounds = down.getUnclippedBoundsInRoot()
            val removeBounds = remove.getUnclippedBoundsInRoot()
            assertTrue(previewBounds.left < upBounds.left && upBounds.right < removeBounds.left)
            assertEquals(arrowLeft, upBounds.left)
            assertEquals(arrowLeft, downBounds.left)
            for (action in listOf(up, down, remove)) {
                val touch = action.fetchSemanticsNode().touchBoundsInRoot
                assertTrue("Unexpected touch target: $touch", touch.width / density >= 47.5f)
                assertTrue("Unexpected touch target: $touch", touch.height / density >= 47.5f)
            }
            assertEquals(
                (indicatorBounds.top.value + indicatorBounds.bottom.value) / 2,
                (upBounds.top.value + upBounds.bottom.value) / 2,
                1f,
            )
            assertEquals(
                (removeBounds.top.value + removeBounds.bottom.value) / 2,
                (downBounds.top.value + downBounds.bottom.value) / 2,
                1f,
            )
        }
    }

    private fun pages() = importModel.uiState.value.selection.pages

    private fun documents() = runBlocking(Dispatchers.IO) { database.projectDocumentDao().getForProject(projectId) }

    private fun moveEarlier(number: Int) =
        rule.onNodeWithContentDescription(text(R.string.pattern_image_move_earlier, number))

    private fun moveLater(number: Int) =
        rule.onNodeWithContentDescription(text(R.string.pattern_image_move_later, number))

    private fun remove(number: Int) =
        rule.onNodeWithContentDescription(text(R.string.pattern_image_remove_page, number))

    private fun text(
        id: Int,
        vararg arguments: Any,
    ): String = testContext.getString(id, *arguments)

    private val testContext get() = language?.let(rule.activity::localizedTestContext) ?: rule.activity

    private fun makeChart(
        title: String,
        number: Int,
        accent: Int,
    ): File {
        val file = File.createTempFile("pattern-chart-", ".png", app.cacheDir).also { sourceFiles += it }
        val bitmap = Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            canvas.drawColor(Color.rgb(82, 77, 65))
            canvas.rotate(3.5f, 600f, 800f)
            paint.color = Color.rgb(249, 246, 232)
            canvas.drawRect(65f, 60f, 1135f, 1540f, paint)
            paint.color = Color.rgb(36, 34, 26)
            paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            paint.textSize = 84f
            canvas.drawText(title, 145f, 290f, paint)
            canvas.drawText("$number", 985f, 205f, paint)
            paint.typeface = Typeface.SERIF
            paint.textSize = 34f
            canvas.drawText("Harjoitusohje  /  Kuusikon kirjoneule", 145f, 180f, paint)
            canvas.drawText("Neulo 24 silmukkaa ja toista kahdeksan kerrosta.", 145f, 372f, paint)
            canvas.drawText("Seuraa kaaviota alhaalta ylöspäin.", 145f, 429f, paint)
            for (row in 0 until 18) {
                for (column in 0 until 24) {
                    val repeatsAccent = (row + column * 2 + number) % 7 < 2
                    paint.color =
                        when {
                            row in 7..10 && column in 10..13 -> accent
                            repeatsAccent -> accent
                            (row - column) % 6 == 0 -> Color.rgb(105, 117, 81)
                            else -> Color.rgb(253, 251, 243)
                        }
                    val x = 145f + 36f * column
                    val y = 480f + 36f * row
                    canvas.drawRect(x, y, x + 34f, y + 34f, paint)
                }
                paint.color = Color.DKGRAY
                paint.textSize = 19f
                canvas.drawText("${18 - row}", 1022f, 504f + 36f * row, paint)
            }
            paint.color = Color.DKGRAY
            paint.textSize = 33f
            canvas.drawText("Tarkista, että kerros päättyy silmukkaan 24.", 145f, 1285f, paint)
            canvas.drawText("Kuusikko   /   $number", 145f, 1440f, paint)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    private fun makeSource(
        color: Int,
        width: Int = 300,
        height: Int = 400,
        drawDetails: (Bitmap) -> Unit = {},
    ): File =
        File.createTempFile("pattern-page-", ".png", app.cacheDir).also { file ->
            sourceFiles += file
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(color)
                drawDetails(bitmap)
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                bitmap.recycle()
            }
        }
}
