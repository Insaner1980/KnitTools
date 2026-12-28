package com.finnvek.knittools.domain.calculator

import kotlin.math.roundToInt

internal data class Crop(val left: Int = 0, val top: Int = 0, val right: Int = 100, val bottom: Int = 100,
    val taper: Int = 0, val tilt: Int = 0, val corners: List<Double> = emptyList(),
    val bowX: Double = 0.0, val bowY: Double = 0.0) {
    init { require(taper in -40..40 && tilt in -40..40) }

    init {
        require(kotlin.math.abs(bowX) + kotlin.math.abs(bowY) <= .20)
        require(corners.isEmpty() || (corners.size == 8 && corners.all { it in 0.0..1.0 } &&
            (0..3).all { i ->
                fun diff(offset: Int) = corners[(2 * i + offset + 2) % 8] - corners[(2 * i + offset) % 8]
                diff(0) * diff(3) - diff(1) * diff(2) > .002
            }))
    }

    private fun point(k: Int, x: Double, y: Double): Double {
        // A bounded interior displacement keeps the four edges fixed and never folds the grid.
        val weight = 16 * x * (1 - x) * y * (1 - y)
        val u = x + weight * bowX
        val v = y + weight * bowY
        return (corners[k] * (1 - u) + corners[k + 2] * u) * (1 - v) +
            (corners[k + 6] * (1 - u) + corners[k + 4] * u) * v
    }

    fun x(u: Double, v: Double): Double {
        if (corners.isNotEmpty()) return point(0, u, v)
        val edge = kotlin.math.abs(taper) * (if (taper > 0) 1 - v else v) / 100
        return edge + u * (1 - 2 * edge)
    }
    fun y(u: Double, v: Double): Double {
        if (corners.isNotEmpty()) return point(1, u, v)
        val slant = kotlin.math.abs(tilt) / 100.0
        return v * (1 - slant) + slant * (if (tilt > 0) u else 1 - u)
    }
    init { require(left in 0 until right && top in 0 until bottom && right <= 100 && bottom <= 100) }
}

// Opaque, top-down sRGB samples. The source never enters the saved design.
internal class ChartPixels(val width: Int, val height: Int, val pixels: IntArray, private val yarn: Boolean = false) {
    init { require(width in 1..1600 && height in 1..1600 && pixels.size == width * height) }

    fun proportionalHeight(columns: Int, crop: Crop, ratio: Double): Int {
        val w = width.toDouble() * (crop.right - crop.left)
        val h = height.toDouble() * (crop.bottom - crop.top)
        // Estimate the visible aspect ratio from opposite edges in image pixels.
        fun edge(i: Int, j: Int) = kotlin.math.hypot(
            w * (crop.corners[i] - crop.corners[j]),
            h * (crop.corners[i + 1] - crop.corners[j + 1]),
        )
        val aspect = if (crop.corners.isEmpty()) h / w else
            (edge(0, 6) + edge(2, 4)) / (edge(0, 2) + edge(6, 4))
        return (columns * aspect / ratio).roundToInt().coerceAtLeast(1)
    }

    fun convert(size: Motif, crop: Crop, slots: Int, grid: Boolean, checkActive: () -> Unit = {}): Design {
        require(slots in 2..16)
        val left = width * crop.left / 100.0
        val top = height * crop.top / 100.0
        val dx = width * (crop.right - crop.left) / (size.width * 100.0)
        val dy = height * (crop.bottom - crop.top) / (size.height * 100.0)
        val indexes = IntArray(size.width * size.height)
        val buckets = Array(4096) { Bucket() }
        val samples = if (grid) 1 else 4
        for (row in 0 until size.height) {
            checkActive()
            for (col in 0 until size.width) {
                var red = 0
                var green = 0
                var blue = 0
                for (sy in 0 until samples) for (sx in 0 until samples) {
                    val u = (col + (sx + .5) / samples) / size.width
                    val v = (row + (sy + .5) / samples) / size.height
                    val x = (left + crop.x(u, v) * size.width * dx).toInt().coerceIn(0, width - 1)
                    val y = (top + crop.y(u, v) * size.height * dy).toInt().coerceIn(0, height - 1)
                    val rgb = pixels[y * width + x]
                    red += rgb shr 16 and 255
                    green += rgb shr 8 and 255
                    blue += rgb and 255
                }
                val rgb = rgb(red, green, blue, samples * samples)
                val key = (rgb shr 12 and 0xf00) or (rgb shr 8 and 0xf0) or (rgb shr 4 and 15)
                buckets[key].add(rgb, 1)
                indexes[size.tileIndex(col, row)] = key
            }
        }
        val used = buckets.filter { it.n != 0 }
        fun cluster(first: Int): MutableList<Int> {
            val colours = mutableListOf(first)
            while (colours.size < minOf(slots, used.size)) {
                checkActive()
                val seed = used.maxBy { bin -> colours.minOf { distance(bin.mean(), it) } * bin.n.toLong() }
                colours.add(seed.mean())
            }
            repeat(8) {
                checkActive()
                val groups = Array(colours.size) { Bucket() }
                for (bin in used) groups[nearest(bin.mean(), colours)].add(bin.mean(), bin.n)
                var changed = false
                for (i in colours.indices) if (groups[i].n > 0) {
                    val next = groups[i].mean()
                    if (next != colours[i]) changed = true
                    colours[i] = next
                }
                if (!changed) return colours
            }
            return colours
        }
        val common = used.maxBy { it.n }.mean()
        val seeds = if (yarn && slots < used.size) {
            val mean = Bucket().apply { for (bin in used) add(bin.mean(), bin.n) }.mean()
            listOf(common, used.maxBy { distance(it.mean(), mean) }.mean(), mean).distinct()
        } else listOf(common)
        val colours = seeds.map { cluster(it) }.minBy { trial ->
            used.sumOf { bin -> trial.minOf { distance(bin.mean(), it) } * bin.n.toLong() }
        }
        val palette = colours.distinct().toMutableList()
        if (palette.size == 1) palette.add(if (palette.first() == -1) -16777216 else -1)
        val ids = CharArray(4096)
        for (i in buckets.indices) if (buckets[i].n > 0) ids[i] = 'A' + nearest(buckets[i].mean(), palette)
        return Design(CharArray(indexes.size) { ids[indexes[it]] }.concatToString(), palette, size)
    }

    internal fun nearest(rgb: Int, colours: List<Int>) = colours.indices.minBy { distance(rgb, colours[it]) }

    internal fun distance(a: Int, b: Int): Int {
        val r = (a shr 16 and 255) - (b shr 16 and 255)
        val g = (a shr 8 and 255) - (b shr 8 and 255)
        val blue = (a and 255) - (b and 255)
        // Preserve hue across shadows on the two legs of a knitted stitch.
        val chroma = if (yarn) 3 * ((r - g) * (r - g) + (g - blue) * (g - blue) + (blue - r) * (blue - r)) else 0
        return 2 * r * r + 4 * g * g + blue * blue + chroma
    }

    private class Bucket {
        var n = 0
        var r = 0
        var g = 0
        var b = 0

        fun add(value: Int, count: Int) {
            n += count
            r += (value shr 16 and 255) * count
            g += (value shr 8 and 255) * count
            b += (value and 255) * count
        }

        fun mean() = rgb(r, g, b, n)
    }

    companion object {
        private fun rgb(r: Int, g: Int, b: Int, n: Int) =
            (0xff shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
    }
}
