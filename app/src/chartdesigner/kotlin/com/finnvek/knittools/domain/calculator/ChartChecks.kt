package com.finnvek.knittools.domain.calculator

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

// Only complete horizontal copies qualify. A plain background is not a useful motif.
internal fun Design.repeatWidth(): Int {
    val width = motif.width
    if (cells.all { it == cells.first() } && stitches.isEmpty() && layers.isEmpty()) return width
    val planes = listOf(cells, stitches) + layers.map { it.cells }
    for (period in 1..width / 2) {
        if (width % period != 0) continue
        if (!planes.all { plane ->
                plane.indices.all { i -> i % width < period || plane[i] == plane[i - period] }
            }) continue
        if (catches.all { (index, yarn) ->
                val previous = if (index % width < period) index + width - period else index - period
                catches[previous] == yarn
            }) return period
    }
    return width
}

internal fun Design.unitDesign(): Design {
    val width = repeatWidth()
    if (width == motif.width) return this
    fun first(s: String) = if (s.isEmpty()) s else buildString(width * motif.height) {
        repeat(motif.height) { row -> append(s, row * motif.width, row * motif.width + width) }
    }
    return copy(
        motif = Motif(width, motif.height),
        cells = first(cells),
        stitches = first(stitches),
        layers = layers.map { it.copy(cells = first(it.cells)) },
        catches = catches.filterKeys { it % motif.width < width }
            .mapKeys { (i, _) -> i / motif.width * width + i % motif.width },
    )
}

internal enum class Spacing { End, Centre, Even }

internal fun Design.canFitBand(width: Int) = width in motif.width..300 &&
    (stitches.isEmpty() || width % motif.width == 0) && catches.size * (width / motif.width) <= 4096

internal fun Design.fitBand(width: Int, spacing: Spacing): Design {
    val unit = unitDesign()
    require(unit.canFitBand(width))
    val size = unit.motif.width
    val count = width / size
    val extra = width % size
    fun start(i: Int) = i * size + when (spacing) {
        Spacing.End -> if (fromLeft) 0 else extra
        Spacing.Centre -> extra / 2
        Spacing.Even -> i * extra / count
    }
    fun expand(source: String): String {
        if (source.isEmpty()) return source
        val result = CharArray(width * motif.height) { 'A' }
        repeat(motif.height) { row ->
            repeat(count) { i -> source.toCharArray(result, row * width + start(i), row * size, (row + 1) * size) }
        }
        return result.concatToString()
    }
    return unit.copy(
        cells = expand(unit.cells), motif = Motif(width, motif.height), available = width,
        layers = unit.layers.map { it.copy(cells = expand(it.cells)) },
        stitches = expand(unit.stitches),
        catches = buildMap {
            for ((index, yarn) in unit.catches) repeat(count) { i ->
                put(index / size * width + start(i) + index % size, yarn)
            }
        },
    )
}

// Start is the first skipped stitch, zero based in knitting order. A join may cross
// into the next horizontal copy. A yarn missing from this row is not carried.
internal data class Carry(val yarn: Char, val start: Int, val length: Int) {
    fun end(width: Int) = (start + length - 1) % width

    fun catches(limit: Int, width: Int): List<Int> {
        val parts = length / (limit + 1) + 1
        return (1 until parts).map { (start + (length + 1) * it / parts - 1) % width }
    }
}

internal fun Design.workingRow(row: Int) = workingRow(row, startsLeft(row))

internal fun Design.workingRow(row: Int, left: Boolean): String {
    require(row in 1..motif.height)
    val start = (row - 1) * motif.width
    val s = cells.substring(start, start + motif.width)
    val worked = if (stitches.isEmpty()) s else s.filterIndexed { i, _ -> stitches[start + i] != '-' }
    return if (left) worked else worked.reversed()
}

internal fun String.carries(join: Boolean, limit: Int): List<Carry> {
    val first = IntArray(16) { -1 }
    val last = IntArray(16) { -1 }
    return buildList {
        fun gap(index: Int, next: Int) {
            val skipped = next - last[index] - 1
            if (skipped > limit) add(Carry('A' + index, (last[index] + 1) % length, skipped))
        }
        for (i in this@carries.indices) {
            val index = this@carries[i] - 'A'
            if (first[index] < 0) first[index] = i else gap(index, i)
            last[index] = i
        }
        if (join) for (index in first.indices) {
            if (first[index] >= 0) gap(index, first[index] + length)
        }
    }
}

internal data class RowCheck(val row: Int, val colours: Int, val longest: Int)

internal fun Design.checkRows(join: Boolean): List<RowCheck> =
    (1..motif.height).map { row ->
        val s = workingRow(row)
        RowCheck(row, s.toSet().size, s.carries(join, 0).maxOfOrNull { it.length } ?: 0)
    }

private fun Int.linear(shift: Int): Double {
    val c = (this shr shift and 255) / 255.0
    return if (c <= .04045) c / 12.92 else ((c + .055) / 1.055).pow(2.4)
}

private fun Double.srgb() =
    (255 * if (this <= .0031308) 12.92 * this else 1.055 * pow(1 / 2.4) - .055).roundToInt().coerceIn(0, 255)

// Machado, Oliveira and Fernandes (2009), severity 1.0 in linear RGB.
internal enum class Vision(private val matrix: DoubleArray) {
    Protan(doubleArrayOf(.152286, 1.052583, -.204868, .114503, .786281, .099216, -.003882, -.048116, 1.051998)),
    Deutan(doubleArrayOf(.367322, .860646, -.227968, .280085, .672501, .047413, -.011820, .042940, .968881)),
    Tritan(doubleArrayOf(1.255528, -.076749, -.178779, -.078411, .930809, .147602, .004733, .691367, .303900));

    fun preview(design: Design) = design.copy(palette = design.palette.map { rgb ->
        val r = rgb.linear(16)
        val g = rgb.linear(8)
        val b = rgb.linear(0)
        fun channel(i: Int) = (r * matrix[i] + g * matrix[i + 1] + b * matrix[i + 2]).srgb()
        0xff000000.toInt() or (channel(0) shl 16) or (channel(3) shl 8) or channel(6)
    })
}

private fun lightness(rgb: Int): Double {
    val y = .2126 * rgb.linear(16) + .7152 * rgb.linear(8) + .0722 * rgb.linear(0)
    return if (y <= .008856) 903.3 * y else 116 * Math.cbrt(y) - 16
}

internal fun Design.grayscale() = copy(palette = palette.map {
    val l = lightness(it)
    val y = if (l <= 8.0) l / 903.3 else ((l + 16) / 116).pow(3)
    val grey = y.srgb()
    (0xff000000).toInt() or (grey * 0x010101)
})

internal data class ShadeGap(val a: Char, val b: Char, val difference: Int)

internal fun Design.neighbourContrast(join: Boolean): List<ShadeGap> {
    val levels = palette.map(::lightness)
    val pairs = mutableSetOf<Int>()
    fun compare(a: Int, b: Int) {
        val lo = minOf(cells[a], cells[b]) - 'A'
        val hi = maxOf(cells[a], cells[b]) - 'A'
        if (hi != lo) pairs.add(lo * 16 + hi)
    }
    for (i in cells.indices) {
        if (i % motif.width > 0) compare(i, i - 1)
        else if (join) compare(i, i + motif.width - 1)
        if (i >= motif.width) compare(i, i - motif.width)
    }
    return pairs.map {
        val a = 'A' + it / 16
        val b = 'A' + it % 16
        ShadeGap(a, b, abs(levels[ids.indexOf(a)] - levels[ids.indexOf(b)]).roundToInt())
    }.sortedBy { it.difference }
}

internal fun Design.writtenRows(): List<String> = (1..motif.height).map { writtenLine(it, it, 1) }

internal fun Design.writtenLine(absolute: Int, number: Int, copies: Int): String {
    val row = (absolute - 1) % motif.height + 1
    val left = startsLeft(absolute)
    val direction = if (left) "→" else "←"
    val instructions = if (stitches.isEmpty()) "" else "  ·  " + commands(row, left).directions
    val points = if (catches.isEmpty()) emptyList() else workingRow(row, left).indices.mapNotNull { i -> catches[indexAt(row, i, left)]?.let { "⌁$it@${i + 1}" } }
    val marks = if (points.isEmpty()) "" else "  ·  " + points.joinToString(" ")
    val line = runs(row, left).joinToString("  ") { (id, count) -> "$count$id" } + instructions + marks
    return "$number $direction " + if (copies > 1) "$copies× [ $line ]" else line
}

internal fun Design.differences(other: Design): Design {
    require(motif == other.motif)
    val mask = CharArray(cells.length) { i ->
        val before = other.palette[other.ids.indexOf(other.cells[i])]
        if (before == palette[ids.indexOf(cells[i])]) 'A' else 'B'
    }
    return Design(mask.concatToString(), listOf(-1, -16777216), motif)
}

// A physical round change joins two different rows. Ignore colours not used on both.
internal fun Design.nextRound(row: Int, limit: Int, vertical: Boolean = false): List<Carry> {
    if (flat || row !in 1..motif.height || (row == motif.height && !vertical) || available?.rem(motif.width)?.let { it != 0 } == true) return emptyList()
    val current = workingRow(row)
    val next = workingRow(row % motif.height + 1)
    return ids.mapNotNull { yarn ->
        val last = current.lastIndexOf(yarn)
        val first = next.indexOf(yarn)
        val gap = current.length - 1 - last + first
        if (last >= 0 && first >= 0 && gap > limit) Carry(yarn, last + 1, gap) else null
    }
}

// A catch anchors only the matching yarn. Positions remain in knitting order.
internal fun Design.remaining(row: Int, spans: List<Carry>, seam: Boolean = false): List<Carry> {
    if (catches.isEmpty()) return spans
    val w = workingRow(row).length
    if (w == 0) return emptyList()
    return buildList {
        for (gap in spans) {
            var start = gap.start
            val end = start + gap.length
            for (p in start until end) {
                val target = if (seam && p >= w) row % motif.height + 1 else row
                val pos = if (seam && p >= w) p - w else p % w
                if (catches[indexAt(target, pos)] == gap.yarn) {
                    if (p > start) add(Carry(gap.yarn, if (seam) start else start % w, p - start))
                    start = p + 1
                }
            }
            if (start < end) add(Carry(gap.yarn, if (seam) start else start % w, end - start))
        }
    }
}
