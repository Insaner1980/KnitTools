package com.finnvek.knittools

import androidx.compose.ui.geometry.Offset
import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.screens.chart.ChartModel
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChartAdvancedTest {
    private val sample = Design("ABAABABB", listOf(-1, -16777216), Motif(4, 2))
    private val original = InkLayer("Base", sample.cells, locked = true)
    private val layer = InkLayer("Top", "BAAAAAAA")

    @Test fun exactRepeatPreservesEvenHiddenDataAndWholeCables() {
        val design = Design("ABABABAB".repeat(2), sample.palette, Motif(8, 2),
            catches = mapOf(0 to 'B', 4 to 'B', 9 to 'A', 13 to 'A'), stitches = "F...".repeat(4))
        val hidden = InkLayer("hidden", "BBAA".repeat(4), visible = false)
        val stack = design.stack(listOf(InkLayer("base", design.cells), hidden), 1)
        val unit = stack.unitDesign()
        assertEquals(4, unit.motif.width)
        assertEquals(mapOf(0 to 'B', 5 to 'A'), unit.catches)
        assertEquals(stack, unit.fitBand(8, Spacing.End).copy(available = null))
        assertFalse(unit.canFitBand(7))
        assertEquals(8, stack.copy(catches = stack.catches - 4).repeatWidth())
        val changed = hidden.copy(cells = "A" + hidden.cells.drop(1))
        assertEquals(8, stack.stack(listOf(stack.layers.first(), changed), 0).repeatWidth())
        val spaced = stack.copy(stitches = "").fitBand(11, Spacing.Even)
        assertEquals(spaced, ChartCodec.decode(ChartCodec.encode(spaced)))
        assertEquals(4, spaced.catches.size)
    }

    @Test fun visionPreviewClipsToSrgbAndLeavesColourIdentityAlone() {
        val d = sample.copy(palette = listOf(0xffff0000.toInt(), 0xff00ff00.toInt()), yarns = mapOf('B' to 2L))
        val expected = listOf(0xff6d5f00.toInt(), 0xffa39000.toInt(), 0xffff000f.toInt())
        for (mode in Vision.entries) {
            val view = mode.preview(d)
            assertEquals(sample, mode.preview(sample))
            assertEquals(expected[mode.ordinal], view.palette.first())
            assertEquals(d, view.copy(palette = d.palette))
        }
    }

    @Test fun layersReorderHideAndProtectTemplate() {
        val d = sample.stack(listOf(original, layer), 1)
        assertEquals("BBAABABB", d.cells)
        assertEquals(d, ChartCodec.decode(ChartCodec.encode(d)))
        val hidden = d.stack(listOf(original, layer.copy(visible = false)), 1)
        assertEquals(sample.cells, hidden.cells)
        assertEquals(hidden, hidden.paintInk("B".repeat(8)))
        val locked = d.stack(listOf(original, layer), 0)
        assertEquals(locked, locked.paintInk("B".repeat(8)))
        assertEquals(sample.cells, d.paintInk("A".repeat(8)).cells)
        assertEquals(d.cells, d.visibleCopy().cells)
        assertTrue(d.visibleCopy().layers.isEmpty())
        val three = sample.copy(palette = sample.palette + -100, ids = "ABC", labels = List(3) { "" })
        val other = layer.copy(cells = "CAAAAAAA")
        assertEquals('C', three.stack(listOf(original, layer, other), 1).cells.first())
        assertEquals('B', three.stack(listOf(original, other, layer), 1).cells.first())
    }

    @Test fun paintUndoAndCancelOnlyAffectActiveSheet() {
        val design = sample.stack(listOf(original, layer), 1)
        val model = ChartModel(initial = design)
        val point = Offset(2.5f, 1.5f)
        model.paint(point, point)
        model.cancel()
        assertEquals(design, model.editor.value.design)
        model.paint(point, point)
        model.commit()
        assertEquals(original, model.editor.value.design.layers[0])
        assertEquals('B', model.editor.value.design.layers[1].cells[2])
        model.undo()
        assertEquals(design, model.editor.value.design)
        model.redo()
        assertEquals('B', model.editor.value.design.cells[2])
    }

    @Test fun oldPayloadAndExtendedArchiveRoundTrip() = runBlocking {
        val old = ChartCodec.encode(sample)
        assertEquals(1, old.first().toInt())
        val d = checkNotNull(sample.stack(listOf(original, layer), 1).copy(catches = mapOf(2 to 'B'))
            .putStitch(0, Operation.CableBack))
        val bytes = ChartCodec.encode(d)
        assertEquals(2, bytes.first().toInt())
        assertEquals(d, ChartCodec.decode(bytes))
        for (damaged in listOf(bytes.copyOf(bytes.size - 1), bytes + 0.toByte(), bytes.copyOf().also { it[it.lastIndex] = 88 })) {
            assertTrue(runCatching { ChartCodec.decode(damaged) }.isFailure)
        }
        val stream = ByteArrayOutputStream()
        val originals = listOf(NamedChart("Plain", sample), NamedChart("Advanced", d))
        ChartCodec.backup(stream, originals.size) { originals[it] }
        val read = mutableListOf<NamedChart>()
        ChartCodec.restore(stream.toByteArray().inputStream()) { read += it }
        assertEquals(originals, read)
    }

    @Test fun largestExtendedChartFitsWithinStorageEnvelope() {
        val base = Design("AB".repeat(60000), listOf(-1, -16777216), Motif(300, 400))
        val design = base.stack(List(6) { InkLayer("Layer $it", base.cells) }, 5)
            .copy(stitches = "K".repeat(120000), catches = (0 until 4096).associate { it * 2 to 'B' })
        val encoded = ChartCodec.encode(design)
        assertTrue(encoded.size <= 1000000)
        assertEquals(design, ChartCodec.decode(encoded))
        assertTrue(runCatching { design.stack(design.layers + layer, 0) }.isFailure)
    }

    @Test fun cablesCannotBeCutOrOverwriteOtherSymbols() {
        val c = checkNotNull(sample.putStitch(0, Operation.CableFront))
        assertEquals("F...KKKK", c.stitches)
        assertNull(c.putStitch(2, Operation.Purl))
        assertNull(c.putStitch(5, Operation.CableBack))
        assertNull(checkNotNull(sample.putStitch(1, Operation.Over)).putStitch(0, Operation.CableFront))
        assertEquals(StitchRow(4, 4, "C4F"), c.commands(1))
        assertEquals("B...KKKK", c.mirrorStitches().stitches)
        assertEquals(c, c.mirrorStitches().mirrorStitches())
        assertEquals("K".repeat(8), checkNotNull(c.putStitch(0, Operation.Knit)).stitches)
        assertTrue(runCatching { ChartCodec.encode(c.copy(stitches = "K...KKKK")) }.isFailure)
    }

    @Test fun laceBalancesAfterPairedOverAndDecrease() {
        val d = sample.copy(stitches = "KKKKOK/K", flat = true)
        assertEquals(emptyList<Int>(), d.unbalanced())
        assertEquals("YO, K, k2tog, K", d.commands(2).directions)
        assertEquals("K, k2tog, K, YO", d.copy(flat = false).commands(2).directions)
        assertEquals(listOf(2), d.copy(stitches = "KKKKOKKK").unbalanced())
        assertEquals(3, d.copy(stitches = "KKKK-KKK").commands(2).output)
        assertTrue(d.writtenRows().last().contains("YO, K, k2tog, K"))
        assertEquals(16, Operation.entries.size)
        for (op in Operation.entries) assertEquals(op, op.mirror().mirror())
    }

    @Test fun seamChecksBothRoundsInWorkingOrder() {
        val chart = sample.copy(cells = "BAAAAAAB", fromLeft = true)
        assertEquals(listOf(Carry('B', 1, 6)), chart.nextRound(1, 5))
        assertTrue(chart.nextRound(1, 6).isEmpty())
        assertTrue(chart.copy(flat = true).nextRound(1, 1).isEmpty())
        assertTrue(chart.copy(available = 7).nextRound(1, 1).isEmpty())
        assertEquals(listOf(Carry('A', 3, 2)), chart.copy(fromLeft = false).nextRound(1, 1))
        assertTrue(chart.copy(fromLeft = false).nextRound(1, 2).isEmpty())
        assertTrue(chart.nextRound(2, 1).isEmpty())
    }

    @Test fun marksFollowReadingDirectionAndCannotBecomeInvalid() {
        val d = sample.copy(catches = mapOf(0 to 'B', 5 to 'B'), flat = true)
        assertTrue(d.writtenRows().first().contains("B@4"))
        assertTrue(d.writtenRows().last().contains("B@2"))
        assertEquals(mapOf(5 to 'B'), d.paintInk("BBAABABB").catches)
        assertTrue(d.paintInk("A".repeat(8)).catches.isEmpty())
        assertTrue(runCatching { ChartCodec.encode(d.copy(catches = mapOf(-1 to 'B'))) }.isFailure)
    }

    @Test fun estimatesUseFullPlacementAndNeverGuessUnknownWidthRemainders() {
        val chart = sockBand().copy(available = 60)
        val weights = checkNotNull(chart.estimate(100, 10.0, 20.0, 2))
        assertEquals(1920L, weights.values.sumOf { it.count })
        assertEquals(192.0, weights.values.sumOf { it.grams }, 1e-9)
        assertEquals(230.4, weights.values.sumOf { it.upper }, 1e-9)
        assertNull(chart.copy(available = 62).estimate(100, 10.0, 0.0, 1))
        assertNull(chart.estimate(0, 1.0, 0.0, 1))
        assertNull(chart.estimate(1, Double.NaN, 0.0, 1))
        assertEquals(992L, checkNotNull(chart.fitBand(62, Spacing.Even).estimate(100, 10.0, 0.0, 1)).values.sumOf { it.count })
    }

    @Test fun perspectiveAndTiltKeepSamplingInsideImage() {
        val source = ChartPixels(100, 100, IntArray(10000) { if (it % 100 < 20) -1 else -16777216 })
        val rect = source.convert(Motif(10, 10), Crop(), 2, true)
        val angled = source.convert(Motif(10, 10), Crop(taper = 35, tilt = -10), 2, true)
        assertNotEquals(rect.cells, angled.cells)
        assertEquals(-16777216, angled.palette[angled.ids.indexOf(angled.cells[90])])
        assertEquals(-1, angled.palette[angled.ids.indexOf(angled.cells[0])])
        assertTrue(runCatching { Crop(taper = 41) }.isFailure)
    }

    @Test fun printOptionsDoNotMutateDesign() {
        val p = ChartPrint(ChartFormat.A4, firstNumber = 20, title = "Roses", monochrome = true).layout(sample)
        assertEquals(listOf(-1, -1), p.printed.palette)
        assertEquals(sample, p.design)
        assertTrue(p.supported)
        assertTrue(runCatching { ChartPrint(ChartFormat.PNG, firstNumber = -1) }.isFailure)
    }
}
