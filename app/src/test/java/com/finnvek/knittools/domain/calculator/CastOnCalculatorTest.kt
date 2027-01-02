package com.finnvek.knittools.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CastOnCalculatorTest {
    @Test
    fun `basic cast on for 20cm at 22 stitches per 10cm`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                ),
            )
        assertEquals(44, result.stitches)
        assertNull(result.adjustedDown)
        assertNull(result.adjustedUp)
    }

    @Test
    fun `cast on with edge stitches`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                    edgeStitches = 2,
                ),
            )
        assertEquals(46, result.stitches)
    }

    @Test
    fun `cast on with pattern repeat adjusts to nearest multiple`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                    patternRepeat = 6,
                ),
            )
        assertNotNull(result.adjustedDown)
        assertNotNull(result.adjustedUp)
        assertEquals(0, requireNotNull(result.adjustedDown) % 6)
        assertEquals(0, requireNotNull(result.adjustedUp) % 6)
    }

    @Test
    fun `cast on with pattern repeat and edge stitches`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                    patternRepeat = 8,
                    edgeStitches = 2,
                ),
            )
        assertNotNull(result.adjustedDown)
        assertNotNull(result.adjustedUp)
        assertEquals(0, (requireNotNull(result.adjustedDown) - 2) % 8)
    }

    @Test
    fun `pattern repeat larger than body stitches chooses first usable repeat`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 2.0,
                    stitchGauge = 22.0,
                    patternRepeat = 10,
                ),
            )
        assertEquals(10, result.stitches)
        assertNull(result.adjustedDown)
        assertEquals(10, result.adjustedUp)
    }

    @Test
    fun `exact repeat gives only the body width in either unit`() {
        for ((inches, width) in listOf(false to 48.0, true to 19.2)) {
            for (edges in listOf(0, 2)) {
                val result = requireNotNull(CastOnCalculator.calculate(width, 20.0, inches, 4, edges))
                assertEquals(96 + edges, result.stitches)
                assertEquals(width, result.actualWidth, 0.000001)
                assertNull(result.adjustedDown)
                assertNull(result.adjustedUp)
            }
        }
        val between = requireNotNull(CastOnCalculator.calculate(48.5, 20.0, patternRepeat = 4, edgeStitches = 2))
        assertEquals(98, between.adjustedDown)
        assertEquals(102, between.adjustedUp)
        assertEquals(48.0, requireNotNull(between.adjustedDownWidth), 0.000001)
        assertEquals(50.0, requireNotNull(between.adjustedUpWidth), 0.000001)
    }

    @Test
    fun `imperial gauge calculation`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 8.0,
                    stitchGauge = 22.0,
                    useInches = true,
                ),
            )
        assertEquals(44, result.stitches)
    }

    @Test
    fun `pattern repeat proximity uses width derived body stitches`() {
        // rawStitches=27, edgeStitches=3 → bodyStitches=27
        // nearestDown=20, nearestUp=30
        // Body 27 is closer to 30 (diff 3) than 20 (diff 7) → should pick up
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 12.3,
                    stitchGauge = 22.0,
                    patternRepeat = 10,
                    edgeStitches = 3,
                ),
            )
        // totalDown = 20 + 3 = 23, totalUp = 30 + 3 = 33
        assertEquals(33, result.stitches)
        assertEquals(23, result.adjustedDown)
        assertEquals(33, result.adjustedUp)
    }

    @Test
    fun `pattern repeat with edge stitches snaps body before adding edges`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 25.0,
                    stitchGauge = 22.0,
                    patternRepeat = 6,
                    edgeStitches = 4,
                ),
            )
        assertEquals(58, result.stitches)
        assertEquals(58, result.adjustedDown)
        assertEquals(64, result.adjustedUp)
    }

    @Test
    fun `pattern repeat of 1 works`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                    patternRepeat = 1,
                ),
            )
        // Every integer is a multiple of 1, so nearestDown = bodyStitches
        assertEquals(44, result.stitches)
        assertNull(result.adjustedDown)
        assertNull(result.adjustedUp)
    }

    @Test
    fun `edge stitches larger than raw does not crash`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 5.0,
                    stitchGauge = 22.0,
                    patternRepeat = 10,
                    edgeStitches = 20,
                ),
            )
        // rawStitches=11, bodyStitches=11, nearestDown=10, totalDown=30
        assertEquals(30, result.adjustedDown)
        assertNotNull(result.adjustedUp)
    }

    @Test
    fun `half stitch rounds up`() {
        // 10.25 × (20/10) = 20.5 → roundToInt() = 21
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 10.25,
                    stitchGauge = 20.0,
                ),
            )
        assertEquals(21, result.stitches)
    }

    @Test
    fun `equidistant pattern repeat picks down`() {
        // bodyStitches=25, patternRepeat=10 → nearestDown=20, nearestUp=30, diff=5 both
        // Tie-breaks to down via <=
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 12.5,
                    stitchGauge = 20.0,
                    patternRepeat = 10,
                ),
            )
        assertEquals(20, result.stitches)
        assertEquals(20, result.adjustedDown)
        assertEquals(30, result.adjustedUp)
    }

    @Test
    fun `actual width is calculated`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = 20.0,
                    stitchGauge = 22.0,
                ),
            )
        assertEquals(20.0, result.actualWidth, 0.5)
    }

    @Test
    fun `cast on rejects invalid dimensions and nonfinite counts`() {
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach {
            assertNull(CastOnCalculator.calculate(desiredWidth = it, stitchGauge = 22.0))
            assertNull(CastOnCalculator.calculate(desiredWidth = 20.0, stitchGauge = it))
        }
        assertNull(CastOnCalculator.calculate(20.0, 22.0, edgeStitches = -1))
        assertNull(CastOnCalculator.calculate(Double.MAX_VALUE, 22.0))
    }

    @Test
    fun `edge stitches cannot wrap the whole count to a plausible result`() {
        assertNull(CastOnCalculator.calculate(20.0, 22.0, edgeStitches = Int.MAX_VALUE))
        assertNull(CastOnCalculator.calculate(20.0, 22.0, patternRepeat = 6, edgeStitches = Int.MAX_VALUE))
    }

    @Test
    fun `repeat upper option outside integer range is omitted while valid lower remains`() {
        val result =
            requireNotNull(
                CastOnCalculator.calculate(
                    desiredWidth = (Int.MAX_VALUE - 0.1) / 10.0,
                    stitchGauge = 100.0,
                    patternRepeat = 2,
                    edgeStitches = 1,
                ),
            )
        assertEquals(Int.MAX_VALUE, result.stitches)
        assertEquals(Int.MAX_VALUE, result.adjustedDown)
        assertNull(result.adjustedUp)
        assertNull(result.adjustedUpWidth)
    }

    @Test
    fun `small body may still reach a usable repeat or include edge stitches`() {
        assertEquals(6, requireNotNull(CastOnCalculator.calculate(0.1, 20.0, patternRepeat = 6)).stitches)
        assertEquals(2, requireNotNull(CastOnCalculator.calculate(0.1, 20.0, edgeStitches = 2)).stitches)
        val withoutEdges = requireNotNull(CastOnCalculator.calculate(0.1, 20.0))
        assertEquals(0, withoutEdges.stitches)
        assertEquals(0.0, withoutEdges.actualWidth, 0.0)
        assertNull(withoutEdges.adjustedDown)
        assertNull(withoutEdges.adjustedUp)
    }

    @Test
    fun `decimal midpoint is not shifted by floating point gauge conversion`() {
        for ((width, expected) in listOf(12.49 to 12, 12.5 to 12, 12.51 to 14)) {
            val result = requireNotNull(CastOnCalculator.calculate(width, 10.4, patternRepeat = 2))
            assertEquals(expected, result.stitches)
        }
    }

    @Test
    fun `repeat selection uses the unrounded body count around the midpoint`() {
        for ((width, expected) in listOf(11.6 to 8, 12.0 to 8, 12.4 to 16)) {
            val result = requireNotNull(CastOnCalculator.calculate(width, 10.0, patternRepeat = 8))
            assertEquals(expected, result.stitches)
            assertEquals(expected.toDouble(), result.actualWidth, 0.000001)
            val edges = requireNotNull(CastOnCalculator.calculate(width, 10.0, patternRepeat = 8, edgeStitches = 2))
            assertEquals(expected + 2, edges.stitches)
            val imperial = requireNotNull(CastOnCalculator.calculate(width, 4.0, useInches = true, patternRepeat = 8))
            assertEquals(expected, imperial.stitches)
        }
    }
}
