package com.finnvek.knittools.ui.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.components.localizedDateTimePattern
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date

class AllPhotosRestorationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun restoredProjectFilterWaitsForPhotosAndClearsOnlyAfterAuthoritativeRemoval() {
        val updates = MutableSharedFlow<List<ProgressPhoto>>(extraBufferCapacity = 1)
        val projects = listOf(CounterProject(id = 7L, name = "Alpha"), CounterProject(id = 8L, name = "Beta"))
        val photos =
            listOf(
                ProgressPhoto(id = 1L, projectId = 7L, photoUri = "", rowNumber = 1, note = "Alpha photo"),
                ProgressPhoto(id = 2L, projectId = 8L, photoUri = "", rowNumber = 2, note = "Beta photo"),
            )
        val allProjects = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.all_projects)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            val observed by produceState<List<ProgressPhoto>?>(null) { updates.collect { value = it } }
            KnitToolsTheme(isDarkTheme = false) {
                AllPhotosScreen(
                    state =
                        AllPhotosState(observed.orEmpty(), projects, false, emptySet(), isLoading = observed == null),
                    actions = AllPhotosActions({}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
                )
            }
        }
        composeRule.runOnIdle { assertTrue(updates.tryEmit(photos)) }
        composeRule.onNodeWithText(allProjects).performClick()
        composeRule.onNode(hasText("Alpha") and hasAnyAncestor(isPopup())).performClick()
        composeRule.onNodeWithText("Alpha photo").assertExists()
        composeRule.onNodeWithText("Beta photo").assertDoesNotExist()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(updates.tryEmit(photos)) }
        composeRule.onNodeWithText("Alpha photo").assertExists()
        composeRule.onNodeWithText("Beta photo").assertDoesNotExist()

        composeRule.runOnIdle { assertTrue(updates.tryEmit(photos.filter { it.projectId == 8L })) }
        composeRule.onNodeWithText(allProjects).assertExists()
        composeRule.onNodeWithText("Beta photo").assertExists()
    }

    @Test
    fun photoCardsKeepNamesCaptionsAndDatesReadableAndOpenTheOriginalPhoto() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val args = InstrumentationRegistry.getArguments()
        val localized = context.localizedTestContext(args.getString("photoLocale", "fi"))
        val first = "Forest Cardigan with twisted cuffs"
        val second = "Moss Stitch Cowl"
        val note = "The sleeves are blocked and ready for the final fit"
        val madeOn = 1_767_268_800_000L
        val nextDay = madeOn + 86_400_000L
        val projects = listOf(CounterProject(id = 7L, name = first), CounterProject(id = 8L, name = second))
        val portrait = File.createTempFile("gallery-portrait-", ".jpg", context.cacheDir)
        try {
            val swatch = BitmapFactory.decodeResource(context.resources, R.drawable.onboarding_craft_knit)
            val frame = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888)
            try {
                Canvas(frame).apply {
                    drawColor(Color.rgb(211, 207, 183))
                    drawBitmap(swatch, null, Rect(0, 60, 240, 300), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                portrait.outputStream().use { check(frame.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                swatch.recycle()
                frame.recycle()
            }
            val landscape = "android.resource://${context.packageName}/${R.drawable.onboarding_welcome_hero}"
            val photos =
                listOf(
                    ProgressPhoto(1L, 7L, Uri.fromFile(portrait).toString(), 42, note, madeOn),
                    ProgressPhoto(2L, 8L, landscape, 0, createdAt = nextDay),
                )
            var selectedPhotoId by mutableStateOf<Long?>(null)
            composeRule.setContent {
                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides localized.resources.configuration,
                    LocalResources provides localized.resources,
                ) {
                    KnitToolsTheme(isDarkTheme = args.getString("photoDark", "false").toBoolean()) {
                        AllPhotosScreen(
                            state =
                                AllPhotosState(
                                    photos = photos,
                                    projects = projects,
                                    isSelectMode = selectedPhotoId != null,
                                    selectedPhotoIds = setOfNotNull(selectedPhotoId),
                                ),
                            actions =
                                AllPhotosActions(
                                    onDeletePhoto = {},
                                    onEnterSelectMode = { selectedPhotoId = it },
                                    onToggleSelection = {},
                                    onSelectAll = {},
                                    onDeleteSelected = {},
                                    onExitSelectMode = { selectedPhotoId = null },
                                    onBack = {},
                                    deliverDeleteError = { _, _ -> },
                                ),
                        )
                    }
                }
            }
            val locale = localized.resources.configuration.locales[0]
            val dates = SimpleDateFormat(localizedDateTimePattern(locale, "MMMd"), locale)
            val formattedCount = NumberFormat.getIntegerInstance(locale).format(photos.first().rowNumber)
            val count = localized.getString(R.string.photo_count_label_format, formattedCount)
            captureClosedTestingEvidence("library-photo-cards")
            for (name in listOf(first, second)) {
                assertEquals(16.sp, textLayout(name).layoutInput.style.fontSize)
            }
            val caption = textLayout(note, captionPreview = true)
            assertEquals(16.sp, caption.layoutInput.style.fontSize)
            assertEquals(2, caption.lineCount)
            val preview = caption.layoutInput.text.text
            assertTrue(preview.endsWith("…"))
            val visibleWords = preview.dropLast(1)
            assertTrue(note.startsWith(visibleWords) && note.getOrNull(visibleWords.length)?.isWhitespace() == true)
            val reading = textLayout(count).layoutInput.style
            assertEquals(16.sp, reading.fontSize)
            assertEquals(FontWeight.SemiBold, reading.fontWeight)
            for (day in listOf(madeOn, nextDay)) {
                assertEquals(16.sp, textLayout(dates.format(Date(day))).layoutInput.style.fontSize)
            }
            assertProjectNameContrast(first)
            assertProjectNameContrast(second)
            composeRule.onNodeWithText(note).performTouchInput { longClick() }
            composeRule.onNode(hasText(first) and isSelected()).assertIsDisplayed()
            captureClosedTestingEvidence("library-photo-cards-selected")
            assertProjectNameContrast(first)
            pressBack()
            composeRule.onNodeWithText(localized.getString(R.string.all_projects)).performClick()
            composeRule.onNode(hasText(first) and hasAnyAncestor(isPopup())).performClick()
            composeRule.onNodeWithText(second).assertDoesNotExist()
            composeRule.onNodeWithText(note).performClick()
            composeRule.onNode(hasText(note) and hasAnyAncestor(isDialog())).assertIsDisplayed()
            composeRule.onNode(hasText(count) and hasAnyAncestor(isDialog())).assertIsDisplayed()
            composeRule
                .onNodeWithContentDescription(localized.getString(R.string.cancel))
                .assertIsDisplayed()
                .performClick()
            composeRule.onNodeWithText(note).assertIsDisplayed()
        } finally {
            portrait.delete()
        }
    }

    private fun assertProjectNameContrast(name: String) {
        val textStyle = textLayout(name).layoutInput.style
        val text = textStyle.color.luminance()
        val title =
            composeRule
                .onNodeWithText(name, useUnmergedTree = true)
                .captureToImage()
                .toPixelMap()
        val background = title[0, 0].luminance()
        val contrast = (maxOf(text, background) + 0.05f) / (minOf(text, background) + 0.05f)
        assertTrue("Project name contrast was $contrast:1 for $name", contrast >= 4.5f)
    }

    private fun textLayout(
        text: String,
        captionPreview: Boolean = false,
    ): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val node = composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val layout = layouts.single()
        assertFalse("Truncated photo text: $text", layout.multiParagraph.didExceedMaxLines)
        if (!captionPreview) assertEquals(text, layout.layoutInput.text.text)
        assertEquals(layout.layoutInput.text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        val bounds = node.fetchSemanticsNode().boundsInRoot
        for (line in 0 until layout.lineCount) {
            val right = layout.getLineRight(line)
            assertFalse("Ellipsized photo text: $text", layout.isLineEllipsized(line))
            assertTrue("Photo line extends to $right in ${bounds.width}px: $text", right <= bounds.width + 1f)
        }
        assertTrue(
            "Photo text extends outside its visible bounds: $text",
            layout.getLineBottom(layout.lineCount - 1) <= bounds.height + 1f,
        )
        return layout
    }
}
