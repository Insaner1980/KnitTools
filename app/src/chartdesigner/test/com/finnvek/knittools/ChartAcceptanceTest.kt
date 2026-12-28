package com.finnvek.knittools

import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.domain.calculator.*
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class ChartAcceptanceTest {
    @Test fun allAppLanguagesHaveTheFullPaletteAndFormatArguments() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        fun read(directory: String): Map<String, List<String>> {
            val file = ProjectSourceFiles.file("app/src/chartdesigner/res/$directory/strings_chart.xml")
            val nodes = xml.parse(file.toFile()).documentElement.childNodes
            val result = mutableMapOf<String, List<String>>()
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as? Element ?: continue
                if (element.getAttribute("translatable") == "false") continue
                val name = element.getAttribute("name")
                val items = element.getElementsByTagName("item")
                val values = if (element.tagName == "string-array") {
                    assertEquals(directory, 16, items.length)
                    List(items.length) { items.item(it).textContent }
                } else listOf(element.textContent)
                assertTrue("$directory/$name", values.none { it.isBlank() })
                assertNull("$directory/$name", result.put(name, values))
            }
            return result
        }
        val english = read("values")
        val format = Regex("""%[0-9]+[$][dsf]""")
        for (directory in ProjectSourceFiles.configuredResourceDirectories()) {
            val actual = read(directory)
            assertEquals(directory, english.keys, actual.keys)
            for ((key, reference) in english) {
                val values = actual.getValue(key)
                assertEquals("$directory/$key", reference.size, values.size)
                values.forEachIndexed { index, value ->
                    fun parameters(s: String) = format.findAll(s).map { it.value }.sorted().toList()
                    assertEquals("$directory/$key", parameters(reference[index]), parameters(value))
                    String.format(Locale.ROOT, value, 1, 2, 3, 4, 5, 6, 7)
                }
            }
        }
    }

    @Test fun sockBandPreservesColourOrderAcrossFlatAndRoundRepeats() {
        val band = sockBand()
        assertEquals(band, ChartCodec.decode(ChartCodec.encode(band)))
        assertEquals(listOf(128, 64, 32, 32), band.ids.map { slot -> band.cells.count { it == slot } })
        for (flat in listOf(false, true)) for (left in listOf(false, true)) {
            val design = band.copy(flat = flat, fromLeft = left)
            val pages = ChartPrint(ChartFormat.A4, 3, 2).layout(design)
            val tracked = ChartSection(17, 2, "sample")
            for (offset in 0 until 32) {
                val pos = checkNotNull(tracked.position(16 + offset, design))
                val yarn = "BCBD"[offset % 16 / 4]
                val row = (if (offset % 4 < 2) "AA$yarn$yarn" else "$yarn${yarn}AA").repeat(4)
                val order = design.runs(pos.row, pos.left).joinToString("") { (id, n) -> id.toString().repeat(n) }
                assertEquals(if (left xor (flat && offset % 2 == 1)) row else row.reversed(), order)
                assertEquals(row.repeat(3), (0 until 48).map { pages.symbol(it, offset) }.joinToString(""))
            }
        }
    }

    @Test fun repeatedEditsNeverChangeOriginalOrLoseSlots() {
        val rng = Random(591)
        repeat(150) {
            val w = rng.nextInt(1, 61)
            val h = rng.nextInt(1, 81)
            val cells = CharArray(w * h) { "APD"[rng.nextInt(3)] }.concatToString()
            val source = Design(cells, listOf(-1, -2, -3), Motif(w, h), "APD")
            val area = Region.between(source.motif, rng.nextInt(cells.length), rng.nextInt(cells.length))
            for (flip in listOf(EditArea.FlipAcross, EditArea.FlipUp)) {
                val reversed = source.transform(area, flip).design
                assertEquals(source, reversed.transform(area, flip).design)
                assertEquals(reversed, ChartCodec.decode(ChartCodec.encode(reversed)))
            }
            val motif = source.extract(area)
            val pasted = checkNotNull(source.place(motif, area.x, area.y, false))
            assertEquals(0, pasted.lost)
            assertEquals(source, pasted.design)
            assertEquals(cells, source.cells)
        }
    }

    @Test fun everySmallAndLargeRepeatBoundaryHasOneUpcomingRow() {
        for (height in listOf(1, 3, 8, 80, 400)) {
            val design = Design("AB".repeat(height), listOf(-1, -2), Motif(2, height), flat = true)
            for (start in listOf(1, 21, Int.MAX_VALUE - height * 3 + 1)) {
                val section = ChartSection(start, 3, "test")
                assertTrue(section.fits(height))
                assertNull(section.position(start - 2, design))
                repeat(height * 3) { i ->
                    val p = checkNotNull(section.position(start - 1 + i, design))
                    assertEquals(i / height + 1, p.pass)
                    assertEquals(i % height + 1, p.row)
                    assertEquals(i % 2 == 1, p.left)
                }
                assertNull(section.position(section.last(height).toInt(), design))
            }
        }
    }
}
