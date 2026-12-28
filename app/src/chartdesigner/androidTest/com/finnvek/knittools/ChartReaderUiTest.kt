package com.finnvek.knittools

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.repository.ChartLibrary
import com.finnvek.knittools.ui.screens.chart.ChartLibraryModel
import com.finnvek.knittools.ui.screens.chart.Mode
import com.finnvek.knittools.ui.screens.chart.ProjectChart
import com.finnvek.knittools.ui.screens.chart.Tool
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartReaderUiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app: App = ApplicationProvider.getApplicationContext()

    @Test fun maximumChartReopensAfterEditingAndPreview() {
        check(app.packageName == "com.finnvek.knittools.chartcheck")
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(), repo, app.ioDispatcher)
        val empty = Design("A".repeat(120000), listOf(-1, -12345678), Motif(300, 400))
        val original = runBlocking { library.create(NamedChart("Large trial", empty)) }
        var expected = empty
        try {
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                lateinit var model: ChartLibraryModel
                scenario.onActivity { model = ViewModelProvider(it)[ChartLibraryModel::class.java] }
                fun waitFor(id: Int) {
                    rule.waitUntil(15000) {
                        !model.busy && rule.onAllNodes(hasText(app.getString(id))).fetchSemanticsNodes().isNotEmpty()
                    }
                    rule.waitForIdle()
                }
                waitFor(R.string.chart_library)
                repeat(10) { pass ->
                    rule.runOnIdle { model.open(original.id) }
                    waitFor(R.string.chart_saved)
                    rule.runOnIdle {
                        val editor = checkNotNull(model.session).model
                        check(editor.editor.value.design == expected)
                        if (pass == 0) {
                            editor.tool(Tool.Fill)
                            editor.tap(0)
                            check(editor.editor.value.cells.all { it == 'B' })
                            editor.undo()
                            check(editor.editor.value.design == empty)
                            editor.tool(Tool.Pencil)
                        }
                        val y = pass + .5f
                        editor.paint(Offset(.5f, y), Offset(299.5f, y))
                        editor.commit()
                        expected = empty.copy(cells = "A".repeat(120000 - (pass + 1) * 300) + "B".repeat((pass + 1) * 300))
                        check(editor.editor.value.design == expected)
                        editor.mode(Mode.Knit)
                    }
                    waitFor(R.string.chart_fabric_hint)
                    waitFor(R.string.chart_saved)
                    rule.runOnIdle { model.close() }
                    waitFor(R.string.chart_library)
                }
            }
            check(runBlocking { library.read(original.id) }?.design == expected)
        } finally {
            runBlocking { library.read(original.id)?.let { library.delete(it.summary) } }
        }
    }

    @Test fun advanceIntoSecondSectionAndUndo() {
        check(app.packageName == "com.finnvek.knittools.chartcheck")
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val db = app.database.get()
        val library = ChartLibrary(app, db, app.transactionRunner.get(), repo, app.ioDispatcher)
        val design = com.finnvek.knittools.domain.calculator.sockBand()
        val project = runBlocking {
            val id = db.counterProjectDao().insert(CounterProjectEntity(name = "Two sections", count = 15))
            checkNotNull(repo.getProject(id))
        }
        val first = runBlocking { library.create(NamedChart("Ribbing", design)) }
        val next = runBlocking { library.create(NamedChart("Leg", design)) }
        try {
            runBlocking {
                library.attach(first, project, ChartSection(1, 1, design.mapping(project)), 60, null, false)
                library.attach(next, project, ChartSection(17, 1, design.mapping(project)), 60, null, false)
            }
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                scenario.onActivity { activity ->
                    val counter = ViewModelProvider(activity)[CounterViewModel::class.java]
                    counter.selectProject(project)
                    activity.setContent { KnitToolsTheme { ProjectChart(project.id, counter) { activity.finish() } } }
                }
                fun heading(title: String) {
                    rule.waitUntil(15000) { rule.onAllNodes(hasText(title)).fetchSemanticsNodes().isNotEmpty() }
                    rule.onNodeWithText(title).assertIsDisplayed()
                }
                heading("Ribbing")
                rule.onNodeWithText(app.getString(R.string.chart_row_done)).performSemanticsAction(SemanticsActions.OnClick)
                heading("Leg")
                rule.waitUntil(15000) { rule.onAllNodes(hasContentDescription(app.getString(R.string.pattern_annotation_undo))
                    and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithContentDescription(app.getString(R.string.pattern_annotation_undo))
                    .performSemanticsAction(SemanticsActions.OnClick)
                heading("Ribbing")
            }
        } finally {
            runBlocking {
                db.counterProjectDao().delete(project.id)
                library.delete(first)
                library.delete(next)
            }
        }
    }

    @Test fun resumePartlyKnittedRepeatAndResetWithMainCounter() {
        check(app.packageName == "com.finnvek.knittools.chartcheck")
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val db = app.database.get()
        val library = ChartLibrary(app, db, app.transactionRunner.get(), repo, app.ioDispatcher)
        val design = com.finnvek.knittools.domain.calculator.sockBand()
        val project = runBlocking {
            val id = db.counterProjectDao().insert(CounterProjectEntity(name = "Partial sock", count = 0,
                stitchCount = 60, currentStitch = 5, stitchTrackingEnabled = true))
            checkNotNull(repo.getProject(id))
        }
        val original = runBlocking { library.create(NamedChart("Partial sock", design)) }
        try {
            runBlocking { library.attach(original, project, ChartSection(1, 1, design.mapping(project)), 60, null, false) }
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                scenario.onActivity { activity ->
                    val counter = ViewModelProvider(activity)[CounterViewModel::class.java]
                    counter.selectProject(project)
                    activity.setContent { KnitToolsTheme { ProjectChart(project.id, counter) { activity.finish() } } }
                }
                fun cue(repeat: Int, count: Int, colour: String) {
                    val label = app.getString(R.string.chart_cue, repeat, 15, count, colour)
                    rule.waitUntil(15000) { rule.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
                    rule.onNodeWithText(label).assertIsDisplayed()
                }
                cue(2, 1, "B")
                rule.onNodeWithText("+1").performSemanticsAction(SemanticsActions.OnClick)
                cue(2, 2, "A")
                rule.waitUntil(15000) { runBlocking { repo.getProject(project.id)?.currentStitch } == 6 }
                rule.onNodeWithText(app.getString(R.string.chart_row_done)).performSemanticsAction(SemanticsActions.OnClick)
                cue(1, 2, "B")
                val updated = runBlocking { checkNotNull(repo.getProject(project.id)) }
                assertEquals(1, updated.count)
                assertEquals(0, updated.currentStitch)
            }
        } finally {
            runBlocking {
                db.counterProjectDao().delete(project.id)
                library.delete(original)
            }
        }
    }

    @Test fun followPauseResumeAndUndo() {
        check(app.packageName == "com.finnvek.knittools.chartcheck")
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val db = app.database.get()
        val library = ChartLibrary(app, db, app.transactionRunner.get(), repo, app.ioDispatcher)
        val design = Design("ABBABA".repeat(16), listOf(-1, -12345678), Motif(12, 8))
        val project = runBlocking {
            val id = db.counterProjectDao().insert(CounterProjectEntity(name = "Reader trial", count = 27))
            checkNotNull(repo.getProject(id))
        }
        val original = runBlocking { library.create(NamedChart("Reader sample", design)) }
        try {
            runBlocking {
                library.attach(original, project, ChartSection(21, 2, design.mapping(project)), 62, null, false)
            }
            ActivityScenario.launch<ChartLabActivity>(Intent(app, ChartLabActivity::class.java)).use { scenario ->
                scenario.onActivity { activity ->
                    val counter = ViewModelProvider(activity)[CounterViewModel::class.java]
                    counter.selectProject(project)
                    activity.setContent { KnitToolsTheme { ProjectChart(project.id, counter) { activity.finish() } } }
                }
                fun visible(id: Int, vararg args: Any) {
                    val text = app.getString(id, *args)
                    rule.waitUntil(15000) { rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
                    rule.onNodeWithText(text).assertIsDisplayed()
                }
                fun click(id: Int) {
                    rule.onNodeWithText(app.getString(id)).performSemanticsAction(SemanticsActions.OnClick)
                }
                visible(R.string.chart_next_row, 28, 8, 1, 2)
                visible(R.string.chart_shortest, 6)
                visible(R.string.chart_fit_summary, 10, 2)
                rule.onNodeWithContentDescription(app.getString(R.string.chart_dimensions, 6, 8))
                    .performTouchInput {
                        // The compact repeat uses wider cells. Tap inside row 9, away from the edge of row 8.
                        val pitch = ((width - 82.dp.toPx()) / 6).coerceIn(20.dp.toPx(), 42.dp.toPx())
                        click(center - Offset(0f, pitch * .75f))
                    }
                visible(R.string.chart_manual_pass, 2, 2)
                visible(R.string.chart_reading, 1)
                click(R.string.chart_return_row)
                visible(R.string.chart_reading, 8)
                click(R.string.chart_row_done)
                visible(R.string.chart_next_row, 29, 1, 2, 2)
                click(R.string.chart_browse)
                visible(R.string.chart_return_row)
                runBlocking { check(repo.applyWidgetCountChange(project.id, true)) }
                visible(R.string.chart_next_row, 30, 2, 2, 2)
                visible(R.string.chart_reading, 1)
                click(R.string.chart_return_row)
                visible(R.string.chart_reading, 2)
                rule.onNodeWithContentDescription(app.getString(R.string.pattern_annotation_undo))
                    .performSemanticsAction(SemanticsActions.OnClick)
                visible(R.string.chart_next_row, 29, 1, 2, 2)
            }
        } finally {
            runBlocking {
                db.counterProjectDao().delete(project.id)
                library.delete(original)
            }
        }
    }
}
