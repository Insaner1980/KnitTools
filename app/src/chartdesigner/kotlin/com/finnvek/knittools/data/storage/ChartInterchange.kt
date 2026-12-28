package com.finnvek.knittools.data.storage

import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.runs
import com.finnvek.knittools.domain.calculator.writtenRows
import java.io.OutputStream

internal enum class ChartFile { SVG, CSV, TXT }

internal fun writeDesign(design: Design, format: ChartFile, stream: OutputStream, active: () -> Unit) = with(design) {
    val colours = palette.map { "#" + (it and 0xffffff).toString(16).padStart(6, '0').uppercase() }
    val out = stream.bufferedWriter()
    val w = motif.width
    val h = motif.height
    when (format) {
        ChartFile.SVG -> {
            out.appendLine("""<svg xmlns="http://www.w3.org/2000/svg" width="${w * 20}" height="${h * 20}" viewBox="0 0 $w $h" shape-rendering="crispEdges">""")
            for (row in h downTo 1) {
                active()
                var x = 0
                for ((id, n) in runs(row, true)) {
                    val fill = colours[ids.indexOf(id)]
                    out.appendLine("""<rect x="$x" y="${h - row}" width="$n" height="1" fill="$fill"/>""")
                    x += n
                }
            }
            out.appendLine("</svg>")
        }
        ChartFile.CSV -> {
            for (row in h downTo 1) {
                active()
                for (col in 0 until w) {
                    if (col > 0) out.append(',')
                    out.append(cells[(row - 1) * w + col])
                }
                out.appendLine()
            }
        }
        ChartFile.TXT -> {
            out.appendLine("$w × $h")
            ids.forEachIndexed { i, id -> out.appendLine("$id  ${colours[i]}") }
            out.appendLine()
            for (item in glossary.filter { it.glyph in stitches }) {
                out.appendLine("${item.glyph} = ${item.label}  ·  ${item.uses} → ${item.makes}  ·  ${item.explanation}")
            }
            for (line in writtenRows()) {
                active()
                out.appendLine(line)
            }
        }
    }
    out.flush()
}
