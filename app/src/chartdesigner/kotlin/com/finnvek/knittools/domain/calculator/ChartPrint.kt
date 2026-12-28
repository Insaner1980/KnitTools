package com.finnvek.knittools.domain.calculator

internal enum class ChartFormat(val width: Int, val height: Int) { PNG(0, 0), A4(595, 842), Letter(612, 792) }

internal data class ChartPrint(
    val format: ChartFormat,
    val across: Int = 1,
    val down: Int = 1,
    val landscape: Boolean = false,
    val numbers: Boolean = true,
    val arrows: Boolean = true,
    val groups: Boolean = true,
    val legend: Boolean = true,
    val firstNumber: Int = 1,
    val grayscale: Boolean = false,
    val monochrome: Boolean = false,
    val title: String = "",
    val appendix: Boolean = false,
    val names: Boolean = false,
) {
    init {
        require(across in 1..8 && down in 1..8)
        require(firstNumber in 0..1000000 && title.length <= 80)
    }
    fun layout(design: Design) = ChartPages(this, design)
}

internal class ChartPages(val options: ChartPrint, val design: Design) {
    val png = options.format == ChartFormat.PNG
    val printed = when {
        options.monochrome -> design.copy(palette = design.palette.map { -1 })
        options.grayscale -> design.grayscale()
        else -> design
    }
    val columns = design.motif.width * options.across
    val rows = design.motif.height * options.down
    val step = if (png) 30 else 13
    val margin = if (png) 32 else 28
    val side = if (png) 84 else 38
    val top = margin + if (png) 66 else 35
    private val keySpace = if (options.legend && design.stitches.isNotEmpty()) {
        (if (png) 162 else 82) + if (design.glossary.isEmpty()) 0 else if (png) 82 else 42
    } else 0
    val footer = keySpace + (if (png) 56 else 24) + margin + if (!options.legend) 0 else if (png) 162 else 82
    val width = when {
        png -> maxOf(840, 2 * (margin + side) + columns * step)
        options.landscape -> options.format.height
        else -> options.format.width
    }
    val height = when {
        png -> top + rows * step + footer
        options.landscape -> options.format.width
        else -> options.format.height
    }
    val pageColumns = (width - 2 * (side + margin)) / step
    val pageRows = (height - top - footer) / step
    val horizontal = (columns + pageColumns - 1) / pageColumns
    val vertical = (rows + pageRows - 1) / pageRows
    val chartCount = horizontal * vertical
    val appendixLines: List<String> by lazy {
        if (!options.appendix || png || columns.toLong() * rows > 150_000 || chartCount > 150) emptyList()
        else buildList {
            val limit = (width - 2 * margin) / 6
            fun wrap(value: String) {
                var rest = value
                while (rest.length > limit) {
                    val end = rest.lastIndexOf(' ', limit).takeIf { it > limit / 2 }
                        ?: if (rest[limit - 1].isHighSurrogate()) limit - 1 else limit
                    add(rest.take(end))
                    rest = rest.drop(end).trimStart()
                }
                add(rest)
            }
            if (options.names) for ((i, label) in design.labels.withIndex()) {
                if (label.isNotBlank()) wrap("${design.ids[i]}   $label")
            }
            for (custom in design.glossary.filter { it.glyph in design.stitches }) {
                wrap("${custom.glyph} = ${custom.label}  ·  ${custom.uses} → ${custom.makes}  ·  ${custom.explanation}")
            }
            for (r in 1..rows) wrap(design.writtenLine(r, options.firstNumber + r - 1, options.across))
        }
    }
    val perPage = (height - top - margin) / 14
    val count get() = chartCount + (appendixLines.size + perPage - 1) / perPage
    val supported get() = if (png) width.toLong() * height <= 8_000_000 && maxOf(width, height) <= 8192
        else columns.toLong() * rows <= 150_000 && count <= 150

    fun page(index: Int): ChartTile {
        require(index in 0 until chartCount)
        val x = index % horizontal * pageColumns
        val y = index / horizontal * pageRows
        return ChartTile(x, y, minOf(columns - x, pageColumns), minOf(rows - y, pageRows))
    }

    fun symbol(x: Int, y: Int) = design.cells[y % design.motif.height * design.motif.width + x % design.motif.width]
}

internal data class ChartTile(val x: Int, val y: Int, val width: Int, val height: Int)
