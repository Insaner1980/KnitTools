package com.finnvek.knittools.domain.calculator

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

internal enum class Piece { Hat, Sleeve, Mitten, Scarf, Body, Yoke, Sock }

internal data class ShapingPoint(val row: Int, val count: Int)

internal fun measuredCount(raw: String, density: Double?, inches: Boolean): Int? {
    val value = raw.trim().replace(',', '.')
    if (!value.matches(Regex("[0-9]+([.][0-9]+)?")) || density == null) return null
    val mm = (value.toDoubleOrNull() ?: return null) * if (inches) 25.4 else 10.0
    return MeasurementCalculator.countForSize(density, mm)?.roundedCount
}

internal class Placement(
    val source: Design, val piece: Piece, val first: Int, val last: Int,
    val height: Int, val offset: Int, val reflected: Boolean,
    val points: List<ShapingPoint> = emptyList(),
    val centred: Boolean = false,
) {
    init { require(first in 1..300 && last in 1..300 && height in 2..400) }

    private val sections = buildList {
        add(ShapingPoint(1, first))
        if (points.isNotEmpty()) addAll(points)
        else {
            val straight = when (piece) {
                Piece.Hat -> .62
                Piece.Mitten -> .78
                Piece.Sock -> .80
                Piece.Body -> .67
                else -> 0.0
            }
            val group = when (piece) {
                Piece.Hat -> 8
                Piece.Sock, Piece.Mitten -> 4
                else -> 2
            }
            val needed = (abs(last - first) + group - 1) / group
            val start = minOf((straight * (height - 1)).roundToInt() + 1, height - needed)
            if (start > 1 && start < height) add(ShapingPoint(start, first))
        }
        add(ShapingPoint(height, last))
    }

    init {
        require(sections.zipWithNext().all { (a, b) -> b.row > a.row && b.count in 1..300 })
    }

    val counts = buildList {
        add(first)
        for ((a, b) in sections.zipWithNext()) {
            val span = b.row - a.row
            val delta = b.count - a.count
            val spacing = when (piece) {
                Piece.Hat -> 8
                Piece.Sock, Piece.Mitten -> 4
                else -> 2
            }
            val group = when {
                delta == 0 -> 1
                piece == Piece.Yoke && points.isEmpty() -> maxOf(1, (abs(delta) + 3) / 4)
                else -> minOf(spacing, abs(delta))
            }
            val events = minOf(span, maxOf(1, (abs(delta) + group - 1) / group))
            for (step in 1..span) {
                val completed = step * events / span
                // Distribute yoke changes by circumference to avoid a single steep neck decrease.
                if (piece == Piece.Yoke && points.isEmpty()) {
                    add((a.count * (b.count.toDouble() / a.count).pow(completed.toDouble() / events)).roundToInt())
                } else add(a.count + (delta.toDouble() * completed / events).roundToInt())
            }
        }
    }
    val width = counts.max()
    val changes = counts.indices.filter { it > 0 && counts[it] != counts[it - 1] }
    val invalidRow = changes.firstOrNull { row ->
        val old = counts[row - 1]
        val delta = counts[row] - old
        // Pair decreases consume two stitches. Make-one increases use distinct gaps.
        if (delta < 0) -delta > counts[row] else delta >= old
    }?.plus(1)

    fun colour(row: Int, stitch: Int): Char {
        val x = if (reflected) counts[row] - 1 - stitch else stitch
        val origin = if (centred) (counts[row] - source.motif.width).floorDiv(2) else 0
        return source.cells[(row % source.motif.height) * source.motif.width +
            (x - offset - origin).mod(source.motif.width)]
    }

    private fun shape(row: Int, left: Int, symbols: CharArray) {
        val n = counts[row]
        val old = counts[row - 1]
        val increases = n > old
        val amount = abs(n - old)
        for (i in 0 until amount) {
            val pair = amount == 2 && piece in listOf(Piece.Sleeve, Piece.Body, Piece.Scarf)
            val toe = amount == 4 && (piece == Piece.Mitten || piece == Piece.Sock) && n >= if (increases) 12 else 8
            val position = when {
                pair && n >= 4 -> if (i == 0) 1 else n - 2
                toe -> when (i) { 0 -> 1; 1 -> n / 2 - 2; 2 -> n / 2 + 1; else -> n - 2 }
                increases -> ((i + 1) * old / (amount + 1)) + i
                else -> (2 * i + 1) * n / (2 * amount)
            }
            val leftHalf = if (toe) i % 2 == 0 else position < n / 2
            val op = when {
                increases -> if (leftHalf) Operation.RaiseLeft else Operation.RaiseRight
                piece == Piece.Hat -> Operation.Right
                leftHalf -> Operation.Right
                else -> Operation.Left
            }
            val col = if (reflected) n - 1 - position else position
            symbols[row * width + left + col] = if (reflected) op.mirror().glyph else op.glyph
        }
    }

    fun template(shaped: Boolean = false): Design {
        require(!shaped || invalidRow == null)
        val cells = CharArray(width * height) { 'A' }
        val symbols = CharArray(width * height) { '-' }
        for (row in counts.indices) {
            val left = (width - counts[row] + if (reflected) 1 else 0) / 2
            repeat(counts[row]) { j ->
                val i = row * width + left + j
                cells[i] = colour(row, j)
                symbols[i] = 'K'
            }
            if (shaped && row > 0) shape(row, left, symbols)
        }
        return source.visibleCopy().copy(motif = Motif(width, height), cells = cells.concatToString(),
            stitches = if (changes.isEmpty()) "" else symbols.concatToString(),
            flat = piece == Piece.Scarf, available = null)
    }
}
