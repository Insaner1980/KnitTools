package com.finnvek.knittools.domain.calculator

import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.MainCounterLabelType

internal data class ChartPosition(val row: Int, val pass: Int, val left: Boolean)

internal data class ChartSection(val first: Int, val repeats: Int, val mapping: String) {
    val manualOnly get() = mapping.startsWith("manual/")

    fun last(height: Int) = first.toLong() + repeats.toLong() * height - 1

    fun fits(height: Int) = first > 0 && repeats > 0 && last(height) <= Int.MAX_VALUE

    fun position(completed: Int, design: Design): ChartPosition? {
        val height = design.motif.height
        val offset = completed.toLong() + 1 - first
        if (manualOnly || !fits(height) || offset !in 0L until repeats.toLong() * height) return null
        return ChartPosition((offset % height).toInt() + 1, (offset / height).toInt() + 1, design.startsLeft(offset.toInt() + 1))
    }
}

internal fun Design.mapping(project: CounterProject, manual: Boolean = false) =
    (if (manual) "manual/" else "") + "${motif.width}x${motif.height}/$flat/$fromLeft/${project.mainCounterLabelType}/${project.mainCounterCustomLabel.orEmpty()}"

internal val CounterProject.standardUnit get() =
    mainCounterLabelType == MainCounterLabelType.ROWS || mainCounterLabelType == MainCounterLabelType.ROUNDS

internal fun Design.runs(row: Int, left: Boolean): List<Pair<Char, Int>> {
    val ordered = workingRow(row, left)
    return buildList {
        var first = 0
        for (i in 1..ordered.length) {
            if (i == ordered.length || ordered[i] != ordered[first]) {
                add(ordered[first] to (i - first))
                first = i
            }
        }
    }
}

internal data class StitchCue(val repeat: Int, val repeats: Int, val yarn: Char?, val remaining: Int)

internal fun Design.stitchCue(row: Int, left: Boolean, done: Int, total: Int?): StitchCue? {
    if (total == null || total <= 0 || available != total || total % motif.width != 0 ||
        row !in 1..motif.height || done !in 0..total) return null
    val repeats = total / motif.width
    if (done == total) return StitchCue(repeats, repeats, null, 0)
    val offset = done % motif.width
    fun at(i: Int) = cells[(row - 1) * motif.width + if (left) i else motif.width - 1 - i]
    val id = at(offset)
    var end = offset + 1
    while (end < motif.width && at(end) == id) end++
    return StitchCue(done / motif.width + 1, repeats, id, end - offset)
}
