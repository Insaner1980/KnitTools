package com.finnvek.knittools.domain.calculator

import com.finnvek.knittools.domain.model.NormalizedPatternBounds
import com.finnvek.knittools.domain.model.NormalizedPatternPoint
import com.finnvek.knittools.domain.model.PatternAnnotationKind
import com.finnvek.knittools.domain.model.PatternAnnotationLimits
import com.finnvek.knittools.domain.model.ShapePayload
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

fun simplifyFreehandPoints(
    points: List<NormalizedPatternPoint>,
    tolerance: Float,
    maxPoints: Int = PatternAnnotationLimits.MAX_FREEHAND_POINTS,
): List<NormalizedPatternPoint> {
    if (points.size <= 2) return points
    val safeTolerance = tolerance.takeIf { it.isFinite() && it >= 0f } ?: 0f
    val simplified = simplifyRange(points, safeTolerance)
    if (simplified.size <= maxPoints.coerceAtLeast(2)) return simplified
    val step = ceil((simplified.size - 1).toDouble() / (maxPoints - 1).coerceAtLeast(1)).toInt()
    return buildList {
        add(simplified.first())
        var index = step
        while (index < simplified.lastIndex) {
            add(simplified[index])
            index += step
        }
        add(simplified.last())
    }
}

fun boundingBox(points: List<NormalizedPatternPoint>): NormalizedPatternBounds? {
    if (points.isEmpty()) return null
    return NormalizedPatternBounds(
        left = points.minOf(NormalizedPatternPoint::x),
        top = points.minOf(NormalizedPatternPoint::y),
        right = points.maxOf(NormalizedPatternPoint::x),
        bottom = points.maxOf(NormalizedPatternPoint::y),
    )
}

fun isPointNearStroke(
    point: NormalizedPatternPoint,
    stroke: List<NormalizedPatternPoint>,
    tolerance: Float,
): Boolean {
    if (stroke.isEmpty()) return false
    if (stroke.size == 1) return distance(point, stroke.first()) <= tolerance
    for (index in 1 until stroke.size) {
        if (pointSegmentDistance(point, stroke[index - 1], stroke[index]) <= tolerance) return true
    }
    return false
}

fun isPointNearShape(
    kind: PatternAnnotationKind,
    shape: ShapePayload,
    point: NormalizedPatternPoint,
    tolerance: Float,
): Boolean =
    when (kind) {
        PatternAnnotationKind.LINE,
        PatternAnnotationKind.ARROW,
        -> pointSegmentDistance(point, shape.start, shape.end) <= tolerance

        PatternAnnotationKind.RECTANGLE -> isPointNearRectangle(point, shape, tolerance)

        PatternAnnotationKind.ELLIPSE -> isPointNearEllipse(point, shape, tolerance)

        else -> false
    }

private fun simplifyRange(
    points: List<NormalizedPatternPoint>,
    tolerance: Float,
): List<NormalizedPatternPoint> =
    buildList {
        add(points.first())
        val pendingEnds = ArrayDeque<Int>()
        pendingEnds.addLast(points.lastIndex)
        var start = 0
        while (pendingEnds.isNotEmpty()) {
            val end = pendingEnds.last()
            val first = points[start]
            val last = points[end]
            var farthestDistance = tolerance
            var split = -1
            for (index in start + 1 until end) {
                val fraction = (index - start).toFloat() / (end - start)
                val pressure = first.pressure + (last.pressure - first.pressure) * fraction
                val deviation = abs(points[index].pressure - pressure)
                val distance = maxOf(pointSegmentDistance(points[index], first, last), deviation)
                if (distance > farthestDistance) {
                    farthestDistance = distance
                    split = index
                }
            }
            if (split >= 0) {
                pendingEnds.addLast(split)
            } else {
                add(last)
                start = pendingEnds.removeLast()
            }
        }
    }

private fun isPointNearRectangle(
    point: NormalizedPatternPoint,
    shape: ShapePayload,
    tolerance: Float,
): Boolean {
    val left = minOf(shape.start.x, shape.end.x)
    val right = maxOf(shape.start.x, shape.end.x)
    val top = minOf(shape.start.y, shape.end.y)
    val bottom = maxOf(shape.start.y, shape.end.y)
    val inside = point.x in left..right && point.y in top..bottom
    if (shape.fillArgb != null && shape.fillAlpha > 0f && inside) return true
    val otherStart = NormalizedPatternPoint(shape.start.x, shape.end.y)
    val otherEnd = NormalizedPatternPoint(shape.end.x, shape.start.y)
    return pointSegmentDistance(point, shape.start, otherStart) <= tolerance ||
        pointSegmentDistance(point, otherStart, shape.end) <= tolerance ||
        pointSegmentDistance(point, shape.end, otherEnd) <= tolerance ||
        pointSegmentDistance(point, otherEnd, shape.start) <= tolerance
}

private fun isPointNearEllipse(
    point: NormalizedPatternPoint,
    shape: ShapePayload,
    tolerance: Float,
): Boolean {
    val radiusX = abs(shape.end.x - shape.start.x) / 2f
    val radiusY = abs(shape.end.y - shape.start.y) / 2f
    if (radiusX == 0f || radiusY == 0f) return pointSegmentDistance(point, shape.start, shape.end) <= tolerance
    val centerX = (shape.start.x + shape.end.x) / 2f
    val centerY = (shape.start.y + shape.end.y) / 2f
    val normalizedDistance =
        sqrt(
            ((point.x - centerX) / radiusX) * ((point.x - centerX) / radiusX) +
                ((point.y - centerY) / radiusY) * ((point.y - centerY) / radiusY),
        )
    if (shape.fillArgb != null && shape.fillAlpha > 0f && normalizedDistance <= 1f) return true
    val x = abs(point.x - centerX).toDouble()
    val y = abs(point.y - centerY).toDouble()
    val distance =
        if (radiusX >= radiusY) {
            ellipseBoundaryDistance(x, y, radiusX.toDouble(), radiusY.toDouble())
        } else {
            ellipseBoundaryDistance(y, x, radiusY.toDouble(), radiusX.toDouble())
        }
    return distance <= tolerance
}

// Closest-point bisection in the first quadrant, with major radius a >= b.
// See Eberly, Distance from a Point to an Ellipse, section 2.9.
private fun ellipseBoundaryDistance(
    x: Double,
    y: Double,
    a: Double,
    b: Double,
): Double {
    if (a == b) return abs(hypot(x, y) - a)
    if (x == 0.0) return abs(y - b)
    if (y == 0.0) {
        val numerator = a * x
        val denominator = a * a - b * b
        if (numerator >= denominator) return abs(x - a)
        val cosine = numerator / denominator
        return hypot(a * cosine - x, b * sqrt(1.0 - cosine * cosine))
    }
    val q0 = x / a
    val q1 = y / b
    val ratio = (a / b) * (a / b)
    var lower = q1 - 1.0
    var upper = if (q0 * q0 + q1 * q1 < 1.0) 0.0 else hypot(ratio * q0, q1) - 1.0
    repeat(64) {
        val middle = (lower + upper) / 2.0
        val major = ratio * q0 / (middle + ratio)
        val minor = q1 / (middle + 1.0)
        if (major * major + minor * minor > 1.0) lower = middle else upper = middle
    }
    val root = (lower + upper) / 2.0
    return hypot(ratio * x / (root + ratio) - x, y / (root + 1.0) - y)
}

private fun pointSegmentDistance(
    point: NormalizedPatternPoint,
    start: NormalizedPatternPoint,
    end: NormalizedPatternPoint,
): Float {
    val deltaX = end.x - start.x
    val deltaY = end.y - start.y
    val lengthSquared = deltaX * deltaX + deltaY * deltaY
    if (lengthSquared == 0f) return distance(point, start)
    val projection = (((point.x - start.x) * deltaX + (point.y - start.y) * deltaY) / lengthSquared).coerceIn(0f, 1f)
    return hypot(point.x - (start.x + projection * deltaX), point.y - (start.y + projection * deltaY))
}

private fun distance(
    first: NormalizedPatternPoint,
    second: NormalizedPatternPoint,
): Float = hypot(first.x - second.x, first.y - second.y)
