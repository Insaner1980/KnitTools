package com.finnvek.knittools.ui.screens.pattern

import android.graphics.Bitmap
import android.graphics.Color
import android.icu.text.BreakIterator
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.text.NumberFormat
import java.util.Locale

class PatternImageImportSurfaceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun angleControlsStayDisabledDuringApply() {
        composeRule.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                PatternImageStraighteningEditor(
                    painter = null,
                    draft = PatternImageAdjustment(1, 5),
                    grid = true,
                    onGridChange = {},
                    onAdjustmentChange = {},
                    onCancel = {},
                    onApply = {},
                    applying = true,
                    canApply = true,
                    applyFailed = false,
                )
            }
        }

        composeRule.onNodeWithTag("pattern-straighten-slider").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_angle_decrease)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_angle_increase)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pattern_image_rotate_left)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pattern_image_restore_original)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pattern_image_apply_adjustment)).assertIsNotEnabled()
    }

    // CPD-OFF: Compose-testin pintafixture pidetaan skenaarion yhteydessa.
    @Test
    fun onePageShowsPreviewAndRemoveWithoutOrderingControls() {
        composeRule.setContent {
            MaterialTheme {
                PatternImageImportSurface(
                    state = state(listOf(page("one"))),
                    onAddMore = {},
                    onMoveEarlier = {},
                    onMoveLater = {},
                    onRemove = {},
                    onCreate = {},
                    onCancel = {},
                    onPreviewFailed = {},
                    onApplyAdjustment = { _, _ -> true },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.pattern_image_import_title)).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.pattern_image_preview_hint)).assertCountEquals(1)
        composeRule.onNodeWithText(plural(R.plurals.pattern_images_selected, 1, 1)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pattern_page_indicator, 1, 1)).assertIsDisplayed()
        composeRule.onNodeWithTag("pattern-image-preview-one").assertIsDisplayed().assertHeightIsAtLeast(138.dp)
        composeRule.onNodeWithText(plural(R.plurals.pattern_images_selected_reorder, 1, 1)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_move_earlier, 1)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_move_later, 1)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pattern_image_remove_page_label)).assertIsDisplayed()
        composeRule
            .onNodeWithContentDescription(string(R.string.pattern_image_remove_page, 1))
            .assertIsEnabled()
            .also(::assertTouchSize)
        composeRule
            .onNodeWithText(string(R.string.pattern_image_create_pdf))
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
    }

    // CPD-ON

    @Test
    fun conversionProgressIsVisibleAndControlsAreDisabled() {
        composeRule.setContent {
            MaterialTheme {
                PatternImageImportSurface(
                    state =
                        state(listOf(page("one"), page("two"))).copy(
                            phase = PatternImageImportPhase.CONVERTING,
                            progress = PatternImageProgress(1, 2),
                        ),
                    onAddMore = {},
                    onMoveEarlier = {},
                    onMoveLater = {},
                    onRemove = {},
                    onCreate = {},
                    onCancel = {},
                    onPreviewFailed = {},
                    onApplyAdjustment = { _, _ -> true },
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.pattern_image_preview_hint)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pattern_image_conversion_progress, 1, 2)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_move_later, 1)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_remove_page, 1)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pattern_image_add_more)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.pattern_image_create_pdf)).assertIsNotEnabled()
        composeRule
            .onNodeWithText(string(R.string.pattern_image_cancel_conversion))
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun invalidPreviewBlocksCreationAndPendingAttachmentDisablesEditing() {
        var importState by mutableStateOf(
            state(listOf(page("one"), page("two"))).copy(
                phase = PatternImageImportPhase.ERROR,
                error = PatternImageImportError.IMAGE_TOO_LARGE,
                invalidPageIds = setOf("one"),
                duplicatesIgnored = 1,
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                PatternImageImportSurface(
                    state = importState,
                    onAddMore = {},
                    onMoveEarlier = {},
                    onMoveLater = {},
                    onRemove = {},
                    onCreate = {},
                    onCancel = {},
                    onPreviewFailed = {},
                    onApplyAdjustment = { _, _ -> true },
                )
            }
        }

        val create = composeRule.onNodeWithText(string(R.string.pattern_image_create_pdf))
        composeRule.onNodeWithText(string(R.string.pattern_image_error_unsupported)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pattern_image_error_image_too_large)).assertIsDisplayed()
        create.assertIsNotEnabled()
        val hint = composeRule.onNodeWithText(string(R.string.pattern_image_preview_hint))
        val duplicates = composeRule.onNodeWithText(plural(R.plurals.pattern_image_duplicates_ignored, 1, 1))
        hint.assertIsDisplayed()
        assertTrue(hint.getUnclippedBoundsInRoot().bottom <= duplicates.getUnclippedBoundsInRoot().top)
        composeRule.onNodeWithTag("pattern-image-preview-one").assertIsNotEnabled()
        composeRule.onNodeWithTag("pattern-image-preview-two").assertIsEnabled()

        composeRule.runOnIdle { importState = importState.copy(invalidPageIds = setOf("one", "two")) }
        hint.assertDoesNotExist()
        create.assertIsNotEnabled()

        composeRule.runOnIdle {
            importState =
                importState.copy(
                    invalidPageIds = emptySet(),
                    phase = PatternImageImportPhase.ERROR,
                    error = PatternImageImportError.ATTACHMENT,
                    attachmentPending = true,
                )
        }
        hint.assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.pattern_image_error_attachment)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.pattern_image_add_more)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_move_later, 1)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.pattern_image_remove_page, 1)).assertIsNotEnabled()
        create.assertIsEnabled()
    }

    @Test
    fun createErrorIsVisibleWhilePageListStaysScrolled() {
        val pageCount = 8
        var importState by mutableStateOf(state(List(pageCount) { page("page-${it + 1}") }))
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.height(420.dp)) {
                    PatternImageImportSurface(
                        state = importState,
                        onAddMore = {},
                        onMoveEarlier = {},
                        onMoveLater = {},
                        onRemove = {},
                        onCreate = {
                            importState =
                                importState.copy(
                                    phase = PatternImageImportPhase.ERROR,
                                    error = PatternImageImportError.ATTACHMENT,
                                )
                        },
                        onCancel = {},
                        onPreviewFailed = {},
                    )
                }
            }
        }

        val title = composeRule.onNodeWithText(string(R.string.pattern_image_import_title))
        val lastPage = composeRule.onNodeWithText(string(R.string.pattern_page_indicator, pageCount, pageCount))
        title.assertIsDisplayed()
        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(pageCount)
        title.assertIsNotDisplayed()
        lastPage.assertIsDisplayed()

        composeRule
            .onNodeWithText(string(R.string.pattern_image_create_pdf))
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithText(string(R.string.pattern_image_error_attachment)).assertIsDisplayed()
        lastPage.assertIsDisplayed()
    }

    @Test
    fun pageActionsAndTwoDigitPositionsFitInEveryAppLanguage() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val languages = AppLanguage.entries.mapNotNull(AppLanguage::languageTag)
        val maxPages = PatternImageImportLimits.MAX_PAGES
        val englishHint = app.localizedTestContext("en").getString(R.string.pattern_image_preview_hint)
        val footerActions = listOf(R.string.pattern_image_add_more, R.string.pattern_image_create_pdf, R.string.cancel)
        val pages = List(maxPages) { page("page-${it + 1}") }
        var language by mutableStateOf(languages.first())
        var pageCount by mutableStateOf(maxPages)
        composeRule.setContent {
            val context = app.localizedTestContext(language)
            CompositionLocalProvider(LocalContext provides context, LocalResources provides context.resources) {
                KnitToolsTheme(isDarkTheme = false) {
                    key(language) {
                        PatternImageImportSurface(
                            state = state(pages.take(pageCount)),
                            onAddMore = {},
                            onMoveEarlier = {},
                            onMoveLater = {},
                            onRemove = {},
                            onCreate = {},
                            onCancel = {},
                            onPreviewFailed = {},
                            onApplyAdjustment = { _, _ -> true },
                        )
                    }
                }
            }
        }

        for (locale in languages) {
            composeRule.runOnIdle {
                language = locale
                pageCount = maxPages
            }
            val context = app.localizedTestContext(locale)
            val resources = context.resources
            val header = resources.getQuantityString(R.plurals.pattern_images_selected_reorder, maxPages, maxPages)
            val removeLabel = context.getString(R.string.pattern_image_remove_page_label)
            composeRule.onNodeWithText(header).assertIsDisplayed()
            assertTextFits(header, locale)
            val hint = context.getString(R.string.pattern_image_preview_hint)
            if (locale != "en") assertTrue("$locale uses the English hint", hint != englishHint)
            composeRule.onAllNodesWithText(hint).assertCountEquals(1)
            assertTextFits(hint, locale)
            composeRule.onNodeWithText(context.getString(R.string.pattern_image_add_more)).assertIsNotEnabled()

            val list = composeRule.onNode(hasScrollToIndexAction())
            val earlier = context.getString(R.string.pattern_image_move_earlier, maxPages)
            val later = context.getString(R.string.pattern_image_move_later, maxPages)
            list.performScrollToIndex(10)
            composeRule.onNodeWithText(hint).assertIsNotDisplayed()
            val middleIndicator = context.getString(R.string.pattern_page_indicator, 10, maxPages)
            composeRule.onNodeWithText(middleIndicator).assertIsDisplayed()
            assertTextFits(middleIndicator, locale)

            list.performScrollToIndex(maxPages)
            val lastIndicator = context.getString(R.string.pattern_page_indicator, maxPages, maxPages)
            composeRule.onNodeWithText(lastIndicator).assertIsDisplayed()
            assertTextFits(lastIndicator, locale)
            val up = composeRule.onNodeWithContentDescription(earlier).assertIsEnabled()
            val down = composeRule.onNodeWithContentDescription(later).assertIsNotEnabled()
            assertTouchSize(up)
            assertTouchSize(down)
            val upBounds = up.getUnclippedBoundsInRoot()
            val downBounds = down.getUnclippedBoundsInRoot()
            val removeDescription = context.getString(R.string.pattern_image_remove_page, maxPages)
            val remove =
                composeRule
                    .onNodeWithContentDescription(removeDescription)
                    .assertIsDisplayed()
                    .assertIsEnabled()
            assertTouchSize(remove)
            assertTextFits(
                removeLabel,
                locale,
                composeRule.onNode(
                    hasText(removeLabel) and hasAnyAncestor(hasContentDescription(removeDescription)),
                    useUnmergedTree = true,
                ),
            )
            val removeBounds = remove.getUnclippedBoundsInRoot()
            assertEquals(upBounds.left, downBounds.left)
            assertTrue(locale, upBounds.bottom < downBounds.top && downBounds.right < removeBounds.left)
            for (action in footerActions) {
                val label = context.getString(action)
                composeRule.onNodeWithText(label).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                assertTextFits(label, locale)
            }

            list.performScrollToIndex(0)
            composeRule.runOnIdle { pageCount = 1 }
            val singular = resources.getQuantityString(R.plurals.pattern_images_selected, 1, 1)
            composeRule.onNodeWithText(singular).assertIsDisplayed()
            assertTextFits(singular, locale)
            assertTextFits(hint, locale)
            assertTextFits(removeLabel, locale)
            composeRule
                .onNodeWithContentDescription(context.getString(R.string.pattern_image_move_later, 1))
                .assertDoesNotExist()
        }
    }

    @Test
    fun previewRestoresForTheSamePageAndClosesWhenTheImportCanNoLongerShowIt() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val image = File.createTempFile("pattern-preview-restore-", ".png", app.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(260, 440, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.BLUE)
            try {
                image.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally {
                bitmap.recycle()
            }
            val page = page("first").copy(stagedPath = image.path)
            val ready = state(listOf(page)).copy(projectId = 1L, sessionId = "session-a")
            var current by mutableStateOf(ready)
            val restoration = StateRestorationTester(composeRule)
            restoration.setContent {
                KnitToolsTheme {
                    PatternImageImportSurface(
                        state = current,
                        onAddMore = {},
                        onMoveEarlier = {},
                        onMoveLater = {},
                        onRemove = {},
                        onCreate = {},
                        onCancel = {},
                        onPreviewFailed = {},
                    )
                }
            }

            val viewer = composeRule.onNodeWithTag("pattern-image-viewer")
            val zoomIn = composeRule.onNodeWithContentDescription(string(R.string.pattern_image_preview_zoom_in))
            val thumbnail = composeRule.onNodeWithTag("pattern-image-preview-${page.id}")
            val zoom = composeRule.onNodeWithTag("pattern-image-zoom-level")
            val format = NumberFormat.getPercentInstance(app.resources.configuration.locales[0])
            composeRule.onNodeWithText(string(R.string.pattern_image_preview_hint)).assertDoesNotExist()
            thumbnail.performClick()
            viewer.assertIsDisplayed()
            composeRule.waitUntil(5_000) {
                zoomIn.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) == null
            }
            zoomIn.performClick()
            zoom.assertTextEquals(format.format(1.25))
            restoration.emulateSavedInstanceStateRestore()
            viewer.assertIsDisplayed()
            zoom.assertTextEquals(format.format(1.25))

            composeRule.runOnIdle { current = ready.copy(phase = PatternImageImportPhase.CONVERTING) }
            viewer.assertDoesNotExist()
            thumbnail.assertIsNotEnabled()
            composeRule.runOnIdle { current = ready.copy(pickerRequestId = "pending") }
            thumbnail.assertIsNotEnabled()
            composeRule.runOnIdle { current = ready }
            viewer.assertDoesNotExist()
            thumbnail.performClick()
            zoom.assertTextEquals(format.format(1.0))
            composeRule.runOnIdle { current = ready.copy(sessionId = "session-b") }
            viewer.assertDoesNotExist()
            thumbnail.performClick()
            composeRule.runOnIdle { current = current.copy(invalidPageIds = setOf(page.id)) }
            viewer.assertDoesNotExist()
            thumbnail.assertIsNotEnabled()
        } finally {
            image.delete()
        }
    }

    private fun assertTouchSize(node: SemanticsNodeInteraction) {
        val bounds = node.fetchSemanticsNode().touchBoundsInRoot
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val density = context.resources.displayMetrics.density
        assertTrue("Touch bounds: $bounds", bounds.width / density >= 47.5f && bounds.height / density >= 47.5f)
    }

    private fun assertTextFits(
        text: String,
        locale: String,
        node: SemanticsNodeInteraction = composeRule.onNodeWithText(text, useUnmergedTree = true),
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertTrue("$locale: missing layout for $text", layouts.isNotEmpty())
        val lineBreaks = BreakIterator.getLineInstance(Locale.forLanguageTag(locale)).apply { setText(text) }
        layouts.forEach { layout ->
            assertFalse("$locale: truncated $text", layout.multiParagraph.didExceedMaxLines)
            assertFalse("$locale: ellipsized $text", (0 until layout.lineCount).any(layout::isLineEllipsized))
            assertFalse("$locale: text exceeds its height: $text", layout.didOverflowHeight)
            assertEquals(
                "$locale: incomplete label",
                text.length,
                layout.getLineEnd(layout.lineCount - 1, visibleEnd = true),
            )
            for (line in 1 until layout.lineCount) {
                val start = layout.getLineStart(line)
                assertTrue("$locale: invalid line break at $start in $text", lineBreaks.isBoundary(start))
            }
        }
    }

    @Test
    fun narrowLayoutLetsLargeFontActionsGrowWithoutClipping() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp).height(640.dp)) {
                        PatternImageImportSurface(
                            state = state(listOf(page("one"))),
                            onAddMore = {},
                            onMoveEarlier = {},
                            onMoveLater = {},
                            onRemove = {},
                            onCreate = {},
                            onCancel = {},
                            onPreviewFailed = {},
                        )
                    }
                }
            }
        }

        composeRule
            .onNodeWithText(string(R.string.pattern_image_add_more))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule
            .onNodeWithText(string(R.string.pattern_image_create_pdf))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(72.dp)
        composeRule
            .onNodeWithText(string(R.string.cancel))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun narrowActionsRemainReadableAndClickable() = verifyActions(320, 1f)

    @Test
    fun largeFontActionsRemainReadableAndClickable() = verifyActions(400, 2f)

    @Test
    fun narrowLargeFontActionsRemainReadableAndClickable() = verifyActions(320, 2f)

    private fun verifyActions(
        width: Int,
        fontScale: Float,
    ) {
        val actions = mutableListOf<String>()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(width.dp).height(640.dp)) {
                        PatternImageImportSurface(
                            state = state(listOf(page("one"), page("two"))),
                            onAddMore = { actions += "add" },
                            onMoveEarlier = { actions += "earlier" },
                            onMoveLater = { actions += "later" },
                            onRemove = { actions += "remove" },
                            onCreate = { actions += "create" },
                            onCancel = { actions += "cancel" },
                            onPreviewFailed = {},
                        )
                    }
                }
            }
        }
        listOf(R.string.pattern_image_add_more, R.string.pattern_image_create_pdf, R.string.cancel).forEach { id ->
            val label = string(id)
            composeRule
                .onNodeWithText(label)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule
                .onNodeWithText(label, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("Text layout must be measured", layouts.isEmpty())
            val snapshot =
                File(
                    InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
                    "audit16-ui-$width-$fontScale.png",
                )
            snapshot.outputStream().use {
                composeRule
                    .onRoot()
                    .captureToImage()
                    .asAndroidBitmap()
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            assertTrue(
                "Text must not be clipped at $width dp and $fontScale font scale: $label; " +
                    layouts.joinToString {
                        "size=${it.size}, paragraph=${it.multiParagraph.width}x${it.multiParagraph.height}, width=${it.didOverflowWidth}, height=${it.didOverflowHeight}, lines=${it.lineCount}"
                    },
                layouts.all { layout ->
                    val glyphs =
                        layout.layoutInput.text.indices
                            .filterNot { layout.layoutInput.text[it].isWhitespace() }
                            .map(layout::getBoundingBox)
                    !layout.multiParagraph.didExceedMaxLines &&
                        (0 until layout.lineCount).none(layout::isLineEllipsized) &&
                        glyphs.all { bounds ->
                            bounds.left >= -0.5f &&
                                bounds.top >= -0.5f &&
                                bounds.right <= layout.size.width + 0.5f &&
                                bounds.bottom <= layout.size.height + 0.5f
                        }
                },
            )
            composeRule.onNodeWithText(label).performTouchInput { click() }
        }
        composeRule
            .onNodeWithContentDescription(string(R.string.pattern_image_move_later, 1))
            .performScrollTo()
            .assertIsDisplayed()
            .performTouchInput { click() }
        composeRule
            .onNodeWithContentDescription(string(R.string.pattern_image_remove_page, 1))
            .performScrollTo()
            .assertIsDisplayed()
            .performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(listOf("add", "create", "cancel", "later", "remove"), actions) }
    }

    private fun state(pages: List<StagedPatternPage>) =
        PatternImageImportUiState(
            projectId = 7L,
            sessionId = "session-a",
            selection = PatternImageSelection(pages),
            phase = PatternImageImportPhase.READY,
        )

    private fun string(
        @StringRes id: Int,
        vararg arguments: Any,
    ): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *arguments)

    private fun plural(
        @PluralsRes id: Int,
        quantity: Int,
        vararg arguments: Any,
    ): String =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext
            .resources
            .getQuantityString(id, quantity, *arguments)

    private fun page(id: String) =
        StagedPatternPage(
            id = id,
            sourceUri = "content://$id",
            stagedPath = "/missing/$id.img",
            byteCount = 10L,
            width = 100,
            height = 200,
        )
}
