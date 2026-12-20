package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.ui.components.mainCounterCountText
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.PatternViewerDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PatternViewerBottomBarTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun labelsWiderThanTheSamplesMovePageControlsToAnotherRow() {
        val sampleCount = MainCounterCountSlot(count = 99_999, labelType = MainCounterLabelType.ROWS)
        val sample = PatternViewerBottomBarState(sampleCount, currentPage = 998, totalPages = 999)
        val state = mutableStateOf(sample)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                KnitToolsTheme {
                    val style = MaterialTheme.typography.bodyLarge
                    val measurer = rememberTextMeasurer()
                    val countText = mainCounterCountText(sampleCount)
                    val pageText = stringResource(R.string.pattern_page_indicator_compact, 999, 999)
                    val countWidth =
                        measurer
                            .measure(countText, style, maxLines = 1)
                            .size.width.dp
                    val pageWidth =
                        measurer
                            .measure(pageText, style, maxLines = 1)
                            .size.width.dp
                    val width =
                        countWidth + pageWidth + PatternViewerDimens.BottomBarButtonSize * 5 +
                            PatternViewerDimens.BottomBarCountSpacing +
                            PatternViewerDimens.BottomBarHorizontalPadding * 2
                    Box(Modifier.width(width)) {
                        PatternViewerBottomBar(
                            state.value,
                            PatternViewerBottomBarActions({}, {}, {}, {}, {}),
                        )
                    }
                }
            }
        }

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val counterUp = rule.onNodeWithContentDescription(context.getString(R.string.counter_increase))
        val pageBack = rule.onNodeWithContentDescription(context.getString(R.string.pattern_previous_page))

        fun counterTop() = counterUp.getUnclippedBoundsInRoot().top

        fun pageTop() = pageBack.getUnclippedBoundsInRoot().top

        assertEquals(counterTop(), pageTop())
        rule.runOnIdle { state.value = sample.copy(countSlot = sampleCount.copy(count = 100_000)) }
        assertTrue(pageTop() > counterTop())
        rule.runOnIdle { state.value = sample.copy(currentPage = 0, totalPages = 1_250) }
        assertTrue(pageTop() > counterTop())
        val firstPageTop = pageTop()
        rule.runOnIdle { state.value = sample.copy(currentPage = 1_000, totalPages = 1_250) }
        assertEquals(firstPageTop, pageTop())
        assertTrue(pageTop() > counterTop())
    }
}
