package com.finnvek.knittools

import com.finnvek.knittools.domain.calculator.*
import org.junit.Assert.*
import org.junit.Test

class ChartStructureTest {
    private val source = sockBand().copy(gauge = ChartGauge(.2, .3))

    @Test fun optionalEyeletsAndCablesStayBalancedAndDoNotEraseEachOther() {
        val hole = FabricMark(1, Operation.Over, 80)
        val cable = FabricMark(4, Operation.CableFront, 70)
        for (flip in listOf(true, false)) {
            val first = checkNotNull(source.acceptMark(hole, flip))
            val next = checkNotNull(first.acceptMark(cable, flip))
            assertEquals('O', next.stitches[1])
            assertEquals(if (flip) '/' else '\\', next.stitches[if (flip) 0 else 2])
            assertEquals(if (flip) "B..." else "F...", next.stitches.substring(4,8))
            assertEquals(source.cells, next.cells)
            assertTrue(next.unbalanced().isEmpty())
            assertEquals(16, next.commands(1).input)
            assertEquals(16, next.commands(1).output)
            assertNull(next.acceptMark(cable, flip))
            assertNull(next.acceptMark(hole.copy(index = 6), flip))
            assertNull(next.acceptMark(cable.copy(index = 3), flip))
        }
        assertNull(source.acceptMark(hole.copy(index = 15), false))
        assertNull(source.acceptMark(hole.copy(index = 16), true))
        assertNull(source.acceptMark(cable.copy(index = 13), false))
        assertEquals("", source.stitches)
    }

    @Test fun rectifiedPhotoUsesTheBottomRowFirstAndRejectsInsufficientDetail() {
        val motif = Motif(8,8)
        val pixels = IntArray(128*128) { i ->
            val x = i%128 - 40
            val y = i/128 - 24
            if (x*x+y*y <= 12) -16777216 else -1
        }
        val sample = ChartPixels(128,128,pixels).fabric(motif,Crop(),2)
        val mark = sample.structures().single()
        assertEquals(motif.tileIndex(2,1), mark.index)
        assertEquals(Operation.Over, mark.symbol)
        assertTrue(sample.copy(hasDetail = false).structures().isEmpty())
        assertTrue(ChartPixels(40,40,IntArray(1600) { -1 }).fabric(motif,Crop(),2).structures().isEmpty())
        assertThrows(IllegalStateException::class.java) { sample.structures { error("cancel") } }
    }

    @Test fun fineGapsKeepTheirExactCellAcrossDenseGridsAndRejectSinglePixels() {
        for (columns in listOf(128, 160, 200, 220, 256)) {
            val pitch = 1600 / columns
            val width = columns * pitch
            val height = 8 * pitch
            val motif = Motif(columns, 8)
            val pixels = IntArray(width * height) { -1 }
            val col = columns / 2
            val x = col * pitch + pitch / 2 - 1
            val y = pitch * 3 + pitch / 2 - 1
            val offset = y * width + x
            pixels[offset] = 0xff000000.toInt()
            fun sample() = ChartPixels(width, height, pixels).fabric(motif, Crop(), 2)
            assertTrue(sample().structures().isEmpty())
            for (i in listOf(1, width, width + 1)) pixels[offset + i] = 0xff000000.toInt()
            val fabric = sample()
            val mark = fabric.structures().single()
            assertEquals(motif.tileIndex(col, 3), mark.index)
            assertEquals(Operation.Over, mark.symbol)
            assertNotNull(fabric.design.acceptMark(mark, false))
        }
    }

    @Test fun contrastPreservesOriginalColoursAndFlatAreasAndCanBeCancelled() {
        val width = 256
        val pixels = IntArray(width * 128) { i ->
            val x = i % width
            val value = if ((x / 8 + i / width / 8) % 2 == 0) 35 else 110
            0xff000000.toInt() or (value * 0x010101)
        }
        val fabric = ChartPixels(width, 128, pixels).fabric(Motif(16, 8), Crop(), 2)
        val before = fabric.reference.pixels.clone()
        val design = fabric.design
        val enhanced = fabric.structureLight()
        assertTrue(enhanced.all { it in 0..255 })
        assertTrue(enhanced.max() - enhanced.min() > 75)
        assertArrayEquals(enhanced, fabric.structureLight())
        fabric.structures()
        assertArrayEquals(before, fabric.reference.pixels)
        assertEquals(design, fabric.design)
        val plain = fabric.copy(reference = ChartPixels(width, 128, IntArray(width * 128) { 0xff555555.toInt() }))
        assertTrue(plain.structureLight().all { it == 85 })
        assertTrue(plain.structures().isEmpty())
        var checks = 0
        assertThrows(IllegalStateException::class.java) {
            fabric.structureLight { if (++checks > 130) error("cancel during levelling") }
        }
    }

    @Test fun renderAllSevenTopsAtFourAnglesWithoutClippingOrChangingCharts() {
        val tops = Construction.entries.filter { it.hasShoulders }
        assertEquals(7, tops.size)
        for (kind in tops) {
            val fit = Tailoring(neck = if (kind.shapedNeck) Neckline.Round else Neckline.Straight,
                higher = HigherShoulder.Left, separateSleeves = kind.hasSleeves, waist = kind.circularBody,
                differentArms = kind == Construction.SetIn)
            val counts = fit.dimensions(kind).associateWith {
                checkNotNull(it.count(it.exampleCm.toString(), source.gauge))
            }
            val parts = source.pattern(kind, counts, tailoring = fit)
            val before = parts.map { it.design.cells }
            val loose = GarmentView(kind, parts, counts, fit.higher, 920.0)
            val snug = GarmentView(kind, parts, counts, fit.higher, 1080.0)
            assertEquals(80.0, loose.ease, .001)
            assertEquals(.08, snug.stretch, .0001)
            val front = loose.render(0,160).pixels
            assertArrayEquals(front, loose.render(360,160).pixels)
            assertFalse(front.contentEquals(snug.render(0,160).pixels))
            for (angle in listOf(0,90,180,270)) {
                val frame = loose.render(angle,160).pixels
                assertTrue(kind.name, frame.count { it != 0 } > 1000)
                assertFalse(kind.name, frame.indices.any {
                    (it%160 == 0 || it%160 == 159 || it/160 == 0 || it/160 == 159) && frame[it] != 0
                })
            }
            assertEquals(before, parts.map { it.design.cells })
        }
    }

    @Test fun changingTheLeftSleeveOnlyMovesItsCuffAndRenderCanBeCancelled() {
        val kind = Construction.Raglan
        val fit = Tailoring(separateSleeves = true)
        val counts = fit.dimensions(kind).associateWith { checkNotNull(it.count(it.exampleCm.toString(),source.gauge)) }
        val parts = source.pattern(kind,counts,tailoring = fit)
        val view = GarmentView(kind,parts,counts,fit.higher,1000.0)
        val pixels = view.render(0,300).pixels
        fun cuff(columns: IntRange) = pixels.indices.last { it%300 in columns && pixels[it] != 0 }/300
        assertTrue(cuff(0..99) > cuff(200..299))
        assertThrows(IllegalStateException::class.java) { view.render(0) { error("cancel") } }
    }
}
