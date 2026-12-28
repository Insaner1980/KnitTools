package com.finnvek.knittools.domain.calculator

import kotlin.math.floor
import kotlin.math.sign

data class Motif(val width: Int = 16, val height: Int = 16) {
    init { require(width in 1..300 && height in 1..400) }

    fun tileIndex(col: Int, row: Int) = (height - 1 - row % height) * width + col % width

    fun fill(cells: String, start: Int, yarn: Char): String {
        val target = cells[start]
        if (target == yarn) return cells
        val result = cells.toCharArray()
        val queue = ArrayDeque<Int>()
        fun visit(i: Int) {
            if (i in result.indices && result[i] == target) {
                result[i] = yarn
                queue.addLast(i)
            }
        }
        visit(start)
        while (queue.isNotEmpty()) {
            val i = queue.removeFirst()
            if (i % width > 0) visit(i - 1)
            if (i % width < width - 1) visit(i + 1)
            visit(i - width)
            visit(i + width)
        }
        return result.concatToString()
    }

    // Chart coordinates start at the upper left. Storage starts at the lower left.
    fun cell(x: Int, y: Int): Int? =
        if (x in 0 until width && y in 0 until height) (height - 1 - y) * width + x else null

    fun trace(x: Float, y: Float, endX: Float, endY: Float, paint: (Int) -> Unit) {
        var col = floor(x).toInt()
        var row = floor(y).toInt()
        val dx = endX - x
        val dy = endY - y
        val sx = dx.sign.toInt()
        val sy = dy.sign.toInt()
        while (true) {
            paint(cell(col, row) ?: break)
            val tx = if (sx == 0) Float.POSITIVE_INFINITY else ((if (sx > 0) col + 1 else col) - x) / dx
            val ty = if (sy == 0) Float.POSITIVE_INFINITY else ((if (sy > 0) row + 1 else row) - y) / dy
            if (minOf(tx, ty) >= 1f) break
            if (tx <= ty) col += sx
            if (ty <= tx) row += sy
        }
        cell(floor(endX).toInt(), floor(endY).toInt())?.let(paint)
    }
}

val northStar = listOf(
    "AAAAAAABBAAAAAAA",
    "ABAAAABBBBAAAABA",
    "AABAABBBBBBAABAA",
    "AAABAAABBAAABAAA",
    "AAAABAABBAABAAAA",
    "AABAAABBBBAAABAA",
    "ABBAABBAABBAABBA",
    "BBBBBBAAAABBBBBB",
).let { (it + it.reversed()).joinToString("") }

// Each contrast stripe steps sideways after two rounds. Rows are stored from the bottom.
internal fun sockBand(): Design {
    val band = buildString {
        for (colour in "BCBD") {
            repeat(2) { append("AA$colour$colour".repeat(4)) }
            repeat(2) { append("$colour${colour}AA".repeat(4)) }
        }
    }
    return Design(band, listOf(0xFFF4E8D4.toInt(), 0xFFBF6563.toInt(),
        0xFFAB3051.toInt(), 0xFF906DA7.toInt()), Motif(16, 16))
}

data class Design(
    val cells: String,
    val palette: List<Int>,
    val motif: Motif,
    val ids: String = "ABCDEFGHIJKLMNOP".take(palette.size),
    val labels: List<String> = List(palette.size) { "" },
    val flat: Boolean = false,
    val fromLeft: Boolean = false,
    val gauge: ChartGauge = ChartGauge(),
    val available: Int? = null,
    val yarns: Map<Char, Long> = emptyMap(),
    val layers: List<InkLayer> = emptyList(),
    val activeLayer: Int = 0,
    val stitches: String = "",
    val catches: Map<Int, Char> = emptyMap(),
    val glossary: List<CustomStitch> = emptyList(),
) {
    fun startsLeft(row: Int) = fromLeft xor (flat && row % 2 == 0)

    fun remove(slot: Int, replacement: Int): Design {
        require(slot in 1..palette.lastIndex && replacement in palette.indices && slot != replacement && palette.size > 2)
        return copy(
            yarns = yarns - ids[slot],
            layers = layers.map { it.copy(cells = it.cells.replace(ids[slot], ids[replacement])) },
            catches = catches.filterValues { it != ids[slot] },
            cells = cells.replace(ids[slot], ids[replacement]),
            ids = ids.removeRange(slot, slot + 1),
            palette = palette.filterIndexed { i, _ -> i != slot },
            labels = labels.filterIndexed { i, _ -> i != slot },
        ).let { if (it.layers.isEmpty()) it.validCatches() else it.stack(it.layers, it.activeLayer) }
    }

    fun reorder(slot: Int, to: Int): Design {
        require(slot in 1..palette.lastIndex && to in 1..palette.lastIndex)
        val order = palette.indices.toMutableList().apply { add(to, removeAt(slot)) }
        return copy(
            ids = order.map { ids[it] }.joinToString(""),
            palette = order.map { palette[it] },
            labels = order.map { labels[it] },
        )
    }
}

class ChartEditing(initial: Design) {
    var design = initial
        private set
    private val past = ArrayDeque<Design>()
    private val future = ArrayDeque<Design>()
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    private fun Design.cost() = 2048 + (cells.length * (1 + layers.size) + stitches.length) * 2 + catches.size * 64

    fun commit(next: Design) {
        if (next == design) return
        // Include both sides of each command, even when strings share storage.
        val limit = 8 * 1024 * 1024
        var bytes = next.cost() + design.cost()
        for (item in past) bytes += 2 * item.cost()
        while (past.isNotEmpty() && (past.size >= 100 || bytes > limit)) {
            bytes -= 2 * past.removeFirst().cost()
        }
        past.addLast(design)
        design = next
        future.clear()
    }

    fun undo() {
        if (!canUndo) return
        future.addLast(design)
        design = past.removeLast()
    }

    fun redo() {
        if (!canRedo) return
        past.addLast(design)
        design = future.removeLast()
    }
}
