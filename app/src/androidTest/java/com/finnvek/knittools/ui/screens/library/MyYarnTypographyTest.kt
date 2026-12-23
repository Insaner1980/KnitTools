package com.finnvek.knittools.ui.screens.library

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.YarnCardStatus
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class MyYarnTypographyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val arguments = InstrumentationRegistry.getArguments()
    private val language = mutableStateOf(arguments.getString("yarnLocale", "fi"))
    private val dark = arguments.getString("yarnDark", "false").toBoolean()
    private val maxWidth = arguments.getString("yarnWidth", "411").toInt().dp
    private val testPackage = InstrumentationRegistry.getInstrumentation().targetContext.packageName
    private val resources get() = rule.activity.localizedTestContext(language.value).resources
    private val opened = mutableListOf<Long>()
    private val entered = mutableListOf<Long>()
    private val toggled = mutableListOf<Long>()
    private val selection = mutableStateOf(emptySet<Long>())
    private val cards =
        listOf(
            YarnCard(
                id = 1,
                yarnName = "Patchwork DK",
                weightCategory = "DK",
                quantityInStash = 12,
                colorName = "Assorted colours",
                status = YarnCardStatus.FINISHED,
            ),
            YarnCard(
                id = 2,
                brand = "Summer Thread Co.",
                yarnName = "Pure Linen",
                weightCategory = "Sport",
                quantityInStash = 4,
                colorName = "Terracotta",
                colorNumber = "42",
                dyeLot = "L09",
                linkedProjectId = 2,
                status = YarnCardStatus.IN_USE,
            ),
            YarnCard(
                id = 3,
                brand = "Cloudbird",
                yarnName = "Everyday Sock",
                weightCategory = "Fingering",
                colorName = "Stormy Sea",
                colorNumber = "07",
                dyeLot = "S18",
                linkedProjectId = 3,
                status = YarnCardStatus.IN_USE,
            ),
            YarnCard(
                id = 4,
                yarnName = "North Mill Willow DK",
                weightCategory = "DK",
                quantityInStash = 2,
                colorName = "Natural Cream",
                colorNumber = "101",
                dyeLot = "068537",
                linkedProjectId = 4,
                status = YarnCardStatus.IN_USE,
            ),
            YarnCard(
                id = 5,
                yarnName = "North Mill Willow DK",
                weightCategory = "DK",
                quantityInStash = 6,
                colorName = "Natural Cream",
                colorNumber = "101",
                dyeLot = "068538",
                linkedProjectId = 4,
                status = YarnCardStatus.IN_USE,
            ),
            YarnCard(id = 6, yarnName = "Soft Nest Baby Cotton", status = YarnCardStatus.IN_USE),
            YarnCard(
                id = 7,
                brand = "Åländska Väveriet Édition de la Montagne",
                yarnName = "Extra Fine Winter Merino and Mulberry Silk Collection",
                weightCategory = "Fingering",
                quantityInStash = 0,
                colorName = "Écru, Açafrão and Grün",
                colorNumber = "007",
                dyeLot = "000068537000068538000068539000068540",
                photoUri = "android.resource://$testPackage/${R.drawable.widget_knit_stitch_tile}",
                linkedProjectId = 7,
                status = YarnCardStatus.IN_USE,
            ),
        )

    @Test
    fun myYarnNameAndMetadataUseReadableRoles() {
        mount()
        rule.onNodeWithText("Patchwork DK").assertIsDisplayed()
        capture("top")
        val firstName = layout("Patchwork DK")
        assertEquals(18.sp, firstName.layoutInput.style.fontSize)
        val firstSummary = layout("DK, ${skeins(12)}")
        val linkedProject = layout(project("Linen Market Bag"))

        scrollTo(6)
        val detachedStatus = layout(status(R.string.status_in_use))
        scrollTo(cards.size)
        val longName = layout("${cards.last().brand} ${cards.last().yarnName}")
        val zeroQuantity = layout("Fingering, ${skeins(0)}")
        val longLot =
            layout(
                "Écru, Açafrão and Grün ${text(R.string.yarn_color_number_short, "007")}, " +
                    text(R.string.yarn_dye_lot_short, cards.last().dyeLot),
            )
        val longProject = layout(project(LONG_PROJECT))
        capture("long")

        assertTrue(longName.lineCount > 1)
        assertTrue(longProject.lineCount > 1)
        assertEquals(11.sp, detachedStatus.layoutInput.style.fontSize)
        for (name in listOf(firstName, longName)) {
            assertEquals(18.sp, name.layoutInput.style.fontSize)
            assertEquals(FontWeight.Medium, name.layoutInput.style.fontWeight)
        }
        for (detail in listOf(firstSummary, linkedProject, zeroQuantity, longLot, longProject)) {
            assertEquals(16.sp, detail.layoutInput.style.fontSize)
            assertEquals(FontWeight.Normal, detail.layoutInput.style.fontWeight)
        }
    }

    @Test
    fun sameYarnDifferentLotsRemainSelectable() {
        mount()
        rowForLot("068537").performClick()
        rowForLot("068538").performTouchInput { longClick() }
        rowForLot("068538").assertIsSelected()
        rowForLot("068537").performClick().assertIsSelected()
        assertEquals(listOf(4L), opened)
        assertEquals(listOf(5L), entered)
        assertEquals(listOf(4L), toggled)

        rule.onNodeWithContentDescription(text(R.string.cancel)).performClick()
        rowForLot("068538").performClick()
        assertEquals(listOf(4L, 5L), opened)
        assertFalse(status(R.string.status_in_use) in rowText(project("Linen Market Bag")))
        assertEquals(1, rowText("Patchwork DK").count { it == status(R.string.status_finished) })
    }

    @Test
    fun lastYarnRemainsReachableAboveAddAction() {
        mount()
        scrollTo(cards.size)
        val lastRow = rule.onNodeWithText(project(LONG_PROJECT))
        val add = rule.onNodeWithContentDescription(text(R.string.add_yarn_to_my_yarn))
        val addTop = add.getUnclippedBoundsInRoot().top
        val rowBottom = lastRow.getUnclippedBoundsInRoot().bottom
        assertTrue("Last row bottom ($rowBottom) overlaps Add ($addTop)", rowBottom <= addTop)
        capture("last")
        lastRow.performClick()
        assertEquals(listOf(7L), opened)

        lastRow.performTouchInput { longClick() }
        scrollTo(cards.size)
        lastRow.assertIsSelected()
        add.assertDoesNotExist()
        val delete = rule.onNodeWithText(text(R.string.delete))
        assertTrue(lastRow.getUnclippedBoundsInRoot().bottom <= delete.getUnclippedBoundsInRoot().top)
        lastRow.performClick()
        assertEquals(listOf(7L), toggled)
    }

    @Test
    fun emptyListOpensTheOriginalAddSheet() {
        mount(emptyList())
        capture("empty")
        rule.onNodeWithContentDescription(text(R.string.add_yarn_to_my_yarn)).performClick()
        rule.onNodeWithText(text(R.string.project_yarn_name)).assertIsDisplayed()
    }

    @Test
    fun photoAndStatusKeepYarnWordsReadableInBrowseAndSelection() {
        val yarn = cards.last().copy(dyeLot = "068537", linkedProjectId = null)
        val name = "${yarn.brand} ${yarn.yarnName}"
        mount(listOf(yarn))
        val languages = listOf("fr", "en", "da", "de", "es", "fi", "it", "ja", "ko", "nb", "nl", "pt", "pt-BR", "sv")
        for (locale in languages) {
            rule.runOnIdle {
                language.value = locale
                selection.value = emptySet()
            }
            for (selecting in listOf(false, true)) {
                val color =
                    "${yarn.colorName} ${text(R.string.yarn_color_number_short, yarn.colorNumber)}, " +
                        text(R.string.yarn_dye_lot_short, yarn.dyeLot)
                val badge = status(R.string.status_in_use)
                if (locale in listOf("fr", "de", "sv")) {
                    capture("badge-$locale-${if (selecting) "selection" else "browse"}")
                }
                assertWholeWords(layout(name), locale)
                assertWholeWords(layout(color), locale)
                assertWholeWords(layout(badge), locale)
                if (!selecting) {
                    rowForLot(yarn.dyeLot).performTouchInput { longClick() }
                    rowForLot(yarn.dyeLot).assertIsSelected()
                }
            }
        }
    }

    private fun mount(yarns: List<YarnCard> = cards) {
        rule.setContent {
            val context = remember(language.value) { rule.activity.localizedTestContext(language.value) }
            val localizedResources = context.resources
            val view = LocalView.current
            SideEffect { view.rootView.isForceDarkAllowed = false }
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides localizedResources.configuration,
                LocalResources provides localizedResources,
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 1f),
            ) {
                KnitToolsTheme(isDarkTheme = dark) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Box(Modifier.widthIn(max = maxWidth).testTag("my-yarn-fixture")) {
                            MyYarnScreen(
                                state =
                                    MyYarnState(
                                        cards = yarns,
                                        activeProjectNames = projectNames,
                                        isSelectMode = selection.value.isNotEmpty(),
                                        selectedYarnIds = selection.value,
                                        canCreateYarnCard = true,
                                        proState = ProState(),
                                        proAccessReady = false,
                                    ),
                                actions = actions,
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val expectedWidth = minOf(maxWidth, root.right - root.left)
        val bounds = rule.onNodeWithTag("my-yarn-fixture").getUnclippedBoundsInRoot()
        val actualWidth = bounds.right - bounds.left
        if (expectedWidth < maxWidth) {
            println("My Yarn layout checked at $actualWidth (requested maximum $maxWidth)")
        }
        assertEquals(expectedWidth.value, actualWidth.value, 1f)
    }

    private val actions =
        MyYarnActions(
            onCardClick = { opened += it },
            onCreateYarnCard = { true },
            onRetryCreateYarnCard = { true },
            onEnterSelectMode = {
                entered += it
                selection.value = setOf(it)
            },
            onToggleSelection = {
                toggled += it
                val selected = selection.value
                selection.value = if (it in selected) selected - it else selected + it
            },
            onSelectAll = { selection.value = it.toSet() },
            onDeleteSelected = {},
            onExitSelectMode = { selection.value = emptySet() },
            onUpgradeToPro = {},
            onBack = {},
            deliverDeleteError = { _, _ -> },
            deliverSaveError = { _, _ -> },
        )

    private fun layout(value: String): TextLayoutResult {
        val node = rule.onNodeWithText(value, useUnmergedTree = true).assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        node.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { assertTrue(it(layouts)) }
        val layout = layouts.single()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        // The layout returned by semantics can use the full paragraph constraint instead of the measured text width.
        // Check the drawn lines against the visible bounds.
        for (line in 0 until layout.lineCount) {
            assertFalse("Text is ellipsized: $value", layout.isLineEllipsized(line))
            assertTrue("Text overflows horizontally: $value", layout.getLineRight(line) <= bounds.width + 1f)
            assertTrue("Text overflows vertically: $value", layout.getLineBottom(line) <= bounds.height + 1f)
        }
        assertFalse("Text is truncated: $value", layout.multiParagraph.didExceedMaxLines)
        assertEquals(value.length, layout.getLineEnd(layout.lineCount - 1))
        return layout
    }

    private fun rowForLot(lot: String): SemanticsNodeInteraction =
        rule.onNodeWithText(text(R.string.yarn_dye_lot_short, lot), substring = true)

    private fun assertWholeWords(
        layout: TextLayoutResult,
        locale: String,
    ) {
        val value = layout.layoutInput.text.text
        val words = Regex("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*").findAll(value).toList()
        for (line in 0 until layout.lineCount - 1) {
            val end = layout.getLineEnd(line, visibleEnd = true)
            assertFalse(
                "$locale: line ends inside a word at $end in $value " +
                    "(width=${layout.size.width}px, lines=${layout.lineCount})",
                words.any { end > it.range.first && end <= it.range.last },
            )
        }
    }

    private fun rowText(label: String): List<String> {
        val row = rule.onNodeWithText(label).fetchSemanticsNode()
        return row.config[SemanticsProperties.Text].map { it.text }
    }

    private fun scrollTo(index: Int) = rule.onNode(hasScrollToIndexAction()).performScrollToIndex(index)

    private fun text(
        id: Int,
        vararg args: String,
    ) = resources.getString(id, *args)

    private fun skeins(quantity: Int) = resources.getQuantityString(R.plurals.skein_count, quantity, quantity)

    private fun project(name: String) = text(R.string.yarn_card_project_format, name)

    private fun status(id: Int) = text(id).uppercase(resources.configuration.locales[0])

    private fun capture(state: String) {
        if (arguments.getString("closedTestingEvidence") != "true") return
        val directory = File(rule.activity.getExternalFilesDir(null), "closed-testing-evidence").apply { mkdirs() }
        val bitmap = rule.onRoot().captureToImage().asAndroidBitmap()
        File(directory, "my-yarn-$state.png").outputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    private companion object {
        const val LONG_PROJECT = "Åsa’s long winter market cardigan and an extra matching scarf for the cottage"
        val projectNames =
            mapOf(2L to "Linen Market Bag", 3L to "Sunday Socks", 4L to "Forest Cardigan", 7L to LONG_PROJECT)
    }
}
