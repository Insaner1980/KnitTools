package com.finnvek.knittools

import com.finnvek.knittools.domain.calculator.ChartPosition
import com.finnvek.knittools.domain.calculator.ChartSection
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.domain.calculator.mapping
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.extract
import com.finnvek.knittools.domain.calculator.place
import com.finnvek.knittools.domain.calculator.runs
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.ui.screens.chart.ChartModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartReadingTest {
    private val band = Design("A".repeat(96), listOf(-1, -2), Motif(12, 8))
    private val section = ChartSection(21, 2, "test")

    @Test fun followsCommittedRowsThroughRepeatCompletionAndUndo() {
        val counts = listOf(0, 19, 20, 27, 28, 35, 36, Int.MAX_VALUE, 35)
        assertEquals(listOf(null, null, 1 to 1, 8 to 1, 1 to 2, 8 to 2, null, null, 8 to 2),
            counts.map { section.position(it, band)?.let { pos -> pos.row to pos.pass } })
        assertEquals(36L, section.last(8))
        assertFalse(section.copy(first = Int.MAX_VALUE).fits(8))
        assertFalse(section.copy(repeats = Int.MAX_VALUE).fits(400))
        assertTrue(section.copy(first = Int.MAX_VALUE, repeats = 1).fits(1))
    }

    @Test fun manualReadingNeverInterpretsACustomUnitAsRows() {
        val project = CounterProject(mainCounterLabelType = MainCounterLabelType.CUSTOM)
        val manual = section.copy(mapping = band.mapping(project, manual = true))
        assertTrue(manual.manualOnly)
        assertNull(manual.position(21, band))
        assertEquals(2, manual.copy(mapping = band.mapping(project)).position(21, band)?.row)
    }

    @Test fun oddHeightFlipsDirectionButNeverMirrorsCells() {
        val flat = band.copy(motif = Motif(3, 3), flat = true, cells = "ABBAAABAA")
        assertEquals(ChartPosition(1, 2, true), section.position(23, flat))
        assertEquals(listOf('B' to 2, 'A' to 1), flat.runs(1, false))
        assertEquals(listOf('A' to 1, 'B' to 2), flat.runs(1, true))
        assertEquals(ChartPosition(1, 2, false), section.position(23, flat.copy(fromLeft = true)))
        assertEquals(ChartPosition(1, 2, true), section.position(21, flat.copy(motif = Motif(9, 1))))
        assertNull(section.position(26, flat))
    }

    @Test fun geometryAndUnitChangesInvalidateMappingButDrawingDoesNot() {
        val project = CounterProject()
        assertNotEquals(band.mapping(project), band.copy(flat = true).mapping(project))
        assertNotEquals(band.mapping(project), band.copy(motif = Motif(8, 12)).mapping(project))
        assertNotEquals(band.mapping(project), band.mapping(project.copy(mainCounterLabelType = MainCounterLabelType.CUSTOM)))
        assertEquals(band.mapping(project), band.copy(cells = "B".repeat(96)).mapping(project.copy(count = 20)))
    }

    @Test fun reusableSelectionPreservesVisualShadesAndDestinationYarn() {
        val source = Design("ABBAAABBABBA", listOf(-1, -3), Motif(4, 3), flat = true,
            labels = listOf("White", "Blue"), yarns = mapOf('B' to 81L))
        val part = source.extract(Region(1, 1, 2, 2))
        assertEquals("ABBB", part.cells)
        assertTrue(part.fromLeft)
        val blank = band.copy(cells = "B".repeat(96))
        val placed = checkNotNull(blank.place(part, 10, 6, true))
        assertEquals(3, placed.lost)
        assertEquals("BC", placed.design.cells.substring(82, 84))
        assertEquals("CC", placed.design.cells.takeLast(2))
        assertEquals(81L, placed.design.yarns['C'])
        val matched = blank.copy(palette = listOf(-1, -3), yarns = mapOf('B' to 23L))
        assertEquals(23L, matched.place(part, 0, 0, false)?.design?.yarns?.get('B'))
        val full = Design("AB", (1..16).map { -100 - it }, Motif(2, 1))
        assertNull(full.place(part.extract(Region(0, 0, 2, 1)), 0, 0, false))
    }

    @Test fun yarnIdentityFollowsTheShadeAndUndo() {
        val model = ChartModel(initial = band)
        model.shade(1, -2, "Blue", 52)
        model.shade(2, -3, "Red", 33)
        val original = model.editor.value.design
        assertEquals(mapOf('B' to 52L, 'C' to 33L), original.reorder(1, 2).yarns)
        assertEquals(mapOf('C' to 33L), original.remove(1, 2).yarns)
        model.swap(1)
        assertEquals(mapOf('A' to 52L, 'C' to 33L), model.editor.value.design.yarns)
        model.undo()
        assertEquals(original, model.editor.value.design)
    }
}
