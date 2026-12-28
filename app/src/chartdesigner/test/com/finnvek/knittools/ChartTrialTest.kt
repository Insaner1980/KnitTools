package com.finnvek.knittools

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.screens.chart.ChartModel
import com.finnvek.knittools.ui.screens.chart.Mode
import com.finnvek.knittools.ui.screens.chart.Tool
import com.finnvek.knittools.ui.screens.chart.colorCode
import com.finnvek.knittools.ui.screens.chart.parseColorCode
import com.finnvek.knittools.ui.screens.chart.shades
import com.finnvek.knittools.ui.screens.chart.swatchInk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.finnvek.knittools.data.local.*
import com.finnvek.knittools.ui.screens.chart.ChartWriter
import com.finnvek.knittools.ui.screens.chart.SaveStatus
import kotlinx.coroutines.flow.first

class ChartTrialTest {
    private val size = Size(360f, 240f)
    private val motif = Motif(12, 8)
    private val model = ChartModel(motif)
    private val state get() = model.editor.value

    @Test
    fun fullPaletteAllowsEditsAndUndoReenablesAdding() {
        for (slot in 4 until 16) {
            assertTrue(state.canAddShade)
            model.shade(slot, shades[slot])
        }
        assertFalse(state.canAddShade)
        val custom = 0xFF39B53B.toInt()
        model.shade(16, custom)
        assertEquals(16, state.design.palette.size)
        model.shade(15, custom)
        assertEquals(custom, state.design.palette.last())
        model.undo()
        assertFalse(state.canAddShade)
        model.undo()
        assertTrue(state.canAddShade)
        model.redo()
        assertFalse(state.canAddShade)
    }

    @Test
    fun swatchLettersAndTicksContrastWithPresetsAndCustomShades() {
        val greys = (0..255).map { Color(it, it, it) }
        val colors = shades.map { Color(it) } + Color(0xFF39B53B) + greys
        for (color in colors) {
            val background = color.luminance() + .05f
            val foreground = swatchInk(color).luminance() + .05f
            assertTrue("Low contrast on $color", maxOf(background, foreground) / minOf(background, foreground) >= 4.5f)
        }
    }

    @Test
    fun hexCodesPreserveOpaqueRgbAndRejectInvalidInput() {
        val purple = 0xFF5D588F.toInt()
        assertEquals(purple, parseColorCode("#5D588F"))
        assertEquals(purple, parseColorCode(" 5d588f "))
        for (color in listOf(0xFF000000.toInt(), 0xFF00000A.toInt(), purple, 0xFFFFFFFF.toInt())) {
            assertEquals(color, parseColorCode(colorCode(color)))
        }
        for (invalid in listOf("", "#", "#abc", "GG1234", "+12345", "##123456", "#FF123456")) {
            assertNull(parseColorCode(invalid))
        }
    }

    @Test
    fun firstTouchDrawsAndReturningFromEraseOrPanDrawsAgain() {
        fun tap(): Char {
            model.paint(Offset.Zero, Offset.Zero)
            model.commit()
            return state.cells[84]
        }
        assertEquals('B', tap())
        model.tool(Tool.Eraser)
        assertEquals('A', tap())
        model.tool(Tool.Pencil)
        assertEquals('B', tap())
        model.undo()
        model.tool(Tool.Pan)
        model.fit()
        assertEquals(Tool.Pencil, state.tool)
        assertEquals('B', tap())
    }

    @Test
    fun edgesAndZoom() {
        val grid = state.grid(size)
        assertEquals(84, grid.hit(Offset.Zero))
        assertEquals(11, grid.hit(Offset(359f, 239f)))
        assertNull(grid.hit(Offset(360f, 0f)))
        assertNull(grid.hit(Offset(0f, 240f)))
        assertNull(grid.hit(Offset(-.01f, 0f)))
        val pivot = Offset(135f, 115f)
        val pan = Offset(15f, -5f)
        model.transform(size, 2f, pan, pivot)
        val zoomed = state.grid(size)
        assertEquals(grid.chart(pivot), zoomed.chart(pivot + pan))
        val screen = zoomed.screen(grid.chart(pivot))
        assertEquals((pivot + pan).x, screen.x, .0001f)
        assertEquals((pivot + pan).y, screen.y, .0001f)
        assertEquals(grid.hit(pivot), zoomed.hit(pivot + pan))
        model.fit()
        assertEquals(grid.center, state.grid(size).center)
    }

    @Test
    fun fastStrokesAndCancellation() {
        val traced = mutableListOf<Int>()
        motif.trace(.5f, .5f, 3.5f, 3.5f) { traced.add(it) }
        assertEquals(listOf(84, 73, 62, 51), traced.distinct())
        model.paint(Offset(.1f, 7.5f), Offset(50f, 7.5f))
        assertEquals("B".repeat(12), state.cells.take(12))
        model.cancel()
        assertFalse(state.undo)
        assertEquals("A".repeat(96), state.cells)
        model.paint(Offset(11.9f, 7.5f), Offset(-1f, 7.5f))
        model.commit()
        model.undo()
        assertEquals("A".repeat(96), state.cells)
        model.redo()
        assertEquals("B".repeat(12), state.cells.take(12))
    }

    @Test
    fun asymmetricMotifAndCorrection() {
        val rows = listOf(
            "AAAAAAAAAAAA", "AAAAABBAAAAA", "AAAABAABAAAA", "AAABAAAABAAA",
            "AABAAAAAABAA", "AAABAAAABAAA", "AAAABAABAAAA", "AAAAAAABAAAA",
        )
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, yarn ->
                if (yarn == 'B') {
                    val point = Offset(x + .5f, y + .5f)
                    model.paint(point, point)
                    model.commit()
                }
            }
        }
        val expected = rows.reversed().joinToString("")
        assertEquals(expected, state.cells)
        model.paint(Offset.Zero, Offset.Zero)
        model.commit()
        model.paint(Offset.Zero, Offset.Zero, erase = true)
        model.commit()
        assertEquals(expected, state.cells)
        model.undo()
        assertTrue(state.redo)
        model.redo()
        model.mode(Mode.Repeat)
        model.repeats(5, 1)
        assertEquals(60, state.grid(size).columns)
        model.paint(Offset.Zero, Offset.Zero)
        model.mode(Mode.Draw)
        assertEquals(expected, state.cells)
        assertEquals('B', state.cells[7])
    }

    @Test
    fun fillStopsAtDiagonalsAndEdges() {
        val shape = Motif(3, 3)
        assertEquals("AAABBBBAA", shape.fill("AAABBBBAA", 0, 'A'))
        assertEquals("BBCABBBBB", shape.fill("BBAABBBBB", 2, 'C'))
        assertEquals("CBABCBBBB", shape.fill("ABABABBBB", 0, 'C').let { shape.fill(it, 4, 'C') })
        assertEquals("CCCBBBAAA", shape.fill("AAABBBAAA", 0, 'C'))
    }

    @Test
    fun colourAndFillCommandsUndoWithoutChangingOtherSlots() {
        model.shade(4, 6)
        model.tool(Tool.Fill)
        model.tap(25)
        assertEquals("E".repeat(96), state.cells)
        model.select(1)
        model.tool(Tool.Pick)
        model.tap(10)
        assertEquals(4, state.yarn)
        assertEquals(Tool.Fill, state.tool)
        model.shade(4, 7)
        model.swap()
        assertEquals(7, state.design.palette[0])
        model.undo()
        assertEquals(7, state.design.palette[4])
        model.undo()
        assertEquals(6, state.design.palette[4])
        model.undo()
        assertEquals("A".repeat(96), state.cells)
        model.undo()
        assertEquals(4, state.design.palette.size)
        assertTrue(state.yarn in state.design.palette.indices)
    }

    @Test
    fun usedShadesFollowDrawingCustomColoursSwapAndUndo() {
        val original = state.design.palette
        val custom = 0xFF2A81B3.toInt()
        assertEquals(listOf(0), state.usedSlots)
        model.shade(4, custom)
        for (slot in 1..4) {
            model.select(slot)
            val point = Offset(slot + .5f, .5f)
            model.paint(point, point)
            model.commit()
        }
        model.mode(Mode.Knit)
        assertEquals(listOf(0, 1, 2, 3, 4), state.usedSlots)
        val before = state.design
        model.shade(2, custom)
        assertEquals(before, state.design)
        model.swap(2)
        assertEquals(original[2], state.design.palette[0])
        assertEquals(original[0], state.design.palette[2])
        assertEquals(custom, state.design.palette[4])
        model.undo()
        assertEquals(before, state.design)
        model.undo()
        assertEquals(listOf(0, 1, 2, 3), state.usedSlots)
        model.redo()
        assertEquals(before, state.design)
    }

    @Test
    fun sameStitchInEveryTileAndPreview() {
        val lab = ChartModel()
        lab.example()
        val design = lab.editor.value.design
        assertEquals(256, design.cells.length)
        lab.repeats(3, 4)
        for (mode in listOf(Mode.Repeat, Mode.Knit)) {
            lab.mode(mode)
            val snapshot = lab.editor.value
            val grid = snapshot.grid(size)
            assertEquals(48, grid.columns)
            assertEquals(64, grid.rows)
            for (row in 0 until grid.rows) {
                for (col in 0 until grid.columns) {
                    val index = (15 - row % 16) * 16 + col % 16
                    assertEquals(design.cells[index] - 'A', snapshot.slot(col, row))
                }
            }
            lab.tool(Tool.Fill)
            lab.tap(0)
            lab.paint(Offset.Zero, Offset.Zero)
            assertEquals(design, lab.editor.value.design)
        }
        lab.undo()
        assertEquals("A".repeat(256), lab.editor.value.cells)
        lab.redo()
        assertEquals(design, lab.editor.value.design)
    }

    @Test
    fun overlappingSelectionAndCropUndoTogether() {
        val original = Design("ABCDAAAA", shades.take(4), Motif(4, 2))
        val area = Region.between(original.motif, 2, 0)
        val moved = original.transform(area, EditArea.Move, 1, 0)
        assertEquals("AABCAAAA", moved.design.cells)
        assertEquals(1, moved.lost)
        assertEquals("CBA" + "DAAAA", original.transform(area, EditArea.FlipAcross).design.cells)
        assertEquals("ABCDAAAA", original.cells)
        assertEquals("ABCDABCA", original.transform(area, EditArea.Tile, up = 2).design.cells)
        assertTrue(runCatching { original.transform(area, EditArea.Tile, across = 2) }.isFailure)
        val crop = original.resize(Motif(2, 2), false)
        assertEquals(1, crop.lost)
        assertEquals("CDAA", crop.design.cells)
        val lab = ChartModel(initial = original)
        lab.tool(Tool.Select)
        lab.tap(2)
        lab.tap(0)
        assertEquals(area, lab.editor.value.region)
        lab.tool(Tool.Pencil)
        assertFalse(lab.editor.value.undo)
        lab.change(crop.design)
        lab.undo()
        assertEquals(original, lab.editor.value.design)
        lab.change(original)
        lab.redo()
        assertEquals(crop.design, lab.editor.value.design)
    }

    @Test
    fun paletteIdsStayStableAndRemovalIsAtomic() {
        val d = Design("BCDA", shades.take(4), Motif(2, 2))
        val next = d.reorder(2, 1)
        assertEquals("ACBD", next.ids)
        assertEquals(d.cells, next.cells)
        assertEquals("CCDA", next.remove(2, 1).cells)
        assertTrue(runCatching { next.remove(0, 1) }.isFailure)
        val lab = ChartModel(initial = next.remove(2, 1))
        lab.shade(3, d.palette[1])
        assertEquals("ACDB", lab.editor.value.design.ids)
    }

    @Test
    fun swatchMeasurementsAndDirection() {
        val gauge = ChartGauge(.3, .4)
        assertEquals(40.0, gauge.widthMm(12)!!, .00001)
        assertEquals(20.0, gauge.heightMm(8)!!, .00001)
        assertEquals(200.0, gauge.widthMm(60)!!, .00001)
        assertEquals(40.0, gauge.heightMm(16)!!, .00001)
        assertNull(ChartGauge(.3).heightMm(8))
        assertEquals(5, ChartFit(12, 60).count)
        val fit = ChartFit(12, 62)
        assertEquals(2, fit.remainder)
        assertEquals(60, fit.lower)
        assertEquals(72, fit.upper)
        assertEquals(3, ChartFit(12, 9).missing)
        val flat = Design("ABC", shades.take(3), Motif(1, 3), flat = true)
        assertFalse(flat.startsLeft(1))
        assertTrue(flat.startsLeft(4))
        assertFalse(flat.copy(fromLeft = true).startsLeft(4))
    }

    @Test
    fun backupPreservesEveryFieldRejectsDamagedOrUnknownData() = kotlinx.coroutines.runBlocking {
        val design = Design(
            "ABC".repeat(40000), shades.take(3), Motif(300, 400),
            labels = listOf("Vaalea", "Sininen", "Ääkköset"), fromLeft = true, flat = true,
            gauge = ChartGauge(.28, .4, true), available = 62,
        ).reorder(1, 2)
        val encoded = ChartCodec.encode(design)
        assertEquals(design, ChartCodec.decode(encoded))
        for (invalid in listOf(
            encoded.copyOf().also { it[0] = 3 },
            encoded.copyOf().also { it[it.lastIndex] = 99 },
            encoded.copyOf(encoded.size - 1), ByteArray(130001),
        )) assertTrue(runCatching { ChartCodec.decode(invalid) }.isFailure)
        assertTrue(runCatching { ChartCodec.encode(design.copy(ids = "AAB")) }.isFailure)
        assertTrue(runCatching { ChartCodec.encode(design.copy(palette = listOf(0, 1, 2))) }.isFailure)
        val originals = listOf(NamedChart("Kuvio", design), NamedChart("Tähtiyö", design.copy(flat = false)))
        val out = java.io.ByteArrayOutputStream()
        ChartCodec.backup(out, originals.size) { originals[it] }
        val bytes = out.toByteArray()
        val restored = mutableListOf<NamedChart>()
        ChartCodec.restore(bytes.inputStream()) { restored.add(it) }
        assertEquals(originals, restored)
        for (invalid in listOf(
            bytes + 0.toByte(), bytes.copyOf(200), bytes.copyOf().also { it[it.lastIndex] = it.last().inc() },
        )) assertTrue(runCatching { ChartCodec.restore(invalid.inputStream()) {} }.isFailure)
    }

    @Test
    fun savesCoalesceWhileLateAcknowledgementCannotClearNewEdits() = kotlinx.coroutines.runBlocking {
        val initial = ChartSummary(3L, "Test", 1, 0, 0)
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val written = mutableListOf<String>()
        var fail = true
        val writer = ChartWriter(this, initial) { record, d ->
            started.complete(Unit)
            gate.await()
            if (fail && record.revision == 2L) error("Disk full")
            written += d.cells
            record.copy(revision = record.revision + 1)
        }
        val original = Design("AA", shades.take(2), Motif(2, 1))
        writer.submit(original)
        started.await()
        writer.submit(original.copy(cells = "AB"))
        writer.submit(original.copy(cells = "BB"))
        gate.complete(Unit)
        writer.status.first { it == SaveStatus.Failed }
        assertEquals(listOf("AA"), written)
        assertEquals(2L, writer.record.revision)
        fail = false
        writer.flush()
        writer.status.first { it == SaveStatus.Saved }
        assertEquals(listOf("AA", "BB"), written)
        assertEquals(3L, writer.record.revision)
    }

    @Test
    fun densitiesAndSizeLimits() {
        assertEquals(.305, parseDensity("30,5", 100.0)!!, .000001)
        assertEquals(.30, parseDensity("30.48", 101.6)!!, .000001)
        for (invalid in listOf("0", "-2", "30,", "Infinity", "1e2", "1.5,2")) assertNull(parseDensity(invalid, 100.0))
        assertTrue(runCatching { Motif(Int.MAX_VALUE, Int.MAX_VALUE) }.isFailure)
        val design = Design("ABCDEF", shades.take(6), Motif(3, 2))
        val region = Region(0, 0, 3, 2)
        assertEquals("DEFABC", design.transform(region, EditArea.FlipUp).design.cells)
        assertEquals("ABDE", design.resize(Motif(2, 2), true).design.cells)
        val large = Design("A".repeat(120000), shades.take(2), Motif(300, 400))
        val history = ChartEditing(large)
        repeat(150) { index -> history.commit(large.copy(cells = large.cells.drop(1) + if (index % 2 == 0) "B" else "A")) }
        var count = 0
        while (history.canUndo) { history.undo(); count++ }
        assertTrue(count in 1..18)
    }

    @Test
    fun colourAndYarnNameSaveInOneEditIncludingNameOnlyChanges() {
        val saves = mutableListOf<Design>()
        val chart = ChartModel { saves.add(it) }
        val original = chart.editor.value.design
        val slot = original.palette.size
        val chosen = shades.first { it !in original.palette }
        chart.shade(slot, chosen, "test")
        val added = saves.single()
        assertEquals(chosen, added.palette[slot])
        assertEquals("test", added.labels[slot])
        chart.undo()
        assertEquals(original, chart.editor.value.design)
        chart.redo()
        assertEquals(added, chart.editor.value.design)

        chart.shade(slot, chosen, "renamed")
        val renamed = saves.last()
        assertEquals(added.palette, renamed.palette)
        assertEquals("renamed", renamed.labels[slot])
        chart.shade(slot, original.palette[0], "duplicate")
        assertEquals(renamed, chart.editor.value.design)
        chart.shade(slot, 0xFF123456.toInt(), "custom")
        assertEquals("custom", saves.last().labels[slot])
        assertEquals(0xFF123456.toInt(), saves.last().palette[slot])
        chart.undo()
        assertEquals(renamed, chart.editor.value.design)
    }
}
