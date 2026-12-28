package com.finnvek.knittools.data.storage

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.ChartFormat
import com.finnvek.knittools.domain.calculator.ChartPrint
import com.finnvek.knittools.domain.calculator.Design
import java.io.OutputStream

internal class PatternBook(val title: String, val measurements: String, entries: List<Pair<NamedChart, String>>) {
    val sections = entries.map { (item, steps) ->
        ChartPrint(ChartFormat.A4, title = item.name).layout(item.design) to steps
    }
    val count = 1 + sections.sumOf { it.first.count + 1 }
    val supported = sections.isNotEmpty() && count <= 150 && sections.all { it.first.supported } &&
        sections.sumOf { it.first.design.cells.length } <= 150_000
}

internal fun renderBook(book: PatternBook, output: OutputStream, active: () -> Unit = {}) {
    require(book.supported)
    val pdf = PdfDocument()
    try {
        var number = 0
        fun page(draw: (Canvas) -> Unit) {
            active()
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
            try {
                val canvas = page.canvas
                draw(canvas)
                val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f; color = Color.DKGRAY }
                canvas.drawText("KnitTools", 32f, 824f, ink)
                ink.textAlign = Paint.Align.RIGHT
                canvas.drawText("$number / ${book.count}", 563f, 824f, ink)
            } finally { pdf.finishPage(page) }
        }
        page { canvas ->
            canvas.paragraph(book.title, 44, 80, 23f)
            canvas.paragraph(book.measurements, 136, 440, 13f)
            var start = 2
            val index = book.sections.joinToString("\n") { (pages, _) ->
                val row = "$start   ·   ${pages.options.title}"
                start += 1 + pages.count
                row
            }
            canvas.paragraph(index, 590, 206, 11f)
        }
        for ((pages, steps) in book.sections) {
            page { canvas ->
                canvas.paragraph(pages.options.title, 36, 64, 18f)
                canvas.outline(pages.design, active)
                canvas.paragraph(steps, 374, 422, 12f)
            }
            repeat(pages.count) { i -> page { drawChartPage(it, pages, i, active) } }
        }
        active()
        pdf.writeTo(output)
    } finally { pdf.close() }
}

private fun Canvas.paragraph(text: String, top: Int, room: Int, size: Float) {
    val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = size }
    while (true) {
        val lines = StaticLayout.Builder.obtain(text, 0, text.length, ink, 515)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(2f, 1f).build()
        if (lines.height <= room) {
            save()
            translate(40f, top.toFloat())
            lines.draw(this)
            restore()
            return
        }
        check(ink.textSize > 8f)
        ink.textSize -= .5f
    }
}

private fun Canvas.outline(design: Design, active: () -> Unit) = with(design) {
    val ratio = gauge.ratio?.toFloat() ?: 1f
    val dx = minOf(490f / motif.width, 240f / (motif.height * ratio))
    val dy = dx * ratio
    val left = (595 - motif.width * dx) / 2
    val bottom = 230 + dy * motif.height / 2
    val ink = Paint()
    ink.color = Color.rgb(235, 235, 235)
    drawRect(40f, 102f, 555f, 358f, ink)
    for (r in 0 until motif.height) {
        active()
        val row = r * motif.width
        var x = 0
        while (x < motif.width) {
            if (stitches.getOrNull(row + x) == '-') { x++; continue }
            val first = x++
            val slot = cells[row + first]
            while (x < motif.width && cells[row + x] == slot && stitches.getOrNull(row + x) != '-') x++
            ink.color = palette[ids.indexOf(slot)]
            drawRect(left + first * dx, bottom - (r + 1) * dy, left + x * dx, bottom - r * dy, ink)
        }
    }
}
