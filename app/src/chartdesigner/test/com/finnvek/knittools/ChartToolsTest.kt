package com.finnvek.knittools

import androidx.compose.ui.geometry.Offset
import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.storage.ChartFile
import com.finnvek.knittools.data.storage.writeDesign
import java.io.ByteArrayOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.screens.chart.ChartModel
import org.junit.Assert.*
import org.junit.Test

class ChartToolsTest {
    private val band = sockBand()
    private val sample = Design("ABBBAA", listOf(-1, -16777216), Motif(3, 2))

    @Test fun aLocalColourErrorDoesNotMultiplyTheDetectedStitchCount() {
        val crop = Crop()
        val image = ChartPixels(96, 96, IntArray(96 * 96) {
            val x = it % 96
            val y = it / 96
            if ((x / 12 + y / 12) % 2 == 0 && !(x in 29..30 && y in 28..32)) -1 else -16777216
        })
        val size = checkNotNull(image.lattice(crop))
        assertEquals(Motif(8, 8), size)
        val sample = image.fabric(size, crop, 4)
        val i = size.tileIndex(2, 2)
        assertEquals(setOf(i), sample.uncertain)
        assertEquals(mapOf(i to sample.design.cells[size.tileIndex(0, 0)]),
            sample.design.repeatCorrections(sample.uncertain))
    }

    @Test fun repeatCorrectionsRespectEvidenceUncertaintyAndPriorManualEdits() {
        val expected = "ABBA".repeat(4)
        val cells = expected.toCharArray()
        cells[2] = 'A'
        cells[4] = 'B'
        val draft = Design(cells.concatToString(), sample.palette, Motif(16, 1))
        assertEquals(mapOf(2 to 'B', 4 to 'A'), draft.repeatCorrections(setOf(2, 4)))
        assertEquals(expected, draft.cells.mapIndexed { i, c -> draft.repeatCorrections(setOf(2, 4))[i] ?: c }.joinToString(""))
        assertTrue(draft.repeatCorrections(setOf(4)).isEmpty())
        assertEquals(mapOf(2 to 'B', 4 to 'A'), draft.copy(motif = Motif(1, 16)).repeatCorrections(setOf(2, 4)))
        assertTrue(draft.repeatCorrections(draft.cells.indices.toSet()).isEmpty())
        assertTrue(draft.copy(cells = "A".repeat(15) + "B").repeatCorrections(setOf(15)).isEmpty())
        assertTrue(draft.copy(cells = expected).repeatCorrections(setOf(2, 4)).isEmpty())
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            draft.repeatCorrections(setOf(4)) { throw kotlinx.coroutines.CancellationException() }
        }
    }

    @Test fun stitchCueIsLimitedToExactLiveRepeatsAndFollowsTheWorkingDirection() {
        val design = sample.copy(available = 6)
        assertEquals(StitchCue(1, 2, 'B', 2), design.stitchCue(1, false, 0, 6))
        assertEquals(StitchCue(2, 2, 'B', 1), design.stitchCue(1, false, 4, 6))
        assertEquals(StitchCue(2, 2, 'A', 1), design.stitchCue(1, true, 3, 6))
        assertEquals(StitchCue(2, 2, null, 0), design.stitchCue(1, true, 6, 6))
        assertNull(design.stitchCue(1, true, 7, 6))
        assertNull(design.stitchCue(1, true, 0, 9))
        assertNull(design.copy(available = 7).stitchCue(1, true, 0, 7))
        assertNull(sample.stitchCue(1, true, 0, null))
    }

    @Test fun fileExportsKeepChartOrientationAndSeparatePrivateNotes() {
        val design = sample.copy(ids = "AF", cells = "AFFFAA", labels = listOf("private", "name"))
        fun file(format: ChartFile): String {
            val bytes = ByteArrayOutputStream()
            writeDesign(design, format, bytes) {}
            return bytes.toString("UTF-8").also { assertFalse(it.contains("private")) }
        }
        assertEquals("F,A,A\nA,F,F\n", file(ChartFile.CSV))
        assertTrue(file(ChartFile.TXT).endsWith("1 ← 2F  1A\n2 ← 2A  1F\n"))
        val svg = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file(ChartFile.SVG).byteInputStream())
        val runs = svg.getElementsByTagName("rect")
        assertEquals(4, runs.length)
        assertEquals("#000000", runs.item(0).attributes.getNamedItem("fill").nodeValue)
        assertEquals("2", runs.item(3).attributes.getNamedItem("width").nodeValue)
        assertEquals("1", runs.item(3).attributes.getNamedItem("y").nodeValue)
    }

    @Test fun sampleFromCameraSurvivesConversionAndSaving() {
        val source = cameraImage("KNITTOOLS_CHART_PHOTO")
        // Independent colour labels from the visible checks on the owner's sock.
        // Quadrilateral edges are relative to the selected 21% × 12% crop.
        val patch = Crop(21, 75, 42, 87, corners = listOf(
            209 / 620.0, 196 / 472.0, 455 / 620.0, 112 / 472.0,
            542 / 620.0, 261 / 472.0, 286 / 620.0, 347 / 472.0,
        ))
        val sampled = source.fabric(Motif(6, 4), patch, 2)
        val pattern = sampled.design
        val cream = pattern.palette.indices.maxBy { pattern.palette[it] shr 8 and 255 }
        val expected = listOf("101010", "010101", "101010", "010101")
        val observed = expected.indices.map { row ->
            (0..5).joinToString("") { x ->
                if (pattern.cells[pattern.motif.tileIndex(x, row)] == 'A' + cream) "0" else "1"
            }
        }
        val correct = expected.joinToString("").zip(observed.joinToString("")).count { it.first == it.second }
        println("Sock patch $correct/24 flagged=${sampled.uncertain.size} rows=$observed detected=${source.lattice(patch)}")
        assertEquals(expected, observed)
        assertEquals(Motif(6, 4), source.lattice(patch))
        val rough = Crop(21, 75, 42, 87, corners = listOf(
            213 / 620.0, 195 / 472.0, 472 / 620.0, 112 / 472.0,
            517 / 620.0, 246 / 472.0, 270 / 620.0, 340 / 472.0,
        ))
        fun matches(frame: Crop): Int {
            val result = source.fabric(Motif(6, 4), frame, 2).design
            val light = result.palette.indices.maxBy { result.palette[it] shr 8 and 255 }
            return expected.indices.sumOf { y ->
                expected[y].indices.count { x ->
                    (result.cells[result.motif.tileIndex(x, y)] == 'A' + light) == (expected[y][x] == '0')
                }
            }
        }
        val manual = matches(rough)
        val aligned = matches(source.align(Motif(6, 4), rough))
        println("Sock alignment $manual/24 to $aligned/24")
        assertTrue(aligned > manual)
        assertEquals(24, aligned)
        assertEquals(pattern, ChartCodec.decode(ChartCodec.encode(pattern)))
        // Separate manually labelled stripes on the blanket. These are colour
        // samples within bands, not an assertion about the number of knit rows.
        val stripes = Crop(75, 25, 88, 34, corners = listOf(
            .1, 110 / 460.0, .87, 18 / 460.0, .87, 362 / 460.0, .1, 451 / 460.0,
        ))
        val bands = source.fabric(Motif(9, 7), stripes, 2)
        val light = bands.design.palette.indices.maxBy { bands.design.palette[it] shr 8 and 255 }
        var matched = 0
        for (y in 0..6) for (x in 0..8) {
            val cell = bands.design.motif.tileIndex(x, y)
            if ((bands.design.cells[cell] == 'A' + light) == (y % 2 == 0)) matched++
        }
        println("Blanket bands $matched/63 flagged=${bands.uncertain.size} detected=${source.lattice(stripes)}")
        assertTrue("Blanket bands $matched/63", matched >= 50)
        for (crop in listOf(Crop(), Crop(25, 20, 75, 80))) {
            val size = Motif(40, source.proportionalHeight(40, crop, .75))
            val converted = source.convert(size, crop, 4, false)
            assertEquals(size, converted.motif)
            assertEquals(4, converted.palette.distinct().size)
            assertEquals(converted, ChartCodec.decode(ChartCodec.encode(converted)))
            assertEquals(converted, source.convert(size, crop, 4, false))
        }
    }

    @Test fun separateBlanketPhotoUsesIndependentColourLabels() {
        val source = cameraImage("KNITTOOLS_CHART_PATCH")
        // Top to bottom on the red insert in the dark knitted square.
        // Leave ambiguous edges unscored. These are colour probes, not stitch counts.
        val expected = listOf(
            "000000000", "000000000", "0?11?1110", "?1111111?",
            "0111111?0", "00??1?000", "000000000",
        )
        val crop = Crop(64, 22, 85, 37, corners = listOf(
            116 / 560.0, 287 / 531.0, 391 / 560.0, 130 / 531.0,
            500 / 560.0, 306 / 531.0, 225 / 560.0, 463 / 531.0,
        ))
        val size = Motif(9, 7)
        for (frame in listOf(crop, source.align(size, crop))) {
            val result = source.fabric(size, frame, 2)
            val chart = result.design
            val red = chart.palette.indices.maxBy { chart.palette[it] shr 16 and 255 }
            val observed = expected.indices.map { y ->
                expected[y].indices.joinToString("") { x ->
                    if (chart.cells[size.tileIndex(x, y)] == 'A' + red) "1" else "0"
                }
            }
            val labels = expected.joinToString("").zip(observed.joinToString("")).filter { it.first != '?' }
            val hits = labels.count { it.first == it.second }
            println("Red insert $hits/${labels.size} flagged=${result.uncertain.size} rows=$observed")
            assertTrue("Independent colour labels", hits >= labels.size * .90)
        }
    }

    @Test fun structureFamiliesAcrossLightingAndGridSizes() {
        val dir = System.getenv("KNITTOOLS_CHART_SWATCHES")
        org.junit.Assume.assumeTrue("Optional local swatches", !dir.isNullOrBlank())
        val sizes = listOf(14 to 13, 26 to 54, 14 to 18, 16 to 15, 13 to 11, 15 to 30, 16 to 14,
            12 to 12, 10 to 12, 30 to 14, 8 to 11, 23 to 26, 38 to 34,
            28 to 20, 22 to 12, 20 to 26, 34 to 58, 20 to 18, 50 to 36,
            22 to 24, 21 to 45, 10 to 13, 18 to 24,
            28 to 16, 25 to 30, 8 to 11, 44 to 36, 34 to 19, 20 to 17)
        val crops = mapOf(7 to Crop(36,43,65,57), 9 to Crop(4,47,83,84), 10 to Crop(12,21,86,80),
            11 to Crop(51,37,85,61), 12 to Crop(25,27,73,62),
            13 to Crop(2,2,49,39), 14 to Crop(39,39,85,61),
            19 to Crop(55,43,78,66), 20 to Crop(65,7,93,85),
            23 to Crop(26,41,65,68), 24 to Crop(42,34,69,55),
            27 to Crop(19,27,75,43), 28 to Crop(18,56,52,79))
        val lighting = listOf("original", "dim", "bright", "dark", "gradient", "shadow", "warm", "haze")
        val hits = IntArray(lighting.size)
        val independent = IntArray(lighting.size)
        var wrongFamily = 0
        val agreement = IntArray(lighting.size)
        val total = IntArray(lighting.size)
        for ((i, grid) in sizes.withIndex()) {
            val image = decodePhoto(java.io.File(requireNotNull(dir), "$i.jpg"))
            for (factor in listOf(.8, 1.0, 1.2)) {
                val size = Motif((grid.first * factor).toInt(), (grid.second * factor).toInt())
                val sample = image.fabric(size, crops[i] ?: Crop(), 3)
                var baseline = emptySet<Pair<Int, Operation>>()
                for ((mode, light) in lighting.withIndex()) {
                    val reference = sample.reference
                    val input = if (mode == 0) sample else sample.copy(reference = reference.relight(light))
                    val marks = input.structures()
                    val positions = marks.map { it.index to it.symbol }.toSet()
                    if (mode == 0) baseline = positions
                    val expected = when (i) {
                        0, 6, 11, 13, 14, 19, 23, 24 -> marks.isNotEmpty() && marks.all { it.symbol == Operation.Over }
                        1, 2, 5, 12, 15, 16, 20, 27 -> marks.isNotEmpty() && marks.all {
                            it.symbol == Operation.CableFront || it.symbol == Operation.CableBack
                        }
                        else -> marks.isEmpty()
                    }
                    val context = "Swatch $i at $size, $light"
                    if (i == 7) {
                        assertTrue(context, marks.isEmpty())
                        continue
                    }
                    // These six photographs were selected after the detector was frozen.
                    if (i >= 23) {
                        if (expected) independent[mode]++ else if (marks.isNotEmpty()) wrongFamily++
                        continue
                    }
                    agreement[mode] += positions.intersect(baseline).size
                    total[mode] += positions.union(baseline).size
                    if (expected) hits[mode]++ else {
                        println("$context " + marks.groupingBy { it.symbol }.eachCount())
                        // Dark wool may have no legible crossing on the coarsest grid.
                        if (i == 20 && factor < 1.0) assertTrue(context, marks.isEmpty())
                        else assertTrue(context, light == "haze" || light == "shadow")
                    }
                }
            }
        }
        assertTrue("Independent false suggestions: $wrongFamily", wrongFamily <= 1)
        assertTrue("Independent cases: " + independent.sum(), independent.sum() >= 120)
        for ((mode, light) in lighting.withIndex()) {
            println("Independent $light " + independent[mode] + "/18")
            println("Lighting $light " + hits[mode] + "/66, position agreement " + agreement[mode] + "/" + total[mode])
            val minimum = when (light) { "shadow" -> 64; "haze" -> 63; else -> 65 }
            assertTrue(light, hits[mode] >= minimum)
            assertTrue(light, agreement[mode] * 100 >= total[mode] * 60)
        }
    }

    private fun ChartPixels.relight(light: String): ChartPixels {
        val result = IntArray(pixels.size) { i ->
            val x = (i % width + .5) / width
            val y = (i / width + .5) / height
            val gain = when (light) {
                "dim" -> .8
                "bright" -> 1.2
                "dark" -> .55
                "gradient" -> .48 + .65 * x
                "shadow" -> if (x + y < 1) .6 else 1.0
                "warm" -> .85
                "haze" -> .52
                else -> error(light)
            }
            fun channel(shift: Int, warmth: Double): Int {
                val colour = pixels[i] shr shift and 255
                val value = colour * gain * (if (light == "warm") warmth else 1.0) + (if (light == "haze") 65 else 0)
                return value.toInt().coerceIn(0, 255) shl shift
            }
            0xff000000.toInt() or channel(16, 1.2) or channel(8, 1.0) or channel(0, .65)
        }
        return ChartPixels(width, height, result)
    }

    private fun cameraImage(key: String): ChartPixels {
        val path = System.getenv(key)
        org.junit.Assume.assumeTrue("Optional local photo", !path.isNullOrBlank())
        return decodePhoto(java.io.File(requireNotNull(path)))
    }

    private fun decodePhoto(file: java.io.File): ChartPixels {
        javax.imageio.ImageIO.createImageInputStream(file).use { input ->
            val decoder = javax.imageio.ImageIO.getImageReaders(input).next()
            try {
                decoder.input = input
                val sample = (maxOf(decoder.getWidth(0), decoder.getHeight(0)) + 1599) / 1600
                val params = decoder.defaultReadParam.apply { setSourceSubsampling(sample, sample, 0, 0) }
                val image = decoder.read(0, params)
                val pixels = image.getRGB(0, 0, image.width, image.height, null, 0, image.width)
                return ChartPixels(image.width, image.height, pixels)
            } finally { decoder.dispose() }
        }
    }

    @Test fun comparisonUsesVisibleColoursAcrossReorderedSlots() {
        assertEquals("AAAAAA", sample.differences(sample.copy(ids = "AP", cells = "APPPAA")).cells)
        assertEquals("ABBAAA", sample.differences(sample.copy(cells = "AAABAA")).cells)
        assertEquals("BBBBBB", sample.differences(sample.swapGround(1)).cells)
    }

    @Test fun shortestUnitRespectsEveryStitchAndEveryRow() {
        val unit = band.unitDesign()
        assertEquals(4, unit.motif.width)
        assertEquals(15, ChartFit(unit.motif.width, 60).count)
        assertEquals(2, ChartFit(unit.motif.width, 62).remainder)
        assertEquals(band, unit.fitBand(16, Spacing.Centre).copy(available = null))
        assertEquals(16, band.copy(cells = band.cells.dropLast(1) + "C").repeatWidth())
        assertEquals(16, band.copy(cells = "A".repeat(256)).repeatWidth())
        assertEquals(sample, sample.unitDesign())
    }

    @Test fun extraStitchesPreserveAllColourCounts() {
        for (spacing in Spacing.entries) for (left in listOf(true, false)) {
            val fitted = band.copy(fromLeft = left).fitBand(62, spacing)
            assertEquals(62, fitted.available)
            assertEquals(62 * 16, fitted.cells.length)
            assertEquals(15 * 32 + 2 * 16, fitted.cells.count { it == 'A' })
            assertEquals(15 * 16, fitted.cells.count { it == 'B' })
            assertEquals(fitted, ChartCodec.decode(ChartCodec.encode(fitted)))
        }
        assertThrows(IllegalArgumentException::class.java) { band.fitBand(3, Spacing.End) }
    }

    @Test fun floatingYarnCrossesTheJoinOnlyWhenRequested() {
        val row = "AAAPAAAAPAAA"
        assertEquals(emptyList<Carry>(), row.carries(false, 5))
        val gap = row.carries(true, 5).single()
        assertEquals(Carry('P', 9, 6), gap)
        assertEquals(2, gap.end(12))
        assertEquals(emptyList<Carry>(), row.carries(true, 6))
        assertTrue("AAAA".carries(true, 1).isEmpty())
        assertEquals(3, "AAPA".carries(true, 1).single().length)
        assertEquals(3, band.copy(cells = "CAB" + band.cells.drop(3)).checkRows(false).first().colours)
    }

    @Test fun catchesLeaveNoSpanOverLimitIncludingAcrossBoundary() {
        for (limit in 1..12) for (length in 1..299) {
            val gap = Carry('B', 297, length)
            val places = gap.catches(limit, 300).map { (it - 297).mod(300) }
            assertTrue(places.all { it in 0 until length })
            assertTrue((listOf(-1) + places + length).zipWithNext().all { (a, b) -> b > a && b - a - 1 <= limit })
        }
    }

    @Test fun writtenRowsRotateWithWorkingDirection() {
        assertEquals(listOf("1 ← 2B  1A", "2 → 1B  2A"), sample.copy(flat = true).writtenRows())
        assertEquals(listOf("1 → 1A  2B", "2 → 1B  2A"), sample.copy(fromLeft = true).writtenRows())
    }

    @Test fun contrastAndVariantsPreserveTheYarnIdentities() {
        val design = sample.copy(ids = "AP", cells = sample.cells.replace('B', 'P'),
            labels = listOf("Cream", "Ink"), yarns = mapOf('P' to 17L))
        assertEquals(listOf(ShadeGap('A', 'P', 100)), design.neighbourContrast(false))
        assertEquals(design, design.grayscale())
        val swap = design.swapGround(1)
        assertEquals(mapOf('A' to 17L), swap.yarns)
        assertEquals("Ink", swap.labels.first())
        assertEquals(design, swap.swapGround(1))
    }

    @Test fun structuralEditsAndShiftsAreReversible() {
        val d = sample.copy(ids = "ABCDEF", cells = "ABCDEF", labels = List(6) { "" }, palette = (-6..-1).toList())
        assertEquals("CFBEAD", d.turn().cells)
        assertEquals(d, d.turn().turn().turn().turn())
        assertEquals("FDECAB", d.shift(1, 1).cells)
        assertEquals(d, d.shift(1, -1).shift(-1, 1))
        for (column in listOf(true, false)) {
            for (at in 0..if (column) 3 else 2) {
                val insert = d.splice(column, at, true)
                assertEquals(EditResult(d, 0), insert.design.splice(column, at, false))
            }
        }
        assertEquals(2, d.splice(true, 1, false).lost)
        assertEquals(3, d.splice(false, 1, false).lost)
        assertThrows(IllegalArgumentException::class.java) { d.splice(true, 3, false) }
    }

    @Test fun shapesUpdateOnePreviewAndOneUndoAcrossEveryMirror() {
        for (brush in Brush.entries) for (symmetry in Symmetry.entries) {
            val blank = band.copy(cells = "A".repeat(256))
            val saved = mutableListOf<Design>()
            val model = ChartModel(initial = blank, persist = saved::add)
            model.drawing(brush, symmetry)
            val a = Offset(4.5f, 4.5f)
            val b = Offset(6.5f, 7.5f)
            model.paint(a, b)
            assertTrue(model.editor.value.cells.contains('B'))
            assertTrue(saved.isEmpty())
            model.cancel()
            assertEquals(blank, model.editor.value.design)
            model.paint(a, Offset(8.5f, 8.5f))
            model.paint(Offset(8.5f, 8.5f), b)
            model.commit()
            assertEquals(1, saved.size)
            val painted = saved.single()
            if (symmetry == Symmetry.Four || symmetry == Symmetry.Eight) {
                assertEquals(painted.cells, painted.cells.reversed())
            }
            model.undo()
            assertEquals(blank, model.editor.value.design)
            assertFalse(model.editor.value.undo)
            model.redo()
            assertEquals(painted, model.editor.value.design)
        }
    }

    @Test fun allBuiltInMotifsAreUniqueAndEditable() {
        val designs = Family.entries.flatMap { family ->
            family.patterns.indices.map { family.pattern(it, -1, -16777216) }
        }
        assertEquals(204, designs.size)
        assertEquals(designs.size, designs.toSet().size)
        val canonical = designs.map { item ->
            var mask = item.copy(cells = item.cells.replace('C', 'B'))
            buildList {
                repeat(4) {
                    for (shape in listOf(mask, mask.mirroredPiece())) add("${shape.motif} ${shape.cells}")
                    mask = mask.turn()
                }
            }.min()
        }
        assertEquals(designs.size, canonical.toSet().size)
        for (design in designs) {
            assertEquals(design, ChartCodec.decode(ChartCodec.encode(design)))
            assertEquals(design.cells, band.place(design, 0, 0, false)!!.design
                .extract(Region(0, 0, design.motif.width, design.motif.height))
                .let { pasted -> pasted.cells.map { pasted.palette[pasted.ids.indexOf(it)] } }
                .map { design.ids[design.palette.indexOf(it)] }.joinToString(""))
        }
    }

    @Test fun photoImportPreservesOrientationAndCrop() {
        val black = -16777216
        val photo = ChartPixels(3, 2, intArrayOf(black, -1, -1, -1, black, black))
        val grid = photo.convert(Motif(3, 2), Crop(), 2, true)
        assertEquals(listOf(-1, black, black, black, -1, -1), grid.cells.map { grid.palette[grid.ids.indexOf(it)] })
        val crop = photo.convert(Motif(2, 2), Crop(left = 33), 4, true)
        assertEquals(listOf(black, black, -1, -1), crop.cells.map { crop.palette[crop.ids.indexOf(it)] })
        val plain = ChartPixels(1, 1, intArrayOf(black)).convert(Motif(32, 32), Crop(), 16, false)
        assertTrue(plain.cells.all { it == 'A' })
        assertEquals(plain, ChartCodec.decode(ChartCodec.encode(plain)))
        assertEquals(80, photo.proportionalHeight(90, Crop(), .75))
        assertThrows(IllegalArgumentException::class.java) { Crop(left = 90, right = 90) }
    }
}
