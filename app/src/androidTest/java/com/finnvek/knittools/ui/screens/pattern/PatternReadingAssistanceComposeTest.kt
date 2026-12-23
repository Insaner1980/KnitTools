package com.finnvek.knittools.ui.screens.pattern

import android.content.Context
import android.content.res.Resources
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.writeOnePagePdf
import com.finnvek.knittools.domain.model.PatternBookmark
import com.finnvek.knittools.ui.assertDialogLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class PatternReadingAssistanceComposeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun libraryPageControlsWaitForTheRendererPageCount() {
        val pageCount = mutableIntStateOf(0)
        val context = ApplicationProvider.getApplicationContext<Context>()
        composeRule.setContent {
            MaterialTheme {
                LibraryPatternViewerBottomBar(1, pageCount.intValue, {}, {})
            }
        }
        val previous = composeRule.onNodeWithContentDescription(context.getString(R.string.pattern_previous_page))
        val next = composeRule.onNodeWithContentDescription(context.getString(R.string.pattern_next_page))
        composeRule.onNodeWithText(context.getString(R.string.pattern_page_indicator, 2, 1)).assertDoesNotExist()
        previous.assertIsNotEnabled()
        next.assertIsNotEnabled()

        composeRule.runOnIdle { pageCount.intValue = 3 }

        composeRule.onNodeWithText(context.getString(R.string.pattern_page_indicator, 2, 3)).assertIsDisplayed()
        previous.assertIsEnabled()
        next.assertIsEnabled()
    }

    @Test
    fun readerClampsPageChangesAfterRendererHasOpened() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = File.createTempFile("reader-page-boundary-", ".pdf", context.cacheDir)
        val page = mutableIntStateOf(0)
        val uri = mutableStateOf<String?>(source.toUri().toString())
        var state: PatternRenderState? = null
        try {
            writeOnePagePdf(source)
            composeRule.setContent {
                state = rememberPatternRenderState(uri.value, page.intValue) { page.intValue = it }
            }
            composeRule.waitUntil(10_000) { state?.renderedBitmap != null }
            composeRule.runOnIdle { page.intValue = 7 }
            composeRule.waitForIdle()
            composeRule.waitUntil(10_000) { state?.renderedBitmap != null }
            composeRule.runOnIdle { assertEquals(0, page.intValue) }
        } finally {
            composeRule.runOnIdle { uri.value = null }
            composeRule.waitForIdle()
            source.delete()
        }
    }

    @Test
    fun bookmarkSheetShowsEmptyStateAndValidatesAddDialog() {
        var addedName: String? = null
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            MaterialTheme {
                PatternBookmarkSheet(
                    state = PatternBookmarkUiState(documentKey = DOCUMENT_KEY, isLoading = false),
                    totalPages = 4,
                    actions = actions(onAdd = { addedName = it }),
                )
            }
        }

        assertRenderedLocale(resources)
        composeRule.onNodeWithText(resources.getString(R.string.pattern_bookmark_empty)).assertIsDisplayed()
        composeRule
            .onNodeWithText(resources.getString(R.string.pattern_bookmark_add_here))
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText(resources.getString(R.string.save)).assertIsNotEnabled()
        composeRule
            .onNodeWithContentDescription(
                resources.getString(R.string.pattern_bookmark_name),
            ).performTextInput("Body")
        composeRule.onNodeWithText(resources.getString(R.string.save)).assertIsEnabled().performClick()

        composeRule.runOnIdle { assertEquals("Body", addedName) }
    }

    @Test
    fun bookmarkSheetCannotSaveBeforePdfPageCountIsKnown() {
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            MaterialTheme {
                PatternBookmarkSheet(
                    state = PatternBookmarkUiState(documentKey = DOCUMENT_KEY, isLoading = false),
                    totalPages = 0,
                    actions = actions(),
                )
            }
        }

        assertRenderedLocale(resources)
        composeRule.onNodeWithText(resources.getString(R.string.pattern_bookmark_add_here)).assertIsNotEnabled()
    }

    @Test
    fun bookmarkSheetExposesListNavigationRenameDeleteAndStaleError() {
        val bookmarks = listOf(bookmark(1, "Body", page = 0), bookmark(2, "Sleeve", page = 2))
        var jumpedId: Long? = null
        var nextCalls = 0
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            MaterialTheme {
                PatternBookmarkSheet(
                    state =
                        PatternBookmarkUiState(
                            documentKey = DOCUMENT_KEY,
                            bookmarks = bookmarks,
                            selectedBookmarkId = 1,
                            isLoading = false,
                            error = PatternBookmarkError.STALE_DOCUMENT,
                        ),
                    totalPages = 4,
                    actions =
                        actions(
                            onJump = { jumpedId = it },
                            onNext = { nextCalls += 1 },
                        ),
                )
            }
        }

        assertRenderedLocale(resources)

        fun bodyActionDescription(actionRes: Int): String =
            resources.getString(
                R.string.pattern_bookmark_action_accessibility_description,
                resources.getString(actionRes),
                "Body",
            )

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onNodeWithText(resources.getString(R.string.pattern_bookmarks)).isDisplayed()
        }
        composeRule
            .onNodeWithText(resources.getString(R.string.pattern_bookmark_stale_document))
            .performScrollTo()
            .assertIsDisplayed()
        composeRule
            .onNodeWithText(
                resources.getString(R.string.pattern_bookmark_previous),
            ).performScrollTo()
            .assertIsNotEnabled()
        composeRule
            .onNodeWithText(resources.getString(R.string.pattern_bookmark_next))
            .performScrollTo()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule
            .onNodeWithContentDescription(
                resources.getString(R.string.pattern_bookmark_accessibility_description, "Sleeve", 3),
            ).performScrollTo()
            .performClick()
        composeRule
            .onNodeWithContentDescription(
                bodyActionDescription(R.string.more_options),
            ).performScrollTo()
            .performClick()
        composeRule.onNodeWithContentDescription(bodyActionDescription(R.string.pattern_bookmark_rename)).performClick()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_bookmark_rename_title)).assertIsDisplayed()
        composeRule.onNodeWithText(resources.getString(R.string.cancel)).performClick()
        composeRule
            .onNodeWithContentDescription(
                bodyActionDescription(R.string.more_options),
            ).performScrollTo()
            .performClick()
        composeRule.onNodeWithContentDescription(bodyActionDescription(R.string.delete)).performClick()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_bookmark_delete_title)).assertIsDisplayed()

        composeRule.runOnIdle {
            assertEquals(2L, jumpedId)
            assertEquals(1, nextCalls)
        }
    }

    @Test
    fun bookmarkSheetSupportsNarrowWidthLargeFontAndLongNames() {
        val longName = "Long localized bookmark name that remains readable"
        lateinit var resources: Resources
        composeRule.setContent {
            val currentResources = LocalResources.current
            SideEffect { resources = currentResources }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.width(320.dp).height(640.dp)) {
                        PatternBookmarkSheet(
                            state =
                                PatternBookmarkUiState(
                                    documentKey = DOCUMENT_KEY,
                                    bookmarks = listOf(bookmark(1, longName, page = 9)),
                                    selectedBookmarkId = 1,
                                    isLoading = false,
                                ),
                            totalPages = 10,
                            actions = actions(),
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText(longName).assertDialogLayout(2f, 320.dp)
        composeRule.onNodeWithText(longName).assertIsDisplayed()
        composeRule.onNodeWithText(resources.getString(R.string.pattern_page_indicator, 10, 10)).assertIsDisplayed()
        composeRule
            .onNodeWithText(resources.getString(R.string.pattern_bookmark_previous))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule
            .onNodeWithText(resources.getString(R.string.pattern_bookmark_next))
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    // CPD-OFF: Kahden lukuohjaimen Compose-fixture pidetaan skenaarion yhteydessa.
    @Test
    fun simultaneousGuidesExposeFortyEightDpHandlesAndCustomActions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var horizontal = 0.5f
        var vertical = 0.5f
        composeRule.setContent {
            MaterialTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { ImageBitmap(320, 640) },
                    contentDescription = "Pattern page",
                    modifier = Modifier.width(320.dp).height(640.dp),
                    readingLine =
                        PatternReadingLine(
                            yFraction = horizontal,
                            followingCurrentRow = false,
                            actions =
                                ReadingLineOverlayActions(
                                    onDragStart = {},
                                    onYFractionChange = { horizontal = it },
                                    onYFractionCommit = { horizontal = it },
                                    onDragCancel = {},
                                ),
                        ),
                    overlay = { viewport ->
                        VerticalReadingGuideOverlay(
                            xFraction = vertical,
                            scale = viewport.state.scale,
                            actions =
                                VerticalGuideOverlayActions(
                                    onDragStart = {},
                                    onXFractionChange = { vertical = it },
                                    onXFractionCommit = { vertical = it },
                                    onDragCancel = {},
                                ),
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                )
            }
        }

        val horizontalNode =
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.pattern_horizontal_reading_line),
            )
        horizontalNode
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(R.string.pattern_reading_line_manual_state, 50),
                ),
            )
        val verticalNode =
            composeRule.onNodeWithContentDescription(
                context.getString(R.string.pattern_vertical_guide_description),
            )
        verticalNode
            .assertWidthIsEqualTo(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(R.string.pattern_vertical_guide_position_state, 50),
                ),
            )

        val horizontalActions =
            horizontalNode.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val verticalActions =
            verticalNode.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnIdle {
            horizontalActions.first { it.label == context.getString(R.string.pattern_reading_line_move_down) }.action()
            verticalActions.first { it.label == context.getString(R.string.pattern_vertical_guide_move_left) }.action()
        }

        composeRule.runOnIdle {
            assertEquals(0.52f, horizontal, 0.0001f)
            assertEquals(0.48f, vertical, 0.0001f)
        }
    }

    // CPD-ON

    @Test
    fun guideDragsCommitAfterPreviewRecomposition() {
        var horizontalCommit: Float? = null
        var verticalCommit: Float? = null
        var composedHorizontalPreview = 0.5f
        var composedVerticalPreview = 0.5f
        lateinit var horizontalDescription: String
        lateinit var verticalDescription: String
        lateinit var renderedLanguage: String
        composeRule.setContent {
            var horizontal by remember { mutableFloatStateOf(0.5f) }
            var vertical by remember { mutableFloatStateOf(0.5f) }
            val renderedHorizontal = horizontal
            val renderedVertical = vertical
            val resources = LocalResources.current
            androidx.compose.runtime.SideEffect {
                composedHorizontalPreview = renderedHorizontal
                composedVerticalPreview = renderedVertical
                horizontalDescription = resources.getString(R.string.pattern_horizontal_reading_line)
                verticalDescription = resources.getString(R.string.pattern_vertical_guide_description)
                renderedLanguage = resources.configuration.locales[0].language
            }
            MaterialTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { ImageBitmap(320, 640) },
                    contentDescription = "Pattern page",
                    modifier = Modifier.width(320.dp).height(640.dp),
                    readingLine =
                        PatternReadingLine(
                            yFraction = renderedHorizontal,
                            followingCurrentRow = false,
                            actions =
                                ReadingLineOverlayActions(
                                    onDragStart = {},
                                    onYFractionChange = { horizontal = it },
                                    onYFractionCommit = {
                                        horizontal = it
                                        horizontalCommit = it
                                    },
                                    onDragCancel = {},
                                ),
                        ),
                    overlay = { viewport ->
                        VerticalReadingGuideOverlay(
                            xFraction = renderedVertical,
                            scale = viewport.state.scale,
                            actions =
                                VerticalGuideOverlayActions(
                                    onDragStart = {},
                                    onXFractionChange = { vertical = it },
                                    onXFractionCommit = {
                                        vertical = it
                                        verticalCommit = it
                                    },
                                    onDragCancel = {},
                                ),
                            modifier = Modifier.fillMaxSize(),
                        )
                    },
                )
            }
        }

        composeRule.runOnIdle {
            InstrumentationRegistry.getArguments().getString("guideDragLanguage")?.let {
                assertEquals(it, renderedLanguage)
            }
        }
        val horizontalGuide = composeRule.onNodeWithContentDescription(horizontalDescription)
        horizontalGuide.performTouchInput {
            down(center)
            for (dy in 20..120 step 20) moveTo(center + Offset(0f, dy.toFloat()))
        }
        composeRule.waitUntil(5_000) { composedHorizontalPreview > 0.5f }
        val expectedHorizontal = composeRule.runOnIdle { composedHorizontalPreview }
        horizontalGuide.performTouchInput { up() }
        val verticalGuide = composeRule.onNodeWithContentDescription(verticalDescription)
        verticalGuide.performTouchInput {
            down(center)
            for (dx in 20..120 step 20) moveTo(center + Offset(dx.toFloat(), 0f))
        }
        composeRule.waitUntil(5_000) { composedVerticalPreview > 0.5f }
        val expectedVertical = composeRule.runOnIdle { composedVerticalPreview }
        verticalGuide.performTouchInput { up() }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            horizontalCommit != null && verticalCommit != null
        }
        composeRule.runOnIdle {
            assertTrue(requireNotNull(horizontalCommit) > 0.5f)
            assertTrue(requireNotNull(verticalCommit) > 0.5f)
            assertEquals(expectedHorizontal, requireNotNull(horizontalCommit), 0.0001f)
            assertEquals(expectedVertical, requireNotNull(verticalCommit), 0.0001f)
        }
    }

    @Test
    fun viewportConsumesFocusOnlyAfterMatchingPageIsRendered() {
        val renderedPage = mutableIntStateOf(1)
        var consumedRequestId: Long? = null
        composeRule.setContent {
            MaterialTheme {
                PatternDocumentViewport(
                    renderedBitmapProvider = { ImageBitmap(width = 100, height = 400) },
                    contentDescription = "Pattern page",
                    currentPage = renderedPage.intValue,
                    focusRequest = PatternViewportFocusRequest(requestId = 17, pageIndex = 2, yFraction = 0.8f),
                    onFocusRequestConsumed = { consumedRequestId = it },
                    modifier = Modifier.width(320.dp).height(400.dp),
                )
            }
        }

        composeRule.runOnIdle {
            assertTrue(consumedRequestId == null)
            renderedPage.intValue = 2
        }
        composeRule.waitUntil(timeoutMillis = 5_000) { consumedRequestId == 17L }
        composeRule.runOnIdle { assertTrue(consumedRequestId == 17L) }
    }

    private fun actions(
        onAdd: (String) -> Unit = {},
        onJump: (Long) -> Unit = {},
        onNext: () -> Unit = {},
    ) = PatternBookmarkSheetActions(
        onDismiss = {},
        onAdd = { name, saved ->
            onAdd(name)
            saved()
        },
        onJump = onJump,
        onPrevious = {},
        onNext = onNext,
        onRename = { _, _, _ -> },
        onDelete = {},
        onClearError = {},
    )

    private fun bookmark(
        id: Long,
        name: String,
        page: Int,
    ) = PatternBookmark(
        id = id,
        projectId = 7,
        documentKey = DOCUMENT_KEY,
        name = name,
        pageIndex = page,
        yFraction = 0.5f,
        createdAt = id,
    )

    private companion object {
        const val DOCUMENT_KEY = "saved:91:v1"
    }
}

internal fun assertRenderedLocale(resources: Resources) {
    InstrumentationRegistry.getArguments().getString("expectedLocale")?.let { language ->
        assertEquals(language, resources.configuration.locales[0].language)
    }
}
