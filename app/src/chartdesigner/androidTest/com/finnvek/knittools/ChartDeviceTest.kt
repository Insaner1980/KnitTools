package com.finnvek.knittools

import androidx.room.Room
import com.finnvek.knittools.data.backup.BackupArchive
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.data.storage.ChartExport
import com.finnvek.knittools.data.storage.PatternBook
import com.finnvek.knittools.data.storage.renderBook
import com.finnvek.knittools.domain.calculator.pattern
import com.finnvek.knittools.domain.calculator.GarmentView
import com.finnvek.knittools.domain.calculator.ChartPixels
import com.finnvek.knittools.domain.calculator.Crop
import com.finnvek.knittools.domain.calculator.acceptMark
import com.finnvek.knittools.domain.calculator.fabric
import com.finnvek.knittools.domain.calculator.structures
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.domain.calculator.sockBand
import java.io.IOException
import kotlinx.coroutines.CancellationException
import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.local.PatternTemplate
import com.finnvek.knittools.domain.calculator.PatternMeasurements
import com.finnvek.knittools.domain.calculator.Construction
import com.finnvek.knittools.domain.calculator.Tailoring
import com.finnvek.knittools.domain.calculator.HeelStyle
import com.finnvek.knittools.domain.calculator.ThumbStyle
import com.finnvek.knittools.data.local.ChartDetails
import com.finnvek.knittools.data.local.ChartSchema
import com.finnvek.knittools.data.local.ChartStore
import com.finnvek.knittools.domain.calculator.InkLayer
import com.finnvek.knittools.domain.calculator.stack
import com.finnvek.knittools.domain.calculator.Operation
import com.finnvek.knittools.domain.calculator.putStitch
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.finnvek.knittools.data.local.LabChartDatabase
import com.finnvek.knittools.data.local.StoredChart
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.data.local.YarnCardEntity
import com.finnvek.knittools.data.storage.renderChart
import com.finnvek.knittools.domain.calculator.ChartFormat
import com.finnvek.knittools.domain.calculator.ChartPrint
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.model.MainCounterChange
import com.finnvek.knittools.domain.model.OnboardingDraft
import com.finnvek.knittools.repository.ChartLibrary
import com.finnvek.knittools.ui.screens.chart.thumbnail
import com.finnvek.knittools.widget.WidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.finnvek.knittools.data.storage.ChartMedia
import com.finnvek.knittools.data.storage.renderMedia
import android.media.MediaMetadataRetriever
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChartDeviceTest {
    private val app = ApplicationProvider.getApplicationContext<App>().also {
        check(it.packageName == "com.finnvek.knittools.chartcheck")
    }
    private val design = Design(
        listOf("AAABBAABBAAA", "AABBAAAABBAA", "ABBAABBAABBA", "BBAABBBBAABB",
            "ABBAABBAABBA", "AABBAAAABBAA", "AAABBAABBAAA", "BAAABBBBAAAA").joinToString(""),
        listOf(0xFFFFF3DD.toInt(), 0xFF883515.toInt()), Motif(12, 8), labels = listOf("Cream", "Copper"),
    )

    @Test fun wholePatternExportIncludesColoursAndEveryPartInOrder() = runBlocking {
        val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(),
            EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository(), app.ioDispatcher)
        val file = File.createTempFile("pattern", ".txt", app.cacheDir)
        try {
            library.exportPattern(Uri.fromFile(file), listOf(NamedChart("Kantapää", design) to "first note",
                NamedChart("Jalka", design) to "second note"))
            val content = file.readText()
            assertTrue("#fff3dd" in content && "#883515" in content)
            assertTrue("Kantapää\nfirst note" in content)
            assertTrue("Jalka\nsecond note" in content)
            assertTrue(content.indexOf("first note") < content.indexOf("second note"))
            assertEquals(16, content.lines().count { "←" in it })
        } finally {
            file.delete()
        }
    }

    private fun sampleProfile(): PatternTemplate {
        val fit = Tailoring(waist = true)
        val kind = Construction.Raglan
        val sizes = fit.dimensions(kind).associateWith { it.exampleCm.toString() }
        return PatternTemplate(design.copy(gauge = com.finnvek.knittools.domain.calculator.ChartGauge(.2, .3)),
            PatternMeasurements(kind, fit, HeelStyle.Square, ThumbStyle.Side, 1, sizes, emptyMap(), "6"))
    }

    @Test fun fittingAndPhotoSymbolsSurviveRenderingAndLocalization() {
        val template = sampleProfile()
        val fit = template.measurements
        val counts = fit.counts(template.source.gauge).single()
        val parts = template.source.pattern(fit.kind, counts, tailoring = fit.fit)
        val view = GarmentView(fit.kind, parts, counts, fit.fit.higher, 1100.0)
        val first = view.render(0)
        val side = view.render(90)
        assertTrue(first.pixels.any { it != 0 })
        assertFalse(first.pixels.contentEquals(side.pixels))
        val data = IntArray(96*96) {
            val x = it%96-30
            val y = it/96-18
            if (x*x + y*y <= 8) -16777216 else -1
        }
        val swatch = ChartPixels(96,96,data).fabric(Motif(8,8), Crop(), 4)
        val mark = swatch.structures().single()
        val accepted = requireNotNull(swatch.design.acceptMark(mark, false))
        assertEquals("O"+Operation.Left.glyph, accepted.stitches.substring(50,52))
        assertEquals(accepted, ChartCodec.decode(ChartCodec.encode(accepted)))
        val languages = AppLanguage.entries.mapNotNull { it.languageTag }
        assertEquals(12, languages.size)
        for (tag in languages) {
            val local = app.localizedTestContext(tag)
            assertTrue(local.getString(R.string.chart_stretch, 17).contains("17"))
            assertTrue(local.getString(R.string.chart_mark_position, 1, 2, 7, 3).contains("7"))
            assertTrue(local.getString(R.string.chart_manual_position, 7, 3).contains("3"))
            assertTrue(local.getString(R.string.chart_place_mark).isNotBlank())
            assertTrue(local.getString(R.string.chart_fit_result, "85", "11").contains("85"))
            assertTrue(local.resources.getStringArray(R.array.chart_operations)[Operation.CableFront.ordinal].isNotBlank())
        }
    }

    @Test fun incompleteGarmentIsRolledBackWithItsNotes() = runBlocking {
        val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(),
            EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository(), app.ioDispatcher)
        val before = library.list()
        val details = library.details()
        val profiles = library.profiles()
        val result = runCatching {
            library.createPattern("test", listOf(NamedChart("Body", design) to "first",
                NamedChart("Sleeve", design) to "x".repeat(2001)), sampleProfile())
        }
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        assertEquals(before, library.list())
        assertEquals(details, library.details())
        assertEquals(profiles, library.profiles())
    }

    // External persistence check: stop only chartcheck after the marker, then run with checkpoint=read.
    @Test fun committedRevisionAndPreviousVersion() = runBlocking {
        val step = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("checkpoint")
        val marker = File(app.cacheDir, "committed-chart-id")
        val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(),
            EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository(), app.ioDispatcher)
        val cable = checkNotNull(design.putStitch(0, Operation.CableFront))
        val id = if (step == "read") marker.readText().trim().toLong() else {
            val first = library.create(NamedChart("Restart check", design))
            library.update(first, cable)
            if (step == "prepare") {
                marker.writeText(first.id.toString())
                kotlinx.coroutines.delay(90000)
                error("No external stop received")
            }
            first.id
        }
        try {
            val restored = checkNotNull(library.read(id))
            assertEquals("Restart check", restored.summary.name)
            assertEquals(cable, restored.design)
            assertEquals(design, library.version(id, library.history(id).single().id))
            library.delete(restored.summary)
        } finally {
            if (step == "read") marker.delete()
        }
        assertNull(library.read(id))
    }

    private suspend fun verifySelectedSize(
        library: ChartLibrary,
        live: com.finnvek.knittools.domain.model.CounterProject,
        counter: com.finnvek.knittools.repository.CounterRepository,
    ) {
        val project = live.id
        // Row 37 starts two repeats of eight, including the last row at 52.
        val destination = com.finnvek.knittools.repository.PatternProject(live, 53, 1..2, false)
        val items = listOf("small", "large A", "large B").map { NamedChart(it, design) to it }
        val added = library.createPattern("two sizes", items, destination = destination)
        val pending = library.sections(project).takeLast(2)
        assertEquals(listOf(53, 61), pending.map { it.section?.first })
        assertEquals(listOf("large A", "large B"), pending.map { it.summary.name })
        assertEquals(live.count, counter.getProject(project)?.count)
        val priorCharts = library.list()
        assertTrue(runCatching { library.createPattern("stale", items, sampleProfile(), destination) }.isFailure)
        assertEquals(priorCharts, library.list())
        assertTrue(library.profiles().isEmpty())
        pending.forEach { library.detach(it.summary, false) }
        added.forEach { library.delete(it) }
        val specimen = library.createPattern("Test fit", listOf(NamedChart("Part", design) to "body"), sampleProfile()).single()
        library.delete(specimen)
        assertEquals(sampleProfile(), library.template(library.profiles().single().id))
    }

    private suspend fun verifyOlderBackups(archive: File, library: ChartLibrary) {
        val backup = app.backupRepository.get()
        val dao = app.database.get().counterProjectDao()
        val staging = File(app.cacheDir, "older-${UUID.randomUUID()}").apply { check(mkdir()) }
        try {
            val latest = BackupArchive.extract(archive, staging)
            val v4 = File(staging, "v4.knittools-backup")
            val prior = latest.entries.filterNot { it.path == "tables/colourwork_profiles.jsonl" }
            assertTrue(runCatching { BackupArchive.validateManifest(latest.copy(entries = prior)) }.isFailure)
            BackupArchive.write(staging, v4, latest.copy(dataVersion = 4, entries = prior))
            val v4Choice = UUID.randomUUID()
            backup.prepare(Uri.fromFile(v4), v4Choice)
            backup.restore(v4Choice)
            assertTrue(library.profiles().isEmpty())
            assertEquals(4, library.list().size)
            assertTrue(library.details().isNotEmpty())
            val v3 = File(staging, "v3.knittools-backup")
            val originalTables = prior.filterNot { it.path.startsWith("tables/colourwork_revision") ||
                it.path == "tables/colourwork_details.jsonl" }
            BackupArchive.write(staging, v3, latest.copy(dataVersion = 3, entries = originalTables))
            val v3Choice = UUID.randomUUID()
            backup.prepare(Uri.fromFile(v3), v3Choice)
            backup.restore(v3Choice)
            assertTrue(library.details().isEmpty())
            assertEquals(4, library.list().size)
            val entries = latest.entries.filterNot { it.path.startsWith("tables/colourwork_") }
            assertTrue(runCatching { BackupArchive.validateManifest(latest.copy(entries = entries)) }.isFailure)
            val older = File(staging, "old.knittools-backup")
            BackupArchive.write(staging, older, latest.copy(dataVersion = 2, entries = entries))
            val oldSelection = UUID.randomUUID()
            backup.prepare(Uri.fromFile(older), oldSelection)
            backup.restore(oldSelection)
            assertTrue(library.list().isEmpty())
            assertEquals(2, dao.getAllProjectsOnce().size)
        } finally {
            staging.deleteRecursively()
        }
    }

    @Test fun projectsAndBackup() = runBlocking {
        val db = app.database.get()
        val dao = db.counterProjectDao()
        val counter = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val library = ChartLibrary(app, db, app.transactionRunner.get(), counter, app.ioDispatcher)
        val project = dao.insert(CounterProjectEntity(name = "Sukat", count = 27))
        val other = dao.insert(CounterProjectEntity(name = "Lapset", count = 20))
        val card = db.yarnCardDao().upsert(YarnCardEntity(brand = "Copper", quantityInStash = 4))
        val old = Room.databaseBuilder(app, LabChartDatabase::class.java, "chart-lab.db").build()
        try {
            old.charts().create(StoredChart(0, "Legacy", 4, 11, 12, ChartCodec.encode(design)))
        } finally { old.close() }
        val backup = app.backupRepository.get()
        val scratch = File(app.cacheDir, "legacy-${UUID.randomUUID()}").apply { check(mkdir()) }
        try {
            val first = File(scratch, "first.knittools-backup")
            backup.export(Uri.fromFile(first))
            val manifest = BackupArchive.extract(first, scratch)
            assertEquals(5, manifest.dataVersion)
            assertTrue(File(scratch, "tables/colourwork_designs.jsonl").readText().contains("Legacy"))
        } finally {
            scratch.deleteRecursively()
        }
        val legacy = library.list().single()
        assertEquals(design, library.read(legacy.id)?.design)
        assertEquals(12L, legacy.updated)
        library.delete(legacy)
        assertTrue(library.list().isEmpty())
        val original = library.create(NamedChart("Revontulet", design.copy(yarns = mapOf('B' to card))))
        val live = checkNotNull(counter.getProject(project))
        val section = ChartSection(21, 2, design.mapping(live))
        val copy = library.attach(original, live, section, 62, null, false)
        library.attach(original, checkNotNull(counter.getProject(other)), section, 60, null, false)
        assertEquals(live, counter.getProject(project))
        assertTrue(counter.applyWidgetCountChange(project, true))
        assertEquals(1, section.position(checkNotNull(counter.getProject(project)).count, design)?.row)
        assertTrue(counter.applyMainCounterChange(project, MainCounterChange.Undo))
        assertEquals(27, counter.getProject(project)?.count)
        val changed = copy.design.copy(cells = "B".repeat(96))
        assertTrue(counter.applyMainCounterChange(project, MainCounterChange.Decrement))
        assertEquals(26, counter.getProject(project)?.count)
        assertTrue(counter.applyMainCounterChange(project, MainCounterChange.Reset))
        assertNull(section.position(checkNotNull(counter.getProject(project)).count, design))
        assertTrue(counter.applyMainCounterChange(project, MainCounterChange.Undo))
        assertTrue(counter.applyMainCounterChange(project, MainCounterChange.Undo))
        assertEquals(27, counter.getProject(project)?.count)
        counter.completeProjectWithSessionChoice(project, null)
        val complete = checkNotNull(counter.getProject(project))
        assertTrue(complete.isCompleted)
        assertFalse(counter.applyWidgetCountChange(project, true))
        assertTrue(runCatching { library.update(copy.summary, changed) }.isFailure)
        assertTrue(runCatching { library.detach(copy.summary, false) }.isFailure)
        assertEquals(copy, library.working(project))
        counter.reactivateProject(project, complete.completedAt)
        assertFalse(checkNotNull(counter.getProject(project)).isCompleted)
        assertEquals(copy, library.working(project))
        library.update(copy.summary, changed)
        val history = library.history(copy.summary.id).single()
        assertEquals(copy.design, library.version(copy.summary.id, history.id))
        val info = ChartDetails(true, "Nordic", "Two socks")
        library.describe(original, ChartDetails(), info)
        assertTrue(runCatching { library.describe(original, ChartDetails(), info) }.isFailure)
        val following = library.attach(original, live, section.copy(first = 37), 60, null, false)
        assertEquals(info.copy(favourite = false), library.details()[following.summary.id])
        assertEquals(2, library.sections(project).size)
        assertTrue(runCatching { library.attach(original, live, section.copy(first = 36), 60, null, false) }.isFailure)
        val parallel = library.attach(original, live, section, 60, null, false, allowParallel = true)
        assertEquals(3, library.sections(project).size)
        library.detach(parallel.summary, false)
        assertEquals(following, library.sections(project).last())
        assertTrue(runCatching { library.update(copy.summary, design) }.isFailure)
        assertEquals(design.cells, library.read(original.id)?.design?.cells)
        assertEquals(4, db.yarnCardDao().getCard(card)?.quantityInStash)
        assertNull(db.yarnCardDao().getCard(card)?.linkedProjectId)
        verifySelectedSize(library, live, counter)
        val archive = File(app.cacheDir, "chart-test.knittools-backup")
        try {
            backup.export(Uri.fromFile(archive))
            verifyOlderBackups(archive, library)
            val selection = UUID.randomUUID()
            val preview = backup.prepare(Uri.fromFile(archive), selection)
            assertTrue(preview.projects >= 2)
            backup.restore(selection)
            val profile = library.profiles().single()
            assertEquals("Test fit", profile.name)
            assertEquals(sampleProfile(), library.template(profile.id))
            library.deleteProfile(profile)
            assertTrue(library.profiles().isEmpty())
            val restored = dao.getAllProjectsOnce().single { it.name == "Sukat" }
            assertNotEquals(project, restored.id)
            val recovered = checkNotNull(library.working(restored.id))
            assertEquals(changed.cells, recovered.design.cells)
            assertEquals(listOf(21, 37), library.sections(restored.id).map { it.section?.first })
            assertEquals(info, library.details().getValue(library.list().single { it.projectId == null }.id))
            val restoredPart = library.sections(restored.id).last()
            assertEquals(info.copy(favourite = false), library.details()[restoredPart.summary.id])
            val version = library.history(recovered.summary.id).single()
            val previous = checkNotNull(library.version(recovered.summary.id, version.id))
            assertEquals(design.cells, previous.cells)
            assertEquals(recovered.design.yarns, previous.yarns)
            assertNotEquals(history.id, version.id)
            assertEquals(section, recovered.section)
            val newCard = recovered.design.yarns.getValue('B')
            assertNotEquals(card, newCard)
            assertEquals("Copper", db.yarnCardDao().getCard(newCard)?.brand)
            db.yarnCardDao().delete(newCard)
            assertTrue(checkNotNull(library.version(recovered.summary.id, version.id)).yarns.isEmpty())
            val without = checkNotNull(library.working(restored.id))
            assertTrue(without.design.yarns.isEmpty())
            assertEquals(changed.palette, without.design.palette)
            assertEquals(changed.labels, without.design.labels)
            val source = library.list().single { it.projectId == null }
            val fresh = checkNotNull(counter.getProject(restored.id))
            val portable = File(app.cacheDir, "portable.ktcharts")
            try {
                val original = checkNotNull(library.read(source.id))
                val initial = library.list()
                library.backup(Uri.fromFile(portable), source)
                library.restore(Uri.fromFile(portable))
                val transferred = library.list().single { it !in initial }
                assertNull(transferred.projectId)
                assertEquals(original.design.copy(yarns = emptyMap()), checkNotNull(library.read(transferred.id)).design)
                library.delete(transferred)
                assertEquals(initial, library.list())
                library.backup(Uri.fromFile(portable))
                val before = library.list()
                val bytes = portable.readBytes()
                portable.writeBytes(bytes.copyOf(bytes.size - 1))
                assertTrue(runCatching { library.restore(Uri.fromFile(portable)) }.isFailure)
                assertEquals(before, library.list())
                portable.writeBytes(bytes)
                library.restore(Uri.fromFile(portable))
                val added = library.list().filterNot { it in before }
                assertEquals(before.size, added.size)
                for (chart in added) {
                    assertNull(chart.projectId)
                    assertTrue(checkNotNull(library.read(chart.id)).design.yarns.isEmpty())
                    library.delete(chart)
                }
                assertEquals(before, library.list())
            } finally { portable.delete() }
            library.attach(source, fresh, section, 62, without.summary, true)
            assertEquals(design.cells, library.working(restored.id)?.design?.cells)
            assertEquals(2, library.list().count { it.projectId == null })
            val second = dao.getAllProjectsOnce().single { it.name == "Lapset" }
            dao.delete(second.id)
            assertNull(library.working(second.id))
            assertEquals(4, library.list().size)
            assertTrue(app.onboardingStateRepository.get().saveDraft(OnboardingDraft(UUID.randomUUID().toString(), completed = true)))
        } finally {
            archive.delete()
        }
        Unit
    }

    @Test fun migrateUniqueProjectAndPreserveLinksAndSequence() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(app)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE counter_projects(id INTEGER PRIMARY KEY)")
                    db.execSQL("CREATE TABLE yarn_cards(id INTEGER PRIMARY KEY)")
                    db.execSQL("INSERT INTO counter_projects VALUES(7)")
                    db.execSQL("INSERT INTO yarn_cards VALUES(8)")
                    db.execSQL("""CREATE TABLE colourwork_designs (id INTEGER PRIMARY KEY AUTOINCREMENT,
                        projectId INTEGER UNIQUE REFERENCES counter_projects(id) ON DELETE CASCADE,
                        name TEXT, revision INTEGER, createdAt INTEGER, updatedAt INTEGER, payload TEXT,
                        firstRow INTEGER, repeats INTEGER, mapping TEXT)""")
                    db.execSQL("""CREATE TABLE colourwork_yarns(id INTEGER PRIMARY KEY AUTOINCREMENT,
                        designId INTEGER REFERENCES colourwork_designs(id) ON DELETE CASCADE, slot TEXT,
                        yarnCardId INTEGER REFERENCES yarn_cards(id) ON DELETE CASCADE)""")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("unexpected")
            }).build()
        FrameworkSQLiteOpenHelperFactory().create(config).use {
            val db = it.writableDatabase
            db.setForeignKeyConstraintsEnabled(true)
            val store = ChartStore(db)
            val original = NamedChart("Existing", design.copy(yarns = mapOf('A' to 8L)))
            val range = ChartSection(1, 1, "test")
            val first = store.insert(original, 7, range)
            val deleted = store.insert(original)
            store.delete(deleted)
            ChartSchema.onOpen(db)
            ChartSchema.onOpen(db)
            assertEquals(original.design, store.read(first.id)?.design)
            val next = store.insert(original, 7, range.copy(first = 9))
            assertTrue(next.id > deleted.id)
            assertEquals(2, store.list().size)
            var row = first
            repeat(25) { index -> row = store.update(row, design.copy(available = index + 1)) }
            assertEquals((25L downTo 6L).toList(), store.history(first.id).map { it.number })
            db.execSQL("DELETE FROM counter_projects WHERE id=7")
            assertTrue(store.list().isEmpty())
            assertTrue(store.history(first.id).isEmpty())
            assertFalse(db.query("PRAGMA foreign_key_check").use { cursor -> cursor.moveToFirst() })
        }
    }

    @Test fun advancedDesignAndItsHistorySurvivePortableAndLocalStorage() = runBlocking {
        val repo = EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).counterRepository()
        val library = ChartLibrary(app, app.database.get(), app.transactionRunner.get(), repo, app.ioDispatcher)
        val layers = listOf(InkLayer("Original", design.cells, locked = true), InkLayer("Test", "A".repeat(96)))
        val initial = design.stack(layers, 1).copy(catches = mapOf(0 to 'B'))
        val symbols = checkNotNull(initial.putStitch(0, Operation.CableFront))
        val first = library.create(NamedChart("Layers", initial))
        val file = File.createTempFile("layers", ".ktcharts", app.cacheDir)
        try {
            val updated = library.update(first, symbols)
            val revision = library.history(first.id).single()
            assertEquals(initial, library.version(first.id, revision.id))
            assertEquals(symbols, library.read(first.id)?.design)
            val before = library.list()
            library.backup(Uri.fromFile(file), updated)
            library.restore(Uri.fromFile(file))
            val copy = library.list().single { it !in before }
            assertEquals(symbols, library.read(copy.id)?.design)
            library.delete(copy)
        } finally {
            library.read(first.id)?.let { library.delete(it.summary) }
            file.delete()
        }
        assertTrue(library.history(first.id).isEmpty())
    }

    @Test fun failedAndCancelledExportsRemoveTemporaryFiles() = runBlocking {
        val original = sockBand()
        val uri = Uri.parse("content://com.finnvek.knittools.chartcheck.missing/chart")
        for (format in ChartFormat.entries) {
            for (failure in listOf(IOException("write"), CancellationException("cancel"))) {
                var temporary: File? = null
                val sink = object : BackupProviderIo {
                    override suspend fun read(source: Uri, target: File, maxBytes: Long, check: () -> Unit) =
                        error("Unexpected read")

                    override suspend fun write(source: File, destination: Uri, maxBytes: Long, check: () -> Unit) {
                        temporary = source
                        assertTrue(source.length() in 1L..maxBytes)
                        check()
                        throw failure
                    }
                }
                val result = runCatching {
                    ChartExport(app, sink, app.ioDispatcher).save(ChartPrint(format, 3, 2).layout(original), uri)
                }
                assertEquals(failure.javaClass, result.exceptionOrNull()?.javaClass)
                assertFalse(checkNotNull(temporary).exists())
                assertEquals(sockBand(), original)
            }
        }
    }

    @Test fun photoSourcePreservesCellCentresOrientationAndRejectsCorruptData() {
        val root = File(app.filesDir, "progress_photos").also { it.mkdirs() }
        val photo = File.createTempFile("grid-", ".png", root)
        val bitmap = createBitmap(120, 80)
        try {
            for (y in 0 until 80) for (x in 0 until 120) {
                val index = design.motif.tileIndex(x / 10, y / 10)
                val color = design.palette[design.ids.indexOf(design.cells[index])]
                bitmap.setPixel(x, y, if (x % 10 == 0 || y % 10 == 0) -16777216 else color)
            }
            photo.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val uri = com.finnvek.knittools.data.storage.AppFileStorage.fileProviderUri(app, photo)
            val image = com.finnvek.knittools.data.storage.decodeChartPhoto(app, uri)
            val copy = image.convert(design.motif, com.finnvek.knittools.domain.calculator.Crop(), 2, true)
            for (i in design.cells.indices) {
                assertEquals(design.palette[design.ids.indexOf(design.cells[i])], copy.palette[copy.ids.indexOf(copy.cells[i])])
            }
            bitmap.eraseColor(0)
            bitmap.setPixel(1, 0, 0x80000000.toInt())
            photo.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val alpha = com.finnvek.knittools.data.storage.decodeChartPhoto(app, uri)
            assertEquals(-1, alpha.pixels[0])
            assertEquals(0xff7f7f7f.toInt(), alpha.pixels[1])
            photo.writeText("invalid")
            assertTrue(runCatching { com.finnvek.knittools.data.storage.decodeChartPhoto(app, uri) }.isFailure)
        } finally {
            bitmap.recycle()
            photo.delete()
        }
    }

    @Test fun lettersAndDigitsPreserveDiacritics() {
        fun spaced(n: Int) = com.finnvek.knittools.data.storage.lettering("INK", 20, -1, -16777216, n)
        assertTrue(checkNotNull(spaced(4)).motif.width > checkNotNull(spaced(0)).motif.width)
        assertNull(spaced(13))
        fun render(name: String) = com.finnvek.knittools.data.storage.lettering(name, 20, -1, -16777216)
        for ((name, plain) in listOf("Åsa Äiti Öö" to "Asa Aiti Oo", "Æ Ø Ü Ñ Ç" to "A O U N C",
                "Été 2026" to "Ete 2026")) {
            val letters = checkNotNull(render(name))
            assertEquals(setOf('A', 'B'), letters.cells.toSet())
            assertNotEquals(render(plain), letters)
        }
        assertNull(render(" "))
        assertNull(render("W".repeat(80)))
    }

    @Test fun overviewPreservesOrientationAndNonConsecutiveYarnSlots() {
        val design = design.copy(cells = design.cells.replace('B', 'P'), ids = "AP")
        val overview = design.thumbnail()
        try {
            for (i in design.cells.indices) {
                val pixel = overview.getPixel(i % 12, 7 - i / 12)
                assertEquals(design.palette[design.ids.indexOf(design.cells[i])], pixel)
            }
        } finally { overview.recycle() }
        val shaped = design.copy(stitches = "-" + "K".repeat(design.cells.length - 1)).thumbnail()
        try {
            assertEquals(0, shaped.getPixel(0, 7))
            assertEquals(design.palette[design.ids.indexOf(design.cells[1])], shaped.getPixel(1, 7))
        } finally { shaped.recycle() }
    }

    @Test fun reopenFabricPairAndVerticalMovie() {
        val file = File.createTempFile("render", ".tmp", app.cacheDir)
        try {
            for (kind in ChartMedia.entries) {
                renderMedia(design, kind, file) {}
                assertTrue(file.length() in 1..64L * 1024 * 1024)
                if (kind != ChartMedia.Movie) {
                    val image = checkNotNull(BitmapFactory.decodeFile(file.absolutePath))
                    try {
                        assertEquals(1440, image.height)
                        assertEquals(if (kind == ChartMedia.Fabric) 1440 else 2400, image.width)
                        assertTrue(image.getPixel(0,0) != image.getPixel(image.width / 4, image.height / 2))
                    } finally { image.recycle() }
                } else {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(file.path)
                        val ms = checkNotNull(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
                        assertTrue(ms in 7000..8000)
                        val first = checkNotNull(reader.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST))
                        val last = checkNotNull(reader.getFrameAtTime((ms - 150) * 1000, MediaMetadataRetriever.OPTION_CLOSEST))
                        try {
                            assertEquals(432, last.width)
                            assertEquals(768, last.height)
                            val before = android.graphics.Color.green(first.getPixel(200, 367))
                            val after = android.graphics.Color.green(last.getPixel(200, 367))
                            assertTrue("before=$before after=$after", before > 200 && after < 120)
                        } finally { first.recycle(); last.recycle() }
                    } finally { reader.release() }
                }
            }
        } finally { file.delete() }
    }

    @Test fun openEveryPageOfAFittedSweaterBook() {
        val template = sampleProfile()
        val recipe = template.measurements
        val sizes = recipe.counts(template.source.gauge).single()
        val parts = template.source.pattern(recipe.kind, sizes, tailoring = recipe.fit)
        val entries = parts.mapIndexed { i, part ->
            NamedChart("Ääkköset · $i · ${part.part}", part.design) to
                ("Neulo kaavion mukaan. Olkapään muotoilu ja pääntie.\n".repeat(if (i == 3) 34 else 1))
        }
        val measurements = sizes.entries.joinToString("\n") { "${it.key} · ${it.value}" }
        val book = PatternBook("Kaareva vyötärö", measurements, entries)
        assertTrue(book.supported)
        assertFalse(PatternBook("Too large", measurements, List(20) { entries.first() }).supported)
        val file = File.createTempFile("pattern-book", ".pdf", app.cacheDir)
        try {
            file.outputStream().use { renderBook(book, it) }
            PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { doc ->
                assertEquals(1 + entries.sumOf { ChartPrint(ChartFormat.A4).layout(it.first.design).count + 1 }, doc.pageCount)
                val image = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
                try {
                    repeat(doc.pageCount) { index ->
                        doc.openPage(index).use { page ->
                            image.eraseColor(android.graphics.Color.WHITE)
                            page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            assertTrue("empty page $index", (35..795 step 3).any { y ->
                                (40..554 step 3).any { x -> android.graphics.Color.green(image.getPixel(x, y)) < 170 }
                            })
                        }
                    }
                } finally { image.recycle() }
            }
            var checks = 0
            val stopped = runCatching {
                file.outputStream().use { stream ->
                    renderBook(book, stream) { if (++checks > 6) throw kotlinx.coroutines.CancellationException() }
                }
            }
            assertTrue(stopped.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        } finally { file.delete() }
    }

    @Test fun reopenPngAndPdf() {
        val file = File(app.cacheDir, "test-chart-output")
        try {
            for (format in ChartFormat.entries) {
                val pages = ChartPrint(format, 5, 2, appendix = format != ChartFormat.PNG, names = true).layout(design)
                file.outputStream().use { renderChart(pages, it) }
                fun verify(bitmap: Bitmap, i: Int) {
                    val tile = pages.page(i)
                    assertEquals(pages.width, bitmap.width)
                    assertEquals(pages.height, bitmap.height)
                    val left = (pages.width - tile.width * pages.step) / 2
                    for (y in 0 until tile.height) for (x in 0 until tile.width) {
                        val expected = design.cells[(tile.y + y) % 8 * 12 + (tile.x + x) % 12]
                        val pixel = bitmap.getPixel(left + x * pages.step + pages.step / 5,
                            pages.top + (tile.height - 1 - y) * pages.step + pages.step / 5)
                        assertEquals(expected, if (android.graphics.Color.green(pixel) > 130) 'A' else 'B')
                    }
                    bitmap.recycle()
                }
                if (pages.png) verify(BitmapFactory.decodeFile(file.path), 0)
                else {
                    val pdf = PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY))
                    try {
                        assertEquals(pages.count, pdf.pageCount)
                        assertTrue(pages.chartCount > 1)
                        assertTrue(pdf.pageCount > pages.chartCount)
                        repeat(pdf.pageCount) { index ->
                            val page = pdf.openPage(index)
                            try {
                                val bitmap = createBitmap(page.width, page.height)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                if (index < pages.chartCount) verify(bitmap, index)
                                else {
                                    val dots = IntArray(bitmap.width * bitmap.height)
                                    bitmap.getPixels(dots, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                                    assertTrue(dots.drop(pages.top * bitmap.width).any { android.graphics.Color.red(it) < 100 })
                                    bitmap.recycle()
                                }
                            } finally { page.close() }
                        }
                    } finally { pdf.close() }
                }
            }
        } finally { file.delete() }
    }
}
