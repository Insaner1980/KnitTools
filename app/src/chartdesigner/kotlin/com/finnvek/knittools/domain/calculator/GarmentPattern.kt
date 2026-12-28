package com.finnvek.knittools.domain.calculator

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.finnvek.knittools.domain.calculator.Dimension.*

@Serializable
internal enum class Dimension(val exampleCm: Double, val vertical: Boolean = false, val multiple: Int = 1) {
    Hem(104.0, multiple = 4), Waist(88.0, multiple = 4), WaistHeight(16.0, true), LeftArm(34.0, multiple = 2),
    Chest(100.0, multiple = 4), BodyLength(38.0, true), Wrist(18.0, multiple = 2),
    UpperArm(32.0, multiple = 2), SleeveLength(44.0, true), Underarm(4.0, multiple = 2),
    LeftLength(41.0, true), LeftWrist(18.0, multiple = 2), ShoulderLift(2.0, true, 2),
    Neck(50.0, multiple = 4), YokeDepth(23.0, true),
    Foot(24.0, multiple = 4), Leg(15.0, true), AfterHeel(18.0, true),
    Palm(20.0, multiple = 4), Cuff(6.0, true), Wedge(6.0, true),
    Fingers(12.0, true), Thumb(7.0, multiple = 2), ThumbLength(6.0, true),
    ShoulderSpan(38.0, multiple = 2), FlatLength(38.0, true, 2), Rise(2.0, true, 2),
    NeckWidth(18.0, multiple = 2), FrontDrop(10.0, true), BackDrop(2.0, true),
    RightShift(1.0), LeftShift(1.0),
    Armhole(21.0, true), Circumference(52.0, multiple = 4), Height(23.0, true),
}

@Serializable
internal enum class HeelStyle { Square, Reinforced, ShortRows, WasteYarn }
@Serializable
internal enum class ThumbStyle { Side, Inset, Slant, WasteYarn }

@Serializable
internal enum class Neckline { Straight, Round, Scoop, V, Square }
@Serializable
internal enum class ArmCut(val sign: Int) { Even(0), Front(1), Back(-1) }

@Serializable
internal enum class HigherShoulder { Level, Right, Left }

private data class Lift(val side: HigherShoulder, val rows: Int) {
    fun extra(left: Boolean): Int = if (left == (side == HigherShoulder.Left)) rows else 0
    fun splitDepth(depth: Int) = if (depth == 0 && rows > 0) 1 else depth
}

@Serializable
internal data class Tailoring(
    val neck: Neckline = Neckline.Straight,
    val right: ArmCut = ArmCut.Even,
    val left: ArmCut = ArmCut.Even,
    val higher: HigherShoulder = HigherShoulder.Level,
    val separateSleeves: Boolean = false,
    val waist: Boolean = false,
    val differentArms: Boolean = false,
) {
    fun dimensions(kind: Construction) = buildList {
        for (field in kind.fields) {
            if (kind.shapedNeck && field == Neck && neck != Neckline.Straight) {
                addAll(listOf(NeckWidth, FrontDrop, BackDrop))
            } else add(field)
        }
        if (kind.circularBody && waist) addAll(listOf(Hem, Waist, WaistHeight))
        if (kind.hasShoulders && higher != HigherShoulder.Level) add(ShoulderLift)
        if (kind.hasSleeves && separateSleeves) addAll(listOf(LeftLength, LeftWrist))
        if (kind == Construction.SetIn) {
            if (separateSleeves && differentArms) add(LeftArm)
            if (right != ArmCut.Even) add(RightShift)
            if (left != ArmCut.Even) add(LeftShift)
        }
    }
}

@Serializable
internal enum class Construction {
    RoundYoke, Raglan, Socks, Mittens, TopDown, DropShoulder, Cardigan, Vest, Mitts, Beanie, Cowl, SetIn;

    val circularBody get() = this == RoundYoke || this == Raglan || this == TopDown
    val hasSleeves get() = SleeveLength in fields
    val hasShoulders get() = hasSleeves || this == Vest
    val shapedNeck get() = this == SetIn || this == DropShoulder || this == Vest || this == Cardigan

    val fields get() = when (this) {
        RoundYoke, Raglan, TopDown -> listOf(Chest, BodyLength, Wrist, UpperArm, SleeveLength, Underarm, Neck, YokeDepth, Rise)
        SetIn -> listOf(Chest, FlatLength, ShoulderSpan, Armhole, Underarm, Neck, Wrist, UpperArm, SleeveLength)
        Socks -> listOf(Foot, Leg, AfterHeel)
        Mittens, Mitts -> listOf(Palm, Cuff, Wedge, Fingers, Thumb, ThumbLength)
        DropShoulder, Cardigan -> listOf(Chest, BodyLength, Wrist, UpperArm, SleeveLength, Neck)
        Vest -> listOf(Chest, BodyLength, Armhole, Neck)
        Beanie, Cowl -> listOf(Circumference, Height)
    }
}

internal fun Dimension.count(text: String, gauge: ChartGauge): Int? {
    return rounded(exact(text, gauge) ?: return null)
}

private fun Dimension.exact(text: String, gauge: ChartGauge): Double? {
    if ((this == Rise || this == BackDrop) && text.isBlank()) return 0.0
    val density = (if (vertical) gauge.rowsPerMm else gauge.stitchesPerMm) ?: return null
    val raw = text.trim().replace(',', '.')
    if (!raw.matches(Regex("[0-9]+([.][0-9]+)?"))) return null
    val mm = (raw.toDoubleOrNull() ?: return null) * if (gauge.inches) 25.4 else 10.0
    return mm * density
}

private fun Dimension.rounded(exact: Double): Int? {
    if ((this == Rise || this == BackDrop) && exact == 0.0) return 0
    if (!exact.isFinite() || exact > 400 + multiple) return null
    return ((exact / multiple).roundToInt() * multiple).takeIf { it in 1..if (vertical) 400 else 300 }
}

// Interpolate measurements before rounding each size to its required stitch or row multiple.
internal fun Dimension.grades(
    first: String, last: String, sizes: Int, gauge: ChartGauge, ease: String = "",
): List<Int?> {
    require(sizes in 1..5)
    val plus = if (this != Chest || ease.isBlank()) 0.0 else {
        val n = exact(ease.trim().removePrefix("-"), gauge) ?: return List(sizes) { null }
        if (ease.trim().startsWith("-")) -n else n
    }
    fun adjusted(value: String) = exact(value, gauge)?.takeIf { this != Chest || it > 0 }?.plus(plus)
    val a = adjusted(first)
    val b = if (sizes == 1 || last.isBlank()) a else adjusted(last)
    return List(sizes) { i ->
        when {
            i == 0 -> a?.let { rounded(it) }
            i == sizes - 1 -> b?.let { rounded(it) }
            a == null || b == null -> null
            else -> rounded(a + (b - a) * i / (sizes - 1))
        }
    }
}

internal enum class Part {
    Body, Sleeve, Yoke, Raglan, Leg, Flap, Foot, Wedge, Hand, Thumb,
    BackShoulder, FrontShoulder, LowerBack, LowerFront, UpperBack, UpperFront, Cap, DownYoke, DownBody, DownSleeve, Back, Front, OpenFront, SewSleeve, Hat, Cowl, Pocket,
}

internal data class PatternPanel(
    val part: Part, val design: Design, val numbers: List<Int>, val mirrored: Boolean = false,
    val neckTurns: NeckTurns? = null, val seams: SeamLengths? = null,
    val capJoin: CapJoin? = null, val split: NeckSplit? = null,
    val shoulderTurns: NeckTurns? = null,
)

internal data class NeckTurns(val round: Int, val centre: Int, val distances: List<Int>)

internal class PatternSizeError(
    val field: Dimension, val size: Int = 1, val minimum: Int? = null, val maximum: Int? = null,
) : IllegalArgumentException()

private fun fitRange(field: Dimension, value: Int, minimum: Int, maximum: Int = 400) {
    if (value !in minimum..maximum) throw PatternSizeError(field, minimum = minimum, maximum = maximum)
}

// Each string follows knitting order. Flat pieces alternate direction on the chart.
private fun Design.panel(
    part: Part, rows: List<String>, vararg numbers: Int, plain: Boolean = false, flatPiece: Boolean = false,
    colourStart: Int = 0, plainRows: Int = 0, solidRound: Int? = null,
    shoulderRound: Int? = null, fromLeft: Boolean = false, offsets: List<Int>? = null, colourOffset: Int = 0, reflectColour: Boolean = false,
): PatternPanel {
    val width = rows.indices.maxOf { rows[it].length + (offsets?.get(it) ?: 0) }
    val chart = Motif(width, rows.size)
    val mask = CharArray(width * rows.size) { '-' }
    val colours = CharArray(mask.size) { 'A' }
    for ((r, line) in rows.withIndex()) {
        val left = offsets?.get(r) ?: ((width - line.length) / 2)
        for (i in line.indices) {
            val x = if (fromLeft xor (flatPiece && r % 2 == 1)) i else line.lastIndex - i
            val index = r * width + left + x
            mask[index] = line[i]
            if (!plain && r >= plainRows && r + 1 != solidRound && r + 1 != shoulderRound) {
                val y = (colourStart + r - plainRows).mod(motif.height)
                val col = when {
                    offsets == null -> x
                    reflectColour -> colourOffset - (x + left)
                    else -> x + left + colourOffset
                }
                colours[index] = cells[y * motif.width + col.mod(motif.width)]
            }
        }
    }
    val result = visibleCopy().copy(motif = chart, cells = colours.concatToString(),
        stitches = mask.concatToString(), available = null, flat = flatPiece, fromLeft = fromLeft)
    return PatternPanel(part, result, numbers.toList())
}

private fun PatternPanel.otherSide() = copy(design = design.mirroredPiece(), mirrored = true)

private fun rib(n: Int) = "KP".repeat(n / 2)
private fun plain(n: Int) = "K".repeat(n)
private fun requireSize(ok: Boolean, field: Dimension) {
    if (!ok) throw PatternSizeError(field)
}

// Spread changes over the available rounds, finishing on the last one.
private fun event(round: Int, total: Int, changes: Int) =
    round * changes / total > (round - 1) * changes / total

private fun edges(n: Int) = "K\\" + plain(n - 4) + "/K"

internal fun Design.pattern(
    kind: Construction, sizes: Map<Dimension, Int>,
    heel: HeelStyle = HeelStyle.Square, thumb: ThumbStyle = ThumbStyle.Side,
    tailoring: Tailoring = Tailoring(),
): List<PatternPanel> {
    val fields = tailoring.dimensions(kind)
    for (field in fields) {
        if ((field == Rise || field == BackDrop) && (sizes[field] ?: 0) == 0) continue
        val n = sizes[field] ?: throw PatternSizeError(field)
        requireSize(n in 1..(if (field.vertical) 400 else 300) && n % field.multiple == 0, field)
    }
    val active = sizes.filterKeys { it in fields }
    val lift = Lift(tailoring.higher, active[ShoulderLift] ?: 0)
    return when (kind) {
        Construction.RoundYoke, Construction.Raglan, Construction.TopDown -> sweater(active, kind, lift)
        Construction.SetIn -> setIn(active, tailoring, lift)
        Construction.Socks -> socks(sizes, heel)
        Construction.Mittens, Construction.Mitts -> mittens(sizes, thumb, kind == Construction.Mitts)
        Construction.DropShoulder, Construction.Cardigan, Construction.Vest -> seamed(active, kind, tailoring.neck, lift)
        Construction.Beanie, Construction.Cowl -> listOf(accessory(sizes, kind))
    }
}

private fun Design.sweater(s: Map<Dimension, Int>, kind: Construction, lift: Lift): List<PatternPanel> {
    val chest = s.getValue(Dimension.Chest)
    val body = s.getValue(Dimension.BodyLength)
    val arm = s.getValue(Dimension.UpperArm)
    val length = s.getValue(Dimension.SleeveLength)
    val hold = s.getValue(Dimension.Underarm)
    val neck = s.getValue(Dimension.Neck)
    val depth = s.getValue(Dimension.YokeDepth)
    val front = chest / 2 - hold
    val shoulder = arm - hold
    val half = front + shoulder
    val end = neck / 2
    requireSize(chest >= 24 && chest > arm, Dimension.Chest)
    requireSize(body >= 4, Dimension.BodyLength)
    requireSize(front >= 6 && shoulder >= 6 && half <= 300, Dimension.Underarm)
    requireSize(end in 8 until half, Dimension.Neck)
    val band = minOf(10, body / 4, length / 4)
    val collar = minOf(6, depth / 5)
    val down = kind == Construction.TopDown
    val shaping = depth - collar - 1 - if (down && lift.rows > 0) 1 else 0
    requireSize(collar > 0 && shaping >= 1, Dimension.YokeDepth)
    // Keep increases and decreases off the extra passes. The marker is counted
    // from the start of the full round, even when it falls in the second half.
    val extra = if (lift.rows == 0) null else {
        val pairs = lift.rows / 2
        val first = shoulder / 2
        val room = front / 2 - 2
        requireSize(room >= 2 * (pairs - 1), ShoulderLift)
        val marker = first + if (lift.side == HigherShoulder.Left) half else 0
        NeckTurns(if (down) depth else 1, marker, List(pairs) { first + room * it / maxOf(1, pairs - 1) })
    }
    val rise = s[Rise] ?: 0
    fun turns(centre: Int): NeckTurns? {
        if (rise == 0) return null
        val pairs = rise / 2
        val nearest = neck / 4
        val farthest = end - maxOf(3, neck / 12)
        requireSize((down || collar >= 2) && farthest - nearest >= 2 * (pairs - 1), Rise)
        val distances = List(pairs) { i -> nearest + (farthest - nearest) * i / maxOf(1, pairs - 1) }
        return NeckTurns(if (down) collar + 1 else depth - collar + 1, centre, distances)
    }
    var centre = ((shoulder + front / 2.0) * end / half).roundToInt()
    val torso = if (Waist in s) {
        shapedTorso(s, band, down, front, hold, depth)
    } else if (down) panel(Part.DownBody, List(body) { if (it >= body - band) rib(chest) else plain(chest) },
        front, hold, chest, colourStart = depth)
    else panel(Part.Body, List(body) { if (it < band) rib(chest) else plain(chest) },
        chest, hold, front, plainRows = band)
    val (right, left) = sleeves(s, if (down) Part.DownSleeve else Part.Sleeve, hold, body, depth)
    // Each half starts at the same sleeve/body boundary. Repeat it twice in the round.
    val rows = mutableListOf(plain(half))
    if (kind != Construction.RoundYoke) {
        val side = ((end / 8.0).roundToInt() * 2).coerceIn(maxOf(4, end - front), minOf(shoulder, end - 4))
        centre = side + (end - side) / 2
        val a = (shoulder - side) / 2
        val b = (front - (end - side)) / 2
        fitRange(YokeDepth, depth, maxOf(a, b) + depth - shaping)
        if (down) {
            rows.clear()
            repeat(collar) { rows += rib(end) }
            rows += plain(end)
        }
        var x = if (down) side else shoulder
        var y = if (down) end - side else front
        fun segment(n: Int, change: Boolean) = when {
            !change -> plain(n)
            down -> "KR" + plain(n - 4) + "LK"
            else -> edges(n)
        }
        for (r in 1..shaping) {
            val dx = event(r, shaping, a)
            val dy = event(r, shaping, b)
            if (dx) x += if (down) 2 else -2
            if (dy) y += if (down) 2 else -2
            rows += segment(x, dx) + segment(y, dy)
        }
        if (down) {
            val plan = turns(centre)
            if (extra != null) rows += plain(half)
            val yoke = panel(Part.DownYoke, rows, neck, side, end - side, shoulder, front, 2 * half,
                plainRows = collar, solidRound = plan?.round, shoulderRound = extra?.round)
            return listOf(yoke.copy(neckTurns = plan, shoulderTurns = extra), torso, right, left)
        }
    } else {
        val profile = Placement(this, Piece.Yoke, half, end, shaping + 1, 0, false)
        requireSize(profile.invalidRow == null, Dimension.YokeDepth)
        val operations = profile.template(true).stitches.chunked(half)
        rows += operations.drop(1).map { it.trim('-').reversed() }
    }
    repeat(collar) { rows += if (rise > 0 && it == 0) plain(end) else rib(end) }
    val plan = turns(centre)
    val yoke = panel(if (kind == Construction.Raglan) Part.Raglan else Part.Yoke, rows, shoulder, front, half * 2, neck,
        colourStart = body - band, solidRound = plan?.round, shoulderRound = extra?.round)
    return listOf(torso, right, left, yoke.copy(neckTurns = plan, shoulderTurns = extra))
}

// Two mirrored changes in each half keep the front and back the same width.
// Count the hem band in the waist height measured from the bottom in both directions.
private fun Design.shapedTorso(
    s: Map<Dimension, Int>, band: Int, down: Boolean, front: Int, hold: Int, depth: Int,
): PatternPanel {
    val hem = s.getValue(Hem)
    val waist = s.getValue(Waist)
    val chest = s.getValue(Chest)
    val height = s.getValue(BodyLength)
    val level = s.getValue(WaistHeight)
    fitRange(Hem, hem, 12, 300)
    fitRange(Waist, waist, 12, 300)
    val lower = maxOf(1, abs(hem - waist) / 4)
    val upper = maxOf(1, abs(chest - waist) / 4)
    fitRange(BodyLength, height, band + lower + upper)
    fitRange(WaistHeight, level, band + lower, height - upper)
    val rows = buildList {
        fun segment(start: Int, end: Int, length: Int) {
            var n = start
            for (row in 1..length) {
                if (!event(row, length, abs(end - start) / 4)) add(plain(n))
                else if (start > end) {
                    n -= 4
                    add(edges(n / 2).repeat(2))
                } else {
                    n += 4
                    add(("KR" + plain(n / 2 - 4) + "LK").repeat(2))
                }
            }
        }
        if (down) {
            segment(chest, waist, height - level)
            segment(waist, hem, level - band)
        } else {
            repeat(band) { add(rib(hem)) }
            segment(hem, waist, level - band)
            segment(waist, chest, height - level)
        }
    }
    return if (down) panel(Part.DownBody, rows + List(band) { rib(hem) },
        front, hold, chest, colourStart = depth)
    else panel(Part.Body, rows, hem, hold, front, plainRows = band)
}

private fun Design.socks(s: Map<Dimension, Int>, style: HeelStyle): List<PatternPanel> {
    val n = s.getValue(Dimension.Foot)
    val leg = s.getValue(Dimension.Leg)
    val length = s.getValue(Dimension.AfterHeel)
    requireSize(n >= 16, Dimension.Foot)
    requireSize(leg >= 4, Dimension.Leg)
    val heel = n / 2
    val side = heel / 3
    val middle = heel - 2 * side
    val pickup = heel / 2
    val withFlap = style == HeelStyle.Square || style == HeelStyle.Reinforced
    val joined = if (withFlap) middle + pickup * 2 + heel else n
    requireSize(joined <= 300, Dimension.Foot)
    val pairs = (joined - n) / 2
    val decreases = (n - 8) / 4
    val alternate = decreases / 2
    val toe = alternate + decreases
    requireSize(length >= pairs * 2 + toe + 1, Dimension.AfterHeel)
    val band = minOf(12, leg / 3)
    val tube = panel(Part.Leg, List(leg) { if (it < band) rib(n) else plain(n) },
        n, heel, side, middle, side + middle + 1, middle + 1, heel / 2, plainRows = band)
    var count = joined
    val rows = List(length) { i ->
        val r = i + 1
        val tip = r - (length - toe)
        when {
            r <= 2 * pairs && r % 2 == 1 -> {
                count -= 2
                val sole = (count - heel) / 2
                plain(sole - 2) + "/K" + plain(heel) + "K\\" + plain(sole - 2)
            }
            tip > 0 && (tip > alternate * 2 || tip % 2 == 0) -> {
                count -= 4
                // The round starts halfway along the sole.
                val half = edges(count / 2)
                val quarter = count / 4
                half.drop(quarter) + half + half.take(quarter)
            }
            else -> plain(count)
        }
    }
    val foot = panel(Part.Foot, rows, joined, n, length - toe + 1, colourStart = leg - band)
    if (style == HeelStyle.ShortRows) return listOf(tube, foot)
    if (style == HeelStyle.WasteYarn) {
        var live = n
        val pocket = panel(Part.Pocket, List(decreases * 2) { i ->
            if (i % 2 == 0) plain(live) else {
                live -= 4
                edges(live / 2).repeat(2)
            }
        }, heel, n, plain = true)
        return listOf(tube, foot, pocket)
    }
    val flap = panel(Part.Flap, List(heel) {
        when {
            it % 2 == 1 -> "S" + "P".repeat(heel - 1)
            style == HeelStyle.Reinforced -> "SK".repeat(heel / 2)
            else -> "S" + plain(heel - 1)
        }
    }, heel, side + middle - 1, middle - 1, side - 1, middle, pickup, joined,
        plain = true, flatPiece = true)
    return listOf(tube, flap, foot)
}

private fun Design.mittens(s: Map<Dimension, Int>, style: ThumbStyle, open: Boolean): List<PatternPanel> {
    val n = s.getValue(Dimension.Palm)
    val cuff = s.getValue(Dimension.Cuff)
    val wedge = s.getValue(Dimension.Wedge)
    val fingers = s.getValue(Dimension.Fingers)
    val thumb = s.getValue(Dimension.Thumb)
    val length = s.getValue(Dimension.ThumbLength)
    requireSize(n >= 16, Dimension.Palm)
    val gap = style == ThumbStyle.WasteYarn
    val step = if (style == ThumbStyle.Slant) 1 else 2
    requireSize(thumb in 6..n / 2 && (gap || n + thumb - 2 <= 300), Dimension.Thumb)
    val increases = if (gap) 0 else (thumb - 2) / step
    requireSize(wedge >= increases && cuff + wedge <= 400, Dimension.Wedge)
    val top = (n - 8) / 4
    requireSize(if (open) fingers >= 3 else fingers > top, Dimension.Fingers)
    requireSize(length >= 3, Dimension.ThumbLength)
    val offset = when (style) {
        ThumbStyle.Side -> 1
        ThumbStyle.Inset, ThumbStyle.WasteYarn -> n / 6
        ThumbStyle.Slant -> n / 4
    }
    var held = 1
    val wrist = panel(Part.Wedge, List(cuff + wedge) { i ->
        when {
            i < cuff -> rib(n)
            event(i - cuff + 1, wedge, increases) -> {
                held += step
                val insert = if (step == 1) "R" + plain(held - 1) else "R" + plain(held - 2) + "L"
                plain(offset) + insert + plain(n - offset - 1)
            }
            else -> plain(n + held - 1)
        }
    }, n, held, n + held - 1, plainRows = cuff)
    val tip = minOf(top * 2, fingers - 1)
    var count = n
    val spread = if (gap) thumb / 2 else held
    val live = n + held - 1
    val hand = panel(Part.Hand, List(fingers) { i ->
        val r = i + 1 - (fingers - tip)
        when {
            open -> if (i >= fingers - minOf(5, fingers / 2)) rib(n) else plain(n)
            r > 0 && event(r, tip, top) -> {
                count -= 4
                edges(count / 2).repeat(2)
            }
            else -> plain(count)
        }
    }, spread, n, offset + 1, colourStart = wedge)
    val other = hand.otherSide().copy(numbers = listOf(spread, n, live - offset - spread + 1))
    val cap = buildList {
        if (open) repeat(minOf(4, length / 2)) { add(rib(thumb)) }
        else {
            var remaining = thumb
            do {
                add("/".repeat(remaining / 2) + plain(remaining % 2))
                remaining = (remaining + 1) / 2
            } while (remaining > 8)
        }
    }
    requireSize(length > cap.size, Dimension.ThumbLength)
    val digit = panel(Part.Thumb, List(length - cap.size) { plain(thumb) } + cap, spread, thumb, plain = true)
    return listOf(wrist, hand, wrist.otherSide(), other, digit)
}

private fun Design.seamed(s: Map<Dimension, Int>, kind: Construction, neckline: Neckline, lift: Lift): List<PatternPanel> {
    val width = s.getValue(Dimension.Chest) / 2
    val neck = s[NeckWidth] ?: (s.getValue(Neck) / 2)
    val side = s.getValue(Dimension.BodyLength)
    val shoulder = (width - neck) / 2
    val vest = kind == Construction.Vest
    val open = kind == Construction.Cardigan
    requireSize(width >= 12, Dimension.Chest)
    requireSize(shoulder >= 3 && neck >= 4, if (neckline == Neckline.Straight) Neck else NeckWidth)
    val arm = s[Dimension.UpperArm] ?: 0
    val opening = if (vest) s.getValue(Dimension.Armhole) else {
        val ratio = gauge.ratio ?: throw PatternSizeError(Dimension.UpperArm)
        (arm / (2 * ratio)).roundToInt()
    }
    requireSize(opening >= 2 && opening + side <= 400, if (vest) Dimension.Armhole else Dimension.UpperArm)
    val band = minOf(8, side / 3)
    requireSize(band > 0, Dimension.BodyLength)
    fun flatRows(n: Int) = List(side + opening) { row ->
        // Garter borders at the opening and along the straight neckline.
        if (row < band || row >= side + opening - 2 || row % 2 == 0) plain(n)
        else "KK" + "P".repeat(n - 4) + "KK"
    }
    val arms = if (vest) emptyList() else sleeves(s, Part.SewSleeve, opening)
    if (neckline != Neckline.Straight || lift.rows > 0) {
        val back = seamedBody(s, neckline, width, opening, band, lift, front = false, open = false)
        val fronts = seamedBody(s, neckline, width, opening, band, lift, front = true, open = open)
        return back + fronts + arms
    }
    val back = panel(Part.Back, flatRows(width), width, shoulder, neck, opening, flatPiece = true, plainRows = band)
    val frontWidth = if (open) width / 2 else width
    val front = panel(if (open) Part.OpenFront else Part.Front, flatRows(frontWidth),
        frontWidth, shoulder, opening, flatPiece = true, plainRows = band)
    if (vest) return listOf(back, front)
    return if (open) listOf(back, front, front.otherSide()) + arms else listOf(back, front) + arms
}

private fun Design.sleeves(
    s: Map<Dimension, Int>, part: Part, join: Int, body: Int? = null, yoke: Int = 0,
): List<PatternPanel> {
    val down = part == Part.DownSleeve
    fun cuff(length: Int) = if (body == null) minOf(8, length / 3) else minOf(10, body / 4, length / 4)
    val rightLength = s.getValue(SleeveLength)
    val anchor = rightLength - cuff(rightLength)
    fun make(lengthField: Dimension, wristField: Dimension): PatternPanel {
        val arm = s.getValue(if (lengthField == LeftLength && LeftArm in s) LeftArm else UpperArm)
        val length = s.getValue(lengthField)
        val wrist = s.getValue(wristField)
        val band = cuff(length)
        val shaping = length - band
        val pairs = (arm - wrist) / 2
        fitRange(wristField, wrist, 6, arm)
        if (band == 0 || shaping < pairs) {
            val minimum = (1..400).first { cuff(it) > 0 && it - cuff(it) >= pairs }
            throw PatternSizeError(lengthField, minimum = minimum, maximum = 400)
        }
        var live = if (down) arm else wrist
        val rows = List(length) { i ->
            val r = if (down) i + 1 else i + 1 - band
            when {
                r !in 1..shaping -> rib(wrist)
                !event(r, shaping, pairs) -> plain(live)
                down -> {
                    live -= 2
                    edges(live)
                }
                else -> {
                    live += 2
                    "KR" + plain(live - 4) + "LK"
                }
            }
        }
        // Keep the colour repeat aligned at the underarm, not at unlike cuffs.
        return if (down) panel(part, rows, arm - join, join, arm, wrist, colourStart = yoke)
        else panel(part, rows, wrist, arm, join, plainRows = band, colourStart = anchor - shaping)
    }
    val right = make(SleeveLength, Wrist)
    val left = if (LeftLength in s) make(LeftLength, LeftWrist) else right
    return listOf(right, left.otherSide())
}

private fun Design.accessory(s: Map<Dimension, Int>, kind: Construction): PatternPanel {
    val n = s.getValue(Dimension.Circumference)
    val h = s.getValue(Dimension.Height)
    val band = minOf(10, h / 4)
    requireSize(band > 0, Dimension.Height)
    if (kind == Construction.Cowl) return panel(Part.Cowl, List(h) {
        if (it < band || it >= h - band) rib(n) else plain(n)
    }, n, plainRows = band)
    requireSize(n >= 16, Dimension.Circumference)
    val crown = Placement(this, Piece.Hat, n, 8, h, 0, false)
    requireSize(crown.invalidRow == null && crown.changes.first() >= band, Dimension.Height)
    val rows = crown.template(true).stitches.chunked(n).mapIndexed { i, line ->
        if (i < band) rib(n) else line.trim('-').reversed()
    }
    return panel(Part.Hat, rows, n, plainRows = band)
}

internal data class SeamLengths(val armholeMm: Double, val capMm: Double)

internal data class NeckSplit(val centre: Int, val right: Int, val left: Int)
internal data class CapJoin(val front: SeamLengths, val back: SeamLengths, val topFront: Int, val heldFront: Int)

// right and left follow the wearer. Chart columns follow the right side of the fabric.
private data class ArmEdges(val right: Int = 0, val left: Int = 0) {
    fun after(rows: Int) = ArmEdges((right - (rows + 1) / 2).coerceAtLeast(0), (left - (rows + 1) / 2).coerceAtLeast(0))
}

private fun flatLine(n: Int, decreaseFirst: Boolean, decreaseLast: Boolean, wrongSide: Boolean): String {
    if (wrongSide) return "K" + "P".repeat(n - 2) + "K"
    val first = if (decreaseFirst) "K\\" else ""
    val last = if (decreaseLast) "/K" else ""
    return first + plain(n - first.length - last.length) + last
}

private fun Design.neckPieces(
    s: Map<Dimension, Int>, shape: Neckline, front: Boolean,
    span: Int, total: Int, arms: ArmEdges, colourStart: Int, lift: Lift, open: Boolean = false,
): List<PatternPanel> {
    val field = if (front) FrontDrop else BackDrop
    val depth = lift.splitDepth(s[field] ?: 0)
    val width = s[NeckWidth] ?: (s.getValue(Neck) / 2)
    val shoulder = (span - width) / 2
    requireSize(shoulder >= 4, if (shape == Neckline.Straight) Neck else NeckWidth)
    requireSize(depth + lift.rows <= 400, ShoulderLift)
    requireSize(depth in 1 until total, field)
    val before = total - depth
    val remaining = arms.after(before)
    val slots = (total + 1) / 2 - (before + 1) / 2
    val half = width / 2
    val decreases = when {
        (s[field] ?: 0) == 0 -> 0
        !front -> minOf(half - 1, slots, (half + 2) / 3)
        shape == Neckline.V -> half
        shape == Neckline.Square -> 0
        shape == Neckline.Scoop -> maxOf(1, half / 3)
        else -> maxOf(1, half / 2)
    }
    requireSize(decreases <= slots, field)
    val split = NeckSplit(width - 2 * decreases, shoulder + decreases + remaining.right,
        shoulder + decreases + remaining.left)
    val turns = when {
        decreases == 0 -> emptySet()
        front && shape == Neckline.V -> (0 until decreases).map {
            it * (slots - 1) / maxOf(1, decreases - 1)
        }.toSet()
        else -> {
            val spread = if (front && shape == Neckline.Scoop) 0 else minOf(slots - decreases, decreases / 2)
            (0 until decreases).map { it + spread * it * it / maxOf(1, (decreases - 1) * (decreases - 1)) }.toSet()
        }
    }

    fun side(left: Boolean): PatternPanel {
        val outsideFirst = left == front
        val initial = if (left) split.left else split.right
        val arm = if (left) remaining.left else remaining.right
        var live = initial
        var column = 0
        var slot = 0
        val offsets = mutableListOf<Int>()
        val rows = List(depth + lift.extra(left)) { i ->
            val wrong = (before + i) % 2 == 1
            val outer = !wrong && slot < arm
            val inner = !wrong && slot in turns
            if (!wrong) slot++
            val first = if (outsideFirst) outer else inner
            val last = if (outsideFirst) inner else outer
            if (first) live--
            if (last) { live--; column++ }
            offsets += column
            flatLine(live, first, last, wrong)
        }
        val centre = s.getValue(Chest) / 4
        val origin = when {
            outsideFirst && open -> centre - split.centre / 2 - 1
            outsideFirst -> centre + split.centre / 2
            else -> centre - span / 2 - arm
        }
        return panel(if (front) Part.FrontShoulder else Part.BackShoulder, rows, initial, shoulder,
            flatPiece = true, colourStart = colourStart + before, fromLeft = before % 2 == 1,
            offsets = offsets, colourOffset = origin, reflectColour = open && outsideFirst).copy(mirrored = left)
    }

    return listOf(side(false), side(true)).map { it.copy(split = split) }
}

private fun Design.seamedBody(
    s: Map<Dimension, Int>, shape: Neckline, width: Int, opening: Int, band: Int, lift: Lift, front: Boolean, open: Boolean,
): List<PatternPanel> {
    val depth = lift.splitDepth(s[if (front) FrontDrop else BackDrop] ?: 0)
    val side = s.getValue(BodyLength)
    val length = side + opening
    val neck = s[NeckWidth] ?: (s.getValue(Neck) / 2)
    val start = if (open) width / 2 else width
    requireSize(length - depth > band, if (front) FrontDrop else BackDrop)
    val rows = List(length - depth) { i ->
        if (i < band || i % 2 == 0 || (depth == 0 && i >= length - 2)) plain(start)
        else "KK" + "P".repeat(start - 4) + "KK"
    }
    if (depth == 0) return listOf(panel(Part.Back, rows, width, (width - neck) / 2, neck, opening,
        flatPiece = true, plainRows = band))
    val pieces = neckPieces(s, shape, front, width, length, ArmEdges(), -band, lift, open)
    val base = panel(if (open) Part.OpenFront else if (front) Part.Front else Part.Back, rows, start, side,
        flatPiece = true, plainRows = band).copy(split = pieces.first().split)
    return if (open) listOf(base, pieces.first(), base.otherSide(), pieces.last()) else listOf(base) + pieces
}

private data class CapShape(
    val front: List<Int>, val back: List<Int>, val top: Int, val join: CapJoin,
)

// The first slope on each side follows its own armhole. Above that slope both
// edges must finish on the same row, with the shoulder mark between them.
private fun ChartGauge.fitCap(arm: Int, hold: Int, shared: Int, depth: Int, shift: Int): CapShape {
    val dx = widthMm(1) ?: throw PatternSizeError(UpperArm)
    val dy = heightMm(1) ?: throw PatternSizeError(Armhole)
    val start = arm - hold - 2 * shared
    var best: CapShape? = null
    var score = Double.POSITIVE_INFINITY
    val preferred = arm / 4.0
    fun target(curve: Int) = curve * hypot(dx, 2 * dy) + (depth - 2 * curve) * dy
    val f = shared + shift
    val b = shared - shift
    val front = target(f)
    val back = target(b)
    // Keep an existing fit. For fuller arms try a broader bind-off only when
    // narrower crowns cannot match both seams within one row height.
    for (top in maxOf(4, arm / 6).let { it + it % 2 }..minOf(start - 4, arm / 2) step 2) {
        if (top > arm * 2 / 5 && best != null) break
        val pairs = (start - top) / 2
        for (height in (pairs * 2 + 2 * maxOf(f, b))..depth step 2) {
            fun intervals(curve: Int): List<Int> {
                val spare = height / 2 - curve - pairs
                var previous = 0
                return List(curve) { 2 } + List(pairs) { i ->
                    val t = (i + 1.0) / pairs
                    val accumulated = (spare * t * (2 - t)).roundToInt()
                    val rows = 2 * (1 + accumulated - previous)
                    previous = accumulated
                    rows
                }
            }
            val fs = intervals(f)
            val bs = if (f == b) fs else intervals(b)
            val fl = fs.sumOf { hypot(dx, it * dy) }
            val bl = if (f == b) fl else bs.sumOf { hypot(dx, it * dy) }
            val mark = ((top + ((front - fl) - (back - bl)) / dx) / 2).roundToInt().coerceIn(1, top - 1)
            val frontCap = fl + mark * dx
            val backCap = bl + (top - mark) * dx
            val error = maxOf(abs(front - frontCap), abs(back - backCap))
            val rank = error + abs(top - preferred) * dy * .08
            if (error <= dy + 1e-8 && rank < score) {
                score = rank
                best = CapShape(fs, bs, top, CapJoin(SeamLengths(front, frontCap),
                    SeamLengths(back, backCap), mark, hold / 2 - shift))
            }
            if (frontCap + backCap > front + back + 2 * dy) break
        }
    }
    return best ?: throw PatternSizeError(Armhole)
}

private fun Design.setIn(s: Map<Dimension, Int>, fit: Tailoring, lift: Lift): List<PatternPanel> {
    val width = s.getValue(Chest) / 2
    val length = s.getValue(FlatLength)
    val shoulders = s.getValue(ShoulderSpan)
    val shaped = fit.neck != Neckline.Straight
    val neck = if (shaped) s.getValue(NeckWidth) else s.getValue(Neck) / 2
    val hold = s.getValue(Underarm)
    val depth = s.getValue(Armhole)
    val arm = s.getValue(UpperArm)
    val shared = (width - hold - shoulders) / 2
    val shoulder = (shoulders - neck) / 2
    requireSize(length >= 4, FlatLength)
    requireSize(shoulders in 12 until width, ShoulderSpan)
    requireSize(shoulder >= (if (shaped) 4 else 3) && neck >= 4, if (shaped) NeckWidth else Neck)
    requireSize(shared > 0, Underarm)
    requireSize(depth >= 2 * shared + 4, Armhole)
    val otherArm = s[LeftArm] ?: arm
    for (field in listOf(UpperArm, LeftArm)) {
        s[field]?.let { fitRange(field, it, hold + 2 * shared + 8, width * 2 - 2) }
    }
    fun shift(cut: ArmCut, field: Dimension): Int {
        if (cut == ArmCut.Even) return 0
        val n = s.getValue(field)
        requireSize(n < hold / 2 && n < shared && depth >= 2 * (shared + n) + 4, field)
        return cut.sign * n
    }
    val right = shift(fit.right, RightShift)
    val left = shift(fit.left, LeftShift)
    val band = minOf(8, length / 3)
    val hem = List(length) { i -> if (i < band || i % 2 == 0) plain(width) else "P".repeat(width) }

    fun body(front: Boolean): List<PatternPanel> {
        val sign = if (front) 1 else -1
        val arms = ArmEdges(shared + sign * right, shared + sign * left)
        val keepR = hold / 2 - sign * right
        val keepL = hold / 2 - sign * left
        val lower = panel(if (front) Part.LowerFront else Part.LowerBack, hem,
            width, keepR, keepL, flatPiece = true, plainRows = band)
        val drop = lift.splitDepth(s[if (front) FrontDrop else BackDrop] ?: 0)
        val pieces = if (drop == 0) emptyList()
        else neckPieces(s, fit.neck, front, shoulders, depth, arms, length - band, lift)
        val initial = width - keepR - keepL
        val offsets = mutableListOf<Int>()
        val rows = List(depth - drop) { i ->
            val prev = arms.after(i)
            val next = arms.after(i + 1)
            val first = if (front) next.left < prev.left else next.right < prev.right
            val last = if (front) next.right < prev.right else next.left < prev.left
            offsets += if (front) arms.right - next.right else arms.left - next.left
            val n = shoulders + next.right + next.left
            if (drop == 0 && i >= depth - 2) plain(n)
            else flatLine(n, first, last, i % 2 == 1)
        }
        val upper = panel(if (front) Part.UpperFront else Part.UpperBack, rows, initial, shoulders,
            shoulder, neck, flatPiece = true, colourStart = length - band, offsets = offsets,
            colourOffset = if (front) keepR else keepL).copy(split = pieces.firstOrNull()?.split)
        return listOf(lower, upper) + pieces
    }

    val sleeves = sleeves(s, Part.Sleeve, hold)
    fun crown(arm: Int, shift: Int, extra: Int): PatternPanel {
        val cap = gauge.fitCap(arm, hold, shared, depth + extra, shift)
        val join = cap.join
        var live = arm - hold
        var col = 0
        fun decreasingRows(intervals: List<Int>) = intervals.runningFold(0, Int::plus).drop(1).toSet()
        val front = decreasingRows(cap.front)
        val back = decreasingRows(cap.back)
        val offsets = mutableListOf<Int>()
        val rows = List(cap.front.sum()) { row ->
            val first = row + 2 in front
            val last = row + 2 in back
            if (first) live--
            if (last) { live--; col++ }
            offsets += col
            if (row % 2 == 0) flatLine(live, first, last, false) else "P".repeat(live)
        }
        return panel(Part.Cap, rows, arm - hold, cap.top, hold, flatPiece = true,
            colourStart = s.getValue(SleeveLength) - minOf(8, s.getValue(SleeveLength) / 3),
            offsets = offsets).copy(capJoin = if (shift == 0) null else join,
            seams = SeamLengths(join.front.armholeMm + join.back.armholeMm, join.front.capMm + join.back.capMm))
    }
    val body = body(false) + body(true)
    requireSize(depth + lift.rows <= 400, ShoulderLift)
    val cap = crown(arm, right, lift.extra(false))
    val opposite = if (left == right && arm == otherArm && lift.rows == 0) cap
        else crown(otherArm, left, lift.extra(true))
    return body + listOf(sleeves[0], cap, sleeves[1], opposite.otherSide())
}

// Assemble the actual live cells, including the offset of each separately worked shoulder.
// Coordinates start at the hem. All pieces are shown with their right side facing out.
internal data class PatternBlock(val design: Design, val x: Int, val y: Int)

internal fun List<PatternPanel>.outline(front: Boolean): List<PatternBlock> {
    val lower = firstOrNull { it.part == if (front) Part.LowerFront else Part.LowerBack }
    val start = if (lower == null) null else lower.numbers[if (front) 1 else 2]
    val main = filter { panel ->
        if (front) panel.part in listOf(Part.Front, Part.UpperFront, Part.OpenFront)
        else panel.part == Part.Back || panel.part == Part.UpperBack
    }
    val base = main.first()
    val y = lower?.design?.motif?.height ?: 0
    return buildList {
        if (lower != null) add(PatternBlock(lower.design, 0, 0))
        for (piece in main) {
            add(PatternBlock(piece.design, start ?: if (piece.mirrored) piece.design.motif.width else 0, y))
        }
        val split = base.split ?: return@buildList
        val last = base.design.stitches.takeLast(base.design.motif.width)
        val outside = (start ?: 0) + last.indexOfFirst { it != '-' }
        val firstSpan = if (front) split.right else split.left
        for (piece in this@outline) {
            if (piece.part != (if (front) Part.FrontShoulder else Part.BackShoulder)) continue
            val offset = if (piece.mirrored == front) firstSpan + split.centre else 0
            add(PatternBlock(piece.design, outside + offset, y + base.design.motif.height))
        }
    }
}

// Line up the underarms on the same baseline. A cap is a flat continuation of
// the sleeve above the held underarm stitches.
internal fun List<PatternPanel>.sleeveOutlines(): List<List<PatternBlock>> {
    val sleeves = filter { it.part == Part.Sleeve || it.part == Part.DownSleeve || it.part == Part.SewSleeve }
    val top = sleeves.maxOf { it.design.motif.height }
    return sleeves.map { sleeve ->
        val cap = firstOrNull { it.part == Part.Cap && it.mirrored == sleeve.mirrored }
        buildList {
            add(PatternBlock(sleeve.design, 0, top - sleeve.design.motif.height))
            if (cap != null) add(PatternBlock(cap.design, sleeve.numbers[2] / 2, top))
        }
    }
}
