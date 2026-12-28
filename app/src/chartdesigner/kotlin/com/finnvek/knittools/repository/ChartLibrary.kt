package com.finnvek.knittools.repository

import android.content.Context
import android.net.Uri
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.extract
import com.finnvek.knittools.ChartIntegration
import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.local.PatternProfile
import com.finnvek.knittools.data.local.PatternTemplate
import com.finnvek.knittools.data.local.ChartDetails
import com.finnvek.knittools.data.local.ChartStore
import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.data.local.WorkingChart
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.data.storage.IncompleteDestination
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.writtenLine
import com.finnvek.knittools.domain.calculator.ChartPixels
import com.finnvek.knittools.domain.calculator.fabric
import com.finnvek.knittools.domain.calculator.align
import com.finnvek.knittools.domain.calculator.lattice
import com.finnvek.knittools.domain.calculator.Crop
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.data.storage.decodeChartPhoto
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.model.CounterProject
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal data class PatternProject(
    val project: CounterProject, val first: Long, val indices: IntRange, val manual: Boolean,
)

internal fun List<WorkingChart>.nextPatternRow(project: CounterProject): Long =
    maxOf(project.count.toLong(), maxOfOrNull { chart ->
        val section = checkNotNull(chart.section)
        if (section.manualOnly) 0L else section.last(chart.design.motif.height)
    } ?: 0L) + 1

@Singleton
internal class ChartLibrary @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: KnitToolsDatabase,
    private val transaction: DatabaseTransactionRunner,
    private val projects: CounterRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val resolver = context.contentResolver

    private suspend fun <T> access(block: suspend ChartStore.() -> T) = withContext(io) {
        transaction.run {
            val sql = database.openHelper.writableDatabase
            ChartIntegration.importLegacy(context, sql)
            ChartStore(sql).block()
        }
    }

    suspend fun photo(uri: Uri) = withContext(io) { decodeChartPhoto(context, uri) }

    suspend fun lattice(image: ChartPixels, crop: Crop) = withContext(io) {
        val caller = currentCoroutineContext()
        image.lattice(crop) { caller.ensureActive() }
    }

    suspend fun align(image: ChartPixels, size: Motif, crop: Crop) = withContext(io) {
        val caller = currentCoroutineContext()
        image.align(size, crop) { caller.ensureActive() }
    }

    suspend fun fabric(image: ChartPixels, size: Motif, crop: Crop, colours: Int) = withContext(io) {
        val caller = currentCoroutineContext()
        image.fabric(size, crop, colours) { caller.ensureActive() }
    }

    suspend fun convert(image: ChartPixels, size: Motif, crop: Crop, colours: Int, grid: Boolean) = withContext(io) {
        val caller = currentCoroutineContext()
        image.convert(size, crop, colours, grid) { caller.ensureActive() }
    }

    suspend fun list() = access { list() }
    suspend fun read(id: Long) = access { read(id) }
    suspend fun create(item: NamedChart) = access { insert(item) }

    suspend fun profiles() = access { profiles() }
    suspend fun template(id: Long) = access { readProfile(id) }
    suspend fun deleteProfile(profile: PatternProfile) = access { removeProfile(profile) }

    suspend fun createPattern(
        collection: String, parts: List<Pair<NamedChart, String>>, template: PatternTemplate? = null,
        destination: PatternProject? = null,
    ) = access {
        require(collection.isNotBlank() && parts.isNotEmpty())
        val project = destination?.let { plan ->
            check(!plan.indices.isEmpty() && plan.indices.first >= 0 && plan.indices.last < parts.size)
            val live = editable(plan.project.id)
            check(live.count == plan.project.count && live.mainCounterLabelType == plan.project.mainCounterLabelType &&
                live.mainCounterCustomLabel == plan.project.mainCounterCustomLabel)
            if (!plan.manual) {
                val current = list().filter { it.projectId == live.id }.map { checked(it) }
                check(current.nextPatternRow(live) == plan.first)
            }
            live
        }
        var first = destination?.first ?: 1L
        if (template != null) addProfile(collection, template)
        // Commit the library set, optional profile and selected project size together.
        parts.mapIndexed { i, (item, instructions) ->
            val summary = insert(item)
            val info = ChartDetails(collection = collection, notes = instructions)
            describe(summary, ChartDetails(), info)
            if (destination != null && project != null && i in destination.indices) {
                check(first in 1L..Int.MAX_VALUE.toLong())
                val section = ChartSection(first.toInt(), 1, item.design.mapping(project, destination.manual))
                check(section.fits(item.design.motif.height))
                val copy = insert(item, project.id, section)
                describe(copy, ChartDetails(), info)
                if (!destination.manual) first = section.last(item.design.motif.height) + 1
            }
            summary
        }
    }

    private suspend fun editable(id: Long) = checkNotNull(projects.getProject(id)).also { check(!it.isCompleted) }

    suspend fun update(chart: ChartSummary, design: Design) = access {
        chart.projectId?.let { editable(it) }
        update(chart, design)
    }

    suspend fun rename(chart: ChartSummary, name: String) = access {
        check(chart.projectId == null)
        update(chart, name = name)
    }

    suspend fun delete(chart: ChartSummary) = access {
        check(chart.projectId == null)
        delete(chart)
    }

    suspend fun history(id: Long) = access { history(id) }
    suspend fun version(id: Long, revision: Long) = access { version(id, revision) }
    suspend fun details() = access { descriptions() }
    suspend fun describe(row: ChartSummary, before: ChartDetails, after: ChartDetails) = access {
        check(row.projectId == null)
        describe(row, before, after)
    }

    suspend fun sections(id: Long) = access {
        list().filter { it.projectId == id }.map { checkNotNull(read(it.id)) }
            .sortedWith(compareBy({ it.section?.first }, { it.summary.id }))
    }

    suspend fun working(id: Long) = sections(id).firstOrNull()

    private fun ChartStore.checked(row: ChartSummary) = checkNotNull(read(row.id)).also { check(it.summary == row) }

    suspend fun attach(source: ChartSummary, project: CounterProject, settings: ChartSection, width: Int?,
                       previous: ChartSummary?, keep: Boolean, allowParallel: Boolean = false): WorkingChart = access {
        val live = editable(project.id)
        val item = checked(source)
        val design = item.design.copy(available = width)
        check(settings.mapping == design.mapping(live, settings.manualOnly) && live.count == project.count && settings.fits(design.motif.height))
        if (!allowParallel && !settings.manualOnly) {
            for (other in list().filter { it.projectId == live.id && it.id != source.id && it.id != previous?.id }) {
                val chart = checked(other)
                val range = checkNotNull(chart.section)
                check(range.manualOnly || settings.last(design.motif.height) < range.first ||
                    range.last(chart.design.motif.height) < settings.first)
            }
        }
        if (source.projectId == live.id) {
            update(source, design, section = settings)
        } else {
            check(source.projectId == null)
            if (previous != null) {
                check(previous.projectId == live.id)
                detachCopy(previous, keep)
            }
            insert(NamedChart(source.name, design), live.id, settings).also {
                copyInstructions(source, it)
            }
        }.let { checkNotNull(read(it.id)) }
    }

    private fun ChartStore.copyInstructions(from: ChartSummary, to: ChartSummary) {
        val info = descriptions()[from.id] ?: return
        if (info.notes.isNotBlank()) describe(to, ChartDetails(), info.copy(favourite = false))
    }

    private fun ChartStore.detachCopy(row: ChartSummary, keep: Boolean) {
        val copy = checked(row)
        if (keep) copyInstructions(row, insert(NamedChart(row.name, copy.design)))
        delete(row)
    }

    suspend fun detach(row: ChartSummary, keep: Boolean) = access {
        editable(checkNotNull(row.projectId))
        detachCopy(row, keep)
    }

    suspend fun exportPattern(uri: Uri, entries: List<Pair<NamedChart, String>>) = withContext(io) {
        IncompleteDestination.writeWithCleanup(context, uri) {
            val caller = currentCoroutineContext()
            checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { out ->
                val source = entries.first().first.design
                for ((i, id) in source.ids.withIndex()) {
                    val rgb = (source.palette[i] and 0xffffff).toString(16).padStart(6, '0')
                    out.appendLine("$id  #$rgb")
                }
                for ((item, note) in entries) {
                    out.appendLine().appendLine(item.name).appendLine(note)
                    for (r in 1..item.design.motif.height) {
                        caller.ensureActive()
                        out.appendLine(item.design.writtenLine(r, r, 1))
                    }
                }
            }
        }
    }

    suspend fun backup(uri: Uri, single: ChartSummary? = null, area: Region? = null) = withContext(io) {
        IncompleteDestination.writeWithCleanup(context, uri) {
            val entries = if (single == null) list() else listOf(single)
            checkNotNull(resolver.openOutputStream(uri, "wt")).buffered().use { output ->
                ChartCodec.backup(output, entries.size) { i ->
                    val expected = entries[i]
                    val actual = checkNotNull(read(expected.id))
                    check(expected == actual.summary)
                    NamedChart(actual.summary.name, area?.let { actual.design.extract(it) } ?: actual.design)
                }
            }
            checkNotNull(resolver.openInputStream(uri)).buffered().use { input ->
                ChartCodec.restore(input) { }
            }
        }
    }

    suspend fun restore(uri: Uri) = access {
        checkNotNull(resolver.openInputStream(uri)).buffered().use { input ->
            ChartCodec.restore(input) { insert(it) }
        }
    }
}
