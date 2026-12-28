package com.finnvek.knittools.domain.calculator

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Symmetry { None, Across, Up, Four, Six, Eight }
enum class Brush { Free, Line, Box, Oval, Diamond }

internal fun Motif.stroke(
    cells: CharArray, index: Int, id: Char, symmetry: Symmetry,
) {
    val x = index % width
    val y = index / width
    fun place(col: Int, row: Int) {
        if (col in 0 until width && row in 0 until height) cells[row * width + col] = id
    }
    fun four(col: Int, row: Int) {
        place(col, row)
        place(width - 1 - col, row)
        place(col, height - 1 - row)
        place(width - 1 - col, height - 1 - row)
    }
    cells[index] = id
    when (symmetry) {
        Symmetry.None -> Unit
        Symmetry.Across -> place(width - 1 - x, y)
        Symmetry.Up -> place(x, height - 1 - y)
        Symmetry.Four -> four(x, y)
        Symmetry.Eight -> {
            require(width == height)
            four(x, y)
            four(y, x)
        }
        Symmetry.Six -> {
            require(width == height)
            val c = (width - 1) / 2.0
            for (i in 1..5) {
                val a = i * Math.PI / 3
                place((c + (x - c) * cos(a) - (y - c) * sin(a)).roundToInt(),
                    (c + (x - c) * sin(a) + (y - c) * cos(a)).roundToInt())
            }
        }
    }
}

internal fun Motif.shape(start: Int, end: Int, brush: Brush, draw: (Int) -> Unit) {
    val area = Region.between(this, start, end)
    if (brush == Brush.Line || area.width == 1 || area.height == 1) {
        trace(start % width + .5f, height - 1 - start / width + .5f,
            end % width + .5f, height - 1 - end / width + .5f, draw)
        return
    }
    for (dy in 0 until area.height) {
        val y = abs(2.0 * dy + 1 - area.height) / area.height
        for (dx in 0 until area.width) {
            val x = abs(2.0 * dx + 1 - area.width) / area.width
            val inside = when (brush) {
                Brush.Oval -> x * x + y * y <= 1
                Brush.Diamond -> x + y <= 1 || dx in (area.width - 1) / 2..area.width / 2 ||
                    dy in (area.height - 1) / 2..area.height / 2
                else -> true
            }
            if (inside) draw((area.y + dy) * width + area.x + dx)
        }
    }
}

// One coordinate map keeps every visible and hidden plane in registration.
// A multi-cell stitch can only move as a whole.
internal fun Design.remap(size: Motif, source: (Int, Int) -> Int?): Design {
    val indices = IntArray(size.width * size.height) { source(it % size.width, it / size.width) ?: -1 }
    fun plane(s: String, empty: Char = 'A') = CharArray(indices.size) { s.getOrNull(indices[it]) ?: empty }.concatToString()
    val ops = if (stitches.isEmpty()) "" else plane(stitches, 'K')
    val next = copy(
        motif = size, cells = plane(cells), layers = layers.map { it.copy(cells = plane(it.cells)) },
        stitches = ops, catches = if (catches.isEmpty()) emptyMap() else buildMap {
            for ((i, prev) in indices.withIndex()) catches[prev]?.let { put(i, it) }
        },
    )
    for (i in ops.indices) {
        val original = indices[i]
        if (original < 0) continue
        if (ops[i] == '.') {
            require(i % size.width != 0 && indices[i - 1] == original - 1)
        } else {
            val span = symbol(ops[i]).span
            require(i % size.width + span <= size.width && (1 until span).all { indices[i + it] == original + it })
        }
    }
    return next.validCatches()
}

internal fun Design.turn() = remap(Motif(motif.height, motif.width)) { x, y ->
    x * motif.width + motif.width - 1 - y
}

internal fun Design.shift(dx: Int, dy: Int) = remap(motif) { x, y ->
    (y - dy).mod(motif.height) * motif.width + (x - dx).mod(motif.width)
}

internal fun Design.mirroredPiece(): Design {
    val mirrored = copy(stitches = "").remap(motif) { x, y -> (y + 1) * motif.width - x - 1 }
    return mirrored.copy(stitches = if (stitches.isEmpty()) "" else mirrorStitches().stitches)
}

internal fun Design.splice(column: Boolean, position: Int, insert: Boolean): EditResult {
    val w = motif.width
    val h = motif.height
    val delta = if (insert) 1 else -1
    val size = if (column) Motif(w + delta, h) else Motif(w, h + delta)
    require(position in 0 until (if (column) w else h) + if (insert) 1 else 0)
    val next = remap(size) { x, y ->
        val at = if (column) x else y
        val shift = if (at < position) 0 else -delta
        if (at == position && insert) null
        else if (column) y * w + x + shift else (y + shift) * w + x
    }
    val lost = if (insert) 0 else cells.indices.count { i ->
        (if (column) i % w else i / w) == position &&
            hasContent(i)
    }
    return EditResult(next, lost)
}

internal fun Design.swapGround(slot: Int): Design {
    val palette = this.palette.toMutableList()
    palette[0] = palette[slot].also { palette[slot] = palette[0] }
    val labels = this.labels.toMutableList()
    labels[0] = labels[slot].also { labels[slot] = labels[0] }
    val yarns = this.yarns.mapKeys { (id, _) ->
        when (id) {
            ids[0] -> ids[slot]
            ids[slot] -> ids[0]
            else -> id
        }
    }
    return copy(palette = palette, labels = labels, yarns = yarns)
}
