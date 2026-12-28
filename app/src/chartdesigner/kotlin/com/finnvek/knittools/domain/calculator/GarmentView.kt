package com.finnvek.knittools.domain.calculator

import com.finnvek.knittools.domain.calculator.Dimension.*
import kotlin.math.*

// Millimetres in the relaxed fabric. A cross section is an ellipse, with radius
// chosen from its perimeter. Body clearance changes the shape, never the counts.
internal class GarmentView(
    val kind: Construction, parts: List<PatternPanel>, private val counts: Map<Dimension, Int>,
    higher: HigherShoulder, val bodyChest: Double,
) {
    private val gauge = parts.first().design.gauge
    private fun width(n: Int) = requireNotNull(gauge.widthMm(n))
    private fun height(n: Int) = requireNotNull(gauge.heightMm(n))
    private fun horizontal(d: Dimension) = width(counts[d] ?: 0)
    private fun vertical(d: Dimension) = height(counts[d] ?: 0)
    val chest = horizontal(Chest)
    val ease = chest - bodyChest
    val stretch = (bodyChest / chest - 1).coerceAtLeast(0.0)
    private val underarm = vertical(if (kind == Construction.SetIn) FlatLength else BodyLength)
    private val neck = horizontal(Neck).takeIf { it > 0 } ?: (2 * horizontal(NeckWidth))
    private val top = underarm + when {
        kind.circularBody -> vertical(YokeDepth)
        Armhole in counts -> vertical(Armhole)
        else -> horizontal(UpperArm) * .5
    }
    private val lift = vertical(ShoulderLift) * when (higher) {
        HigherShoulder.Left -> 1
        HigherShoulder.Right -> -1
        HigherShoulder.Level -> 0
    }
    private val backRise = vertical(Rise)
    private val panels = if (kind.circularBody) emptyList() else listOf(parts.outline(true), parts.outline(false))
    private val body = parts.firstOrNull { it.part == Part.Body || it.part == Part.DownBody }?.design
    private val yoke = parts.firstOrNull { it.part in listOf(Part.Yoke, Part.Raglan, Part.DownYoke) }?.design
    private val arms = parts.filter { it.part in listOf(Part.Sleeve, Part.SewSleeve, Part.DownSleeve) }
    private val caps = parts.filter { it.part == Part.Cap }
    private val armWidth = listOf(horizontal(UpperArm), horizontal(LeftArm).takeIf { it > 0 } ?: horizontal(UpperArm))
    private val lengths = listOf(vertical(SleeveLength), vertical(LeftLength).takeIf { it > 0 } ?: vertical(SleeveLength))
    private val relaxed = (ease / chest).coerceIn(0.0,.32)
    private val shoulder = horizontal(ShoulderSpan).takeIf { it > 0 }?.div(2) ?: (max(chest,bodyChest) * .193)
    private val armSlope = .35
    private val reach = if (arms.isEmpty()) 0.0 else shoulder + armWidth.max() / (2*PI) +
        (top - underarm + lengths.max()) * sin(armSlope)
    private val radius = maxOf(chest, bodyChest, horizontal(Hem), horizontal(Waist), neck) * .216
    private val bottom = min(0.0, underarm - lengths.max() - armWidth.max() * .08)
    private val peak = top + abs(lift) + backRise
    private val extent = max(peak - bottom + radius * .4, 2 * max(radius, reach)) * 1.10
    init {
        require(kind.hasShoulders && bodyChest.isFinite() && bodyChest > 0)
    }

    private data class Point(val x: Double, val y: Double, val z: Double)
    private data class Ring(val shades: IntArray, val circumference: Double)

    private fun Design.band(row: Int): Ring {
        val start = row * motif.width
        val active = (start until start + motif.width).filter { stitches[it] != '-' }
        return Ring(IntArray(active.size) { palette[ids.indexOf(cells[active[it]])] }, width(active.size))
    }

    private val rows = if (body != null && yoke != null) {
        val lower = List(body.motif.height) { body.band(it) }
        val upper = List(yoke.motif.height) { yoke.band(it) }
        if (kind == Construction.TopDown) lower.reversed() + upper.reversed() else lower + upper
    } else emptyList()
    private val flatRows = if (panels.isEmpty()) emptyList() else {
        val cols = counts.getValue(Chest) / 2
        val n = panels.flatten().maxOf { it.y + it.design.motif.height }
        List(n) { row ->
            val shades = IntArray(cols * 2)
            for ((side, blocks) in panels.withIndex()) for (block in blocks) {
                val d = block.design
                if (row - block.y !in 0 until d.motif.height) continue
                for (col in 0 until d.motif.width) {
                    if (block.x + col !in 0 until cols) continue
                    val i = (row - block.y) * d.motif.width + col
                    if (d.stitches[i] != '-') shades[side * cols + block.x + col] = d.palette[d.ids.indexOf(d.cells[i])]
                }
            }
            Ring(shades, chest)
        }
    }
    private val armRows = arms.map { arm ->
        val d = arm.design
        val bands = List(d.motif.height) { d.band(it) }
        if (arm.part == Part.DownSleeve) bands.reversed() else bands
    }
    private val capRows = arms.map { arm ->
        val cap = caps.firstOrNull { it.mirrored == arm.mirrored }?.design
        if (cap == null) emptyList() else List(cap.motif.height) { cap.band(it) }
    }

    // Orthographic software rasterisation with depth testing, including the
    // inside of the neckline and open fronts. Drawing order does not hide a sleeve.
    fun render(degrees: Int, size: Int = 480, active: () -> Unit = {}): ChartPixels {
        require(size in 64..800)
        val frame = IntArray(size * size)
        val depth = DoubleArray(frame.size) { Double.NEGATIVE_INFINITY }
        val yaw = Math.toRadians(degrees.mod(360).toDouble())
        val ca = cos(yaw)
        val sa = sin(yaw)
        val unit = size / extent
        fun project(x: Double, y: Double, z: Double): Point {
            val front = ca*z - sa*x
            val v = y - (peak + bottom) * .5
            return Point(size*.5 + (ca*x + sa*z)*unit, size*.5 - (.99*v - .14*front)*unit, .14*v + .99*front)
        }
        fun triangle(a: Point, b: Point, c: Point, color: Int) {
            val dx = b.x-a.x
            val dy = b.y-a.y
            val ex = c.x-a.x
            val ey = c.y-a.y
            val area = dx*ey-dy*ex
            if (abs(area) < 1e-8) return
            val x0 = floor(minOf(a.x,b.x,c.x)).toInt().coerceAtLeast(0)
            val x1 = ceil(maxOf(a.x,b.x,c.x)).toInt().coerceAtMost(size-1)
            val y0 = floor(minOf(a.y,b.y,c.y)).toInt().coerceAtLeast(0)
            val y1 = ceil(maxOf(a.y,b.y,c.y)).toInt().coerceAtMost(size-1)
            for (py in y0..y1) for (px in x0..x1) {
                val u = ((px+.5-a.x)*ey - (py+.5-a.y)*ex) / area
                val v = ((py+.5-a.y)*dx - (px+.5-a.x)*dy) / area
                if (u < -1e-6 || v < -1e-6 || u+v > 1.000001) continue
                val z = a.z + u*(b.z-a.z) + v*(c.z-a.z)
                val i = py*size+px
                if (z > depth[i]) {
                    depth[i] = z
                    frame[i] = color
                }
            }
        }
        fun mesh(lines: List<Ring>, segments: Int, point: (Int,Double) -> Point) {
            if (lines.isEmpty()) return
            val angles = DoubleArray(segments+1) { 2*PI*it/segments - PI/2 }
            var lower = Array(segments+1) { point(0, angles[it]) }
            for ((row,line) in lines.withIndex()) {
                active()
                val upper = Array(segments+1) { point(row+1, angles[it]) }
                for (i in 0 until segments) {
                    val shades = line.shades
                    if (shades.isEmpty()) continue
                    val color = shades[i * shades.size / segments]
                    if (color == 0) continue
                    if (lines === flatRows) {
                        val angle = angles[i] + PI / segments
                        if (kind == Construction.Cardigan && cos(angle) > 0 && abs(sin(angle)) < .045) continue
                        if (kind == Construction.Vest && row * height(1) > underarm && abs(cos(angle)) < .23) continue
                    }
                    val a = lower[i]
                    val b = lower[i+1]
                    val c = upper[i]
                    val d = upper[i+1]
                    val light = (.78 + .23*cos(angles[i]+yaw+.55) + .025*cos(i*PI) -
                        (if (row % 2 == 0) .045 else 0.0)).coerceIn(.40,1.0)
                    fun channel(shift: Int) = ((color shr shift and 255)*light + 9).toInt().coerceAtMost(255) shl shift
                    val tinted = -0x1000000 or channel(16) or channel(8) or channel(0)
                    triangle(a,b,c,tinted)
                    triangle(c,b,d,tinted)
                }
                lower = upper
            }
        }
        val lines = rows.ifEmpty { flatRows }
        val heightMm = height(1)
        mesh(lines, (counts.getValue(Chest) * 2).coerceIn(96,360)) { r, a ->
            val y = heightMm*r
            val fraction = (y/underarm).coerceIn(0.0,1.0)
            val up = ((y-underarm)/(top-underarm)).coerceIn(0.0,1.0)
            val natural = if (y <= underarm) lines[min(r,lines.lastIndex)].circumference else chest
            val torso = max(natural, bodyChest*(.86+.14*fraction))
            val folds = 1 + relaxed * .15 * (1-fraction) * cos(10*a + fraction)
            val side = sin(a)
            val front = cos(a)
            val join = if (kind.circularBody) 1 - up.pow(9) else 1.0
            val radiusX = (torso/5.38 * (1-up) + shoulder*up) * join + neck/5.38*(1-join)
            val radiusZ = (torso*.7/5.38 * (1-up) + neck*.68/5.38*up)
            val raised = if (kind.circularBody) abs(lift)*max(0.0,side*sign(lift))*up else 0.0
            val seam = if (kind == Construction.Cardigan && front > 0) sign(side)*chest*.012 else 0.0
            project(side*radiusX*folds + seam, y + raised + max(-front,0.0)*backRise*up, front*radiusZ*folds)
        }
        for ((side, sleeve) in armRows.withIndex()) {
            val sign = if (side == 0) -1 else 1
            val cap = capRows[side]
            val extra = if (sign * lift > 0) abs(lift) else 0.0
            val length = lengths[side]
            val join = top + extra - underarm
            val arm = armWidth[side]
            val capHeight = (join / heightMm).roundToInt().coerceIn(2,180)
            val extension = List(capHeight) { k ->
                if (cap.isNotEmpty()) cap[k*cap.size/capHeight]
                else if (kind.circularBody) {
                    val band = lines[min(lines.lastIndex, sleeveIndex(underarm, heightMm, k, capHeight, lines.size))]
                    val n = (band.shades.size * arm / (arm + chest/2)).roundToInt().coerceIn(1, band.shades.size)
                    Ring(band.shades.copyOf(n), arm)
                }
                else sleeve[(sleeve.size - 1 - (capHeight - k) % sleeve.size).coerceAtLeast(0)]
            }
            mesh(sleeve + extension, (sleeve.last().shades.size*2).coerceIn(64,160)) { r,a ->
                val t = ((r-sleeve.size).toDouble()/capHeight).coerceIn(0.0,1.0)
                val drop = length * (1 - min(r,sleeve.size).toDouble()/sleeve.size)
                val radius = (if (t > 0) arm else sleeve[min(r,sleeve.lastIndex)].circumference) / (2*PI)
                val capRadius = radius * sqrt(max(0.0, 1-t*t))
                val crown = if (kind.circularBody) (shoulder - neck / 5.38) * t.pow(6) else 0.0
                val centre = shoulder - crown + radius * .42 * (1-t) + drop * sin(armSlope)
                project(sign * centre + sin(a)*capRadius, underarm + t*join - drop*cos(armSlope), cos(a)*capRadius)
            }
        }
        return ChartPixels(size,size,frame)
    }

    private fun sleeveIndex(underarm: Double, pitch: Double, k: Int, n: Int, total: Int): Int {
        val base = (underarm / pitch).roundToInt()
        return base + (total-base)*k/n
    }
}
