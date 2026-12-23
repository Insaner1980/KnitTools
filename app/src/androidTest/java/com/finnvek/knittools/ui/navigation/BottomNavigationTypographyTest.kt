package com.finnvek.knittools.ui.navigation

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navigation
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class BottomNavigationTypographyTest {
    @get:Rule val rule = createComposeRule()

    private enum class Presentation {
        STANDARD,
        SHORT,
        RAIL,
    }

    @Test
    fun allTranslationsFitTheStandardBar() = verifyPresentation(Presentation.STANDARD)

    @Test
    fun allTranslationsFitTheShortBar() = verifyPresentation(Presentation.SHORT)

    @Test
    fun allTranslationsFitTheRail() = verifyPresentation(Presentation.RAIL)

    private fun verifyPresentation(presentation: Presentation) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val base = instrumentation.targetContext
        val capture = InstrumentationRegistry.getArguments().getString("closedTestingEvidence") == "true"
        var context by mutableStateOf(base.localizedTestContext("en"))
        var dark by mutableStateOf(false)
        rule.setContent {
            BoxWithConstraints {
                val deviceDensity = LocalDensity.current
                // Let the same physical phone render the 600 dp landscape layout inside the test window.
                val density =
                    if (presentation == Presentation.SHORT) {
                        Density(with(deviceDensity) { maxWidth.toPx() } / 600f, deviceDensity.fontScale)
                    } else {
                        deviceDensity
                    }
                CompositionLocalProvider(
                    LocalContext provides context,
                    LocalConfiguration provides context.resources.configuration,
                    LocalResources provides context.resources,
                    LocalDensity provides density,
                ) {
                    KnitToolsTheme(isDarkTheme = dark) {
                        val controller = rememberNavController()
                        Column {
                            NavHost(controller, TopLevelDestination.Projects.route, Modifier.size(1.dp)) {
                                TopLevelDestination.entries.forEach { destination ->
                                    navigation(destination.startRoute, destination.route) {
                                        composable(destination.startRoute) {}
                                    }
                                }
                            }
                            when (presentation) {
                                Presentation.STANDARD -> {
                                    Box(Modifier.widthIn(max = 360.dp)) {
                                        KnitToolsBottomBar(navControllerProvider = { controller })
                                    }
                                }

                                Presentation.SHORT -> {
                                    KnitToolsBottomBar(navControllerProvider = { controller }, short = true)
                                }

                                Presentation.RAIL -> {
                                    KnitToolsNavigationRail { controller }
                                }
                            }
                        }
                    }
                }
            }
        }
        val languages = listOf("en", "da", "de", "es", "fi", "fr", "it", "ja", "ko", "nb", "nl", "pt", "pt-BR", "sv")
        for (darkTheme in listOf(false, true)) {
            for (language in languages) {
                val localized = base.localizedTestContext(language)
                rule.runOnIdle {
                    context = localized
                    dark = darkTheme
                }
                val locale = localized.resources.configuration.locales[0]
                val labels = TopLevelDestination.entries.map { localized.getString(it.labelRes).uppercase(locale) }
                tab(labels.first()).performClick().assertIsSelected()
                val initialSize = verifyLabels(labels, presentation, selectedIndex = 0)
                tab(labels.last()).performClick().assertIsSelected()
                val selectedSize = verifyLabels(labels, presentation, selectedIndex = labels.lastIndex)
                assertEquals(initialSize, selectedSize)
                Log.i("NavigationTextFit", "$presentation $language dark=$darkTheme size=$selectedSize")
                if (capture && language in listOf("de", "sv", "pt-BR")) {
                    val tag = if (presentation == Presentation.RAIL) "navigation-rail" else "navigation-bottom-bar"
                    val bitmap = rule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
                    val dir = File(base.getExternalFilesDir(null), "closed-testing-evidence").apply { mkdirs() }
                    val theme = if (darkTheme) "dark" else "light"
                    val name = "navigation-${presentation.name.lowercase()}-$language-$theme"
                    File(dir, "$name.png").outputStream().use {
                        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                    }
                }
            }
        }
    }

    private fun tab(label: String) =
        rule.onNode(isSelectable() and hasAnyDescendant(hasText(label)), useUnmergedTree = true)

    private fun verifyLabels(
        labels: List<String>,
        mode: Presentation,
        selectedIndex: Int,
    ): TextUnit {
        val bounds = mutableListOf<Rect>()
        val sizes =
            labels.mapIndexed { index, label ->
                val item = tab(label)
                if (index == selectedIndex) item.assertIsSelected() else item.assertIsNotSelected()
                val touch = item.getUnclippedBoundsInRoot()
                assertTrue(
                    "$mode touch target for $label: $touch",
                    touch.right - touch.left >= 47.5.dp && touch.bottom - touch.top >= 47.5.dp,
                )
                val layouts = mutableListOf<TextLayoutResult>()
                val node = rule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
                node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get -> assertTrue(get(layouts)) }
                val layout = layouts.single()
                val rect = node.fetchSemanticsNode().boundsInRoot
                bounds += rect
                assertEquals("$mode: $label", 1, layout.lineCount)
                assertEquals("$mode: $label", label.length, layout.getLineEnd(0, visibleEnd = true))
                assertFalse("$mode: $label", layout.isLineEllipsized(0))
                assertTrue("$mode: $label", layout.getLineRight(0) <= rect.width + 1f)
                assertTrue("$mode: $label", layout.getLineBottom(0) <= rect.height + 1f)
                layout.layoutInput.style.fontSize
            }
        for ((previous, next) in bounds.zipWithNext()) {
            val overlap = if (mode == Presentation.RAIL) previous.bottom - next.top else previous.right - next.left
            assertTrue("$mode overlapping labels: $previous and $next", overlap <= 1f)
        }
        assertEquals(1, sizes.distinct().size)
        return sizes.first().also { size ->
            assertTrue("$mode: $size", size.value in 11f..13f)
        }
    }
}
