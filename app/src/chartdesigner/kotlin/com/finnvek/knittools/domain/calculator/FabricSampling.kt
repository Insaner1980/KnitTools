package com.finnvek.knittools.domain.calculator

import kotlin.math.*

internal data class FabricSample(val design: Design, val uncertain: Set<Int>, val reference: ChartPixels, val hasDetail: Boolean = true)

// Infer a repeat only from confirmed colours. Never replace a reviewed stitch.
// A matching phase needs at least two independent votes and no disagreement.
internal fun Design.repeatCorrections(pending: Set<Int>, active: () -> Unit = {}): Map<Int, Char> {
    if (pending.isEmpty()) return emptyMap()
    val unknown = BooleanArray(cells.length)
    for (i in pending) unknown[i] = true
    val suggestions = CharArray(cells.length)
    fun scan(length: Int, lines: Int, stride: Int, nextLine: Int) {
        for (period in 1..length / 3) {
            active()
            var evidence = 0
            var first = ' '
            var varied = false
            var conflict = false
            for (line in 0 until lines) {
                val start = nextLine * line
                for (offset in period until length) {
                    val i = start + offset * stride
                    val prev = i - period * stride
                    if (unknown[i] || unknown[prev]) continue
                    if (cells[i] != cells[prev]) {
                        conflict = true
                        break
                    }
                    if (evidence++ == 0) first = cells[i] else if (cells[i] != first) varied = true
                }
                if (conflict) break
            }
            if (conflict || !varied || evidence < maxOf(4, lines * (length - period) / 2)) continue
            for (line in 0 until lines) {
                active()
                for (phase in 0 until period) {
                    val start = nextLine * line + phase * stride
                    var votes = 0
                    var value = ' '
                    for (n in phase until length step period) {
                        val i = start + (n - phase) * stride
                        if (!unknown[i]) {
                            if (votes > 0 && value != cells[i]) { votes = -1; break }
                            votes++
                            value = cells[i]
                        }
                    }
                    if (votes < 2) continue
                    for (n in phase until length step period) {
                        val i = start + (n - phase) * stride
                        if (unknown[i]) {
                            if (suggestions[i].code == 0) suggestions[i] = value
                            else if (suggestions[i] != value) suggestions[i] = '?'
                        }
                    }
                }
            }
            break
        }
    }
    scan(motif.width, motif.height, 1, motif.width)
    scan(motif.height, motif.width, motif.width, 1)
    return buildMap {
        for (i in pending) if (suggestions[i] in ids && cells[i] != suggestions[i]) put(i, suggestions[i])
    }
}

private fun ChartPixels.pick(crop: Crop, u: Double, v: Double): Int {
    val x = (width * (crop.left + crop.x(u, v) * (crop.right - crop.left)) / 100).toInt()
    val y = (height * (crop.top + crop.y(u, v) * (crop.bottom - crop.top)) / 100).toInt()
    return pixels[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
}

// Search for a common spacing of recurring ridges. Low-contrast and non-periodic
// profiles have no reliable count. The owner always sees and can override a guess.
internal fun ChartPixels.lattice(crop: Crop, active: () -> Unit = {}): Motif? {
    fun count(across: Boolean): Int? {
        val extent = if (across) width * (crop.right - crop.left) else height * (crop.bottom - crop.top)
        val n = minOf(768, extent / 100)
        if (n < 16) return null
        val weights = DoubleArray(n)
        repeat(48) { j ->
            active()
            val t = (j + .5) / 48
            var previous = 0
            for (i in 0 until n) {
                val p = (i + .5) / n
                val c = if (across) pick(crop, p, t) else pick(crop, t, p)
                if (i > 0) weights[i] += sqrt(distance(c, previous).toDouble())
                previous = c
            }
        }
        weights[0] = (weights[1] + weights.last()) / 2
        val mean = weights.average()
        val energy = weights.sumOf { (it - mean).pow(2) }
        if (energy < n * 48.0 * 48.0) return null
        var best = .13
        var result: Int? = null
        for (k in 3..n / 4) {
            active()
            val angle = 2 * PI * k / n
            var x = 0.0
            var y = 0.0
            for (i in weights.indices) {
                x += cos(i * angle) * (weights[i] - mean)
                y += sin(i * angle) * (weights[i] - mean)
            }
            val strength = 2 * (x * x + y * y) / (n * energy)
            // A local blemish can make a harmonic slightly stronger than the actual
            // grid. Require a clear gain before subdividing an established period.
            val fundamental = result
            val threshold = if (fundamental != null && k % fundamental == 0) best * 1.20 else best
            if (strength > threshold + 1e-9) {
                best = strength
                result = k
            }
        }
        return result
    }
    return Motif(count(true) ?: return null, count(false) ?: return null)
}

internal fun ChartPixels.fabric(size: Motif, crop: Crop, slots: Int, active: () -> Unit = {}): FabricSample {
    // Rectify once. Use the two legs and centre of the V, avoiding cell boundaries.
    val scale = minOf(16, 1600 / size.width, 1600 / size.height)
    val w = size.width * scale
    val h = size.height * scale
    val data = IntArray(w * h)
    for (y in 0 until h) {
        active()
        for (x in 0 until w) data[y * w + x] = pick(crop, (x + .5) / w, (y + .5) / h)
    }
    val ref = ChartPixels(w, h, data)
    val xs = doubleArrayOf(.30,.70,.38,.62,.40,.60,.50,.50,.50,.44,.56,.44,.56)
    val ys = doubleArrayOf(.30,.30,.42,.42,.60,.60,.69,.50,.36,.44,.44,.56,.56)
    val tile = IntArray(size.width * size.height)
    val probes = IntArray(xs.size)
    fun sample(i: Int) {
        val start = i / size.width * scale * w + i % size.width * scale
        for (j in probes.indices) probes[j] = data[start + (ys[j] * scale).toInt() * w + (xs[j] * scale).toInt()]
    }
    for (i in tile.indices) {
        if (i % size.width == 0) active()
        sample(i)
        tile[i] = probes.minBy { a -> probes.sumOf { b -> sqrt(distance(a, b).toDouble()) } }
    }
    val colours = ChartPixels(size.width, size.height, tile, yarn = true)
    val chart = colours.convert(size, Crop(), slots, true, active)
    val uncertain = mutableSetOf<Int>()
    for (i in tile.indices) {
        if (i % size.width == 0) active()
        sample(i)
        val index = size.tileIndex(i % size.width, i / size.width)
        val slot = chart.cells[index] - 'A'
        val error = colours.distance(tile[i], chart.palette[slot])
        val second = chart.palette.indices.filter { it != slot }.minOf { colours.distance(tile[i], chart.palette[it]) }
        if (error * 2 >= second || probes.count { colours.nearest(it, chart.palette) == slot } < 10 ||
            scale > minOf(width * (crop.right - crop.left) / 100 / size.width,
                height * (crop.bottom - crop.top) / 100 / size.height) * 4)
            uncertain += size.tileIndex(i % size.width, i / size.width)
    }
    // A six-pixel pitch still leaves room for a two-pixel core and its rim.
    // Test the source pitch before resampling, allowing half a pixel of rounding.
    val detail = width * (crop.right - crop.left) >= 550 * size.width &&
        height * (crop.bottom - crop.top) >= 550 * size.height
    return FabricSample(chart, uncertain, ref, detail)
}

// Compare interior colour consistency on the same bounded sample of cells.
// A small move needs a measurable improvement. Never infer the motif from neighbours.
internal fun ChartPixels.align(size: Motif, crop: Crop, active: () -> Unit = {}): Crop {
    require(crop.corners.size == 8)
    val nx = minOf(size.width, 28)
    val ny = minOf(size.height, 28)
    fun score(frame: Crop): Double {
        var sum = 0.0
        for (r in 0 until ny) {
            active()
            val v = (((r + .5) * size.height / ny).toInt() + .5) / size.height
            val dv = .25 / size.height
            for (c in 0 until nx) {
                val u = (((c + .5) * size.width / nx).toInt() + .5) / size.width
                val du = .25 / size.width
                val centre = pick(frame, u, v)
                sum += sqrt(distance(centre, pick(frame, u - du, v)).toDouble())
                sum += sqrt(distance(centre, pick(frame, u + du, v)).toDouble())
                sum += sqrt(distance(centre, pick(frame, u, v - dv)).toDouble())
                sum += sqrt(distance(centre, pick(frame, u, v + dv)).toDouble())
            }
        }
        return sum / (nx * ny)
    }
    var best = crop
    val baseline = score(crop)
    var cost = baseline
    val xs = crop.corners.filterIndexed { i, _ -> i % 2 == 0 }
    val ys = crop.corners.filterIndexed { i, _ -> i % 2 == 1 }
    val dx = (xs.max() - xs.min()) / size.width
    val dy = (ys.max() - ys.min()) / size.height
    for (scale in listOf(.24, .12, .06)) {
        for (k in 0..9) {
            val current = best
            for (sign in listOf(-1, 1)) {
                val step = scale * sign
                val next = try {
                    when (k) {
                        8 -> current.copy(bowX = current.bowX + step / size.width)
                        9 -> current.copy(bowY = current.bowY + step / size.height)
                        else -> {
                            val coords = current.corners.toMutableList()
                            coords[k] = (coords[k] + step * if (k % 2 == 0) dx else dy).coerceIn(0.0, 1.0)
                            current.copy(corners = coords)
                        }
                    }
                } catch (_: IllegalArgumentException) { continue }
                if (next == current) continue
                val candidate = score(next)
                if (candidate + .5 < cost) {
                    cost = candidate
                    best = next
                }
            }
        }
    }
    // Do not move an already aligned grid for rounding noise in a lighting gradient.
    return if (baseline - cost > maxOf(4.0, baseline * .04)) best else crop
}
