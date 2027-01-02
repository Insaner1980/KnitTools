package com.finnvek.knittools.ui.screens.guide

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.screens.counter.CounterItemActions
import com.finnvek.knittools.ui.screens.counter.CounterListItem
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.ui.theme.ProjectOverviewDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

class GuideScreenTest {
    @get:Rule val compose = createComposeRule()
    private val topic = mutableStateOf<GuideTopic?>(null)
    private val proState = mutableStateOf<ProState?>(null)
    private val selectedTopics = mutableListOf<GuideTopic>()
    private val actions = mutableListOf<GuideAction>()
    private var backRequests = 0

    @Test
    fun rootShowsEveryTopicAndInvokesTopicAndBackActions() {
        render()
        compose.onNodeWithText(text(R.string.manual_search)).assertIsDisplayed()
        GuideTopic.entries.forEach {
            compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text(it.title)))
            compose.onNodeWithText(text(it.title)).performClick()
        }
        assertEquals(GuideTopic.entries, selectedTopics)
        compose.onNodeWithContentDescription(text(R.string.back)).performClick()
        assertEquals(1, backRequests)
    }

    @Test
    fun topicsShowBundledSectionsAndDispatchTheirDeclaredActions() {
        topic.value = GuideTopic.CONTINUE
        render()
        GuideTopic.entries.forEach { current ->
            compose.runOnIdle { topic.value = current }
            compose.onNodeWithText(text(current.title)).assertIsDisplayed()
            current.items.forEach { item ->
                if (item.id == "stripes") {
                    compose.onNodeWithText(text(R.string.manual_repeat_title)).performScrollTo().performClick()
                }
                compose.onNodeWithText(text(item.title)).performScrollTo().performClick()
                // Opas näyttää **-merkinnät lihavointina, joten ne eivät ole näkyvässä tekstissä.
                compose.onNodeWithText(text(item.result).replace("**", "")).assertExists()
                compose.onNode(hasText(text(item.action.label)) and hasClickAction()).performScrollTo().performClick()
                back()
                if (item.id == "stripes") back()
            }
        }
        assertEquals(GuideTopic.entries.flatMap { it.items.map(GuideItem::action) }, actions)
    }

    @Test
    fun searchOpensAnArticleAndRestoresTheQueryOnBack() {
        render()
        val search = compose.onNode(hasSetTextAction())
        search.performTextInput("xyzzy1234")
        val empty = text(R.string.manual_empty)
        compose.waitUntil(5_000L) { compose.onAllNodesWithText(empty).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(empty).assertIsDisplayed()
        compose.onNodeWithContentDescription(text(R.string.manual_clear)).performClick()
        val title = text(R.string.manual_follow_title)
        search.performTextInput(title)
        val result = hasText(title) and hasClickAction() and !hasSetTextAction()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(result)
        compose.onNode(result).performClick()
        compose.onNodeWithText(text(R.string.manual_follow_result)).assertExists()
        back()
        compose.onNode(hasText(title) and hasSetTextAction()).assertExists()
        assertEquals(emptyList<GuideAction>(), actions)
    }

    private fun back() {
        compose.onNodeWithContentDescription(text(R.string.back)).performClick()
    }

    @Test
    fun proMarkersWaitForStateDescribeTrialAndLockAndHideForPaidAccess() {
        topic.value = GuideTopic.YARN
        render()
        compose.onNodeWithText(text(R.string.manual_stash_title)).performClick()
        compose.onNodeWithText(text(R.string.manual_stash_result)).assertExists()
        compose.onNodeWithText(text(R.string.pro_badge)).assertDoesNotExist()
        compose.runOnIdle { proState.value = ProState(status = ProStatus.TRIAL_ACTIVE) }
        compose
            .onNodeWithContentDescription(
                text(R.string.pro_badge_trial_description),
            ).performScrollTo()
            .assertIsDisplayed()
        compose.runOnIdle { proState.value = ProState(status = ProStatus.TRIAL_EXPIRED) }
        compose.onNodeWithContentDescription(text(R.string.pro_badge_locked_description)).assertIsDisplayed()
        compose.runOnIdle { proState.value = ProState(status = ProStatus.PRO_PURCHASED) }
        compose.onNodeWithText(text(R.string.pro_badge)).assertDoesNotExist()
    }

    @Test
    fun illustratedArticlesCanBeReadInBothThemesWithoutOpeningATool() {
        val dark = mutableStateOf(false)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reference = mutableStateOf(false)
        val locale = InstrumentationRegistry.getArguments().getString("guideLocale") ?: "fi"
        val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(locale)) }
        val localized = context.createConfigurationContext(config)
        val captures = InstrumentationRegistry.getArguments().getString("guideImages") == "true"

        fun inspect(id: String) {
            compose.waitForIdle()
            if (captures) {
                val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
                val output = File(context.cacheDir, "guide-$id-${dark.value}.png")
                output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }

        fun goBack() {
            compose.onNodeWithContentDescription(localized.getString(R.string.back)).performClick()
        }

        compose.setContent {
            CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config) {
                KnitToolsTheme(isDarkTheme = dark.value) {
                    if (reference.value) {
                        Surface {
                            CounterListItem(
                                ProjectCounter(
                                    projectId = 1L,
                                    name = localized.getString(R.string.manual_stripes),
                                    counterType = ProjectCounterType.REPEATING,
                                    count = 2,
                                    repeatAt = 4,
                                ),
                                CounterItemActions({}, {}, { _, _ -> }, {}, {}),
                                Modifier.padding(horizontal = ProjectOverviewDimens.ScreenHorizontalPadding),
                            )
                        }
                    } else {
                        GuideScreen(topic.value, ProState(), {}, {}, actions::add)
                    }
                }
            }
        }
        listOf(false, true).forEach { night ->
            compose.runOnIdle {
                dark.value = night
                topic.value = null
            }
            inspect("home")
            val follow = localized.getString(R.string.manual_follow_title)
            compose.onNode(hasSetTextAction()).performTextInput(if (locale == "fi") "lukulinja" else follow)
            compose.waitUntil(5_000L) {
                compose.onAllNodes(hasText(follow) and !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty()
            }
            inspect("search")
            compose.onNode(hasText(follow) and !hasSetTextAction()).performClick()
            inspect("follow")
            goBack()
            compose.onNodeWithContentDescription(localized.getString(R.string.manual_clear)).performClick()
            val samples =
                listOf("repeat", "count", "step", "calibrate", "chart", "usage", "timer", "highlight", "restore")
            samples.forEach { id ->
                val item = GuideTopic.byId.getValue(id)
                compose.runOnIdle { topic.value = GuideTopic.byArticle.getValue(id) }
                if (id == "repeat") inspect("extra")
                compose.onNodeWithText(localized.getString(item.title)).performScrollTo().performClick()
                compose.onNodeWithText(localized.getString(item.result)).assertExists()
                inspect(id)
                if (id == "repeat") {
                    compose
                        .onNodeWithText(
                            localized.getString(R.string.manual_stripes_title),
                        ).performScrollTo()
                        .performClick()
                    compose
                        .onAllNodesWithText(
                            localized.getString(R.string.repeating_counter_value_format, 2, 4),
                        )[0]
                        .assertExists()
                    inspect("stripes")
                    compose
                        .onAllNodesWithText(
                            localized.getString(R.string.repeating_counter_value_format, 2, 4),
                        )[0]
                        .performClick()
                    compose
                        .onNodeWithText(
                            localized.getString(R.string.manual_link_title),
                        ).performScrollTo()
                        .performClick()
                    compose.onNodeWithText(localized.getString(R.string.manual_link_result)).assertExists()
                    goBack()
                    compose.onNodeWithText(localized.getString(R.string.manual_stripes_result)).assertIsDisplayed()
                    goBack()
                }
                goBack()
            }
            if (captures) {
                compose.runOnIdle { reference.value = true }
                inspect("reference")
                compose.runOnIdle { reference.value = false }
            }
        }
        assertEquals(emptyList<GuideAction>(), actions)
    }

    @Test
    fun localizedYarnAndCalculatorInstructionsFitAndSeparateNumbersFromUnits() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val context = mutableStateOf(app)
        compose.setContent {
            val localized = context.value
            CompositionLocalProvider(
                LocalContext provides localized,
                LocalConfiguration provides localized.resources.configuration,
            ) {
                KnitToolsTheme { GuideScreen(topic.value, ProState(), {}, {}, actions::add) }
            }
        }
        val articles =
            listOf(
                "usage",
                "plan",
                "conversion",
                "noconversion",
                "deleteusage",
                "saveyarn",
                "cast",
                "estimate",
                "swatch",
                "width",
                "height",
                "adjust",
            )
        for (language in AppLanguage.entries.mapNotNull { it.languageTag }) {
            val localized = app.localizedTestContext(language)
            for (id in articles) {
                val item = GuideTopic.byId.getValue(id)
                compose.runOnIdle {
                    context.value = localized
                    topic.value = GuideTopic.byArticle.getValue(id)
                }
                val title = localized.getString(item.title)
                compose.onNodeWithText(title).performScrollTo().performClick()
                val steps = localized.getString(item.steps).lines()
                for (line in listOf(title) + steps + localized.getString(item.result)) {
                    assertGuideLineFits(language, id, line.replace("**", ""))
                }
                compose.onNodeWithContentDescription(localized.getString(R.string.back)).performClick()
            }
        }
    }

    private fun assertGuideLineFits(
        language: String,
        article: String,
        text: String,
    ) {
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText(text, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        val message = "$language/$article: $text"
        assertFalse(message, layout.hasVisualOverflow)
        val rendered = layout.layoutInput.text
        for (span in rendered.spanStyles) {
            val value = rendered.text.substring(span.start, span.end)
            assertFalse(message, Regex("""\d+ (?:m|g|cm|/ 10 cm)""").matches(value))
        }
    }

    private fun render() {
        compose.setContent {
            KnitToolsTheme {
                GuideScreen(
                    topic = topic.value,
                    proState = proState.value,
                    onBack = { backRequests++ },
                    onTopicSelected = selectedTopics::add,
                    onAction = actions::add,
                )
            }
        }
    }

    private fun text(resource: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resource)
}
