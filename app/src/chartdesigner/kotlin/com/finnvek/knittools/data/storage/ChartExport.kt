package com.finnvek.knittools.data.storage

import com.finnvek.knittools.domain.calculator.symbols
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.graphics.createBitmap
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.calculator.ChartPages
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class ChartExport @Inject constructor(
    @ApplicationContext private val context: Context,
    private val provider: BackupProviderIo,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    suspend fun saveBook(book: PatternBook, uri: Uri) {
        require(book.supported)
        saveFile(uri) { file, active -> file.outputStream().buffered().use { renderBook(book, it, active) } }
    }

    suspend fun save(pages: ChartPages, uri: Uri) {
        require(pages.supported)
        saveFile(uri) { file, active -> file.outputStream().buffered().use { renderChart(pages, it, active) } }
    }

    suspend fun save(design: com.finnvek.knittools.domain.calculator.Design, format: ChartFile, uri: Uri) =
        saveFile(uri) { file, active -> file.outputStream().buffered().use { writeDesign(design, format, it, active) } }

    suspend fun media(design: com.finnvek.knittools.domain.calculator.Design, kind: ChartMedia, uri: Uri) =
        saveFile(uri) { file, active -> renderMedia(design, kind, file, active) }

    private suspend fun saveFile(uri: Uri, render: (File, () -> Unit) -> Unit) = withContext(io) {
        require(uri.scheme == "content")
        IncompleteDestination.writeWithCleanup(context, uri) {
            val limit = 64L * 1024 * 1024
            check(context.cacheDir.usableSpace > limit)
            val file = File.createTempFile("chart-", ".tmp", context.cacheDir)
            try {
                val caller = currentCoroutineContext()
                render(file) { caller.ensureActive() }
                check(file.length() in 1..limit)
                provider.write(file, uri, limit) { caller.ensureActive() }
            } finally {
                file.delete()
            }
        }
    }
}

internal fun renderChart(pages: ChartPages, output: OutputStream, checkActive: () -> Unit = {}) {
    require(pages.supported)
    if (pages.png) {
        val bitmap = createBitmap(pages.width, pages.height)
        try {
            drawChartPage(Canvas(bitmap), pages, 0, checkActive)
            checkActive()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            bitmap.recycle()
        }
    } else {
        val pdf = PdfDocument()
        try {
            repeat(pages.count) { index ->
                checkActive()
                val info = PdfDocument.PageInfo.Builder(pages.width, pages.height, index + 1).create()
                val page = pdf.startPage(info)
                try {
                    drawChartPage(page.canvas, pages, index, checkActive)
                } finally {
                    pdf.finishPage(page)
                }
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }
}

internal fun drawChartPage(canvas: Canvas, pages: ChartPages, index: Int, checkActive: () -> Unit) = with(pages) {
    if (index >= chartCount) {
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 10f }
        fun line(value: String, y: Float) {
            paint.textSize = 10f
            val measured = paint.measureText(value)
            if (measured > width - 2 * margin) paint.textSize *= (width - 2 * margin) / measured
            canvas.drawText(value, margin.toFloat(), y, paint)
        }
        line(options.title.ifBlank { "KnitTools" } + "    ${index + 1}/$count", margin + 10f)
        val start = (index - chartCount) * perPage
        for (i in start until minOf(start + perPage, appendixLines.size)) {
            checkActive()
            line(appendixLines[i], top + (i - start) * 14f)
        }
        return@with
    }
    val tile = page(index)
    val left = (width - tile.width * step) / 2f
    val bottom = (top + tile.height * step).toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val textSize = if (png) 18f else 8f
    fun text(value: String, x: Float, y: Float, size: Float = textSize, ink: Int = Color.BLACK) {
        paint.style = Paint.Style.FILL
        paint.color = ink
        paint.textSize = size
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText(value, x, y + size * .35f, paint)
    }
    fun rect(x: Float, y: Float, size: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRect(x, y, x + size, y + size, paint)
    }
    fun line(x: Float, y: Float, x2: Float, y2: Float, bold: Boolean) {
        paint.color = if (bold) Color.BLACK else Color.GRAY
        paint.strokeWidth = (if (bold) .067f else .024f) * step
        canvas.drawLine(x, y, x2, y2, paint)
    }
    canvas.drawColor(Color.WHITE)
    val atlas = if (count == 1) "" else "     ${index + 1}/$count     ↔ ${index % horizontal + 1}/$horizontal     ↕ ${index / horizontal + 1}/$vertical"
    val title = options.title.ifBlank { "KnitTools" }
    val heading = "$title     $columns × $rows$atlas"
    paint.textSize = textSize * 1.25f
    text(heading, width / 2f, margin + textSize,
        paint.textSize * minOf(1f, (width - margin * 2) / paint.measureText(heading)))
    val letters = design.ids.map(Char::toString)
    val inks = printed.palette.map { if (Color.luminance(it) < .18f) Color.WHITE else Color.BLACK }
    repeat(tile.height) { r ->
        checkActive()
        val y = bottom - (r + 1) * step
        val number = tile.y + r + 1
        val forward = design.startsLeft(number)
        repeat(tile.width) { c ->
            val x = left + step * c
            val slot = design.ids.indexOf(symbol(tile.x + c, number - 1))
            val cell = ((number - 1) % design.motif.height) * design.motif.width + (tile.x + c) % design.motif.width
            rect(x, y, step.toFloat(), printed.palette[slot])
            val glyph = design.stitches.getOrNull(cell)
            text(glyph?.toString() ?: letters[slot], x + step / 2f, y + step / 2f, step * .61f, inks[slot])
            if (glyph != null && options.monochrome) text(letters[slot], x + step * .82f, y + step * .22f, step * .29f)
            if (cell in design.catches) canvas.drawCircle(x + step * .15f, y + step * .16f, step * .09f, paint)
        }
        val n = if (options.numbers) (number + options.firstNumber - 1).toString() else ""
        val tag = if (!options.arrows) n else if (forward) "$n→" else "←$n"
        text(tag, if (forward) left - side * .5f else left + step * tile.width + side * .5f, y + step * .5f)
    }
    for (r in 0..tile.height) {
        val y = bottom - r * step
        line(left, y, left + tile.width * step, y, r == 0 || r == tile.height ||
            options.groups && ((tile.y + r) % 5 == 0 || (tile.y + r) % design.motif.height == 0))
    }
    for (c in 0..tile.width) {
        val x = left + step * c
        val col = tile.x + c
        val coord = if (design.fromLeft) col + 1 else columns - col
        line(x, top.toFloat(), x, bottom, c == 0 || c == tile.width ||
            options.groups && ((if (design.fromLeft) col else columns - col) % 5 == 0 || col % design.motif.width == 0))
        if (options.numbers && c < tile.width) {
            canvas.save()
            canvas.rotate(-90f, x + step / 2f, bottom + step)
            text(coord.toString(), x + step / 2f, bottom + step, step * .46f)
            canvas.restore()
        }
    }
    if (tile.x > 0) text("←", left - side * .5f, bottom + step)
    if (tile.x + tile.width < columns) text("→", left + tile.width * step + side * .5f, bottom + step)
    if (tile.y > 0) text("↓", left - side * .5f, top - step * .65f)
    if (tile.y + tile.height < rows) text("↑", left + tile.width * step + side * .5f, top - step * .65f)
    if (options.legend) {
        val gap = if (png) 39f else 19f
        val span = (width - 2 * margin) / 4f
        design.ids.forEachIndexed { i, letter ->
            val x = margin + i % 4 * span
            val y = bottom + step * 2 + (i / 4 + .5f) * gap
            val color = printed.palette[i]
            rect(x, y - step / 2f, step.toFloat(), color)
            paint.color = Color.DKGRAY
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (png) 1f else .5f
            canvas.drawRect(x, y - step / 2f, x + step, y + step / 2f, paint)
            text(letter.toString(), x + step / 2f, y, textSize, inks[i])
            text("#%06X".format(design.palette[i] and 0xffffff), x + step + textSize * 2.9f, y)
        }
        if (design.stitches.isNotEmpty()) {
            val symbols = design.symbols.filter { it.glyph in design.stitches }
            for ((i, symbol) in symbols.withIndex()) {
                text("${symbol.glyph} = ${symbol.label}", margin + (i % 4 + .5f) * span,
                    bottom + step * 2 + (4 + i / 4 + .5f) * gap)
            }
        }
    }
}
