package com.finnvek.knittools

import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.data.local.ChartCodec
import org.junit.Assert.*
import org.junit.Test

class ChartCompletionTest {
    private val spec = CustomStitch('X', "tw", 2, 1, 2, "Twist two")
    private val original = Design("BAAABABA", listOf(-1, -16777216), Motif(4, 2), glossary = listOf(spec))
    private val chart = checkNotNull(original.putStitch(0, spec))

    @Test fun savedSymbolsPreserveWidthCountsAndExplanations() {
        val bytes = ChartCodec.encode(chart)
        assertEquals(3, bytes.first().toInt())
        val saved = ChartCodec.decode(bytes)
        assertEquals(chart, saved)
        assertEquals(StitchRow(4, 3, "2×K, tw"), saved.commands(1))
        assertEquals(listOf(2), saved.unbalanced())
        assertNull(saved.putStitch(1, Operation.Purl))
        assertNull(saved.putStitch(3, spec))
        assertEquals(saved, saved.mirroredPiece().mirroredPiece())
        assertTrue(saved.mirroredPiece().writtenRows()[0].contains("tw, 2×K"))
    }

    @Test fun corruptAndCollidingCommandsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { spec.copy(glyph = '.') }
        assertThrows(IllegalArgumentException::class.java) { spec.copy(glyph = 'K') }
        assertThrows(IllegalArgumentException::class.java) { spec.copy(label = "a b") }
        assertThrows(IllegalArgumentException::class.java) { spec.copy(uses = -1) }
        assertThrows(IllegalArgumentException::class.java) { spec.copy(span = 9) }
        for (other in listOf(chart.copy(glossary = emptyList()), chart.copy(glossary = listOf(spec, spec)),
                chart.copy(glossary = listOf(spec.copy(label = "K"))),
                chart.copy(stitches = "XKKKKKKK"))) {
            assertTrue(runCatching { ChartCodec.encode(other) }.isFailure)
        }
    }

    @Test fun hiddenLayerAndCatchFollowGridOperations() {
        val start = original.stack(listOf(InkLayer("active", original.cells),
            InkLayer("hidden", "ABAAAABA", visible = false, locked = true)), 0).copy(catches = mapOf(2 to 'B'))
        val moved = start.shift(1, 1)
        assertEquals(mapOf(7 to 'B'), moved.catches)
        assertEquals(start, moved.shift(-1, -1))
        assertEquals(start, start.turn().turn().turn().turn())
        assertEquals(start, start.splice(true, 1, true).design.splice(true, 1, false).design)
        assertEquals(1, start.splice(true, 1, false).lost)
        assertEquals(moved, ChartCodec.decode(ChartCodec.encode(moved)))
        assertEquals(start, start.mirroredPiece().mirroredPiece())
    }

    @Test fun selectExportAndResizeRetainHiddenInkAndWholeSymbols() {
        val layered = chart.stack(listOf(InkLayer("front", chart.cells),
            InkLayer("reverse", "ABAAAABA", visible = false)), 0).copy(catches = mapOf(2 to 'B'))
        val row = Region(0, 0, 4, 1)
        val part = layered.extract(row)
        assertEquals("X.KK", part.stitches)
        assertEquals("ABAA", part.layers.last().cells)
        assertEquals(part, ChartCodec.decode(ChartCodec.encode(part)))
        val tiled = layered.transform(row, EditArea.Tile, up = 2).design
        assertEquals("X.KKX.KK", tiled.stitches)
        assertEquals(mapOf(2 to 'B', 6 to 'B'), tiled.catches)
        assertEquals("ABAAABAA", tiled.layers.last().cells)
        assertEquals(tiled, ChartCodec.decode(ChartCodec.encode(tiled)))
        val wider = tiled.resize(Motif(6, 2), false).design
        assertEquals(mapOf(4 to 'B', 10 to 'B'), wider.catches)
        assertEquals(tiled, wider.resize(tiled.motif, false).design)
        assertFalse(tiled.wholeSymbols(Region(1, 0, 2, 1)))
        assertThrows(IllegalArgumentException::class.java) { tiled.resize(Motif(3, 2), false) }
        assertThrows(IllegalArgumentException::class.java) { tiled.transform(Region(2, 0, 1, 1), EditArea.Copy, 1, 1) }
        val locked = tiled.stack(tiled.layers.map { it.copy(locked = true) }, 0)
        assertThrows(IllegalArgumentException::class.java) { locked.transform(row, EditArea.Clear) }
        assertTrue(locked.extract(row).layers.all { it.locked })
    }

    @Test fun selectionMirrorChangesOnlyTheSelectedCableAndItsHandedness() {
        val cables = original.copy(stitches = "F...F...")
        val row = Region(0, 1, 4, 1)
        val mirrored = cables.transform(row, EditArea.FlipAcross).design
        assertEquals("F...B...", mirrored.stitches)
        assertEquals(cables, mirrored.transform(row, EditArea.FlipAcross).design)
        assertEquals("F...KKKK", mirrored.transform(row, EditArea.Clear).design.stitches)
    }

    @Test fun stampOnActiveLayerAndCountOnlyWorkedCellsOfSleeve() {
        val layered = chart.stack(listOf(InkLayer("front", chart.cells, locked = true),
            InkLayer("over", "AAAAAAAA")), 1)
        val stamp = Design("B", original.palette, Motif(1,1))
        val next = checkNotNull(layered.place(stamp, 1, 0, true)).design
        assertEquals("ABAAAAAA", next.layers[1].cells)
        assertEquals(chart.cells, next.layers[0].cells)
        assertEquals(chart.stitches, next.stitches)
        assertEquals(next, ChartCodec.decode(ChartCodec.encode(next)))
        assertNull(layered.stack(layered.layers, 0).place(stamp, 1, 0, true))
        val sleeve = Placement(original, Piece.Sleeve, 4, 8, 3, 0, false).template()
        assertEquals(18L, checkNotNull(sleeve.estimate(50, 2.0, 5.0, 1)).values.sumOf { it.count })
        assertNull(chart.estimate(50, 2.0, 5.0, 1))
    }

    @Test fun shapedGarmentsConsumeEveryPreviousRowAndSkipEmptySpace() {
        for (piece in Piece.entries) {
            for ((first, last) in listOf(60 to 8, 24 to 60, 53 to 25, 30 to 30)) {
                val p = Placement(original, piece, first, last, 42, 0, false)
                val made = p.template(shaped = true)
                assertEquals(made, ChartCodec.decode(ChartCodec.encode(made)))
                assertTrue(made.unbalanced().isEmpty())
                if (first == last) assertTrue(made.stitches.isEmpty())
                else assertEquals(first, made.commands(1).input)
                val other = Placement(original, piece, first, last, 42, 0, true).template(true)
                assertEquals(made.mirroredPiece(), other)
                for ((i, n) in p.counts.withIndex()) {
                    if (first != last) assertEquals(n, made.commands(i + 1).output)
                    assertEquals(n, made.workingRow(i + 1).length)
                    assertEquals(n, made.runs(i + 1, false).sumOf { it.second })
                }
                assertEquals(p.counts.sum().toLong(), checkNotNull(made.estimate(50, 2.0, 5.0, 1)).values.sumOf { it.count })
            }
        }
    }

    @Test fun waistAndSleeveHaveMeasuredAndEditableShaping() {
        assertEquals(60, measuredCount("25", .24, false))
        assertEquals(61, measuredCount("10", .24, true))
        assertEquals(33, measuredCount("13,75", .24, false))
        assertNull(measuredCount("1.2.3", .24, true))
        assertNull(measuredCount("12", null, true))
        val s = Placement(original, Piece.Body, 70, 72, 60, 2, false,
            listOf(ShapingPoint(12, 70), ShapingPoint(32, 54), ShapingPoint(40, 54)), true)
        assertEquals(70, s.counts[11])
        assertEquals(54, s.counts[31])
        assertEquals(54, s.counts[39])
        assertEquals(72, s.counts.last())
        val made = s.template(true)
        assertTrue(made.unbalanced().isEmpty())
        assertTrue(made.stitches.contains('L'))
        assertTrue(made.stitches.contains('/'))
        val bad = Placement(original, Piece.Hat, 40, 8, 2, 0, false)
        assertEquals(2, bad.invalidRow)
        assertThrows(IllegalArgumentException::class.java) { bad.template(true) }
        assertThrows(IllegalArgumentException::class.java) {
            Placement(original, Piece.Sock, 50, 8, 20, 0, false, listOf(ShapingPoint(20, 24)))
        }
    }

    @Test fun carriesAndCatchesAcrossUnequalRowsUseRealStitchPositions() {
        val design = original.copy(cells = "ABAA" + "AAAB", stitches = "-KK-KKKK",
            fromLeft = true, catches = mapOf(6 to 'B'))
        assertEquals("BA", design.workingRow(1))
        assertEquals("AB", design.workingRow(1, false))
        assertEquals(1, design.indexAt(1, 0))
        assertEquals(2, design.indexAt(1, 0, false))
        val gap = design.nextRound(1, 2).single()
        assertEquals(Carry('B', 1, 4), gap)
        assertEquals(listOf(Carry('B', 1, 3)), design.remaining(1, listOf(gap), true))
        val empty = design.copy(stitches = "----KKKK")
        assertTrue(empty.runs(1, true).isEmpty())
        assertTrue(empty.nextRound(1, 1).isEmpty())
        assertTrue(empty.workingRow(1).carries(true, 1).isEmpty())
    }

    @Test fun physicalSwatchPreservesFractionalCountsAndUnits() {
        assertEquals(22.5 / 85, checkNotNull(swatchDensity("22,5", "8,5", false)), 1e-12)
        assertEquals(20 / 101.6, checkNotNull(swatchDensity("20", "4", true)), 1e-12)
        assertNull(swatchDensity("25", "0", true))
        assertNull(swatchDensity("0", "10", false))
        assertNull(swatchDensity("10", "1e2", false))
    }

    @Test fun structuralTransformsRejectBrokenSpans() {
        assertThrows(IllegalArgumentException::class.java) { chart.turn() }
        assertThrows(IllegalArgumentException::class.java) { chart.shift(-1, 0) }
        assertThrows(IllegalArgumentException::class.java) { chart.splice(true, 1, true) }
        assertThrows(IllegalArgumentException::class.java) { chart.extract(Region(1, 0, 2, 2)) }
        val whole = chart.extract(Region(0, 0, 2, 2))
        assertEquals("X.KK", whole.stitches)
        assertEquals(whole, ChartCodec.decode(ChartCodec.encode(whole)))
        assertEquals(chart, chart.shift(1, 1).shift(-1, -1))
    }

    @Test fun onlyMatchingCatchesShortenFloatsAndClosingJoinIsExplicit() {
        val d = original.copy(fromLeft = true, cells = "AAABBAAA")
        val gap = Carry('B', 1, 6)
        assertTrue(d.nextRound(2, 5).isEmpty())
        assertEquals(listOf(gap), d.nextRound(2, 5, true))
        assertEquals(listOf(Carry('B', 1, 2), Carry('B', 4, 3)),
            d.copy(catches = mapOf(7 to 'B')).remaining(2, listOf(gap), true))
        assertEquals(listOf(gap), d.copy(catches = mapOf(7 to 'A')).remaining(2, listOf(gap), true))
        assertEquals(listOf(Carry('B', 0, 1), Carry('B', 2, 1)),
            d.copy(catches = mapOf(1 to 'B')).remaining(1, listOf(Carry('B',0,3))))
    }

    @Test fun allPiecesUseRequestedCountsAndReflectOccupiedCellsOnly() {
        for (piece in Piece.entries) {
            val a = Placement(original, piece, 61, 18, 30, 1, false)
            val b = Placement(original, piece, 61, 18, 30, 1, true)
            val template = a.template()
            assertEquals(61, a.counts.first())
            assertEquals(18, a.counts.last())
            assertTrue(a.counts.zipWithNext().all { it.first >= it.second })
            assertEquals(a.counts.sum(), template.stitches.count { it != '-' })
            assertEquals(template, ChartCodec.decode(ChartCodec.encode(template)))
            for ((r, n) in a.counts.withIndex()) {
                assertEquals(n, template.commands(r + 1).output)
                for (x in 0 until n) assertEquals(a.colour(r, x), b.colour(r, n - x - 1))
            }
        }
        val sleeve = Placement(original, Piece.Sleeve, 28, 62, 120, 0, false)
        assertEquals(62, sleeve.template().motif.width)
        assertThrows(IllegalArgumentException::class.java) { Placement(original, Piece.Hat, 301, 2, 10, 0, false) }
    }

    @Test fun appendixUsesFlatReversalsAndCustomNumberingWithoutLeakingLabels() {
        val flat = chart.copy(flat = true, labels = listOf("Private", "Other"))
        val print = ChartPrint(ChartFormat.A4, across = 2, appendix = true, firstNumber = 20)
        val pages = print.layout(flat)
        assertEquals(2, pages.count)
        assertTrue(pages.appendixLines.first().contains("Twist two"))
        assertTrue(pages.appendixLines[1].startsWith("20 ← 2× [ 3A  1B"))
        assertTrue(pages.appendixLines[2].startsWith("21 → 2× [ 1B  1A"))
        assertFalse(pages.appendixLines.any { "Private" in it })
        assertTrue(print.copy(names = true).layout(flat).appendixLines.any { "Private" in it })
        val large = Design("AB".repeat(60000), original.palette, Motif(300,400))
        assertFalse(print.layout(large).supported)
    }

    @Test fun measuredPhotoRowsFollowTheSelectedEdgesAndGauge() {
        val photo = ChartPixels(200, 100, IntArray(20000))
        val gauge = ChartGauge(.2, .3)
        val ratio = checkNotNull(gauge.ratio)
        assertEquals(30, photo.proportionalHeight(40, Crop(), ratio))
        val centre = Crop(corners = listOf(.25, .0, .75, .0, .75, 1.0, .25, 1.0))
        assertEquals(60, photo.proportionalHeight(40, centre, ratio))
        assertEquals(60, photo.proportionalHeight(40, Crop(25, 0, 75, 100), ratio))
        assertEquals(60, photo.proportionalHeight(40, centre.copy(bowY = .08), ratio))
    }

    @Test fun alignmentCorrectsBowedRowsUnderUnevenLightAndPreservesGoodFrames() {
        val size = Motif(8, 8)
        val pixels = ChartPixels(160, 160, IntArray(160 * 160) { p ->
            val x = p % 160
            val y = p / 160
            val intensity = 110 + x * 140 / 160
            val green = if ((x / 20 + y / 20) % 2 == 0) intensity else intensity / 5
            -0x1000000 or (intensity shl 16) or (green shl 8) or green
        })
        val frame = Crop(corners = listOf(.0, .0, 1.0, .0, 1.0, 1.0, .0, 1.0))
        assertEquals(frame, pixels.align(size, frame))
        val uneven = frame.copy(bowY = .08)
        val fixed = pixels.align(size, uneven)
        assertNotEquals(uneven, fixed)
        val sample = pixels.fabric(size, fixed, 2)
        val before = pixels.fabric(size, uneven, 2)
        assertTrue("Flags ${before.uncertain.size} to ${sample.uncertain.size} after $fixed",
            sample.uncertain.size < before.uncertain.size)
        val chart = sample.design
        for (row in 0..7) for (col in 0..7) {
            val slot = chart.cells[size.tileIndex(col, row)] - 'A'
            val rgb = chart.palette[slot]
            assertEquals((row + col) % 2 == 0, (rgb shr 8 and 255) > (rgb shr 16 and 255) / 2)
        }
        assertThrows(IllegalArgumentException::class.java) { frame.copy(bowX = .15, bowY = .1) }
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            pixels.align(size, uneven) { throw java.util.concurrent.CancellationException() }
        }
    }

    @Test fun recognisesRegularLatticeAndRejectsFlatAndCrossedCorners() {
        val fabric = ChartPixels(96,80,IntArray(96*80) {
            val x = it % 96
            val y = it / 96
            if ((x/12 + y/10) % 2 == 0) -1 else -16777216
        })
        assertEquals(Motif(8,8), fabric.lattice(Crop()))
        val sample = fabric.fabric(Motif(8,8), Crop(), 2)
        assertTrue(sample.uncertain.isEmpty())
        for (row in 0..7) for (col in 0..7) {
            val id = sample.design.cells[sample.design.motif.tileIndex(col, row)]
            assertEquals(if ((row+col)%2 == 0) -1 else -16777216, sample.design.palette[id - 'A'])
        }
        val solid = ChartPixels(32,32,IntArray(1024) { -1 })
        assertNull(solid.lattice(Crop()))
        assertThrows(IllegalArgumentException::class.java) {
            Crop(corners = listOf(.0,.0,1.0,1.0,.0,1.0,1.0,.0))
        }
        val angled = Crop(corners = listOf(.1,.0,1.0,.1,.9,.9,.0,1.0))
        assertEquals(.5, angled.x(.5,.5), .0001)
        assertTrue(solid.fabric(Motif(12,12), angled, 2).uncertain.isNotEmpty())
    }
}
