package com.finnvek.knittools.domain.calculator

import kotlin.math.abs

// The location is a visual clue, not a reconstruction of the hidden strands.
internal data class FabricMark(val index: Int, val symbol: Operation, val score: Int)

internal fun FabricSample.structures(active: () -> Unit = {}): List<FabricMark> {
    val m = design.motif
    val scale = reference.width / m.width
    if (!hasDetail || scale < 6 || m.width < 2 || m.height < 2) return emptyList()
    return findStructures(m, scale, structureLight(active), active)
}

// Build a separate luminance plane. Neither yarn sampling nor the source overlay
// should see a contrast adjustment made for reading stitches.
internal fun FabricSample.structureLight(active: () -> Unit = {}): IntArray {
    val scale = reference.width / design.motif.width
    val w = reference.width
    val h = reference.height
    val light = IntArray(w * h)
    for (i in light.indices) {
        if (i % w == 0) active()
        val p = reference.pixels[i]
        light[i] = ((p shr 16 and 255) * 3 + (p shr 8 and 255) * 6 + (p and 255)) / 10
    }
    // Estimate the 2nd and 98th percentiles over overlapping eight-stitch
    // windows. Interpolate between their centres to avoid grid seams.
    val block = scale * 4
    val nx = (w + block - 1) / block
    val ny = (h + block - 1) / block
    val low = IntArray(nx * ny)
    val high = IntArray(nx * ny)
    val histogram = IntArray(256)
    fun percentile(target: Int): Int {
        var count = 0
        for (i in histogram.indices) {
            count += histogram[i]
            if (count > target) return i
        }
        return 255
    }
    for (by in 0 until ny) for (bx in 0 until nx) {
        active()
        histogram.fill(0)
        val x0 = (bx * block - block / 2).coerceAtLeast(0)
        val x1 = minOf(w, bx * block + block + block / 2)
        val y0 = (by * block - block / 2).coerceAtLeast(0)
        val y1 = minOf(h, by * block + block + block / 2)
        val n = (x1 - x0) * (y1 - y0)
        for (y in y0 until y1) for (x in x0 until x1) histogram[light[y * w + x]]++
        low[by * nx + bx] = percentile(n / 50)
        high[by * nx + bx] = percentile(n - 1 - n / 50)
    }
    fun level(grid: IntArray, x: Int, y: Int): Int {
        val x0 = (x - block / 2).coerceAtLeast(0)
        val y0 = (y - block / 2).coerceAtLeast(0)
        val a = x0 / block
        val b = minOf(nx - 1, a + 1)
        val c = y0 / block
        val d = minOf(ny - 1, c + 1)
        val u = x0 % block
        val v = y0 % block
        val top = grid[c * nx + a] * (block - u) + grid[c * nx + b] * u
        val bottom = grid[d * nx + a] * (block - u) + grid[d * nx + b] * u
        return (top * (block - v) + bottom * v) / (block * block)
    }
    for (y in 0 until h) {
        active()
        for (x in 0 until w) {
            val i = y * w + x
            val top = level(high, x, y)
            val base = level(low, x, y)
            val floor = maxOf(0, base - 25)
            val range = top - floor
            if (range > 40) light[i] = ((light[i] - floor) * 225 / range.coerceIn(90, 245)).coerceIn(0, 255)
        }
    }
    return light
}

private fun FabricSample.findStructures(
    m: Motif, scale: Int, light: IntArray, active: () -> Unit,
): List<FabricMark> {
    val w = reference.width
    val h = reference.height
    fun mean(x: Int, y: Int): Int {
        val i = y * w + x
        return (light[i] + light[i + 1] + light[i + w] + light[i + w + 1]) / 4
    }
    // Deep valleys between ordinary knit columns can also look like holes.
    var across = 0L
    var down = 0L
    for (y in 2 until h) {
        active()
        for (x in 2 until w) {
            val i = y * w + x
            across += abs(light[i] - light[i - 2])
            down += abs(light[i] - light[i - 2 * w])
        }
    }
    val openings = across * 10 in (down * 8)..(down * 11)
    // Strong parallel ridges can mimic wide openings. Keep the wide search
    // when a dark backing is visible across a substantial part of the crop.
    val average = light.average().toInt()
    // Pale, open lace can have a directional mesh with narrow, dark gaps.
    val smallEyelets = openings || (average > 145 && across * 10 in (down * 8)..(down * 14))
    val ridges = !openings && minOf(across, down) >= light.size * 30L && light.count { it < 32 } < light.size / 12
    val textured = minOf(across, down) >= light.size * 18L
    // A compact opening has a relatively uniform core and yarn all around it.
    // Test both dark and light backgrounds and tolerate a small grid offset.
    val ring = intArrayOf(5,0, 4,3, 3,4, 0,5, -3,4, -4,3, -5,0, -4,-3, -3,-4, 0,-5, 3,-4, 4,-3)
    fun eye(x: Int, y: Int, wide: Boolean): Int {
        val low = minOf(mean(x-2,y-2),mean(x,y-2),mean(x-2,y),mean(x,y))
        val high = maxOf(mean(x-2,y-2),mean(x,y-2),mean(x-2,y),mean(x,y))
        if (high - low > 45) return 0
        // Thin lace over a mid-tone backing has less contrast. Only accept
        // a smooth core that stands out against the surrounding fabric.
        val midtone = high > maxOf(75, average - 85) && low < 200
        if (midtone && (!openings || low < average + 30 || high - low > 16)) return 0
        var dark = 0
        var bright = 0
        var sum = 0
        for (k in ring.indices step 2) {
            val dx = if (wide) ring[k] * 8 / 5 else ring[k]
            val dy = if (wide) ring[k+1] * 8 / 5 else ring[k+1]
            val value = mean(x - 1 + dx, y - 1 + dy)
            if (value >= high + 22) dark++
            if (value <= low - 22) bright++
            sum += value
        }
        if (maxOf(dark, bright) < 10) return 0
        val contrast = sum / 12 - (high + low) / 2
        var near = 0
        for (dy in -6..6 step 3) for (dx in -6..6 step 3) {
            val value = light[(y + dy).coerceIn(0, h-1) * w + (x+dx).coerceIn(0, w-1)]
            if (if (contrast > 0) value < high + 18 else value > low - 18) near++
        }
        if (if (wide) near !in 9..21 else near !in 2..9) return 0
        val penalty = if (contrast < 0 && low < 200 && average < 80) 15 else 0
        return abs(contrast) - (high - low) / 2 - penalty
    }
    // At high stitch densities the visible gap can be only two pixels wide.
    // Require a uniform core and a closed ring, so a single noisy pixel cannot qualify.
    fun tinyEye(x: Int, y: Int): Int {
        val i = y * w + x
        val low = minOf(light[i], light[i + 1], light[i + w], light[i + w + 1])
        val high = maxOf(light[i], light[i + 1], light[i + w], light[i + w + 1])
        if (high - low > 24) return 0
        val dark = high < 65
        if (!dark && low < 190) return 0
        var strength = 0
        for (k in ring.indices step 2) {
            val value = mean(x + ring[k] * 3 / 5, y + ring[k + 1] * 3 / 5)
            val delta = if (dark) value - high else low - value
            if (delta < 70) return 0
            strength += delta
        }
        return (strength / 12).takeIf { it >= 140 } ?: 0
    }

    // Measure coherent diagonal fibres across several stitches. Vertical columns,
    // horizontal ridges and isolated high-contrast edges have little support.
    fun cable(x: Int, y: Int, step: Int): Int {
        var energy = 0L
        var cross = 0L
        var votes = 0
        for (dy in -scale..scale step 2) {
            var row = 0
            var power = 0
            for (dx in -scale..scale step 2) {
                val gx = mean(x + dx + step, y + dy) - mean(x + dx - step, y + dy)
                val gy = mean(x + dx, y + dy + step) - mean(x + dx, y + dy - step)
                row -= 2 * gx * gy
                power += gx * gx + gy * gy
            }
            if (abs(row) * 2 > power) votes += if (row > 0) 1 else -1
            energy += power
            cross += row
        }
        if (energy < 90L * scale * scale || abs(votes) * 3 < scale) return 0
        return (cross * 100 / energy).toInt()
    }
    // Check both fine fibres and the larger crossing. Strong highlights or
    // shadows on a single strand can otherwise resemble a cable or an eyelet.
    var broad = 0
    var diagonal = 0
    val raw = mutableListOf<FabricMark>()
    for (r in 0 until m.height) {
        active()
        for (c in 0 until m.width) {
            val x = c * scale + scale / 2
            val y = r * scale + scale / 2
            val i = m.tileIndex(c, r)
            var hole = 0
            val radius = minOf(4, scale / 2 - 1)
            for (px in x - radius..x + radius step 2) for (py in y - radius..y + radius step 2) {
                if (smallEyelets && px in 6..w-6 && py in 6..h-6) hole = maxOf(hole, eye(px, py, false))
                if (!ridges && px in 9..w-9 && py in 9..h-9) hole = maxOf(hole, eye(px, py, true) - 25)
            }
            if (hole < 70 && scale <= 12) {
                for (px in x-2..x+1) for (py in y-2..y+1)
                    if (px in 3..w-5 && py in 3..h-5) hole = maxOf(hole, tinyEye(px, py))
            }
            if (hole >= 70) raw += FabricMark(i, Operation.Over, hole)
            if (c + 4 <= m.width && r in 1 until m.height - 1) {
                val centre = x + scale + scale / 2
                val angle = cable(centre, y, minOf(2, scale / 2 - 2))
                val wide = if (scale < 10) angle else cable(centre, y, minOf(5, scale / 2 - 2))
                broad = maxOf(broad, abs(wide))
                diagonal = maxOf(diagonal, abs(angle))
                if (abs(angle) >= 40) raw += FabricMark(i,
                    if (angle > 0) Operation.CableFront else Operation.CableBack, abs(angle))
            }
        }
    }
    // Regular garter ridges cast the same shadow at each stitch. Compare
    // horizontal neighbours over a range of offsets before calling it lace.
    fun repeatedShadows(): Boolean {
        for (gap in scale / 2..minOf(scale * 2, w / 3)) {
            active()
            var cross = 0L
            var power = 0L
            for (y in 0 until h step 2) for (x in gap until w step 2) {
                val i = y * w + x
                val left = light[i - gap] - average
                val right = light[i] - average
                cross += 2 * left * right
                power += left * left + right * right
            }
            if (cross * 100 > power * 55) return true
        }
        return false
    }
    if (raw.count { it.symbol == Operation.Over } > 1 && repeatedShadows()) {
        raw.removeAll { it.symbol == Operation.Over && it.score < 150 }
    }
    if (diagonal < 44 && openings) raw.removeAll { it.symbol == Operation.Over && it.score < 120 }
    val holes = raw.count { it.symbol == Operation.Over }
    if (holes > maxOf(1, m.width * m.height / 5)) raw.removeAll { it.symbol == Operation.Over }
    val taken = BooleanArray(m.width * m.height)
    val isolated = raw.sortedByDescending { it.score }.filter { mark ->
        val i = mark.index
        if (mark.symbol == Operation.Over) true
        else if (taken[i]) false else {
            val x = i % m.width
            val y = i / m.width
            for (r in maxOf(0, y-2)..minOf(m.height-1, y+2))
                for (c in maxOf(0,x-3)..minOf(m.width-1,x+3)) taken[r*m.width+c] = true
            true
        }
    }
    // A slanted edge on open lace is poor evidence of a cable.
    val visible = if (holes > 0 && isolated.size <= holes * 3 && isolated.any { it.symbol == Operation.Over })
        isolated.filter { it.symbol == Operation.Over } else isolated
    val cables = visible.count { it.symbol != Operation.Over }
    val cableSupport = broad >= 32 && ((textured || average > 110) && cables >= 3 ||
        textured && (cables > 1 || openings && holes == 0))
    return visible.filter {
        if (it.symbol == Operation.Over) it.score >= 110 || holes > 1 && holes * 2 >= cables
        else cableSupport
    }.take(256).sortedBy { it.index }
}

// Mark the opening and its compensating decrease in one edit. Never overwrite
// another accepted mark, wrap a row or leave half of a cable in the chart.
internal fun Design.acceptMark(mark: FabricMark, opposite: Boolean): Design? {
    val i = mark.index
    if (i !in cells.indices || (stitches.isNotEmpty() && stitches[i] != 'K')) return null
    if (mark.symbol == Operation.Over) {
        val j = i + if (opposite) -1 else 1
        if (j !in cells.indices || j / motif.width != i / motif.width ||
            (stitches.isNotEmpty() && stitches[j] != 'K')) return null
        return putStitch(i, Operation.Over)?.putStitch(j, if (opposite) Operation.Right else Operation.Left)
    }
    if (mark.symbol != Operation.CableFront && mark.symbol != Operation.CableBack) return null
    return putStitch(i, if (opposite) mark.symbol.mirror() else mark.symbol)
}
