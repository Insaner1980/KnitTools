package com.finnvek.knittools.ui.screens.counter

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.icu.text.BreakIterator
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.captureClosedTestingEvidence
import com.finnvek.knittools.ui.components.LocalUse24HourTime
import com.finnvek.knittools.ui.components.localizedDateTimePattern
import com.finnvek.knittools.ui.localeThemeCases
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.navigation.shell
import com.finnvek.knittools.ui.pinchZoomIn
import com.finnvek.knittools.ui.screens.library.AllPhotosActions
import com.finnvek.knittools.ui.screens.library.AllPhotosScreen
import com.finnvek.knittools.ui.screens.library.AllPhotosState
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class ProgressPhotoDiscoverabilityTest : CounterActivityTestFixture() {
    private var projects by mutableStateOf(
        listOf(
            CounterProject(id = 1, name = "Syysneule", count = 42),
            CounterProject(id = 2, name = "Kauluri", count = 75),
        ),
    )
    private var photos by mutableStateOf(emptyList<ProgressPhoto>())
    private var selectedIds by mutableStateOf(emptySet<Long>())
    private var library by mutableStateOf(false)
    private var dark by mutableStateOf(false)
    private var language by mutableStateOf("fi")
    private val deletedIds = mutableListOf<Long>()

    @Before
    fun setUp() {
        check(app.packageName.endsWith(".activepolicytest"))
        photos =
            listOf(
                photo(1, 1, R.drawable.onboarding_craft_knit, "Kaarroke"),
                photo(2, 1, R.drawable.onboarding_craft_crochet, "Hiha"),
                photo(3, 1, R.drawable.onboarding_craft_both, "Resorit"),
                photo(4, 1, R.drawable.onboarding_welcome_hero, "Kaulus"),
                photo(5, 2, R.drawable.onboarding_craft_crochet, "Mallitilkku"),
            )
        val activity = rule.activity
        rule.runOnUiThread { showGallery(activity) }
    }

    @Test
    fun projectAndLibraryGalleryEvidence() {
        for (useDark in listOf(false, true)) {
            val theme = if (useDark) "dark" else "light"
            for (showLibrary in listOf(false, true)) {
                rule.runOnIdle {
                    library = showLibrary
                    dark = useDark
                }
                val gallery = if (showLibrary) "library" else "project"
                assertHint()
                rule.onNodeWithText("Kaarroke").assertIsDisplayed()
                captureClosedTestingEvidence("$gallery-$theme")
                if (showLibrary) {
                    rule.onNodeWithText("Kaarroke").performClick()
                    viewerText("Kaarroke").assertIsDisplayed()
                    captureClosedTestingEvidence("viewer-$theme")
                    assertActionLayout(landscape = false)
                    if (!useDark) {
                        viewerText(text(R.string.delete_photo)).performClick()
                        confirmation()
                        captureClosedTestingEvidence("confirmation-light")
                        rule.onNodeWithText(text(R.string.cancel)).performClick()
                        viewerText("Kaarroke").assertIsDisplayed()
                    }
                    rule
                        .onNode(hasContentDescription(text(R.string.cancel)) and hasAnyAncestor(isDialog()))
                        .performClick()
                    viewerText("Kaarroke").assertDoesNotExist()
                    assertHint()
                }
            }
        }
    }

    @Test
    fun projectKeepsRenameAndReturnsToEmptyAfterLastPhoto() {
        val onlyPhoto = photos.first()
        rule.runOnIdle {
            photos = (1L..14L).map { photo(it, 1, R.drawable.onboarding_craft_knit, "Kuva $it") }
        }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey(14L)
        val lastDate = rule.onNodeWithText(dateFor(photos.last(), includeTime = false)).assertIsDisplayed()
        val camera = rule.onNodeWithContentDescription(text(R.string.take_photo)).assertIsDisplayed()
        assertTrue(lastDate.getUnclippedBoundsInRoot().bottom < camera.getUnclippedBoundsInRoot().top)

        rule.runOnIdle { photos = emptyList() }
        assertEmptyGallery()
        rule.onNodeWithContentDescription(text(R.string.take_photo)).assertIsDisplayed()

        rule.runOnIdle { photos = listOf(onlyPhoto.copy(note = null, rowNumber = 42)) }
        assertHint()
        val count = app.localizedTestContext(language).getString(R.string.photo_count_label_format, "42")
        rule.onNodeWithText(count).performClick()
        viewerText(count).assertIsDisplayed()
        assertViewerDate(onlyPhoto)
        pressBack()

        rule.onNodeWithText(count).performTouchInput { longClick() }
        rule.onNodeWithText(text(R.string.rename_photo)).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextReplacement("Uusi kuvateksti")
        rule.onNodeWithText(text(R.string.save)).performClick()
        rule.onAllNodesWithText(count).assertCountEquals(1)
        rule.onNodeWithText("Uusi kuvateksti").performClick()
        viewerText("Uusi kuvateksti").assertIsDisplayed()
        assertTextFits(viewerText(count, unmerged = true), count)
        pressBack()

        rule.onNodeWithText("Uusi kuvateksti").performTouchInput { longClick() }
        rule.onNode(hasSetTextAction()).performTextReplacement("")
        rule.onNodeWithText(text(R.string.save)).performClick()
        rule.onNodeWithText("Uusi kuvateksti").assertDoesNotExist()
        rule.onNodeWithText(count).performTouchInput { longClick() }
        rule.onNode(hasSetTextAction()).performTextReplacement("Toinen kuvateksti")
        rule.onNodeWithText(text(R.string.save)).performClick()
        rule.onNodeWithText("Toinen kuvateksti").performClick()
        assertTextFits(viewerText(count, unmerged = true), count)
        viewerText(text(R.string.delete_photo)).performClick()
        confirmation()
        rule.onNodeWithText(text(R.string.delete)).performClick()
        assertEmptyGallery()
        rule.runOnIdle { assertEquals(listOf(onlyPhoto.id), deletedIds) }
    }

    @Test
    fun filteredLibraryRetainsScrollAndChoosesOnlyFilteredPhotosForBulkDeletion() {
        val (file, shareUri) = ProgressPhotoStorage().createPhotoFile(app, projects.first().id)
        try {
            val bitmap = BitmapFactory.decodeResource(app.resources, R.drawable.onboarding_craft_knit)
            try {
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            val otherProjectPhoto = photos.last()
            val album = (1L..18L).map { photo(it, 1, R.drawable.onboarding_craft_knit, "Kuva $it") }
            val target = album[12].copy(photoUri = shareUri.toString())
            rule.runOnIdle {
                library = true
                photos = album.map { if (it.id == target.id) target else it } + otherProjectPhoto.copy(id = 100)
            }
            assertHint()
            filterToFirstProject()
            assertHint()
            val grid = rule.onNode(hasScrollToIndexAction())
            grid.performScrollToKey(target.id)
            val tile = rule.onNodeWithText(requireNotNull(target.note))
            val top = tile.getUnclippedBoundsInRoot().top
            tile.performClick()
            viewerText(target.note.orEmpty()).assertIsDisplayed()
            assertViewerDate(target)
            val viewport = rule.onNodeWithTag("photo-viewport")
            viewport.pinchZoomIn()
            viewport.performTouchInput { swipeLeft() }
            assertShareIntent(shareUri)
            viewerText(target.note.orEmpty()).assertIsDisplayed()
            viewerText(text(R.string.delete_photo)).performClick()
            rule.onNodeWithText(text(R.string.cancel)).performClick()
            viewerText(target.note.orEmpty()).assertIsDisplayed()
            pressBack()
            assertEquals(top, tile.getUnclippedBoundsInRoot().top)
            rule.onNodeWithText("Mallitilkku").assertDoesNotExist()

            tile.performTouchInput { longClick() }
            rule.onNodeWithText(text(R.string.progress_photo_browse_hint)).assertDoesNotExist()
            rule.onNodeWithText(text(R.string.select_all)).performClick()
            rule.runOnIdle { assertEquals(album.map { it.id }.toSet(), selectedIds) }
            rule.onNodeWithText(text(R.string.delete)).performClick()
            rule.onNodeWithText(text(R.string.delete_photos_title)).assertIsDisplayed()
            rule.onNodeWithText(text(R.string.cancel)).performClick()
            rule.runOnIdle { assertEquals(19, photos.size) }
            pressBack()
            tile.assertIsDisplayed()
            grid.performScrollToIndex(0)
            assertHint()
            rule.onNodeWithText("Kuva 1").performTouchInput { longClick() }
            rule.onNodeWithText(text(R.string.select_all)).performClick()
            rule.onNodeWithText(text(R.string.delete)).performClick()
            rule.onNode(hasText(text(R.string.delete)) and hasAnyAncestor(isDialog())).performClick()
            rule.onNodeWithText("Mallitilkku").assertIsDisplayed()
            assertHint()
            rule.onNodeWithText("Mallitilkku").performClick()
            viewerText(text(R.string.delete_photo)).performClick()
            confirmation()
            rule.onNodeWithText(text(R.string.delete)).performClick()
            assertEmptyGallery()
        } finally {
            check(file.delete())
        }
    }

    @Test
    fun confirmationCancellationRotationAndListChangesKeepOnePhotoTarget() {
        rule.runOnIdle { library = true }
        withRotation {
            val firstId = photos.first().id
            rule.onNodeWithText("Kaarroke").performClick()
            val delete = viewerText(text(R.string.delete_photo))
            delete.performClick()
            confirmation()
            rule.onNodeWithText(text(R.string.cancel)).performClick()
            viewerText("Kaarroke").assertIsDisplayed()
            delete.performClick()
            confirmation()
            shell("input keyevent KEYCODE_BACK")
            rule.waitUntil(5_000) {
                rule.onAllNodesWithText(text(R.string.delete_photo_title)).fetchSemanticsNodes().isEmpty()
            }
            viewerText("Kaarroke").assertIsDisplayed()
            delete.performClick()
            confirmation()
            val title = rule.onNodeWithText(text(R.string.delete_photo_title)).fetchSemanticsNode()
            val dialogTop =
                title.layoutInfo.coordinates
                    .localToScreen(androidx.compose.ui.geometry.Offset.Zero)
                    .y
            val window = rule.activity.window.decorView
            val inset = android.graphics.Rect().also(window::getWindowVisibleDisplayFrame)
            val outsideY = (inset.top + dialogTop.toInt()) / 2
            check(outsideY > inset.top && outsideY < dialogTop - 48 * window.resources.displayMetrics.density)
            shell("input tap ${inset.centerX()} $outsideY")
            rule.onNodeWithText(text(R.string.delete_photo_title)).assertDoesNotExist()
            viewerText("Kaarroke").assertIsDisplayed()
            rule.runOnIdle { assertTrue(deletedIds.isEmpty()) }

            delete.performClick()
            rule.runOnIdle { photos = photos.reversed() }
            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            confirmation()
            rule.onNode(hasText(text(R.string.delete)) and hasAnyAncestor(isDialog())).performClick()
            rule.runOnIdle {
                assertEquals(listOf(firstId), deletedIds)
                assertEquals(listOf(5L, 4L, 3L, 2L), photos.map { it.id })
            }

            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            rule.onNode(hasScrollToIndexAction()).performScrollToKey(2L)
            rule.onNodeWithText("Hiha").performClick()
            delete.performClick()
            rule.runOnIdle { photos = photos.filterNot { it.id == 2L } }
            rule.onNodeWithText(text(R.string.delete_photo_title)).assertDoesNotExist()
            rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
            rule.onNodeWithText("Mallitilkku").performClick()
            viewerText("Mallitilkku").assertIsDisplayed()
            rule.onNodeWithText(text(R.string.delete_photo_title)).assertDoesNotExist()
            pressBack()
            rule.runOnIdle { assertEquals(listOf(firstId), deletedIds) }
        }
    }

    @Test
    fun localizedHintsMetadataAndActionsFitInBothOrientationsAndThemes() {
        val caption = "Ensimmäinen hiha on valmis. Tarkistin kerrosluvun, kavennukset ja hihansuun mitat vielä kerran."
        val longCaption = photos.first().copy(note = caption, rowNumber = 99999)
        val noCaption = photos[1].copy(note = null)
        rule.runOnIdle { photos = listOf(longCaption, noCaption) }
        withRotation {
            for (landscape in listOf(false, true)) {
                if (landscape) rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
                for ((tag, useDark) in localeThemeCases()) {
                    rule.runOnIdle {
                        language = tag as String
                        dark = useDark as Boolean
                    }
                    val date = dateFor(longCaption, includeTime = false)
                    val count = countFor(longCaption)
                    for (showLibrary in listOf(false, true)) {
                        rule.runOnIdle { library = showLibrary }
                        rule.onNode(hasScrollToIndexAction()).performScrollToKey(longCaption.id)
                        val dateNode = rule.onNodeWithText(date, useUnmergedTree = true).performScrollTo()
                        assertTextFits(dateNode, date)
                        assertEquals(16.sp, textLayout(dateNode).layoutInput.style.fontSize)
                        val countNode = rule.onNodeWithText(count, useUnmergedTree = true).performScrollTo()
                        assertTextFits(countNode, count)
                        assertEquals(1, textLayout(countNode).lineCount)
                        val countBounds = countNode.getUnclippedBoundsInRoot()
                        val dateBounds = dateNode.getUnclippedBoundsInRoot()
                        if (dateBounds.left == countBounds.left) {
                            assertTrue(countBounds.bottom <= dateBounds.top)
                        } else {
                            assertTrue(countBounds.right < dateBounds.left)
                        }
                        if (landscape && language in listOf("fi", "de", "pt-BR")) {
                            val gallery = if (showLibrary) "library" else "project"
                            val theme = if (dark) "dark" else "light"
                            captureClosedTestingEvidence("$gallery-metadata-$language-$theme-landscape")
                        }
                    }
                    rule.runOnIdle { library = false }
                    val grid = rule.onNode(hasScrollToIndexAction())
                    grid.performScrollToIndex(0)
                    val hint = assertHint()
                    assertTextFits(hint, text(R.string.progress_photo_browse_hint))
                    grid.performScrollToKey(longCaption.id)
                    rule.onNodeWithText(caption).performClick()
                    assertTextFits(viewerText(caption, unmerged = true), caption)
                    assertTextFits(viewerText(count, unmerged = true), count)
                    assertViewerDate(longCaption)
                    assertActionLayout(landscape)
                    when {
                        landscape && language == "fi" && dark -> captureClosedTestingEvidence("landscape-dark")
                        !landscape && language == "de" && !dark -> captureClosedTestingEvidence("locale-de-light")
                        !landscape && language == "pt-BR" && dark -> captureClosedTestingEvidence("locale-pt-BR-dark")
                    }
                    pressBack()
                }
                rule.onNode(hasScrollToIndexAction()).performScrollToKey(noCaption.id)
                val day = dateFor(noCaption, includeTime = false)
                rule.onNodeWithText(day).performClick()
                assertViewerDate(noCaption)
                viewerText(caption).assertDoesNotExist()
                viewerText("Syysneule").assertDoesNotExist()
                assertActionLayout(landscape)
                pressBack()
            }
        }
    }

    @Test
    fun galleryCaptionsWrapWithoutHidingRecordedCountsOrDates() {
        val short = "Tilkkuneule"
        val twoLines = "Ensimmäisen hihan kavennukset"
        val nearLimit = "Tarkistin vielä kavennukset, hihansuun mitat ja kerrosluvun ennen uuden hihan aloittamista."
        val legacy = "$nearLimit $nearLimit"
        val samples =
            listOf(
                short,
                twoLines,
                legacy,
                "",
                "  \n ",
                nearLimit,
                "Åse, Sølvi ja Äänekoski",
                "neulemallitilkkukavennussilmukkamerkkiohje",
                null,
                null,
                "Hihansuu",
                "$nearLimit Uusi sovitus on vielä tulossa.",
                "Åse  ja\nÄänekoski 🧶",
            )
        val counts = listOf(1, 9, 42, 0, 99, 100, 999, 1000, 9999, 99999, 0, 36, 12)
        val items =
            samples.mapIndexed { index, note ->
                photo(index + 1L, 1, R.drawable.onboarding_craft_knit, note, counts[index])
            }
        rule.runOnIdle { photos = items }

        for (showLibrary in listOf(false, true)) {
            rule.runOnIdle { library = showLibrary }
            val grid = rule.onNode(hasScrollToIndexAction())
            for (item in items) {
                grid.performScrollToKey(item.id)
                val day = dateFor(item, includeTime = false)
                val date = rule.onNodeWithText(day, useUnmergedTree = true)
                assertTextFits(date, day)
                assertEquals(16.sp, textLayout(date).layoutInput.style.fontSize)

                rule.onNodeWithText(countFor(item.copy(rowNumber = 0))).assertDoesNotExist()
                val firstMetadata =
                    if (item.rowNumber != 0) {
                        val count = countFor(item)
                        val countNode = rule.onNodeWithText(count, useUnmergedTree = true)
                        rule.onAllNodesWithText(count, useUnmergedTree = true).assertCountEquals(1)
                        assertTextFits(countNode, count)
                        countNode
                    } else {
                        date
                    }
                val caption = item.note?.takeIf { it.isNotBlank() } ?: continue
                val tileCaption = rule.onNodeWithText(caption, useUnmergedTree = true)
                val layout = textLayout(tileCaption)
                assertEquals(2, layout.layoutInput.maxLines)
                val preview = layout.layoutInput.text.text
                if (preview != caption) {
                    assertTrue(preview.endsWith("…"))
                    val prefix = preview.dropLast(1)
                    assertTrue(prefix.isNotBlank() && caption.startsWith(prefix))
                    assertTrue(caption[prefix.length].isWhitespace())
                    assertFalse(layout.isLineEllipsized(layout.lineCount - 1))
                }
                when (caption) {
                    short -> assertEquals(1, layout.lineCount)
                    twoLines -> assertEquals(2, layout.lineCount)
                    legacy -> assertTrue(preview != caption)
                }

                val captionBounds = tileCaption.getUnclippedBoundsInRoot()
                val metadataBounds = firstMetadata.getUnclippedBoundsInRoot()
                assertEquals(captionBounds.left, metadataBounds.left)
                assertTrue(captionBounds.bottom <= metadataBounds.top)
            }

            grid.performScrollToKey(3L)
            val tile = rule.onNodeWithText(legacy)
            tile.performClick()
            viewerText(legacy).assertIsDisplayed()
            assertTextFits(viewerText(countFor(items[2]), unmerged = true), countFor(items[2]))
            assertViewerDate(items[2])
            pressBack()
            if (!showLibrary) {
                tile.performTouchInput { longClick() }
                rule.onNode(hasSetTextAction() and hasText(legacy)).assertIsDisplayed()
                pressBack()
            }
        }
    }

    @Test
    fun eachPhotoKeepsItsRecordedCountWhenProjectCountAndNameChange() {
        val first = photos.first().copy(note = "Sama kuvateksti", rowNumber = 42)
        val second = photos[1].copy(note = "Hihansuu", rowNumber = 36)
        val other = photos.last().copy(note = first.note, rowNumber = 9)
        rule.runOnIdle { photos = listOf(first, second, other) }
        rule.onNodeWithText(countFor(first)).assertIsDisplayed()
        rule.runOnIdle {
            projects = listOf(projects.first().copy(count = 45, name = "Uusi nimi"), projects.last())
        }
        assertHistoricalCount(first)
        rule.runOnIdle { library = true }
        for (photo in listOf(first, second, other)) {
            rule.onNode(hasScrollToIndexAction()).performScrollToKey(photo.id)
            assertHistoricalCount(photo)
        }
    }

    private fun assertHistoricalCount(photo: ProgressPhoto) {
        val count = countFor(photo)
        rule.onNodeWithText(count).performClick()
        viewerText(requireNotNull(photo.note)).assertIsDisplayed()
        assertTextFits(viewerText(count, unmerged = true), count)
        assertViewerDate(photo)
        pressBack()
    }

    @Test
    fun adjacentPhotosAlignReadingsAndDatesWithDifferentCaptionLengths() {
        val captions = listOf("Hihan kavennukset alkavat", "Kaarroke valmis", "Ensimmäinen hiha", null, "Mallipala")
        val counts = listOf(42, 36, 28, 12, 0)
        val items =
            photos.mapIndexed { index, original ->
                original.copy(
                    projectId = 1,
                    note = captions[index],
                    rowNumber = counts[index],
                    createdAt = 1_797_525_360_000L - index * 86_400_000L,
                    photoUri = galleryImage(index, original.photoUri),
                )
            }
        rule.runOnIdle { photos = items }
        for (tag in listOf("fi", "de", "pt-BR")) {
            for (useDark in listOf(false, true)) {
                for (showLibrary in listOf(false, true)) {
                    rule.runOnIdle {
                        language = tag
                        dark = useDark
                        library = showLibrary
                    }
                    rule.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
                    val gallery = if (showLibrary) "library" else "project"
                    val theme = if (useDark) "dark" else "light"
                    captureClosedTestingEvidence("rows-$gallery-$tag-$theme")
                    assertAligned(items[0], items[1])
                    val firstLeft = rule.onNodeWithText(countFor(items[0])).getUnclippedBoundsInRoot().left
                    val grid = rule.onNode(hasScrollToIndexAction())
                    grid.performScrollToKey(items[2].id)
                    if (rule.onNodeWithText(countFor(items[2])).getUnclippedBoundsInRoot().left == firstLeft) {
                        assertAligned(items[2], items[3])
                    }
                }
            }
        }
    }

    private fun galleryImage(
        index: Int,
        fallback: String,
    ): String {
        val fixture = File(app.cacheDir, "gallery-$index.jpg")
        return if (fixture.isFile) Uri.fromFile(fixture).toString() else fallback
    }

    private fun assertAligned(
        first: ProgressPhoto,
        second: ProgressPhoto,
    ) {
        fun top(label: String): Float {
            val node = rule.onNodeWithText(label, useUnmergedTree = true)
            return node.getUnclippedBoundsInRoot().top.value
        }

        val firstDate = dateFor(first, includeTime = false)
        val secondDate = dateFor(second, includeTime = false)
        assertEquals(top(firstDate), top(secondDate), 0.5f)
        assertEquals(top(countFor(first)), top(countFor(second)), 0.5f)
    }

    @Test
    fun longViewerCaptionScrollsWhileReadingAndActionsStayVisible() {
        val args = InstrumentationRegistry.getArguments()
        language = args.getString("photoLocale") ?: "fi"
        dark = args.getString("photoTheme") == "dark"
        val caption =
            when (language) {
                "de" -> "Der erste Ärmel ist fertig. Die Maschen am Bündchen sind überprüft. ".repeat(5)
                "pt-BR" -> "A primeira manga está pronta. Conferi as diminuições e as medidas do punho. ".repeat(5)
                else -> "Kirjasin hihan mitat ja silmukkamäärän. ".repeat(18) + "Seuraavaksi viimeistelen hihansuun."
            }.trimEnd()
        val first = photos.first()
        val photo = first.copy(note = caption, rowNumber = 99999, photoUri = galleryImage(4, first.photoUri))
        rule.runOnIdle { photos = listOf(photo) }
        withRotation {
            val count = countFor(photo)
            rule.onNodeWithText(count).performClick()
            viewerText(caption).assertIsDisplayed()
            viewerText(count).assertIsDisplayed()

            rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
            val captionScroll = viewerText(caption, unmerged = true)
            val range = captionScroll.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            assertTrue(range.maxValue() > 0f)
            val bounds = captionScroll.fetchSemanticsNode().boundsInRoot
            val layout = textLayout(captionScroll)
            val completeLine =
                (0 until layout.lineCount).any { kotlin.math.abs(layout.getLineBottom(it) - bounds.height) <= 1f }
            assertTrue("Incomplete caption line at ${bounds.height} px", completeLine)
            captureClosedTestingEvidence("viewer-whole-lines-$language")
            captionScroll.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
                assertTrue(scroll(0f, range.maxValue()))
            }
            rule.waitUntil(5_000) { range.value() >= range.maxValue() - 1f }
            assertTextFits(viewerText(count, unmerged = true), count)
            assertViewerDate(photo)
            assertActionLayout(landscape = true)
            captureClosedTestingEvidence("viewer-final-$language")
            pressBack()
        }
    }

    private fun textLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            assertTrue(it(layouts))
        }
        return layouts.single()
    }

    private fun assertHint(): SemanticsNodeInteraction {
        val hint = text(R.string.progress_photo_browse_hint)
        rule.onAllNodesWithText(hint).assertCountEquals(1)
        return rule.onNodeWithText(hint).assertIsDisplayed()
    }

    private fun assertEmptyGallery() {
        rule.onNodeWithText(text(R.string.no_photos)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.progress_photo_browse_hint)).assertDoesNotExist()
    }

    private fun filterToFirstProject() {
        rule.onNodeWithText(text(R.string.all_projects)).performClick()
        rule.onNode(hasText(projects.first().name) and hasAnyAncestor(isPopup())).performClick()
    }

    private fun confirmation() {
        rule.onNodeWithText(text(R.string.delete_photo_title)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.delete_photo_confirm)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.cancel)).assertIsDisplayed()
    }

    private fun assertShareIntent(uri: Uri) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var chooser: Intent? = null
        val monitor =
            object : Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                    if (intent.action != Intent.ACTION_CHOOSER) return null
                    chooser = intent
                    return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                }
            }
        instrumentation.addMonitor(monitor)
        try {
            viewerText(text(R.string.share_photo)).performClick()
            rule.runOnIdle {
                val action = requireNotNull(chooser)
                val sending = IntentCompat.getParcelableExtra(action, Intent.EXTRA_INTENT, Intent::class.java)
                requireNotNull(sending)
                assertEquals(Intent.ACTION_SEND, sending.action)
                assertEquals("image/jpeg", sending.type)
                assertEquals(uri, IntentCompat.getParcelableExtra(sending, Intent.EXTRA_STREAM, Uri::class.java))
                assertEquals(uri, sending.clipData?.getItemAt(0)?.uri)
                assertTrue(sending.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    private fun assertActionLayout(landscape: Boolean) {
        val shareLabel = text(R.string.share_photo)
        val deleteLabel = text(R.string.delete_photo)
        for (label in listOf(shareLabel, deleteLabel)) {
            rule.onAllNodesWithText(label).assertCountEquals(1)
            assertTextFits(viewerText(label, unmerged = true), label)
        }
        val shareAction = viewerText(shareLabel)
        val deleteAction = viewerText(deleteLabel)
        val share = shareAction.getUnclippedBoundsInRoot()
        val delete = deleteAction.getUnclippedBoundsInRoot()
        val viewport = rule.onNodeWithTag("photo-viewport").getUnclippedBoundsInRoot()
        val closeAction = rule.onNodeWithContentDescription(text(R.string.cancel)).assertIsDisplayed()
        for (action in listOf(shareAction, deleteAction, closeAction)) {
            val node = action.fetchSemanticsNode()
            val touchBounds = node.touchBoundsInRoot
            val minimumPixels = with(node.layoutInfo.density) { 48.dp.roundToPx() }
            assertTrue(
                "Expected a ${minimumPixels}px touch target, got $touchBounds",
                touchBounds.width.roundToInt() >= minimumPixels && touchBounds.height.roundToInt() >= minimumPixels,
            )
        }
        assertTrue(share.right < delete.left)
        assertEquals(share.top, delete.top)
        assertEquals(share.bottom, delete.bottom)
        val widthDifference = (share.right - share.left) - (delete.right - delete.left)
        assertTrue("Action buttons must have the same width", widthDifference in -1.dp..1.dp)
        assertTrue("The photo area must be usable", viewport.bottom - viewport.top > 140.dp)
        assertTrue("The photo area must be usable", viewport.right - viewport.left > 180.dp)
        assertTrue(if (landscape) viewport.right <= share.left else viewport.bottom <= share.top)
    }

    private fun assertTextFits(
        node: SemanticsNodeInteraction,
        value: String,
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.assertIsDisplayed().performSemanticsAction(SemanticsActions.GetTextLayoutResult) {
            assertTrue(it(layouts))
        }
        val layout = layouts.single()
        val semantics = node.fetchSemanticsNode()
        val bounds = semantics.boundsInRoot
        val pixelTolerance = with(semantics.layoutInfo.density) { 1.dp.toPx() }
        // Compose centers the paragraph in its available width before measuring the wrap-content node.
        val paragraphOffset =
            if (layout.layoutInput.style.textAlign == TextAlign.Center) {
                (layout.multiParagraph.width - layout.size.width) / 2f
            } else {
                0f
            }
        assertFalse(
            "Truncated $language text: $value, layout ${layout.size}, bounds $bounds",
            layout.multiParagraph.didExceedMaxLines,
        )
        assertEquals(value.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
        val lineBreaks = BreakIterator.getLineInstance(Locale.forLanguageTag(language)).apply { setText(value) }
        for (line in 0 until layout.lineCount) {
            val end = layout.getLineEnd(line, visibleEnd = true)
            val first = layout.getBoundingBox(layout.getLineStart(line))
            val last = layout.getBoundingBox(end - 1)
            assertTrue("Clipped start of $language text: $value", first.left - paragraphOffset >= -pixelTolerance)
            assertTrue(
                "Clipped end of $language text: $value, character $last, bounds $bounds",
                last.right - paragraphOffset <= bounds.width + pixelTolerance &&
                    last.bottom <= bounds.height + pixelTolerance,
            )
            val lineEnd = layout.getLineEnd(line)
            assertTrue("Invalid $language line break at $lineEnd: $value", lineBreaks.isBoundary(lineEnd))
        }
    }

    private fun viewerText(
        value: String,
        unmerged: Boolean = false,
    ) = rule.onNode(hasText(value) and hasAnyAncestor(isDialog()), useUnmergedTree = unmerged)

    private fun text(id: Int): String = app.localizedTestContext(language).getString(id)

    private fun countFor(photo: ProgressPhoto): String {
        val localized = app.localizedTestContext(language)
        val numbers = NumberFormat.getIntegerInstance(localized.resources.configuration.locales[0])
        return localized.getString(R.string.photo_count_label_format, numbers.format(photo.rowNumber))
    }

    private fun assertViewerDate(photo: ProgressPhoto) {
        val date = dateFor(photo)
        val labels =
            rule
                .onAllNodes(hasAnyAncestor(isDialog()), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .flatMap { it.config.getOrElse(SemanticsProperties.Text) { emptyList() } }
                .map { it.text }
        assertTrue("Expected $date in $labels", date in labels)
        assertTextFits(viewerText(date, unmerged = true), date)
    }

    private fun dateFor(
        photo: ProgressPhoto,
        includeTime: Boolean = true,
    ): String {
        val resources = app.localizedTestContext(language).resources
        val locale = resources.configuration.locales[0]
        val skeleton = if (includeTime) "yMMMdHm" else "MMMd"
        val pattern = localizedDateTimePattern(locale, skeleton)
        return SimpleDateFormat(pattern, locale).format(Date(photo.createdAt))
    }

    private fun withRotation(test: () -> Unit) {
        val previousOrientation = rule.activity.requestedOrientation
        val callback =
            ActivityLifecycleCallback { activity, stage ->
                if (activity is MainActivity && stage == Stage.STARTED) showGallery(activity)
            }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        monitor.addLifecycleCallback(callback)
        try {
            rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
            test()
        } finally {
            monitor.removeLifecycleCallback(callback)
            rule.runOnUiThread { rule.activity.requestedOrientation = previousOrientation }
        }
    }

    private fun rotate(
        requestedOrientation: Int,
        expectedOrientation: Int,
    ) {
        rule.runOnUiThread { rule.activity.requestedOrientation = requestedOrientation }
        rule.waitUntil(10_000) { rule.activity.resources.configuration.orientation == expectedOrientation }
    }

    private fun deletePhoto(photo: ProgressPhoto) {
        deletedIds += photo.id
        photos = photos.filterNot { it.id == photo.id }
    }

    private fun photo(
        id: Long,
        projectId: Long,
        image: Int,
        note: String?,
        count: Int = 0,
    ) = ProgressPhoto(
        id = id,
        projectId = projectId,
        photoUri = "android.resource://${app.packageName}/$image",
        note = note,
        rowNumber = count,
        createdAt = 1_797_246_600_000L - id * 86_400_000L,
    )

    private fun showGallery(activity: MainActivity) {
        activity.setContent {
            val localized = activity.localizedTestContext(language)
            KnitToolsTheme(isDarkTheme = dark) {
                CompositionLocalProvider(
                    LocalResources provides localized.resources,
                    LocalConfiguration provides localized.resources.configuration,
                    LocalUse24HourTime provides true,
                ) {
                    if (library) {
                        AllPhotosScreen(
                            state = AllPhotosState(photos, projects, selectedIds.isNotEmpty(), selectedIds),
                            actions =
                                AllPhotosActions(
                                    onDeletePhoto = ::deletePhoto,
                                    onEnterSelectMode = { selectedIds = setOf(it) },
                                    onToggleSelection = {
                                        selectedIds = if (it in selectedIds) selectedIds - it else selectedIds + it
                                    },
                                    onSelectAll = { selectedIds = it.toSet() },
                                    onDeleteSelected = {
                                        photos = photos.filterNot { it.id in selectedIds }
                                        selectedIds = emptySet()
                                    },
                                    onExitSelectMode = { selectedIds = emptySet() },
                                    onBack = {},
                                    deliverDeleteError = { _, _ -> },
                                ),
                        )
                    } else {
                        PhotoGalleryScreen(
                            photos = photos.filter { it.projectId == projects.first().id },
                            projectId = projects.first().id,
                            canCreatePhoto = true,
                            proState = ProState(status = ProStatus.PRO_PURCHASED),
                            proAccessReady = true,
                            onBack = {},
                            onSeePro = {},
                            actions =
                                PhotoGalleryActions(
                                    authorizePhotoCreation = { false },
                                    cancelPhotoCreation = {},
                                    createPhotoCaptureTarget = { _, _, _ -> },
                                    deletePendingPhotoFile = {},
                                    savePhoto = { _, _ -> false },
                                    deletePhoto = ::deletePhoto,
                                    updateNote = { id, note ->
                                        photos = photos.map { if (it.id == id) it.copy(note = note) else it }
                                    },
                                ),
                            projectName = projects.first().name,
                        )
                    }
                }
            }
        }
    }
}
