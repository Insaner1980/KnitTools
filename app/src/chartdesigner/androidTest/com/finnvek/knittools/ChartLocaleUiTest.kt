package com.finnvek.knittools

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.sockBand
import com.finnvek.knittools.domain.calculator.commands
import com.finnvek.knittools.domain.calculator.unbalanced
import com.finnvek.knittools.repository.ChartLibrary
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.screens.chart.ChartLibraryModel
import com.finnvek.knittools.ui.screens.chart.Mode
import com.finnvek.knittools.ui.screens.chart.SaveStatus
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.YarnCardEntity
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.ui.screens.chart.PhotoDialog
import kotlinx.coroutines.flow.first

class ChartLocaleUiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<App>().also {
        check(it.packageName == "com.finnvek.knittools.chartcheck")
    }
    private val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(),
        EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository(), app.ioDispatcher)

    private fun withSock(title: String = "Band", block: (ActivityScenario<ChartLabActivity>, ChartLibraryModel) -> Unit) {
        val row = runBlocking { library.create(NamedChart(title, sockBand())) }
        try {
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                lateinit var model: ChartLibraryModel
                scenario.onActivity { model = ViewModelProvider(it)[ChartLibraryModel::class.java] }
                rule.waitUntil(15000) { !model.busy }
                rule.runOnIdle { model.open(row.id) }
                rule.waitUntil(15000) { model.session != null && !model.busy }
                rule.waitForIdle()
                block(scenario, model)
            }
        } finally {
            runBlocking { library.read(row.id)?.let { library.delete(it.summary) } }
        }
    }

    @Test fun checkDesignAndFitSockWithoutLosingOriginal() = withSock { _, model ->
        val editor = checkNotNull(model.session).model
        fun open(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            rule.onNodeWithText(app.getString(id)).performScrollTo().performClick()
        }
        for (id in listOf(R.string.chart_drawing, R.string.chart_check, R.string.chart_contrast,
                R.string.chart_written, R.string.chart_grid_tools)) {
            open(id)
            val close = if (id == R.string.chart_check) R.string.back else R.string.cancel
            rule.onNode(hasText(app.getString(close)) and hasClickAction()).performClick()
            rule.runOnIdle { assertEquals(sockBand(), editor.editor.value.design) }
        }
        open(R.string.chart_fit_band)
        rule.onNodeWithText(app.getString(R.string.chart_shortest, 4)).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextReplacement("62")
        rule.onNodeWithText(app.getString(R.string.chart_even)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.runOnIdle {
            assertEquals(62, editor.editor.value.design.motif.width)
            assertEquals(62, editor.editor.value.design.available)
        }
        rule.onNodeWithContentDescription(app.getString(R.string.pattern_annotation_undo)).performClick()
        rule.runOnIdle { assertEquals(sockBand(), editor.editor.value.design) }
    }

    @Test fun projectPlanUsesConfirmedConversionAndRejectsStaleUsage() {
        val db = app.database.get()
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val yarns = app.yarnCardRepository.get()
        val project = runBlocking {
            val id = db.counterProjectDao().insert(CounterProjectEntity(name = "Left mitten"))
            checkNotNull(repo.getProject(id))
        }
        val card = runBlocking { db.yarnCardDao().upsert(YarnCardEntity(brand = "Sky", quantityInStash = 4)) }
        val design = sockBand().copy(yarns = mapOf('B' to card))
        val first = runBlocking { library.create(NamedChart("Mitten", design)) }
        try {
            val saved = runBlocking {
                check(yarns.updateLinkedProjectId(card, project.id))
                library.attach(first, project, ChartSection(1, 1, design.mapping(project)), 60, null, false)
            }
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                lateinit var model: ChartLibraryModel
                scenario.onActivity { model = ViewModelProvider(it)[ChartLibraryModel::class.java] }
                rule.waitUntil(15000) { !model.busy }
                rule.runOnIdle { model.open(saved.summary.id) }
                rule.waitUntil(15000) { !model.busy && model.session != null }
                fun item() = runBlocking { checkNotNull(model.allocations(project.id).first()).single { it.source.yarnCardId == card } }
                val source = item()
                val proposed = YarnUsageAmounts(plannedMeters = 35.0, metersPerSkein = 100.0, gramsPerSkein = 50.0)
                rule.runOnIdle { model.planYarn(saved.summary, source, proposed) }
                rule.waitUntil(15000) { !model.busy }
                val planned = item()
                assertEquals(proposed, planned.usage?.amounts)
                rule.runOnIdle { model.clearNotice(); model.planYarn(saved.summary, planned, proposed.copy(plannedMeters = 42.0)) }
                rule.waitUntil(15000) { !model.busy }
                rule.runOnIdle { model.clearNotice(); model.planYarn(saved.summary, planned, proposed) }
                rule.waitUntil(15000) { !model.busy }
                assertTrue(model.error)
                assertEquals(proposed.copy(plannedMeters = 42.0), item().usage?.amounts)
                assertEquals(4, runBlocking { db.yarnCardDao().getCard(card)?.quantityInStash })
                rule.runOnIdle { model.clearNotice() }
                fun resize() {
                    rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
                    rule.onNodeWithText(app.getString(R.string.chart_resize)).performScrollTo().performClick()
                    rule.onAllNodes(hasSetTextAction())[0].performTextReplacement("20")
                    rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
                    rule.onNodeWithText(app.getString(R.string.chart_change_mapping)).assertIsDisplayed()
                }
                resize()
                rule.onNodeWithText(app.getString(R.string.cancel)).performClick()
                rule.runOnIdle { assertEquals(16, checkNotNull(model.session).model.editor.value.motif.width) }
                resize()
                rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
                rule.waitUntil(15000) { model.session?.writer?.status?.value == SaveStatus.Saved }
                assertEquals(20, runBlocking { library.read(saved.summary.id)?.design?.motif?.width })
                assertEquals(16, runBlocking { library.read(first.id)?.design?.motif?.width })
                assertEquals(project.count, runBlocking { repo.getProject(project.id)?.count })
            }
        } finally {
            runBlocking {
                db.counterProjectDao().delete(project.id)
                library.delete(first)
                yarns.deleteCard(card)
            }
        }
    }

    private fun withFabricPhoto(markCell: Boolean, eyelet: Boolean = false, checkPhoto: ((String) -> Unit) -> Unit) {
        val root = java.io.File(app.filesDir, "progress_photos").also { it.mkdirs() }
        val photo = java.io.File.createTempFile("samples", ".png", root)
        val bitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            for (x in 0 until 96) for (y in 0 until 96)
                bitmap.setPixel(x, y, if ((x / 12 + y / 12) % 2 == 0) -1 else -16777216)
            // Nine of the thirteen probes disagree with the original white cell.
            if (markCell) for (x in 29..30) for (y in 28..32) bitmap.setPixel(x, y, -16777216)
            if (eyelet) {
                bitmap.eraseColor(-1)
                for (y in 0 until 96) for (x in 0 until 96) {
                    val dx = x - 30
                    val dy = y - 18
                    if (dx * dx + dy * dy <= 8) bitmap.setPixel(x,y,-16777216)
                }
            }
            photo.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            val uri = com.finnvek.knittools.data.storage.AppFileStorage.fileProviderUri(app, photo)
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                scenario.onActivity {
                    val model = ViewModelProvider(it)[ChartLibraryModel::class.java]
                    it.setContent { KnitToolsTheme { PhotoDialog(uri, model) {} } }
                }
                fun click(label: String) {
                    rule.waitUntil(15000) { rule.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
                    rule.onNodeWithText(label).performScrollTo().performClick()
                }
                checkPhoto(::click)
            }
        } finally { bitmap.recycle(); photo.delete() }
    }

    @Test fun acceptAndUndoABalancedEyeletFromTheSource() = withFabricPhoto(false, eyelet = true) { click ->
        click(app.getString(R.string.chart_fabric_photo))
        for (index in 1..2) rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement("8")
        click(app.getString(R.string.chart_review_photo))
        click(app.getString(R.string.chart_structure))
        click(app.getString(R.string.chart_enhance_detail))
        click("YO · SSK")
        click(app.getString(R.string.chart_enhance_detail))
        rule.onNodeWithText("YO · SSK").assertIsNotEnabled()
        click(app.getString(R.string.pattern_annotation_undo))
        rule.onNodeWithText("YO · SSK").assertIsEnabled()
        click(app.getString(R.string.chart_place_mark))
        rule.onNodeWithText("C4F · ", substring = true).performScrollTo().performClick()
        rule.onNodeWithText("YO · SSK").assertIsNotEnabled()
        click(app.getString(R.string.pattern_annotation_undo))
        rule.onNodeWithText("YO · SSK").assertIsEnabled()
        click(app.getString(R.string.chart_place_mark))
        rule.onNodeWithText("C4F · ", substring = true).assertDoesNotExist()
        click(app.getString(R.string.chart_one_yarn))
        click(app.getString(R.string.chart_reset_crop))
    }

    @Test fun placeStitchesEvenWhenThePhotoHasNoSuggestions() = withFabricPhoto(false) { click ->
        click(app.getString(R.string.chart_fabric_photo))
        click(app.getString(R.string.chart_try_grid, 8, 8))
        click(app.getString(R.string.chart_review_photo))
        click(app.getString(R.string.chart_structure))
        click("YO · SSK")
        rule.onNodeWithText(app.getString(R.string.chart_no_marks)).assertExists()
        rule.onNodeWithText("C4B · ", substring = true).assertIsNotEnabled()
        click(app.getString(R.string.pattern_annotation_undo))
        rule.onNodeWithText("C4B · ", substring = true).assertIsEnabled()
    }

    @Test fun confirmAndUndoRepeatCorrectionFromPhoto() = withFabricPhoto(true) { click ->
        click(app.getString(R.string.chart_fabric_photo))
        click(app.getString(R.string.chart_try_grid, 8, 8))
        click(app.getString(R.string.chart_review_photo))
        val correction = app.getString(R.string.chart_fix_repeat, 1)
        click(correction)
        rule.onNodeWithText(app.getString(R.string.chart_uncertain, 0)).assertExists()
        click(app.getString(R.string.pattern_annotation_undo))
        rule.waitUntil(15000) { rule.onAllNodes(hasText(correction)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(app.getString(R.string.chart_uncertain, 1)).assertExists()
    }

    @Test fun reviewFabricOverTheSourceAndReturnToCrop() = withFabricPhoto(false) { click ->
        click(app.getString(R.string.chart_gauge))
        listOf("20", "30").forEachIndexed { index, value ->
            rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement(value)
        }
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.waitUntil(15000) {
            rule.onAllNodes(hasText(app.getString(R.string.chart_area_size, 40, 60))).fetchSemanticsNodes().isNotEmpty()
        }
        click(app.getString(R.string.chart_four_corners))
        click(app.getString(R.string.chart_fabric_photo))
        click(app.getString(R.string.chart_try_grid, 8, 8))
        click(app.getString(R.string.chart_align_grid))
        rule.waitUntil(15000) {
            rule.onAllNodes(hasText(app.getString(R.string.chart_alignment_same))).fetchSemanticsNodes().isNotEmpty()
        }
        click(app.getString(R.string.chart_review_photo))
        click(app.getString(R.string.chart_reset_crop))
        rule.onNodeWithText(app.getString(R.string.chart_four_corners)).performScrollTo().assertIsDisplayed()
    }

    @Test fun useMeasuredSwatchAndKeepExactGaugeAfterUnitChange() = withSock { _, library ->
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
        click(R.string.chart_gauge)
        click(R.string.measure_swatch)
        val fields = rule.onAllNodes(hasSetTextAction())
        listOf("18", "8", "30", "10").forEachIndexed { index, value ->
            fields[index].performScrollTo().performTextReplacement(value)
        }
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        click(R.string.chart_inches)
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.runOnIdle {
            val gauge = checkNotNull(library.session).model.editor.value.design.gauge
            assertTrue(gauge.inches)
            assertEquals(.225, checkNotNull(gauge.stitchesPerMm), 1e-12)
            assertEquals(.3, checkNotNull(gauge.rowsPerMm), 1e-12)
        }
    }

    @Test fun knitCompletePatternsFromMeasurementsAndReadSavedParts() = verifyPatterns(listOf(
        Triple(R.string.chart_pullover, 4, 0), Triple(R.string.chart_raglan, 4, 0),
        Triple(R.string.chart_pair_socks, 3, 0), Triple(R.string.chart_pair_mittens, 5, 0),
    ))

    @Test fun saveNewGarmentConstructionsFromTheEditor() = verifyPatterns(listOf(
        Triple(R.string.chart_top_down, 4, 0), Triple(R.string.chart_drop, 4, 0),
        Triple(R.string.chart_cardigan, 5, 0), Triple(R.string.chart_vest, 2, 0),
        Triple(R.string.chart_mitts, 5, 0), Triple(R.string.chart_hat, 1, 0), Triple(R.string.chart_cowl, 1, 0),
    ))

    @Test fun createSetInSleevesAndGradeTheNeckline() = verifyPatterns(listOf(
        Triple(R.string.chart_set_in, 8, 0), Triple(R.string.chart_top_down, 12, 0),
    ))

    @Test fun saveShapedNecksAndIndividuallyFittedCaps() = verifyPatterns(listOf(
        Triple(R.string.chart_set_in, 12, R.string.chart_neck_v),
        Triple(R.string.chart_vest, 6, R.string.chart_neck_round),
        Triple(R.string.chart_cardigan, 9, R.string.chart_neck_scoop),
        Triple(R.string.chart_drop, 8, R.string.chart_neck_square),
    ))

    @Test fun reuseSavedWaistAndEaseWithoutChangingOriginalCharts() = withSock { _, model ->
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        fun menu(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            click(id)
        }
        fun review() {
            rule.onNode(hasText(app.getString(R.string.chart_show_knit)) and hasAnyAncestor(isDialog())).performClick()
            rule.waitUntil(15000) { rule.onAllNodes(hasText(app.getString(R.string.save)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        }
        fun save(name: String, expected: Int = 4) {
            rule.onNode(hasText(app.getString(R.string.save)) and hasClickAction() and isEnabled()).performClick()
            rule.waitUntil(15000) { !model.busy && model.details.values.count { it.collection == name } == expected }
        }
        fun body(name: String) = runBlocking {
            val ids = library.details().filterValues { it.collection == name }.keys
            val row = library.list().single { it.projectId == null && it.id in ids && it.name.endsWith(app.getString(R.string.chart_body)) }
            checkNotNull(library.read(row.id)).design
        }
        val original = "Waist first"
        val resized = "Waist second"
        val dao = app.database.get().counterProjectDao()
        val projectName = "Fitted project"
        val projectId = runBlocking { dao.insert(CounterProjectEntity(name = projectName, count = 7)) }
        try {
            menu(R.string.chart_gauge)
            listOf("20", "30").forEachIndexed { index, text ->
                rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement(text)
            }
            rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
            menu(R.string.chart_garment)
            click(R.string.chart_make_whole)
            click(R.string.chart_shape_waist)
            rule.onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement(original)
            click(R.string.chart_add_ease)
            click(R.string.chart_size_example)
            review()
            click(R.string.chart_fitting)
            fun visibleAngle(degrees: Int) {
                val label = app.getString(R.string.chart_fitting) + " " + degrees + "°"
                rule.waitUntil(15000) { rule.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithContentDescription(label).performScrollTo().assertIsDisplayed()
            }
            visibleAngle(0)
            click(R.string.chart_back_panel)
            visibleAngle(180)
            click(R.string.chart_fitting)
            click(R.string.chart_save_profile)
            save(original)
            val first = body(original)
            assertEquals(208, first.commands(1).input)
            assertEquals(176, first.commands(48).output)
            assertEquals(220, first.commands(first.motif.height).output)
            val profile = model.profiles.single { it.name == original }
            rule.runOnIdle { model.close() }
            rule.waitUntil(15000) { model.session == null && !model.busy }
            rule.onNodeWithText(app.getString(R.string.chart_profiles)).performClick()
            rule.onNodeWithText("$original · #${profile.id}").performScrollTo().performClick()
            rule.waitUntil(15000) { rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog())).fetchSemanticsNodes().size > 2 }
            val fields = rule.onAllNodes(hasSetTextAction() and hasAnyAncestor(isDialog()))
            fields[0].performScrollTo().performTextReplacement(resized)
            fields[1].performScrollTo().performTextReplacement("4")
            review()
            click(R.string.chart_attach_set)
            rule.waitUntil(15000) { rule.onAllNodes(hasText(app.getString(R.string.chart_choose_project), substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(app.getString(R.string.chart_choose_project), substring = true).performScrollTo().performClick()
            rule.onNodeWithText(projectName).performScrollTo().performClick()
            rule.waitUntil(15000) { rule.onAllNodes(hasText(app.getString(R.string.chart_range, 8, 454))).fetchSemanticsNodes().isNotEmpty() }
            save(resized, 8)
            val sections = runBlocking { library.sections(projectId) }
            assertEquals(listOf(8, 122, 254, 386), sections.map { it.section?.first })
            assertEquals(7, runBlocking { dao.getAllProjectsOnce().single { it.id == projectId }.count })
            val next = body(resized)
            assertEquals(next, sections.first().design)
            assertEquals(208, next.commands(next.motif.height).output)
            assertEquals(first, body(original))
            assertEquals(profile, model.profiles.single { it.name == original })
        } finally {
            runBlocking {
                dao.delete(projectId)
                val ids = library.details().filterValues { it.collection in listOf(original, resized) }.keys
                library.list().filter { it.id in ids }.forEach { library.delete(it) }
                library.profiles().filter { it.name in listOf(original, resized) }.forEach { library.deleteProfile(it) }
            }
        }
    }

    @Test fun saveUnequalShouldersAndSleeves() = verifyPatterns(listOf(
        Triple(R.string.chart_set_in, 12, R.string.chart_high_left),
        Triple(R.string.chart_top_down, 4, R.string.chart_high_right),
        Triple(R.string.chart_cardigan, 9, R.string.chart_high_left),
        Triple(R.string.chart_vest, 6, R.string.chart_high_right),
    ))

    @Test fun saveHeelAndThumbVariationsFromTheEditor() = verifyPatterns(listOf(
        Triple(R.string.chart_pair_socks, 3, R.string.chart_strong_heel),
        Triple(R.string.chart_pair_socks, 2, R.string.chart_short_heel),
        Triple(R.string.chart_pair_socks, 3, R.string.chart_later_heel),
        Triple(R.string.chart_pair_mittens, 5, R.string.chart_palm_thumb),
        Triple(R.string.chart_pair_mittens, 5, R.string.chart_slant_thumb),
        Triple(R.string.chart_mitts, 5, R.string.chart_later_thumb),
    ))

    private fun verifyPatterns(patterns: List<Triple<Int, Int, Int>>) = withSock { _, model ->
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        fun menu(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            click(id)
        }
        menu(R.string.chart_gauge)
        listOf("20", "30").forEachIndexed { index, text ->
            rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement(text)
        }
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        for ((kind, count, option) in patterns) {
            val name = "Test set $kind $option"
            menu(R.string.chart_garment)
            click(R.string.chart_make_whole)
            if (kind != R.string.chart_pullover) {
                rule.onNodeWithText(app.getString(R.string.chart_pullover), substring = true).performScrollTo().performClick()
                rule.onNodeWithText(app.getString(kind)).performScrollTo().performClick()
            }
            val shaped = option in listOf(R.string.chart_neck_round, R.string.chart_neck_scoop,
                R.string.chart_neck_v, R.string.chart_neck_square)
            val raised = option == R.string.chart_high_left || option == R.string.chart_high_right
            val graded = count == 12 && !shaped && !raised
            if (option != 0) {
                val default = when {
                    raised -> R.string.chart_level
                    shaped -> R.string.chart_neck_straight
                    kind == R.string.chart_pair_socks -> R.string.chart_square_heel
                    else -> R.string.chart_side_thumb
                }
                rule.onNodeWithText(app.getString(default), substring = true).performScrollTo().performClick()
                rule.onNodeWithText(app.getString(option)).performScrollTo().performClick()
            }
            if (raised && kind != R.string.chart_vest) {
                rule.onNodeWithText(app.getString(R.string.chart_same_sleeves), substring = true)
                    .performScrollTo().performClick()
                rule.onNodeWithText(app.getString(R.string.chart_individual_sleeves)).performScrollTo().performClick()
            }
            if (shaped && kind == R.string.chart_set_in) {
                for ((side, cut) in listOf(R.string.chart_cut_right to R.string.chart_cut_front,
                    R.string.chart_cut_left to R.string.chart_cut_back)) {
                    rule.onNodeWithText(app.getString(side, app.getString(R.string.chart_cut_even)), substring = true)
                        .performScrollTo().performClick()
                    rule.onNodeWithText(app.getString(side, app.getString(cut))).performScrollTo().performClick()
                }
            }
            rule.onAllNodes(hasSetTextAction())[0].performScrollTo().performTextReplacement(name)
            click(R.string.chart_size_example)
            if (graded) {
                rule.onNodeWithText(app.getString(R.string.chart_grade_count, 1), substring = true)
                    .performScrollTo().performClick()
                rule.onNodeWithText(app.getString(R.string.chart_grade_count, 3)).performScrollTo().performClick()
                // Collection, first chest, final chest. Keep the remaining dimensions constant.
                rule.onAllNodes(hasSetTextAction())[2].performScrollTo().performTextReplacement("108")
            }
            rule.onNode(hasText(app.getString(R.string.chart_show_knit)) and hasAnyAncestor(isDialog())).performClick()
            val save = hasText(app.getString(R.string.save)) and hasClickAction() and isEnabled()
            rule.waitUntil(15000) { rule.onAllNodes(save).fetchSemanticsNodes().isNotEmpty() }
            if (shaped || (raised && kind != R.string.chart_top_down)) {
                rule.onNodeWithText(app.getString(R.string.chart_front_panel)).performScrollTo().assertIsDisplayed()
                rule.onNodeWithText(app.getString(R.string.chart_back_panel)).assertIsDisplayed()
            }
            if (graded) {
                rule.onNodeWithText(app.getString(R.string.chart_save_grades, 3, 12)).performScrollTo().assertIsDisplayed()
                rule.onNodeWithText(app.getString(R.string.chart_grade, 1), substring = true).performScrollTo().performClick()
                rule.onNodeWithText(app.getString(R.string.chart_grade, 3), substring = true).performScrollTo().performClick()
                rule.onNodeWithText("3/3 · 1 ·", substring = true).performScrollTo().assertIsDisplayed()
            }
            rule.onNode(save).performClick()
            rule.waitUntil(15000) { !model.busy && model.details.values.count { it.collection == name } == count }
            val details = runBlocking { library.details() }.filterValues { it.collection == name }
            val copies = runBlocking { library.list() }.filter { it.id in details }
            try {
                assertEquals(count, copies.size)
                for (row in copies) {
                    val part = checkNotNull(runBlocking { library.read(row.id) })
                    assertTrue(part.design.unbalanced().isEmpty())
                    assertEquals(.2, checkNotNull(part.design.gauge.stitchesPerMm), 1e-8)
                    val notes = details.getValue(row.id).notes
                    assertTrue(notes.contains(app.getString(kind)))
                    if (option != 0) assertTrue(notes.contains(app.getString(option)))
                }
                if (raised) {
                    fun height(part: Int, left: Boolean): Int {
                        val side = app.getString(if (left) R.string.chart_side_left else R.string.chart_side_right)
                        val piece = copies.single { it.name.endsWith(" · " + app.getString(part) + " · " + side) }
                        return checkNotNull(runBlocking { library.read(piece.id) }).design.motif.height
                    }
                    if (kind != R.string.chart_vest) {
                        assertEquals(132, height(R.string.chart_sleeve, false))
                        assertEquals(123, height(R.string.chart_sleeve, true))
                    }
                    if (kind == R.string.chart_top_down) {
                        val lift = app.getString(R.string.chart_lift_turns, 69, 28, "28 · 50 · 72", 6)
                        val neck = app.getString(R.string.chart_neck_turns, 7, 31, "25 · 33 · 42", 6)
                        val work = app.getString(R.string.chart_work_turns)
                        assertEquals(1, details.values.count { neck in it.notes && lift in it.notes && work in it.notes })
                    } else {
                        val left = option == R.string.chart_high_left
                        for (part in listOf(R.string.chart_front_shoulder, R.string.chart_back_shoulder)) {
                            assertEquals(6, height(part, left) - height(part, !left))
                        }
                    }
                    if (kind == R.string.chart_cardigan) {
                        val seam = app.getString(R.string.chart_raise_seam, 100, 114, 120)
                        assertEquals(1, details.values.count { seam in it.notes })
                    }
                }
                if (shaped) {
                    val shoulders = copies.filter { app.getString(R.string.chart_front_shoulder) in it.name }
                    assertEquals(2, shoulders.size)
                    for (piece in shoulders) {
                        val chart = checkNotNull(runBlocking { library.read(piece.id) }).design
                        assertEquals(if (kind == R.string.chart_set_in) 20 else 32, chart.commands(chart.motif.height).output)
                    }
                }
                if (kind == R.string.chart_set_in) {
                    val caps = copies.filter { app.getString(R.string.chart_sleeve_cap) in it.name }
                    assertEquals(2, caps.size)
                    for (cap in caps) {
                        val chart = checkNotNull(runBlocking { library.read(cap.id) }).design
                        assertTrue(chart.flat)
                        val notes = details.getValue(cap.id).notes
                        if (shaped) {
                            val rightCap = cap.name.endsWith(app.getString(R.string.chart_side_right))
                            val held = if (rightCap) 2 else 6
                            val edge = app.getString(if (rightCap) R.string.chart_side_right else R.string.chart_side_left)
                            val top = chart.commands(chart.motif.height).output
                            assertTrue((1 until top).any { mark ->
                                app.getString(R.string.chart_join_cap, 56, top, edge, mark, held, 8 - held) in notes
                            })
                        } else assertTrue(notes.contains(app.getString(R.string.chart_do_cap,
                            56, chart.commands(chart.motif.height).output, 8)))
                    }
                }
                if (graded) {
                    val bodies = copies.filter { it.name.endsWith(app.getString(R.string.chart_body)) }
                    assertEquals(listOf(200, 208, 216), bodies.map {
                        checkNotNull(runBlocking { library.read(it.id) }).design.motif.width
                    }.sorted())
                    val turns = app.getString(R.string.chart_neck_turns, 7, 31, "25 · 33 · 42", 6)
                    assertEquals(3, details.values.count { turns in it.notes })
                }
                if (kind == R.string.chart_pair_socks && option == 0) {
                    val heel = copies.single { it.name.endsWith(app.getString(R.string.chart_heel)) }
                    val turn = app.getString(R.string.chart_do_heel, 24, 15, 7, 7, 8, 12, 56)
                    assertTrue(details.getValue(heel.id).notes.endsWith(turn))
                }
                rule.runOnIdle { assertEquals(16, checkNotNull(model.session).model.editor.value.motif.width) }
            } finally { runBlocking { for (row in copies) library.delete(row) } }
        }
    }

    @Test fun shapeMeasuredHatWithCustomRowAndReopenCopy() = withSock { _, model ->
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        fun open(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            click(id)
        }
        fun enter(vararg values: String) {
            values.forEachIndexed { index, value ->
                rule.onAllNodes(hasSetTextAction())[index].performScrollTo().performTextReplacement(value)
            }
        }
        fun applyDraft() = rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        open(R.string.chart_gauge)
        enter("20", "30")
        applyDraft()
        open(R.string.chart_garment)
        click(R.string.chart_use_sizes)
        enter("30", "4", "14")
        applyDraft()
        click(R.string.chart_add_point)
        enter("18", "52")
        applyDraft()
        click(R.string.chart_centred)
        val name = "Shaped hat test"
        rule.onAllNodes(hasSetTextAction())[3].performScrollTo().performTextReplacement(name)
        rule.onNodeWithText(app.getString(R.string.chart_duplicate)).performClick()
        rule.waitUntil(15000) { !model.busy && model.items.any { it.name == name } }
        val copy = runBlocking { library.list().single { it.name == name } }
        try {
            val result = checkNotNull(runBlocking { library.read(copy.id) }).design
            assertEquals(60, result.motif.width)
            assertEquals(42, result.motif.height)
            assertEquals(52, result.commands(18).output)
            assertEquals(8, result.commands(42).output)
            assertTrue(result.unbalanced().isEmpty())
            rule.runOnIdle { assertEquals(16, checkNotNull(model.session).model.editor.value.motif.width) }
        } finally { runBlocking { library.delete(copy) } }
    }

    @Test fun customStitchesAndShapedPieceFromMenu() = withSock { _, library ->
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        fun open(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            click(id)
        }
        open(R.string.chart_garment)
        click(R.string.chart_unwrap)
        rule.onNodeWithText(app.getString(R.string.chart_piece_help)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.cancel)).performClick()
        open(R.string.chart_symbols)
        click(R.string.chart_custom_symbol)
        val fields = rule.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextReplacement("Twist")
        fields[1].performScrollTo().performTextReplacement("Cross two")
        fields[2].performScrollTo().performTextReplacement("2")
        fields[3].performScrollTo().performTextReplacement("2")
        fields[4].performScrollTo().performTextReplacement("2")
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        val first = app.getString(R.string.chart_row_info, 1, 16, "A")
        rule.onNode(hasContentDescription(first, substring = true)).performScrollTo().performClick()
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.runOnIdle {
            val d = checkNotNull(library.session).model.editor.value.design
            assertEquals("Twist", d.glossary.single().label)
            assertEquals("0.", d.stitches.take(2))
        }
        open(R.string.chart_whole)
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.runOnIdle {
            val mirrored = checkNotNull(library.session).model.editor.value.design
            assertEquals("0.", mirrored.stitches.substring(14, 16))
        }
    }

    @Test fun layersSymbolsAndYarnEstimateFromEditor() = withSock { _, library ->
        val model = checkNotNull(library.session).model
        fun click(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        fun open(id: Int) {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            click(id)
        }
        fun applyDraft() = rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        open(R.string.chart_layers)
        click(R.string.chart_lock)
        click(R.string.chart_new_layer)
        applyDraft()
        rule.runOnIdle {
            val design = model.editor.value.design
            assertEquals(2, design.layers.size)
            assertTrue(design.layers.first().locked)
            assertEquals(sockBand().cells, design.cells)
        }
        open(R.string.chart_symbols)
        rule.onNodeWithText("C4F").performScrollTo().performClick()
        val first = app.getString(R.string.chart_row_info, 1, 16, "A")
        rule.onNode(hasContentDescription(first, substring = true)).performScrollTo().performClick()
        applyDraft()
        rule.runOnIdle { assertEquals("F..." + "K".repeat(252), model.editor.value.design.stitches) }
        rule.onNodeWithContentDescription(app.getString(R.string.pattern_annotation_undo)).performClick()
        open(R.string.chart_yarn_estimate)
        rule.onNodeWithText(app.getString(R.string.chart_estimate_help)).assertIsDisplayed()
        rule.onNodeWithText(app.getString(R.string.back)).performClick()
        rule.waitUntil(15000) { library.session?.writer?.status?.value == SaveStatus.Saved }
        open(R.string.chart_versions)
        rule.waitUntil(15000) { rule.onAllNodes(hasText(app.getString(R.string.chart_autosaves))).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(app.getString(R.string.cancel)).performClick()
    }

    @Test fun editorInEveryLanguageAndTheme() = withSock(app.localizedTestContext("da").getString(R.string.chart_sock_band)) { scenario, model ->
        var tag by mutableStateOf("en")
        var dark by mutableStateOf(false)
        val session = checkNotNull(model.session)
        val editor = session.model
        scenario.onActivity { activity ->
            activity.setContent {
                key(tag, dark) {
                    val context = activity.localizedTestContext(tag)
                    CompositionLocalProvider(
                        LocalContext provides context,
                        LocalConfiguration provides context.resources.configuration,
                        LocalResources provides context.resources,
                    ) {
                        KnitToolsTheme(isDarkTheme = dark) {
                            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = ComponentDimens.ContentPadding)) {
                                Designer(model, session)
                            }
                        }
                    }
                }
            }
        }
        val overflow = mutableListOf<String>()
        for (lang in AppLanguage.entries.mapNotNull { it.languageTag }) {
            val text = app.localizedTestContext(lang)
            val colours = text.resources.getStringArray(R.array.chart_colors)
            assertEquals(lang, 16, colours.toSet().size)
            assertFalse(text.getString(R.string.chart_next_row, 29, 1, 2, 2).contains('%'))
            for (id in listOf(R.string.chart_do_down_yoke, R.string.chart_do_down_body, R.string.chart_do_down_sleeve,
                R.string.chart_do_back, R.string.chart_do_front, R.string.chart_do_open, R.string.chart_do_sew,
                R.string.chart_do_hat, R.string.chart_do_cowl, R.string.chart_do_cuff, R.string.chart_gap_hold,
                R.string.chart_gap_open, R.string.chart_plain_foot, R.string.chart_mark_heel, R.string.chart_do_pocket,
                R.string.chart_turn_short)) {
                val note = text.getString(id, 48, 24, 8, 8, 17, 9, 12)
                assertFalse(lang, note.contains('%'))
                assertTrue(lang, note.length in 10..1700)
            }
            val neck = text.getString(R.string.chart_neck_turns, 7, 31, "25 · 33 · 42", 6)
            val lift = text.getString(R.string.chart_lift_turns, 69, 28, "28 · 50 · 72", 6)
            val work = text.getString(R.string.chart_work_turns)
            assertTrue(lang, neck.length + lift.length + work.length < 1500 && "25 · 33 · 42" in neck && "31" in neck)
            assertTrue(lang, "28 · 50 · 72" in lift && "69" in lift && work.isNotBlank())
            assertTrue(lang, "43.2" in text.getString(R.string.chart_seam_lengths, "43.2", "43.0"))
            val seam = text.getString(R.string.chart_join_cap, 56, 16, "X", 9, 2, 6)
            assertTrue(lang, "X" in seam && "56" in seam && "16" in seam && "9" in seam)
            assertTrue(lang, "34.9" in text.getString(R.string.chart_compare_edges, "32.2", "32.4", "34.8", "34.9"))
            val joins = listOf(
                R.string.chart_hold_sides to arrayOf(100, 2, 6),
                R.string.chart_do_shoulder to arrayOf(38, 20),
                R.string.chart_work_middle to arrayOf(92),
                R.string.chart_start_panel to arrayOf(100, 114),
                R.string.chart_hold_mid to arrayOf(18),
                R.string.chart_hold_edge to arrayOf(12),
                R.string.chart_divide_neck to arrayOf(43, 39),
                R.string.chart_do_lower to arrayOf(100, 4),
                R.string.chart_do_upper to arrayOf(92, 76, 13, 50),
                R.string.chart_do_cap to arrayOf(56, 16, 8),
                R.string.chart_do_body to arrayOf(200, 8, 92),
                R.string.chart_do_sleeve to arrayOf(36, 64, 8),
                R.string.chart_do_yoke to arrayOf(56, 92, 296, 100),
                R.string.chart_do_leg to arrayOf(48),
                R.string.chart_do_heel to arrayOf(24, 15, 7, 7, 8, 12, 56),
                R.string.chart_do_foot to arrayOf(56, 48, 40),
                R.string.chart_do_wedge to arrayOf(40, 13, 52),
                R.string.chart_do_hand to arrayOf(13, 40, 39),
                R.string.chart_do_thumb to arrayOf(13, 14),
            )
            for ((key, numbers) in joins) {
                val note = text.getString(key, *numbers)
                assertFalse(lang, note.contains('%'))
                assertTrue(lang, numbers.all { note.contains(it.toString()) })
                assertTrue(lang, note.length < 1900)
            }
            for (night in listOf(false, true)) {
                rule.runOnIdle {
                    tag = lang
                    dark = night
                    editor.mode(Mode.Draw)
                }
                val labels = listOf(R.string.chart_draw_hint, R.string.chart_repeat, R.string.chart_knit,
                    R.string.chart_erase, R.string.chart_fill, R.string.chart_pick).map { text.getString(it) }
                for (label in labels + session.writer.record.name) {
                    val node = rule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    val results = mutableListOf<TextLayoutResult>()
                    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
                    assertTrue("$lang / $label", results.isNotEmpty())
                    for (layout in results) {
                        val lines = 0 until layout.lineCount
                        if (layout.hasVisualOverflow || lines.any { layout.isLineEllipsized(it) ||
                                layout.getLineRight(it) > node.size.width + 1 || layout.getLineLeft(it) < -1f }) {
                            overflow += "$lang / $label / dark=$night / ${node.size} / ${layout.multiParagraph.width} × ${layout.multiParagraph.height}"
                        }
                    }
                }
                rule.onNodeWithContentDescription(text.getString(R.string.chart_add)).assertIsDisplayed()
                rule.onNodeWithText(text.getString(R.string.chart_repeat)).performClick()
                rule.onNodeWithText(text.getString(R.string.chart_across)).assertIsDisplayed()
                rule.onNodeWithText(text.getString(R.string.chart_knit)).performClick()
                rule.onNodeWithText(text.getString(R.string.chart_fabric_hint)).assertIsDisplayed()
                rule.onNodeWithContentDescription(text.getString(R.string.chart_fabric_hint))
                    .performTouchInput { click(center) }
                rule.runOnIdle { assertEquals(sockBand(), editor.editor.value.design) }
            }
        }
        assertTrue(overflow.joinToString("\n"), overflow.isEmpty())
    }

    @Test fun phoneLandscapeAndTabletKeepCanvasAndToolsReachable() = withSock { scenario, model ->
        val session = checkNotNull(model.session)
        var viewport by mutableStateOf(DpSize(780.dp, 380.dp))
        scenario.onActivity { activity ->
            activity.setContent {
                KnitToolsTheme(isDarkTheme = false) {
                    DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(viewport)) {
                        Column(Modifier.fillMaxSize().padding(horizontal = ComponentDimens.ContentPadding)) {
                            Designer(model, session)
                        }
                    }
                }
            }
        }
        for (size in listOf(viewport, DpSize(900.dp, 600.dp), DpSize(768.dp, 1024.dp))) {
            rule.runOnIdle { viewport = size }
            val canvas = rule.onNode(hasContentDescription(app.getString(R.string.chart_draw_hint), substring = true))
            canvas.assertIsDisplayed().assertWidthIsAtLeast(160.dp).assertHeightIsAtLeast(120.dp)
            rule.onNodeWithText(app.getString(R.string.chart_fill)).performScrollTo().assertIsDisplayed().performClick()
            rule.onNodeWithText(app.getString(R.string.chart_fill_hint)).assertIsDisplayed()
            rule.runOnIdle { session.model.tool(com.finnvek.knittools.ui.screens.chart.Tool.Pencil) }
        }
    }

    @Test fun overviewPreservesAllStitchColoursAtMaximumRepeatCount() = withSock { _, model ->
        val editor = checkNotNull(model.session).model
        rule.runOnIdle {
            editor.repeats(8, 8)
            editor.mode(Mode.Repeat)
        }
        val label = app.getString(R.string.chart_dimensions, 128, 128)
        val bitmap = rule.onNodeWithContentDescription(label).captureToImage().asAndroidBitmap()
        val step = minOf(bitmap.width, bitmap.height) / 128f
        val design = sockBand()
        try {
            for (row in 0 until 128) for (col in 0 until 128) {
                val x = (bitmap.width / 2f + (col - 63.5f) * step).toInt()
                val y = (bitmap.height / 2f + (row - 63.5f) * step).toInt()
                val symbol = design.cells[design.motif.tileIndex(col, row)]
                assertEquals("($col, $row)", design.palette[design.ids.indexOf(symbol)], bitmap.getPixel(x, y))
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test fun stylusModeIgnoresFingerAndLoupeDoesNotChangeUndo() = withSock { _, model ->
        val editor = checkNotNull(model.session).model
        fun settings() {
            rule.onNodeWithContentDescription(app.getString(R.string.more_options)).performClick()
            rule.onNodeWithText(app.getString(R.string.chart_drawing)).performClick()
        }
        fun toggle(id: Int) = rule.onNode(hasText(app.getString(id)) and hasClickAction()).performScrollTo().performClick()
        settings()
        toggle(R.string.chart_loupe)
        toggle(R.string.chart_stylus)
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.onNode(hasContentDescription(app.getString(R.string.chart_stylus), substring = true))
            .performTouchInput { swipe(centerLeft + Offset(55f, 0f), centerRight - Offset(55f, 0f), 150) }
        rule.runOnIdle {
            assertEquals(sockBand(), editor.editor.value.design)
            assertFalse(editor.editor.value.undo)
            assertTrue(editor.editor.value.loupe)
        }
        settings()
        toggle(R.string.chart_stylus)
        rule.onNodeWithText(app.getString(R.string.chart_apply)).performClick()
        rule.onNode(hasContentDescription(app.getString(R.string.chart_draw_hint), substring = true))
            .performTouchInput { swipe(centerLeft + Offset(55f, 0f), centerRight - Offset(55f, 0f), 150) }
        rule.runOnIdle { assertNotEquals(sockBand(), editor.editor.value.design) }
        rule.onNodeWithContentDescription(app.getString(R.string.pattern_annotation_undo)).performClick()
        rule.runOnIdle { assertEquals(sockBand(), editor.editor.value.design) }
    }

    @Test fun drawingPinchRecreationAndReopen() = withSock { scenario, model ->
        val session = checkNotNull(model.session)
        val editor = session.model
        val canvas = rule.onNode(hasContentDescription(app.getString(R.string.chart_draw_hint), substring = true))
        canvas.performTouchInput {
            down(0, center - Offset(30f, 0f))
            down(1, center + Offset(30f, 0f))
            moveTo(0, center - Offset(95f, 0f))
            moveTo(1, center + Offset(95f, 0f))
            up(0)
            up(1)
        }
        rule.runOnIdle {
            assertEquals(sockBand(), editor.editor.value.design)
            assertTrue(editor.editor.value.viewport.zoom > 1f)
            assertFalse(editor.editor.value.undo)
            editor.fit()
        }
        canvas.performTouchInput { swipe(centerLeft + Offset(32f, 0f), centerRight - Offset(32f, 0f), 150) }
        rule.waitUntil(15000) { session.writer.status.value == SaveStatus.Saved && session.writer.record.revision > 1 }
        val drawn = editor.editor.value.design
        assertNotEquals(sockBand(), drawn)
        scenario.recreate()
        rule.waitForIdle()
        rule.onNodeWithText("Band").assertIsDisplayed()
        assertEquals(drawn, model.session?.model?.editor?.value?.design)
        val id = session.writer.record.id
        rule.runOnIdle { model.close() }
        rule.waitUntil(15000) { model.session == null && !model.busy }
        rule.runOnIdle { model.open(id) }
        rule.waitUntil(15000) { model.session != null && !model.busy }
        assertEquals(drawn, model.session?.model?.editor?.value?.design)
    }
}
