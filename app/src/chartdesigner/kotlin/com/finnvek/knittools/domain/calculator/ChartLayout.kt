package com.finnvek.knittools.domain.calculator

// Distances are in stitches from the left and rows from the bottom.
data class Region(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun inside(m: Motif) = x >= 0 && y >= 0 && width > 0 && height > 0 &&
        x.toLong() + width <= m.width && y.toLong() + height <= m.height

    companion object {
        fun between(m: Motif, a: Int, b: Int): Region {
            val x = a % m.width
            val y = a / m.width
            val otherX = b % m.width
            val otherY = b / m.width
            return Region(minOf(x, otherX), minOf(y, otherY), kotlin.math.abs(x - otherX) + 1, kotlin.math.abs(y - otherY) + 1)
        }
    }
}

enum class EditArea { FlipAcross, FlipUp, Copy, Move, Tile, Clear }

data class EditResult(val design: Design, val lost: Int)

fun Design.transform(
    source: Region,
    action: EditArea,
    x: Int = source.x,
    y: Int = source.y,
    across: Int = 1,
    up: Int = 1,
): EditResult {
    require(source.inside(motif))
    require(across in 1..motif.width && up in 1..motif.height)
    val target = Region(x, y, source.width * across, source.height * up)
    require(target.inside(motif))
    require(layers.none { it.locked })
    require(wholeSymbols(source) && wholeSymbols(target))
    val flip = action == EditArea.FlipAcross
    val base = if (flip) copy(stitches = "") else this
    val changed = base.remap(motif) { col, row ->
        val dx = col - x
        val dy = row - y
        when {
            dx in 0 until target.width && dy in 0 until target.height -> {
                val sx = source.x + if (flip) source.width - 1 - dx else dx % source.width
                val sy = source.y + if (action == EditArea.FlipUp) source.height - 1 - dy else dy % source.height
                if (action == EditArea.Clear) null else sy * motif.width + sx
            }
            action == EditArea.Move && source.contains(col, row) -> null
            else -> row * motif.width + col
        }
    }
    require(changed.catches.size <= 4096)
    val next = if (flip && stitches.isNotEmpty()) {
        val mirrored = extract(source).mirrorStitches().stitches
        val grid = stitches.toCharArray()
        for (dy in 0 until target.height) for (dx in 0 until target.width) {
            grid[(y + dy) * motif.width + x + dx] = mirrored[dy % source.height * source.width + dx % source.width]
        }
        changed.copy(stitches = grid.concatToString())
    } else changed
    val lost = cells.indices.count { i ->
        val col = i % motif.width
        val row = i / motif.width
        target.contains(col, row) && !(action == EditArea.Move && source.contains(col, row)) &&
            (cells[i] != 'A' && cells[i] != next.cells[i] ||
                layers.indices.any { layers[it].cells[i] != 'A' && layers[it].cells[i] != next.layers[it].cells[i] } ||
                stitches.isNotEmpty() && stitches[i] != 'K' && stitches[i] != next.stitches[i] ||
                catches[i] != null && catches[i] != next.catches[i])
    }
    return EditResult(next, lost)
}

private fun Region.contains(col: Int, row: Int) = col - x in 0 until width && row - y in 0 until height

internal fun Design.wholeSymbols(area: Region) = stitches.isEmpty() || (area.y until area.y + area.height).all { y ->
    val first = y * motif.width + area.x
    stitches[first] != '.' && (area.x + area.width == motif.width || stitches[first + area.width] != '.')
}

internal fun Design.hasContent(i: Int) = cells[i] != 'A' || layers.any { it.cells[i] != 'A' } ||
    (stitches.isNotEmpty() && stitches[i] != 'K') || i in catches

fun Design.resize(size: Motif, anchorLeft: Boolean): EditResult {
    val dx = if (anchorLeft) 0 else size.width - motif.width
    val resized = remap(size) { x, y ->
        if (x - dx in 0 until motif.width && y < motif.height) y * motif.width + x - dx else null
    }
    val cropped = cells.indices.count { i ->
        (i % motif.width + dx !in 0 until size.width || i / motif.width >= size.height) && hasContent(i)
    }
    return EditResult(resized, cropped)
}

fun parseDensity(raw: String, span: Double): Double? {
    val number = raw.trim().replace(',', '.')
    if (!number.matches(Regex("[0-9]+([.][0-9]+)?"))) return null
    return number.toDoubleOrNull()?.let { MeasurementCalculator.density(it, span) }?.takeIf { it in .001..10.0 }
}

internal fun swatchDensity(count: String, length: String, inches: Boolean): Double? {
    val value = length.trim().replace(',', '.')
    if (!value.matches(Regex("[0-9]+([.][0-9]+)?"))) return null
    val mm = (value.toDoubleOrNull() ?: return null) * if (inches) 25.4 else 10.0
    return parseDensity(count, mm)
}

data class ChartGauge(val stitchesPerMm: Double? = null, val rowsPerMm: Double? = null, val inches: Boolean = false) {
    init {
        require(listOfNotNull(stitchesPerMm, rowsPerMm).all { it.isFinite() && it in .001..10.0 })
    }

    val ratio get() = if (stitchesPerMm == null || rowsPerMm == null) null else stitchesPerMm / rowsPerMm
    fun widthMm(stitches: Int) = stitchesPerMm?.let { stitches / it }
    fun heightMm(rows: Int) = rowsPerMm?.let { rows / it }
}

class ChartFit(width: Int, available: Int) {
    init { require(width in 1..300 && available in 1..1000000) }
    val count = available / width
    val remainder = available % width
    val lower = count * width
    val upper = lower + width
    val missing = (width - available).coerceAtLeast(0)
}
