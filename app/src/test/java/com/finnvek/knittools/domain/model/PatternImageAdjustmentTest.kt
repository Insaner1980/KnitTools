package com.finnvek.knittools.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

class PatternImageAdjustmentTest {
    @Test
    fun `quarter turns are exact and four left turns return to the accepted fine angle`() {
        var adjustment = PatternImageAdjustment()
        val expected = listOf(1200 to 1600, 1600 to 1200, 1200 to 1600, 1600 to 1200)
        expected.forEach { (width, height) ->
            val bounds = adjustment.bounds(1200.0, 1600.0)
            assertEquals(width.toDouble(), bounds.width, 0.0)
            assertEquals(height.toDouble(), bounds.height, 0.0)
            adjustment = adjustment.rotateLeft()
        }
        assertEquals(PatternImageAdjustment(), adjustment)
        val fine = PatternImageAdjustment(fineTenths = -35)
        assertEquals(fine, (1..4).fold(fine) { current, _ -> current.rotateLeft() })
    }

    @Test
    fun `all corners fit outward rounded bounds without scaling or a sign reversal`() {
        for (turn in 0..3) {
            for (fine in listOf(-150, -35, -1, 0, 1, 35, 150)) {
                val adjustment = PatternImageAdjustment(turn, fine)
                val bounds = adjustment.bounds(1200.0, 1600.0)
                val angle = Math.toRadians(adjustment.degrees.toDouble())
                assertEquals(cos(angle), bounds.cosine, 0.000001)
                assertEquals(sin(angle), bounds.sine, 0.000001)
                val pageWidth = ceil(bounds.width)
                val pageHeight = ceil(bounds.height)
                for (x in listOf(-600.0, 600.0)) {
                    for (y in listOf(-800.0, 800.0)) {
                        val rotatedX = pageWidth / 2 + x * bounds.cosine - y * bounds.sine
                        val rotatedY = pageHeight / 2 + x * bounds.sine + y * bounds.cosine
                        assertTrue(rotatedX in -0.000001..(pageWidth + 0.000001))
                        assertTrue(rotatedY in -0.000001..(pageHeight + 0.000001))
                    }
                }
            }
        }
    }

    @Test
    fun `rotation preserves the center on odd tiny square tall and wide images`() {
        val sizes = listOf(1 to 1, 481 to 481, 1800 to 201, 199 to 1800, 1301 to 855)
        sizes.forEach { (width, height) ->
            val original = PatternImageAdjustment().bounds(width.toDouble(), height.toDouble())
            assertEquals(width.toDouble(), original.width, 0.0)
            assertEquals(height.toDouble(), original.height, 0.0)
            val turned = PatternImageAdjustment(3).bounds(width.toDouble(), height.toDouble())
            assertEquals(height.toDouble(), turned.width, 0.0)
            assertEquals(width.toDouble(), turned.height, 0.0)
            val adjusted = PatternImageAdjustment(1, 35).bounds(width.toDouble(), height.toDouble())
            assertTrue(adjusted.width > 0 && adjusted.height > 0)
            assertEquals(1.0, adjusted.cosine * adjusted.cosine + adjusted.sine * adjusted.sine, 0.000001)
        }
    }
}
