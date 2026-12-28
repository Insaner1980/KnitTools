package com.finnvek.knittools.ui.screens.chart

import com.finnvek.knittools.data.local.WorkingChart
import com.finnvek.knittools.domain.model.ProjectYarnUsageItem
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageSourceStatus
import com.finnvek.knittools.repository.YarnUsageResult
import com.finnvek.knittools.di.ApplicationScope
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.YarnCardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import android.net.Uri
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.extract
import com.finnvek.knittools.data.storage.ChartExport
import com.finnvek.knittools.data.storage.ChartFile
import com.finnvek.knittools.data.storage.ChartMedia
import com.finnvek.knittools.domain.calculator.ChartPages
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.PatternProfile
import com.finnvek.knittools.data.local.PatternTemplate
import com.finnvek.knittools.data.local.ChartDetails
import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.ChartPixels
import com.finnvek.knittools.domain.calculator.Crop
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.repository.ChartLibrary
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal class ChartSession(val writer: ChartWriter, design: Design) {
    val model = ChartModel(initial = design, persist = writer::submit)
}

@HiltViewModel
internal class ChartLibraryModel @Inject constructor(
    private val saved: SavedStateHandle,
    private val library: ChartLibrary,
    private val exporter: ChartExport,
    private val usage: com.finnvek.knittools.repository.ProjectYarnUsageRepository,
    projects: CounterRepository,
    yarn: YarnCardRepository,
    @ApplicationScope private val saves: CoroutineScope,
) : ViewModel() {
    val projects = projects.getAllProjects()
    val cards = yarn.getAllCards()
    fun allocations(id: Long) = usage.observeForProject(id)

    fun planYarn(expected: ChartSummary, item: ProjectYarnUsageItem, amounts: YarnUsageAmounts) = runTask {
        val id = checkNotNull(expected.projectId)
        val writer = checkNotNull(session).writer
        check(writer.status.value == SaveStatus.Saved && writer.record == expected)
        check(library.read(expected.id)?.summary == expected)
        check(item.status == YarnUsageSourceStatus.AVAILABLE && item in allocations(id).first().orEmpty())
        val current = item.usage
        val result = if (current == null) usage.create(id, item.source, amounts, item.name)
            else usage.update(id, current.id, current.updatedAt, amounts)
        check(result is YarnUsageResult.Created || result is YarnUsageResult.Updated)
        notice = R.string.chart_saved
    }
    var sections by mutableStateOf<List<WorkingChart>>(emptyList())
        private set
    var details by mutableStateOf<Map<Long, ChartDetails>>(emptyMap())
        private set
    private var projectId: Long? = saved["chartProject"]
    var profiles by mutableStateOf<List<PatternProfile>>(emptyList())
        private set
    suspend fun template(id: Long) = library.template(id)
    fun deleteProfile(profile: PatternProfile) = runTask {
        library.deleteProfile(profile)
        reload()
    }
    private suspend fun reload() {
        profiles = library.profiles()
        items = library.list().filter { it.projectId == null }
        details = library.details()
        sections = projectId?.let { library.sections(it) }.orEmpty()
    }

    suspend fun loadProject(id: Long) {
        job?.join()
        projectId = id
        saved["chartProject"] = id
        if (session == null) refresh()
    }

    fun attach(source: ChartSummary, project: CounterProject, section: ChartSection, width: Int?,
               previous: ChartSummary?, keep: Boolean, parallel: Boolean) = runTask {
        library.attach(source, project, section, width, previous, keep, parallel)
        notice = R.string.chart_attached
        reload()
    }

    fun detach(row: ChartSummary, keep: Boolean) = runTask {
        library.detach(row, keep)
        reload()
    }

    suspend fun existing(id: Long) = library.sections(id)
    suspend fun history(id: Long) = library.history(id)
    suspend fun version(id: Long, revision: Long) = library.version(id, revision)

    fun describe(row: ChartSummary, before: ChartDetails, after: ChartDetails) = runTask {
        library.describe(row, before, after)
        reload()
    }

    var items by mutableStateOf<List<ChartSummary>>(emptyList())
        private set
    var session by mutableStateOf<ChartSession?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf(false)
        private set
    var notice by mutableStateOf(0)
        private set

    private var job: Job? = null

    init {
        val id = saved.get<Long>("openChart")
        if (id == null) refresh() else open(id)
    }

    private fun runTask(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        notice = 0
        job = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }

    private fun edit(summary: ChartSummary, design: Design) {
        saved["openChart"] = summary.id
        session = ChartSession(ChartWriter(saves, summary, library::update), design)
    }

    fun open(id: Long) = runTask {
        val item = library.read(id)
        if (item != null) {
            if (items.isEmpty()) reload()
            edit(item.summary, item.design)
        } else {
            saved.remove<Long>("openChart")
            reload()
            notice = R.string.chart_missing
        }
    }

    fun refresh() = runTask { reload() }

    suspend fun preview(row: ChartSummary): Design? = try {
        library.read(row.id)?.takeIf { it.summary.revision == row.revision }?.design
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun create(name: String, design: Design) = runTask {
        edit(library.create(NamedChart(name, design)), design)
    }

    fun duplicate(row: ChartSummary, name: String) = runTask {
        val design = checkNotNull(preview(row))
        edit(library.create(NamedChart(name, design)), design)
    }

    fun rename(row: ChartSummary, name: String) = runTask {
        library.rename(row, name)
        reload()
    }

    fun delete(row: ChartSummary) = runTask {
        library.delete(row)
        reload()
    }

    fun close(discard: Boolean = false) = runTask {
        val writer = session?.writer ?: return@runTask
        if (!discard && writer.status.first { it != SaveStatus.Saving } != SaveStatus.Saved) return@runTask
        saved.remove<Long>("openChart")
        session = null
        reload()
    }

    fun export(uri: Uri, pages: ChartPages, revision: Long, format: ChartFile? = null, area: Region? = null, media: ChartMedia? = null) = runTask {
        val writer = checkNotNull(session).writer
        try {
            check(writer.status.value == SaveStatus.Saved && writer.record.revision == revision)
            val stored = checkNotNull(library.read(writer.record.id))
            check(stored.summary == writer.record && (area?.let { stored.design.extract(it) } ?: stored.design) == pages.design)
            when {
                media != null -> exporter.media(pages.design, media, uri)
                format != null -> exporter.save(pages.design, format, uri)
                else -> exporter.save(pages, uri)
            }
            notice = R.string.chart_export_success
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notice = R.string.chart_export_error
        }
    }

    fun clearNotice() {
        notice = 0
        error = false
    }

    fun exportBook(uri: Uri, book: com.finnvek.knittools.data.storage.PatternBook) = runTask {
        exporter.saveBook(book, uri)
        notice = R.string.chart_export_success
    }

    fun exportPattern(uri: Uri, entries: List<Pair<NamedChart, String>>) = runTask {
        library.exportPattern(uri, entries)
        notice = R.string.chart_saved
    }

    fun savePattern(
        collection: String, parts: List<Pair<NamedChart, String>>, template: PatternTemplate?,
        destination: com.finnvek.knittools.repository.PatternProject?, saved: () -> Unit,
    ) = runTask {
        library.createPattern(collection, parts, template, destination)
        saved()
        notice = R.string.chart_saved
        reload()
    }

    fun saveMotif(name: String, design: Design) = runTask {
        library.create(NamedChart(name, design))
        reload()
        notice = R.string.chart_motif_saved
    }

    suspend fun photo(uri: Uri) = library.photo(uri)

    suspend fun lattice(image: ChartPixels, crop: Crop) = library.lattice(image, crop)

    suspend fun align(image: ChartPixels, size: Motif, crop: Crop) = library.align(image, size, crop)

    suspend fun fabric(image: ChartPixels, size: Motif, crop: Crop, colours: Int) =
        library.fabric(image, size, crop, colours)

    suspend fun convert(image: ChartPixels, size: Motif, crop: Crop, colours: Int, grid: Boolean) =
        library.convert(image, size, crop, colours, grid)

    fun saveDesign(uri: Uri, revision: Long, area: Region? = null) = runTask {
        val writer = checkNotNull(session).writer
        check(writer.status.value == SaveStatus.Saved && writer.record.revision == revision)
        library.backup(uri, writer.record, area)
        notice = R.string.chart_export_success
    }

    fun backup(uri: Uri) = runTask {
        library.backup(uri)
        notice = R.string.chart_backed_up
    }

    fun restore(uri: Uri) = runTask {
        library.restore(uri)
        reload()
        notice = R.string.chart_restored
    }
}
