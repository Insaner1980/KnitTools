package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.layout.AdaptiveLayoutSize
import com.finnvek.knittools.ui.layout.LocalAdaptiveContentSize
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CounterPdfShortcutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun readablePrimaryAddsOneActionWithoutDisplacingOtherControls() {
        val actions = mutableListOf<String>()
        val opened = mutableListOf<Pair<Long, Long>>()
        val state = readyState()
        compose.setContent {
            KnitToolsTheme {
                CounterTopBar(
                    state = state,
                    actions =
                        CounterTopBarActions(
                            { actions += "back" },
                            { actions += "more" },
                            { actions += "overview" },
                        ),
                    onOpenPrimaryPdf = { opened += it.projectId to it.id },
                )
            }
        }

        val back = label(R.string.back)
        val pdf = label(R.string.project_documents_open_action)
        val more = label(R.string.project_actions_title)
        for (description in listOf(back, pdf, more)) {
            compose.onAllNodes(hasContentDescription(description)).assertCountEquals(1)
            compose.onNodeWithContentDescription(description).assertIsDisplayed().assert(hasClickAction())
        }
        val shortcut = compose.onNodeWithContentDescription(pdf)
        assertTrue(
            shortcut.fetchSemanticsNode().boundsInRoot.right <=
                compose
                    .onNodeWithContentDescription(more)
                    .fetchSemanticsNode()
                    .boundsInRoot.left,
        )
        compose.onNodeWithText(state.projectName).assertIsDisplayed().performClick()
        shortcut.performClick()
        compose.runOnIdle {
            assertEquals(listOf("overview"), actions)
            assertEquals(listOf(7L to 41L), opened)
        }
        compose.onNodeWithContentDescription(more).performClick()
        compose.onNodeWithContentDescription(back).performClick()
        compose.runOnIdle { assertEquals(listOf("overview", "more", "back"), actions) }
    }

    @Test
    fun shortcutDisappearsWhileSwitchingAndUsesTheNewPrimary() {
        var state by mutableStateOf(readyState())
        val opened = mutableListOf<Pair<Long, Long>>()
        compose.setContent {
            KnitToolsTheme(isDarkTheme = true) {
                CounterTopBar(state, CounterTopBarActions({}, {}, {})) { opened += it.projectId to it.id }
            }
        }
        val label = label(R.string.project_documents_open_action)
        val shortcut = compose.onNodeWithContentDescription(label)
        shortcut.assertIsDisplayed()

        compose.runOnIdle {
            state =
                state.copy(
                    projectDocuments = listOf(counterPdfTestDocument(42L, primary = true)),
                    projectDocumentAvailability = emptyMap(),
                )
        }
        shortcut.assertDoesNotExist()
        compose.runOnIdle { state = state.copy(projectDocumentAvailability = mapOf(42L to true)) }
        compose.onAllNodes(hasContentDescription(label)).assertCountEquals(1)
        shortcut.performClick()
        compose.runOnIdle {
            assertEquals(listOf(7L to 42L), opened)
            state = state.copy(projectDocuments = emptyList())
        }
        shortcut.assertDoesNotExist()
        compose.onNodeWithContentDescription(label(R.string.project_actions_title)).assertIsDisplayed()
    }

    @Test
    fun longTitlesWrapBeforeElidingAndLeaveTheCounterActionsReachable() {
        val initial = readyState()
        var state by mutableStateOf(initial)
        var dark by mutableStateOf(false)
        var compact by mutableStateOf(false)
        var overviewOpens = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalAdaptiveContentSize provides AdaptiveLayoutSize(384.dp, if (compact) 400.dp else 720.dp),
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    Box(Modifier.requiredWidth(384.dp)) {
                        CounterTopBar(state, CounterTopBarActions({}, {}, { overviewOpens++ })) {}
                    }
                }
            }
        }
        val back = compose.onNodeWithContentDescription(label(R.string.back))
        val pdf = compose.onNodeWithContentDescription(label(R.string.project_documents_open_action))
        val more = compose.onNodeWithContentDescription(label(R.string.project_actions_title))
        val examples =
            listOf(
                "Willow" to 1,
                "Forest Cardigan with extra long sleeves" to 2,
                "Moss Stitch 2026: 12 cm sleeve, 96 stitches" to 2,
                "Willow".repeat(18) to 2,
            )
        for (isDark in listOf(false, true)) {
            for ((index, example) in examples.withIndex()) {
                val (name, lines) = example
                compose.runOnIdle {
                    dark = isDark
                    state =
                        if (index % 2 == 0) {
                            initial.copy(projectName = name, projectDocuments = emptyList())
                        } else {
                            initial.copy(projectName = name)
                        }
                }
                val title = compose.onNodeWithText(name, useUnmergedTree = true).assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                title.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                val layout = layouts.single()
                val bounds = title.fetchSemanticsNode().boundsInRoot
                assertEquals(name, lines, layout.lineCount)
                if (index != 3) assertFalse("Unexpected overflow: $name", layout.didOverflowHeight)
                assertEquals(index == 3, layout.isLineEllipsized(lines - 1))
                assertTrue(layout.getLineBottom(lines - 1) <= bounds.height + 1f)
                assertTrue(
                    back
                        .assertIsDisplayed()
                        .fetchSemanticsNode()
                        .boundsInRoot.right <= bounds.left,
                )
                assertTrue(
                    more
                        .assertIsDisplayed()
                        .fetchSemanticsNode()
                        .boundsInRoot.left >= bounds.right,
                )
                if (index % 2 == 0) {
                    pdf.assertDoesNotExist()
                } else {
                    assertTrue(
                        pdf
                            .assertIsDisplayed()
                            .fetchSemanticsNode()
                            .boundsInRoot.left >= bounds.right,
                    )
                }
                title.performClick()
            }
        }
        compose.runOnIdle {
            assertEquals(8, overviewOpens)
            compact = true
            state = initial
        }
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(initial.projectName, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        assertEquals(1, layouts.single().lineCount)
        pdf.assertIsDisplayed()
        more.assertIsDisplayed()
    }

    private fun readyState() =
        CounterUiState(
            projectId = 7L,
            projectName = "Emma’s Autumn Cardigan with extra-long sleeves",
            documentsLoadedProjectId = 7L,
            patternLoadedProjectId = 7L,
            projectDocuments = listOf(counterPdfTestDocument(41L, primary = true)),
            projectDocumentAvailability = mapOf(41L to true),
        )

    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
