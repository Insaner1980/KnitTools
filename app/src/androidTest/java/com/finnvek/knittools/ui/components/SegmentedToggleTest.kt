package com.finnvek.knittools.ui.components

import android.graphics.Bitmap
import android.icu.text.BreakIterator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.ProjectOverviewDimens
import com.finnvek.knittools.ui.theme.SizeChartDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

class SegmentedToggleTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun selectedOptionExposesSelectionSemantics() {
        composeRule.setContent {
            MaterialTheme {
                var selectedIndex by remember { mutableIntStateOf(1) }

                SegmentedToggle(
                    options = listOf("Metric", "Imperial"),
                    selectedIndex = selectedIndex,
                    onSelect = { selectedIndex = it },
                )
            }
        }

        composeRule.onNodeWithText("Imperial").assertIsSelected()
        composeRule.onNodeWithText("Metric").assertIsNotSelected()

        composeRule.onNodeWithText("Metric").performClick()

        composeRule.onNodeWithText("Metric").assertIsSelected()
        composeRule.onNodeWithText("Imperial").assertIsNotSelected()
    }

    @Test
    fun chartDirectionsDoNotBreakInsideWordsInNarrowDialog() {
        val directions =
            listOf(
                R.string.pattern_annotation_chart_left_to_right,
                R.string.pattern_annotation_chart_right_to_left,
                R.string.pattern_annotation_chart_alternating,
            )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var labels by mutableStateOf(listOf("1", "2", "3"))
        composeRule.setContent {
            KnitToolsTheme {
                Box(Modifier.widthIn(max = 246.dp)) {
                    SegmentedToggle(options = labels, selectedIndex = 0, onSelect = {}, maxPillOptions = 2)
                }
            }
        }
        for (locale in listOf("en", "da", "de", "es", "fi", "fr", "it", "nb", "nl", "pt", "pt-BR", "sv", "ja", "ko")) {
            val options = directions.map(context.localizedTestContext(locale)::getString)
            composeRule.runOnIdle { labels = options }
            for (title in options) {
                val layouts = mutableListOf<TextLayoutResult>()
                composeRule
                    .onNodeWithText(title, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
                val layout = layouts.single()
                for (line in 0 until layout.lineCount - 1) {
                    val end = layout.getLineEnd(line, visibleEnd = true)
                    assertFalse("$locale: $title", title[end - 1].isLetter() && title[end].isLetter())
                }
            }
        }
    }

    @Test
    fun localizedOptionsFitTheProductionContentWidths() {
        val sections =
            listOf(
                Group(
                    "yarn-status",
                    ProjectOverviewDimens.ScreenHorizontalPadding,
                    R.string.status_in_stash,
                    R.string.status_in_use,
                    R.string.status_finished,
                ),
                Group("theme", 16.dp, R.string.theme_light, R.string.theme_dark, R.string.theme_system),
                Group(
                    "gauge-task",
                    16.dp,
                    R.string.measurement_convert,
                    R.string.measurement_measure_gauge,
                    R.string.measurement_calculate,
                    R.string.measurement_adjust,
                ),
                Group("gauge-basis", 16.dp, R.string.measurement_per_10cm, R.string.measurement_per_4in),
                Group(
                    "gauge-unit",
                    16.dp,
                    R.string.measurement_unit_cm,
                    R.string.measurement_unit_inch,
                    R.string.measurement_unit_meter,
                    R.string.measurement_unit_yard,
                ),
                Group("gauge-entry", 16.dp, R.string.measure_swatch, R.string.enter_directly),
                Group(
                    "gauge-operation",
                    16.dp,
                    R.string.measurement_count_for_size,
                    R.string.measurement_size_from_count,
                ),
                Group("gauge-axis", 16.dp, R.string.measurement_stitches_width, R.string.measurement_rows_height),
                Group("increase-mode", 16.dp, R.string.mode_increase, R.string.mode_decrease),
                Group("knitting-style", 16.dp, R.string.style_flat, R.string.style_circular),
                Group("craft", formInset, R.string.craft_type_knitting, R.string.craft_type_crochet),
                Group(
                    "counter-label",
                    formInset,
                    R.string.main_counter_rows,
                    R.string.main_counter_rounds,
                    R.string.main_counter_repeats,
                    R.string.main_counter_custom,
                ),
                Group(
                    "yarn-usage-unit",
                    formInset,
                    R.string.measurement_unit_meter,
                    R.string.measurement_unit_yard,
                    R.string.yarn_usage_grams,
                    R.string.yarn_usage_skeins,
                ),
                Group("reminder", formInset, R.string.one_time, R.string.repeating),
                Group(
                    "web-pattern-duplicate",
                    formInset,
                    R.string.web_pattern_draft_value,
                    R.string.web_pattern_saved_value,
                ),
                Group(
                    "size-chart",
                    SizeChartDimens.ScreenPadding,
                    R.string.category_baby,
                    R.string.category_child_youth,
                    R.string.category_women,
                    R.string.category_men,
                    R.string.category_head,
                    R.string.category_hand,
                ),
                Group(
                    "counter-type",
                    dialogInset,
                    R.string.count_up,
                    R.string.repeating,
                    R.string.shaping,
                    R.string.repeat_section,
                ),
                Group(
                    "chart-row",
                    dialogInset,
                    R.string.pattern_annotation_chart_bottom_to_top,
                    R.string.pattern_annotation_chart_top_to_bottom,
                ),
                Group(
                    "chart-column",
                    dialogInset,
                    R.string.pattern_annotation_chart_left_to_right,
                    R.string.pattern_annotation_chart_right_to_left,
                    R.string.pattern_annotation_chart_alternating,
                ),
                Group(
                    "chart-tracking",
                    dialogInset,
                    R.string.pattern_annotation_chart_active_row,
                    R.string.pattern_annotation_chart_active_column,
                    R.string.pattern_annotation_chart_crosshair,
                    R.string.pattern_annotation_chart_completed,
                    R.string.pattern_annotation_chart_c2c,
                ),
                Group(
                    "chart-corner",
                    dialogInset,
                    R.string.pattern_annotation_chart_top_left,
                    R.string.pattern_annotation_chart_top_right,
                    R.string.pattern_annotation_chart_bottom_left,
                    R.string.pattern_annotation_chart_bottom_right,
                ),
                Group(
                    "highlighter-axis",
                    formInset,
                    R.string.pattern_annotation_axis_free,
                    R.string.pattern_annotation_axis_horizontal,
                    R.string.pattern_annotation_axis_vertical,
                    R.string.pattern_annotation_axis_auto,
                ),
                Group("counter-step", formInset),
            )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        var fixture by mutableStateOf(Fixture(listOf("Knitting", "Crochet"), formInset, false))
        composeRule.setContent {
            KnitToolsTheme(isDarkTheme = fixture.dark) {
                var selected by remember(fixture) { mutableIntStateOf(0) }
                Box(Modifier.width(360.dp).padding(horizontal = fixture.inset)) {
                    val surface =
                        if (fixture.inset ==
                            dialogInset
                        ) {
                            SegmentedToggleSurface.Dialog
                        } else {
                            SegmentedToggleSurface.Default
                        }
                    SegmentedToggle(
                        options = fixture.labels,
                        selectedIndex = selected,
                        onSelect = { selected = it },
                        itemTestTagPrefix = PREFIX,
                        surface = surface,
                    )
                }
            }
        }
        val minimumTarget = with(composeRule.density) { ComponentDimens.SegmentedItemMinHeight.toPx() }
        val locales = listOf("en", "da", "de", "es", "fi", "fr", "it", "ja", "ko", "nb", "nl", "pt", "pt-BR", "sv")
        val issues = mutableListOf<String>()
        val arguments = InstrumentationRegistry.getArguments()
        for ((languageIndex, locale) in locales.withIndex()) {
            val resources = context.localizedTestContext(locale)
            val lineBreaks = BreakIterator.getLineInstance(Locale.forLanguageTag(locale))
            for (group in sections) {
                val isEvidence =
                    (locale == "fr" && group.name == "yarn-status") ||
                        (locale == "de" && group.name == "chart-column") ||
                        (locale == "sv" && group.name == "gauge-task")
                if (arguments.getString("segmentEvidenceOnly") == "true" && !isEvidence) continue
                val options =
                    if (group.resources.isEmpty()) listOf("1", "2", "5") else group.resources.map(resources::getString)
                val dark = arguments.getString("segmentDark")?.toBoolean() ?: (languageIndex % 2 == 1)
                composeRule.runOnIdle { fixture = Fixture(options, group.inset, dark) }
                for ((index, title) in options.withIndex()) {
                    try {
                        lineBreaks.setText(title)
                        checkOption(index, title, minimumTarget, lineBreaks)
                    } catch (failure: AssertionError) {
                        issues += "$locale / ${group.name} / $title: ${failure.message}"
                    }
                }
                if (isEvidence) {
                    val featuredOption = if (locale == "fr") 1 else options.lastIndex
                    composeRule
                        .onNodeWithTag("${PREFIX}_option_$featuredOption")
                        .performClick()
                        .assertIsSelected()
                    capture("$locale-${group.name}-${if (dark) "dark" else "light"}")
                }
            }
        }
        assertTrue(issues.joinToString("\n"), issues.isEmpty())
    }

    private fun checkOption(
        index: Int,
        title: String,
        minimumTarget: Float,
        lineBreaks: BreakIterator,
    ) {
        val optionTag = "${PREFIX}_option_$index"
        val option = composeRule.onNodeWithTag(optionTag).assertIsDisplayed()
        val interaction =
            composeRule.onNode(hasText(title) and hasAnyAncestor(hasTestTag(optionTag)), useUnmergedTree = true)
        for (selected in listOf(false, true)) {
            if (selected) {
                option.performClick().assertIsSelected()
            } else {
                val other = if (index == 0) 1 else 0
                composeRule.onNodeWithTag("${PREFIX}_option_$other").performClick().assertIsSelected()
                option.assertIsNotSelected()
            }
            val segment = option.fetchSemanticsNode()
            val button = segment.boundsInRoot
            val target = segment.touchBoundsInRoot
            assertTrue(
                "Touch target: $target",
                target.width >= minimumTarget - 1f && target.height >= minimumTarget - 1f,
            )
            val label = interaction.fetchSemanticsNode().boundsInRoot
            assertTrue("Label crosses its segment", label.left >= button.left - 1 && label.right <= button.right + 1)
            val layout = mutableListOf<TextLayoutResult>()
            interaction.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layout)) }
            val text = layout.single()
            assertEquals(16.sp, text.layoutInput.style.fontSize)
            assertEquals(title.length, text.getLineEnd(text.lineCount - 1, visibleEnd = true))
            repeat(text.lineCount) { line ->
                assertTrue(
                    "Clipped line $line",
                    !text.isLineEllipsized(line) && text.getLineBottom(line) <= text.size.height + 1,
                )
                assertTrue(
                    "Line $line crosses its label",
                    text.getLineLeft(line) >= -1f && text.getLineRight(line) <= text.size.width + 1,
                )
                val end = text.getLineEnd(line)
                assertTrue(
                    "Invalid line break at offset $end (selected=$selected)",
                    lineBreaks.isBoundary(end),
                )
            }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("closedTestingEvidence") != "true") return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "closed-testing-evidence")
        directory.mkdirs()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            File(directory, "segmented-$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private class Group(
        val name: String,
        val inset: Dp,
        vararg val resources: Int,
    )

    private data class Fixture(
        val labels: List<String>,
        val inset: Dp,
        val dark: Boolean,
    )

    private companion object {
        const val PREFIX = "segmented-stress"
        val formInset = ComponentDimens.FormSheetHorizontalPadding

        // ScrollableFormDialog uses 83% of the window, then applies 24 dp per side.
        val dialogInset = (360.dp - 360.dp * 0.83f) / 2 + 24.dp
    }
}
