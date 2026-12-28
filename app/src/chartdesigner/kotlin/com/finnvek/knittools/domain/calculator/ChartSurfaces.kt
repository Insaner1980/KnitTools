package com.finnvek.knittools.domain.calculator

data class InkLayer(val name: String, val cells: String, val visible: Boolean = true, val locked: Boolean = false)

// The ground slot is transparent on every sheet. The ground colour fills the composite.
internal fun Design.stack(sheets: List<InkLayer>, active: Int): Design {
    require(sheets.size in 1..6 && active in sheets.indices)
    val image = CharArray(cells.length) { 'A' }
    for (sheet in sheets) {
        require(sheet.cells.length == image.size)
        if (sheet.visible) for (i in image.indices) if (sheet.cells[i] != 'A') image[i] = sheet.cells[i]
    }
    return copy(cells = image.concatToString(), layers = sheets, activeLayer = active).validCatches()
}

internal val Design.ink get() = layers.getOrNull(activeLayer)?.cells ?: cells
internal val Design.writable get() = layers.getOrNull(activeLayer)?.let { it.visible && !it.locked } ?: true
internal fun Design.paintInk(value: String): Design {
    if (!writable) return this
    if (layers.isEmpty()) return copy(cells = value).validCatches()
    val sheets = layers.toMutableList()
    sheets[activeLayer] = sheets[activeLayer].copy(cells = value)
    return stack(sheets, activeLayer)
}

internal fun Design.validCatches(): Design {
    if (catches.isEmpty()) return this
    val rows = IntArray(motif.height)
    val valid = catches.filter { (i, yarn) ->
        if (i !in cells.indices || yarn !in ids || cells[i] == yarn) return@filter false
        val row = i / motif.width
        if (rows[row] == 0) {
            for (p in row * motif.width until (row + 1) * motif.width) rows[row] = rows[row] or (1 shl (cells[p] - 'A'))
        }
        rows[row] and (1 shl (yarn - 'A')) != 0
    }
    return if (valid.size == catches.size) this else copy(catches = valid)
}

internal fun Design.indexAt(row: Int, position: Int, left: Boolean = startsLeft(row)): Int {
    val first = (row - 1) * motif.width
    if (stitches.isEmpty()) return first + if (left) position else motif.width - 1 - position
    var remaining = position
    for (step in 0 until motif.width) {
        val i = first + if (left) step else motif.width - 1 - step
        if (stitches[i] != '-' && remaining-- == 0) return i
    }
    error("Stitch outside worked row")
}

internal fun Design.visibleCopy() = copy(layers = emptyList(), activeLayer = 0, stitches = "", catches = emptyMap(), glossary = emptyList())

// Each command is an instruction as worked, including on wrong-side rows.
// A continuation occupies a cell but is never a second command.
sealed interface StitchSpec {
    val glyph: Char
    val label: String
    val uses: Int
    val makes: Int
    val span: Int
    fun mirror(): StitchSpec
}

data class CustomStitch(
    override val glyph: Char,
    override val label: String,
    override val uses: Int,
    override val makes: Int,
    override val span: Int,
    val explanation: String,
) : StitchSpec {
    init {
        require(glyph in allowed && label.length in 1..10 && label.none { it.isWhitespace() || it.isISOControl() })
        require(explanation.isNotBlank() && explanation.length <= 80 && explanation.none { it.isISOControl() })
        require(uses in 0..16 && makes in 0..16 && span in 1..8)
    }

    // No handedness is inferred for a user-defined instruction.
    override fun mirror() = this
    companion object {
        val allowed = ("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz" +
            "+*^=!?~#").filter { c -> Operation.entries.none { it.glyph == c } }
    }
}

internal val Design.symbols: List<StitchSpec> get() = Operation.entries + glossary
internal fun Design.symbol(c: Char): StitchSpec = glossary.firstOrNull { it.glyph == c } ?: Operation.read(c)

enum class Operation(override val glyph: Char, override val label: String, override val uses: Int = 1,
    override val makes: Int = 1, override val span: Int = 1) : StitchSpec {
    Knit('K', "K"), Purl('P', "P"), Over('O', "YO", 0), Slip('S', "sl1"),
    Right('/', "k2tog", 2), Left('\\', "SSK", 2), Centre('V', "CDD", 3),
    RaiseLeft('L', "M1L", 0), RaiseRight('R', "M1R", 0), Absent('-', "Ø", 0, 0),
    CableFront('F', "C4F", 4, 4, 4), CableBack('B', "C4B", 4, 4, 4),
    BriocheKnit('k', "brk"), BriochePurl('p', "brp"), SlipOver('s', "sl1yo"), KnitBack('T', "ktbl");

    override fun mirror(): Operation = when (this) {
        Right -> Left
        Left -> Right
        RaiseLeft -> RaiseRight
        RaiseRight -> RaiseLeft
        CableFront -> CableBack
        CableBack -> CableFront
        else -> this
    }

    companion object {
        private val lookup = entries.associateBy { it.glyph }
        fun read(c: Char) = requireNotNull(lookup[c])
    }
}

internal data class StitchRow(val input: Int, val output: Int, val directions: String)

internal fun Design.commands(row: Int, left: Boolean = startsLeft(row)): StitchRow {
    require(row in 1..motif.height && stitches.length == cells.length)
    val ops = mutableListOf<StitchSpec>()
    var col = 0
    var used = 0
    var made = 0
    while (col < motif.width) {
        val i = (row - 1) * motif.width + col
        val op = symbol(stitches[i])
        require(col + op.span <= motif.width && (1 until op.span).all { stitches[i + it] == '.' })
        if (op != Operation.Absent) ops.add(op)
        used += op.uses
        made += op.makes
        col += op.span
    }
    if (!left) ops.reverse()
    val text = buildList {
        var start = 0
        for (i in 1..ops.size) {
            if (i == ops.size || ops[i] != ops[start]) {
                val n = i - start
                add(if (n == 1) ops[start].label else "$n×${ops[start].label}")
                start = i
            }
        }
    }.joinToString(", ")
    return StitchRow(used, made, text)
}

internal fun Design.putStitch(i: Int, op: StitchSpec): Design? {
    if (op is CustomStitch && op !in glossary) return null
    if (i !in cells.indices || i % motif.width + op.span > motif.width) return null
    val grid = stitches.ifEmpty { "K".repeat(cells.length) }.toCharArray()
    if (grid[i] == '.') return null
    val old = symbol(grid[i])
    if ((old.span until op.span).any { grid[i + it] != 'K' && grid[i + it] != '-' }) return null
    grid[i] = op.glyph
    for (k in 1 until maxOf(old.span, op.span)) grid[i + k] = if (k < op.span) '.' else 'K'
    return copy(stitches = grid.concatToString())
}

internal fun Design.mirrorStitches(): Design {
    val next = CharArray(stitches.length) { '.' }
    for (i in stitches.indices) {
        if (stitches[i] == '.') continue
        val op = symbol(stitches[i])
        val col = i % motif.width
        next[i - col + motif.width - col - op.span] = op.mirror().glyph
    }
    return copy(stitches = next.concatToString())
}

internal fun Design.unbalanced(): List<Int> {
    if (stitches.isEmpty()) return emptyList()
    val counts = (1..motif.height).map { commands(it) }
    return (2..motif.height).filter { counts[it - 1].input != counts[it - 2].output }
}

internal data class YarnEstimate(val count: Long, val grams: Double, val upper: Double)

internal fun Design.estimate(count: Int, weight: Double, allowance: Double, times: Int): Map<Char, YarnEstimate>? {
    if (count <= 0 || weight !in .000001..100000.0 || allowance !in 0.0..100.0 ||
        times !in 1..10000 || stitches.any { it !in "K-LR/\\" }) return null
    val unit = if (available == null) this else unitDesign()
    val fit = ChartFit(unit.motif.width, available ?: motif.width)
    if (fit.remainder != 0) return null
    val counts = unit.cells.filterIndexed { i, _ -> unit.stitches.getOrNull(i) != '-' }.groupingBy { it }.eachCount()
    if (counts.isEmpty()) return null
    return counts.mapValues { (_, n) ->
        val total = n.toLong() * fit.count * times
        val grams = total * weight / count
        YarnEstimate(total, grams, grams * (1 + allowance / 100))
    }
}
