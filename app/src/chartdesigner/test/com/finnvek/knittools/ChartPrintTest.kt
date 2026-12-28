package com.finnvek.knittools

import com.finnvek.knittools.domain.calculator.ChartFormat
import com.finnvek.knittools.domain.calculator.ChartPrint
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartPrintTest {
    private val design = Design("ABBBAA", listOf(-1, -2), Motif(3, 2))

    @Test fun pngOrdersRowsFromBottomAndJoinsRepeats() {
        val pages = ChartPrint(ChartFormat.PNG, 5, 2).layout(design)
        assertEquals(1, pages.count)
        assertEquals("ABB".repeat(5), (0..14).map { pages.symbol(it, 0) }.joinToString(""))
        assertEquals("BAA".repeat(5), (0..14).map { pages.symbol(it, 3) }.joinToString(""))
    }

    @Test fun maximumTilesCoverEachStitchOnceAndRejectOversizeOutput() {
        val maximum = design.copy(motif = Motif(300, 400), cells = "AB".repeat(60000))
        assertFalse(ChartPrint(ChartFormat.PNG).layout(maximum).supported)
        assertFalse(ChartPrint(ChartFormat.A4, 8, 8).layout(maximum).supported)
        for (paper in listOf(ChartFormat.A4, ChartFormat.Letter)) for (wide in listOf(false, true)) {
            val pages = ChartPrint(paper, landscape = wide).layout(maximum)
            assertTrue(pages.supported)
            val seen = IntArray(120000)
            repeat(pages.count) {
                val tile = pages.page(it)
                repeat(tile.height) { r ->
                    repeat(tile.width) { c -> seen[(tile.y + r) * pages.columns + tile.x + c]++ }
                }
            }
            assertTrue(seen.all { it == 1 })
        }
    }
}
