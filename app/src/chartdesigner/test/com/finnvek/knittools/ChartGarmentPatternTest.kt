package com.finnvek.knittools

import com.finnvek.knittools.data.local.ChartCodec
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.domain.calculator.Dimension.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ChartGarmentPatternTest {
    private val source = sockBand().copy(gauge = ChartGauge(.2, .3), flat = true, fromLeft = true,
        available = 144, yarns = mapOf('B' to 3L))
    private fun sample(kind: Construction) = kind.fields.associateWith {
        checkNotNull(it.count(it.exampleCm.toString(), source.gauge))
    }
    private fun PatternPanel.first() = design.commands(1).input
    private fun PatternPanel.last() = design.commands(design.motif.height).output

    @Test fun allPartsAreIndependentEditableChartsWithBalancedRows() {
        for (kind in Construction.entries) {
            for (p in source.pattern(kind, sample(kind))) {
                val d = p.design
                // Local yarn IDs are stored separately from the portable chart payload.
                assertEquals(d.copy(yarns = emptyMap()), ChartCodec.decode(ChartCodec.encode(d)))
                assertEquals(source.gauge, d.gauge)
                assertEquals(source.yarns, d.yarns)
                assertNull(d.available)
                assertEquals(p.part in setOf(Part.Flap, Part.Front, Part.OpenFront, Part.Back,
                    Part.LowerBack, Part.UpperBack, Part.LowerFront, Part.UpperFront, Part.Cap), d.flat)
                assertFalse(d.fromLeft)
                assertTrue(d.unbalanced().isEmpty())
                for (i in 1..d.motif.height) {
                    assertEquals(d.workingRow(i).length, d.commands(i).output)
                }
            }
        }
        assertEquals(144, source.available)
        assertTrue(source.stitches.isEmpty())
    }

    @Test fun bothSweatersJoinTwiceAndEndAtTheMeasuredNeck() {
        for (kind in listOf(Construction.RoundYoke, Construction.Raglan)) {
            val (body, right, left, yoke) = source.pattern(kind, sample(kind))
            assertEquals(200, body.first())
            assertEquals(36, right.first())
            assertEquals(64, right.last())
            assertEquals(right.design.mirroredPiece(), left.design)
            assertEquals(200 + 2 * 64 - 4 * 8, 2 * yoke.first())
            assertEquals(100, 2 * yoke.last())
            assertEquals(69, yoke.design.motif.height)
            assertEquals(listOf(56, 92, 296, 100), yoke.numbers)
            assertTrue(yoke.design.stitches.contains('/'))
            assertTrue(yoke.design.stitches.contains('\\'))
        }
    }

    @Test fun dutchTurnPickupsAndInstepConserveEveryStitch() {
        for (n in 16..256 step 4) {
            val sizes = sample(Construction.Socks) + mapOf(Foot to n, AfterHeel to 200)
            val (leg, heel, foot) = source.pattern(Construction.Socks, sizes)
            assertEquals(n, leg.last())
            assertEquals(n / 2, heel.last())
            val (half, knit, purl, repeat, middle) = heel.numbers
            assertEquals(half, middle + 2 * (repeat + 1))
            assertEquals(half - repeat - 2, knit)
            assertEquals(middle - 1, purl)
            assertEquals(half + middle + 2 * heel.numbers[5], foot.first())
            assertEquals(n, foot.design.commands(middle).output)
            assertEquals(8, foot.last())
            assertTrue(foot.design.unbalanced().isEmpty())
        }
    }

    @Test fun heldStitchesReturnToTheMirroredThumbAndHand() {
        val (wedge, hand, other, otherHand, thumb) = source.pattern(Construction.Mittens, sample(Construction.Mittens))
        assertEquals(40, wedge.first())
        assertEquals(52, wedge.last())
        assertEquals(13, hand.numbers.first())
        assertEquals(wedge.last() - 13 + 1, hand.first())
        assertEquals(13 + 1, thumb.first())
        assertEquals(8, hand.last())
        assertEquals(7, thumb.last())
        assertEquals(wedge.design.mirroredPiece(), other.design)
        assertEquals(hand.design.mirroredPiece(), otherHand.design)
        assertTrue(wedge.design.unbalanced().isEmpty())
    }

    @Test fun joinedRoundsCanExceedTheWidthLimitWithoutLosingStitches() {
        for (kind in listOf(Construction.RoundYoke, Construction.Raglan)) {
            for (chest in 120..300 step 20) for (arm in 44..96 step 4) {
                val sizes = sample(kind) + mapOf(Chest to chest, UpperArm to arm, Neck to 80)
                val parts = source.pattern(kind, sizes)
                val yoke = parts.last()
                assertEquals(chest + arm * 2 - 32, yoke.first() * 2)
                assertEquals(80, yoke.last() * 2)
                assertTrue(yoke.design.unbalanced().isEmpty())
            }
        }
    }

    @Test fun downRaglanAndDropShouldersJoinAtTheMeasuredCounts() {
        val down = Construction.TopDown
        val (yoke, torso, sleeve, left) = source.pattern(down, sample(down))
        assertEquals(100, 2 * yoke.first())
        assertEquals(296, 2 * yoke.last())
        assertEquals(2 * yoke.last() + 32, torso.first() + 2 * sleeve.first())
        assertEquals(36, sleeve.last())
        assertEquals(sleeve.design.mirroredPiece(), left.design)
        for (kind in listOf(Construction.DropShoulder, Construction.Cardigan, Construction.Vest)) {
            val parts = source.pattern(kind, sample(kind))
            val back = parts.first()
            assertEquals(100, back.first())
            assertEquals(100, 2 * back.numbers[1] + back.numbers[2])
            assertEquals(100, parts.filter { it.part in listOf(Part.Front, Part.OpenFront) }.sumOf { it.first() })
            assertTrue(back.design.commands(22).directions.contains("96×P"))
            assertTrue(back.design.commands(23).directions.contains("100×K"))
            if (kind == Construction.Vest) assertEquals(2, parts.size)
            else {
                assertEquals(48, back.numbers.last())
                assertEquals(64, parts.last().last())
                assertEquals(parts.last().design, parts[parts.lastIndex - 1].design.mirroredPiece())
            }
        }
        assertEquals(8, source.pattern(Construction.Beanie, sample(Construction.Beanie)).single().last())
        assertEquals(104, source.pattern(Construction.Cowl, sample(Construction.Cowl)).single().last())
    }

    @Test fun everyHeelHasAContinuousSoleAndEnoughRoomForTheToe() {
        for (n in 16..300 step 4) for (style in HeelStyle.entries) {
            val sizes = sample(Construction.Socks) + mapOf(Foot to n, AfterHeel to 240)
            val flap = style == HeelStyle.Square || style == HeelStyle.Reinforced
            if (flap && n > 256) continue
            val parts = source.pattern(Construction.Socks, sizes, heel = style)
            val foot = parts.single { it.part == Part.Foot }
            assertEquals(8, foot.last())
            assertTrue(foot.design.unbalanced().isEmpty())
            if (flap) {
                val heel = parts[1]
                assertEquals(heel.numbers[6], foot.first())
                assertEquals(if (style == HeelStyle.Reinforced) n / 4 else 1,
                    heel.design.stitches.take(n / 2).count { it == 'S' })
            } else {
                assertEquals(n, foot.first())
                val numbers = parts.first().numbers
                assertEquals(n / 2, numbers[2] * 2 + numbers[3])
                if (style == HeelStyle.ShortRows) {
                    assertEquals(2, parts.size)
                    // The first expanding pass takes one stitch from each outer third.
                    assertEquals(numbers[2] + numbers[3] + 1, numbers[4])
                    assertEquals(numbers[2], numbers[4] - numbers[5])
                }
                else {
                    val pocket = parts.last()
                    assertEquals(Part.Pocket, pocket.part)
                    assertEquals(n, pocket.first())
                    assertEquals(8, pocket.last())
                    assertTrue(pocket.design.unbalanced().isEmpty())
                }
            }
        }
    }

    @Test fun gussetsPlaceTheHeldRangeInWorkingOrderOnBothHands() {
        for (kind in listOf(Construction.Mittens, Construction.Mitts)) for (style in ThumbStyle.entries) {
            val (right, hand, left, other, thumb) = source.pattern(kind, sample(kind), thumb = style)
            assertEquals(right.design.mirroredPiece(), left.design)
            assertEquals(right.last() + 2, hand.numbers[2] + other.numbers[2] + hand.numbers[0])
            assertEquals(if (kind == Construction.Mitts) 40 else 8, hand.last())
            assertEquals(if (kind == Construction.Mitts) 14 else 7, thumb.last())
            assertEquals(if (style == ThumbStyle.WasteYarn) 40 else 52, right.last())
            assertEquals(if (style == ThumbStyle.WasteYarn) 7 else 13, hand.numbers[0])
            assertEquals(if (style == ThumbStyle.Slant) 12 else if (style == ThumbStyle.WasteYarn) 0 else 6,
                right.design.stitches.count { it == 'R' })
            assertTrue(right.design.unbalanced().isEmpty())
            assertTrue(thumb.design.unbalanced().isEmpty())
        }
        val short = sample(Construction.Mittens) + (Wedge to 7)
        assertThrows(PatternSizeError::class.java) {
            source.pattern(Construction.Mittens, short, thumb = ThumbStyle.Slant)
        }
        assertEquals(5, source.pattern(Construction.Mittens, short, thumb = ThumbStyle.Inset).size)
    }

    @Test fun minimumLengthHandsKeepTheWholeThumbRangeOnBothNeedles() {
        for (palm in listOf(16, 36, 48, 64, 88, 104, 196, 300)) {
            for (width in 6..palm / 2 step 2) for (style in ThumbStyle.entries) {
                val gap = style == ThumbStyle.WasteYarn
                val height = when (style) {
                    ThumbStyle.Slant -> width - 2
                    ThumbStyle.WasteYarn -> 1
                    else -> (width - 2) / 2
                }
                val sizes = mapOf(Palm to palm, Cuff to 1, Wedge to height,
                    Fingers to 3, Thumb to width, ThumbLength to 3)
                if (!gap && palm + width - 2 > 300) {
                    assertEquals(Thumb, assertThrows(PatternSizeError::class.java) {
                        source.pattern(Construction.Mitts, sizes, thumb = style)
                    }.field)
                    continue
                }
                val (right, hand, left, other, digit) = source.pattern(Construction.Mitts, sizes, thumb = style)
                for ((wrist, palmPanel) in listOf(right to hand, left to other)) {
                    val (span, total, start) = palmPanel.numbers
                    assertTrue(start >= 1 && start + span - 1 <= wrist.last())
                    assertEquals(palm, total)
                    assertEquals(total, if (gap) wrist.last() else wrist.last() - span + 1)
                    assertEquals(width, if (gap) 2 * span else span + 1)
                    assertEquals(palm, palmPanel.first())
                    assertEquals(width, digit.first())
                    assertEquals(width, digit.last())
                }
            }
        }
    }

    @Test fun everyRaglanSizeReversesToTheSameJoinAndCountsBothUnderarms() {
        for (chest in 120..300 step 20) for (arm in 44..96 step 4) {
            val sizes = sample(Construction.TopDown) + mapOf(Chest to chest, UpperArm to arm, Neck to 80)
            val (yoke, body, sleeve) = source.pattern(Construction.TopDown, sizes)
            val bottomUp = source.pattern(Construction.Raglan, sizes).last()
            assertEquals(bottomUp.last(), yoke.first())
            assertEquals(bottomUp.first(), yoke.last())
            assertEquals(chest, body.first())
            assertEquals(arm, sleeve.first())
            assertEquals(36, sleeve.last())
            assertEquals(2 * yoke.last() + 4 * sizes.getValue(Underarm), body.first() + sleeve.first() * 2)
            assertTrue(yoke.design.unbalanced().isEmpty())
            assertTrue(sleeve.design.unbalanced().isEmpty())
        }
    }

    @Test fun setInSleeveMatchesBothSidesOfTheMeasuredArmhole() {
        val kind = Construction.SetIn
        for (opening in 57..72) for (arm in 58..68 step 2) {
            val parts = source.pattern(kind, sample(kind) + mapOf(Armhole to opening, UpperArm to arm))
            val lower = parts.first()
            val upper = parts[1]
            val sleeve = parts[4]
            val cap = parts[5]
            assertEquals(8, parts.size)
            assertEquals(100, lower.last())
            assertEquals(92, upper.first())
            assertEquals(76, upper.last())
            assertEquals(opening, upper.design.motif.height)
            assertEquals(76, 2 * upper.numbers[2] + upper.numbers[3])
            assertEquals(arm, sleeve.last())
            assertEquals(arm - 8, cap.first())
            assertEquals(cap.last(), cap.numbers[1])
            assertEquals(sleeve.last() - cap.first(), lower.last() - upper.first())
            assertEquals(cap.design.mirroredPiece(), parts.last().design)
            assertTrue(cap.design.unbalanced().isEmpty())
            // Read the actual grid, counting straight rows after the final decrease.
            fun edge(panel: PatternPanel): Double {
                var since = 0
                var mm = 0.0
                for (r in 1..panel.design.motif.height step 2) {
                    since += minOf(2, panel.design.motif.height + 1 - r)
                    val cmd = panel.design.commands(r)
                    if (cmd.input != cmd.output) {
                        assertEquals(2, cmd.input - cmd.output)
                        mm += kotlin.math.hypot(since / .3, 5.0)
                        since = 0
                    }
                }
                return mm + since / .3
            }
            val seams = checkNotNull(cap.seams)
            assertEquals(2 * edge(upper), seams.armholeMm, 1e-6)
            assertEquals(2 * edge(cap) + cap.last() / .2, seams.capMm, 1e-6)
            assertEquals(seams.armholeMm, seams.capMm, 2.0 / .3 + 1e-6)
        }
    }

    @Test fun pairedNeckTurnsRespectTheCentreAndLeaveAFullResolutionRound() {
        for (kind in listOf(Construction.RoundYoke, Construction.Raglan, Construction.TopDown)) {
            val original = sample(kind)
            val index = if (kind == Construction.TopDown) 0 else 3
            val level = source.pattern(kind, original - Rise)[index]
            assertNull(level.neckTurns)
            for (neck in 64..120 step 4) for (rise in 2..12 step 2) {
                val sizes = original + mapOf(Neck to neck, Rise to rise)
                val panel = source.pattern(kind, sizes)[index]
                val plan = checkNotNull(panel.neckTurns)
                assertEquals(rise, plan.distances.size * 2)
                assertTrue(plan.distances.zipWithNext().all { (a, b) -> b - a >= 2 })
                assertTrue(plan.distances.all { it in neck / 4 until neck / 2 })
                assertTrue(plan.centre in 1 until neck / 2)
                assertEquals(sizes.getValue(YokeDepth), panel.design.motif.height)
                assertEquals(setOf('A'), panel.design.workingRow(plan.round).toSet())
                val row = panel.design.commands(plan.round)
                assertEquals(neck, row.input * 2)
                assertEquals(neck, row.output * 2)
                assertEquals(neck, panel.design.commands(plan.round + 1).input * 2)
                assertTrue(panel.design.unbalanced().isEmpty())
            }
            assertEquals(Rise, assertThrows(PatternSizeError::class.java) {
                source.pattern(kind, original + (Rise to 60))
            }.field)
        }
    }

    @Test fun gradingRoundsOnlyAfterInterpolatingMeasurements() {
        assertEquals(listOf(100, 104, 104), Chest.grades("50.9", "52.2", 3, source.gauge))
        assertEquals(listOf(100, 100), Chest.grades("50", "", 2, source.gauge))
        assertEquals(listOf(0, 4, 6), Rise.grades("", "2", 3, source.gauge))
        assertEquals(listOf(100, 104, 108), Chest.grades("19.7", "21.3", 3, source.gauge.copy(inches = true)))
        assertNull(Chest.grades("50", "t", 2, source.gauge).last())
        val s = sample(Construction.SetIn)
        for ((key, value) in listOf(ShoulderSpan to 104, Armhole to 20, UpperArm to 20, Neck to 148)) {
            assertEquals(key, assertThrows(PatternSizeError::class.java) {
                source.pattern(Construction.SetIn, s + (key to value))
            }.field)
        }
    }

    private fun fitted(kind: Construction, fit: Tailoring) = fit.dimensions(kind).associateWith {
        val cm = if (it == FrontDrop && fit.neck == Neckline.V) 18.0 else it.exampleCm
        checkNotNull(it.count(cm.toString(), source.gauge))
    }

    @Test fun independentArmholesMatchEachCapEdgeAndEachGraft() {
        val kind = Construction.SetIn
        // Walk one edge of the chart from bottom to top without using the fitting algorithm.
        fun edge(p: PatternPanel, first: Boolean): Double {
            val d = p.design
            var length = 0.0
            var rows = 0
            for (r in 1..d.motif.height step 2) {
                val line = d.stitches.substring((r - 1) * d.motif.width, r * d.motif.width).trim('-').reversed()
                val decreases = if (first) line.startsWith("K\\") else line.endsWith("/K")
                rows += minOf(2, d.motif.height - r + 1)
                if (decreases) {
                    length += kotlin.math.hypot(rows / .3, 5.0)
                    rows = 0
                }
            }
            return length + rows / .3
        }
        for (r in ArmCut.entries) for (l in ArmCut.entries) for (height in 61..68) {
            val fit = Tailoring(right = r, left = l)
            val pieces = source.pattern(kind, fitted(kind, fit) + (Armhole to height), tailoring = fit)
            val back = pieces[1]
            val front = pieces[3]
            for (i in listOf(0, 2)) {
                val hem = pieces[i]
                val upper = pieces[i + 1]
                assertEquals(hem.last() - hem.numbers[1] - hem.numbers[2], upper.first())
                assertEquals(76, upper.last())
                assertTrue(upper.design.unbalanced().isEmpty())
            }
            for (left in listOf(false, true)) {
                val cap = pieces[if (left) 7 else 5]
                val index = if (left) 2 else 1
                val held = pieces[2].numbers[index]
                assertEquals(8, held + pieces[0].numbers[index])
                assertEquals(4 - 2 * (if (left) l else r).sign, held)
                assertEquals(held, cap.capJoin?.heldFront ?: 4)
                val top = cap.capJoin?.topFront ?: (cap.last() / 2)
                assertEquals(edge(front, left), edge(cap, !left) + 5.0 * top, 1.0 / .3 + 1e-6)
                assertEquals(edge(back, !left), edge(cap, left) + 5.0 * (cap.last() - top), 1.0 / .3 + 1e-6)
                assertTrue(cap.design.unbalanced().isEmpty())
                assertEquals(cap.last(), cap.numbers[1])
            }
            if (r != l) assertNotEquals(pieces[5].design.mirroredPiece(), pieces[7].design)
        }
    }

    @Test fun neckSplitsAccountForEveryStitchIncludingOverlappingArmholeShaping() {
        for (kind in Construction.entries.filter { it.shapedNeck }) {
            for (shape in Neckline.entries.filter { it != Neckline.Straight }) {
                for (backDepth in listOf(0, 5, 6)) {
                    val fit = if (kind == Construction.SetIn) Tailoring(shape, ArmCut.Front, ArmCut.Back)
                        else Tailoring(shape)
                    val sizes = fitted(kind, fit) + (BackDrop to backDepth)
                    val panels = source.pattern(kind, sizes, tailoring = fit)
                    val span = if (kind == Construction.SetIn) 76 else 100
                    for (piece in panels) {
                        val d = piece.design
                        assertTrue(d.unbalanced().isEmpty())
                        assertEquals(d.copy(yarns = emptyMap()), ChartCodec.decode(ChartCodec.encode(d)))
                    }
                    for (front in listOf(false, true)) {
                        val outline = panels.outline(front)
                        val h = outline.maxOf { it.y + it.design.motif.height }
                        val grid = Array(h) { BooleanArray(100) }
                        for ((d, x, y) in outline) {
                            for (i in d.stitches.indices) if (d.stitches[i] != '-') {
                                val row = grid[y + i / d.motif.width]
                                val col = x + i % d.motif.width
                                assertFalse(row[col])
                                row[col] = true
                                val sourceRow = y + i / d.motif.width - 8
                                if (sourceRow >= 0) {
                                    val sourceCol = if (front && kind == Construction.Cardigan && col >= 50) 99 - col else col
                                    val at = sourceRow % source.motif.height * source.motif.width + sourceCol % source.motif.width
                                    assertEquals("Colour at $col, $sourceRow in $kind", source.cells[at], d.cells[i])
                                }
                            }
                        }
                        assertTrue(grid.first().all { it })
                        assertEquals(if (!front && backDepth == 0) span else span - 36,
                            grid.last().count { it })
                        if (front || backDepth > 0) {
                            assertTrue(grid.last().slice(32..67).none { it })
                        }
                    }
                    val bases = panels.filter { it.split != null && it.part !in setOf(Part.BackShoulder, Part.FrontShoulder) }
                    for (base in bases) {
                        val split = checkNotNull(base.split)
                        val back = base.part == Part.UpperBack || base.part == Part.Back
                        val shoulder = if (back) Part.BackShoulder else Part.FrontShoulder
                        val sides = panels.filter { it.part == shoulder }
                        val full = if (base.part == Part.OpenFront) base.last() * 2 else base.last()
                        assertEquals(full, split.centre + sides.sumOf { it.first() })
                        assertEquals(span, sizes.getValue(NeckWidth) + sides.sumOf { it.last() })
                        assertEquals(split.right, sides.first().first())
                        assertEquals(split.left, sides.last().first())
                        for (side in sides) {
                            assertEquals(base.design.motif.height % 2 == 1, side.design.fromLeft)
                            assertEquals(if (back) backDepth else sizes.getValue(FrontDrop), side.design.motif.height)
                            assertEquals((span - 36) / 2, side.last())
                        }
                        if (!back) assertEquals(when (shape) {
                            Neckline.Straight -> error("Unshaped")
                            Neckline.Round -> 18
                            Neckline.Scoop -> 24
                            Neckline.Square -> 36
                            Neckline.V -> 0
                        }, split.centre)
                    }
                    assertEquals(2, panels.count { it.part == Part.FrontShoulder })
                    assertEquals(if (backDepth == 0) 0 else 2, panels.count { it.part == Part.BackShoulder })
                }
            }
        }
    }

    @Test fun infeasibleCutsAndDepthsIdentifyTheMeasurement() {
        val kind = Construction.SetIn
        val fit = Tailoring(Neckline.V, ArmCut.Front, ArmCut.Back)
        val s = fitted(kind, fit)
        for ((key, n) in listOf(FrontDrop to 12, BackDrop to 63, NeckWidth to 74, LeftShift to 5, RightShift to 4)) {
            assertEquals(key, assertThrows(PatternSizeError::class.java) {
                source.pattern(kind, s + (key to n), tailoring = fit)
            }.field)
        }
        assertEquals(0, BackDrop.count("", source.gauge))
    }

    @Test fun independentSleevesRespectCuffWidthsAndKeepTheRepeatAtTheUnderarm() {
        for (kind in Construction.entries.filter { it.hasSleeves }) {
            val fit = Tailoring(separateSleeves = true)
            val s = fitted(kind, fit)
            val original = source.pattern(kind, sample(kind))
            for (height in listOf(96, 123, 132, 157)) for (wrist in listOf(28, 36, 44)) {
                val parts = source.pattern(kind, s + mapOf(LeftLength to height, LeftWrist to wrist), tailoring = fit)
                val sleeves = parts.filter { it.part in setOf(Part.Sleeve, Part.SewSleeve, Part.DownSleeve) }
                val (right, left) = sleeves
                assertEquals(132, right.design.motif.height)
                assertEquals(height, left.design.motif.height)
                val (rightView, leftView) = parts.sleeveOutlines()
                assertEquals(rightView.first().y + 132, leftView.first().y + height)
                assertEquals(if (kind == Construction.SetIn) 2 else 1, leftView.size)
                assertEquals(original.first { it.part == right.part }, right)
                assertTrue(left.mirrored)
                assertTrue(left.design.unbalanced().isEmpty())
                val down = kind == Construction.TopDown
                assertEquals(wrist, if (down) left.last() else left.first())
                assertEquals(64, if (down) left.first() else left.last())
                val a = right.design.workingRow(if (down) 1 else 132)
                val b = left.design.workingRow(if (down) 1 else height)
                assertEquals(a, b.reversed())
                if (wrist == 36 && height == 132) assertEquals(original, parts)
            }
        }
    }

    @Test fun raisedShoulderExtendsBothPanelsAndOnlyItsOwnCap() {
        for (kind in Construction.entries.filter { it.shapedNeck }) for (shape in Neckline.entries) {
            for (higher in listOf(HigherShoulder.Right, HigherShoulder.Left)) {
                val fit = Tailoring(shape, ArmCut.Front, ArmCut.Back, higher, kind.hasSleeves)
                val s = fitted(kind, fit)
                for (lift in listOf(2, 6, 12)) {
                    val pieces = source.pattern(kind, s + (ShoulderLift to lift), tailoring = fit)
                    val raisedLeft = higher == HigherShoulder.Left
                    val base = when (kind) {
                        Construction.SetIn, Construction.Vest -> 114 + 63
                        else -> 114 + 48
                    }
                    for (front in listOf(true, false)) {
                        val blocks = pieces.outline(front)
                        val shoulders = pieces.filter { it.part == if (front) Part.FrontShoulder else Part.BackShoulder }
                        assertEquals(2, shoulders.size)
                        for (p in shoulders) {
                            val block = blocks.single { it.design === p.design }
                            val extra = if (p.mirrored == raisedLeft) lift else 0
                            assertEquals(base + extra, block.y + p.design.motif.height)
                            assertTrue(p.design.unbalanced().isEmpty())
                        }
                    }
                    if (kind == Construction.SetIn) {
                        val caps = pieces.filter { it.part == Part.Cap }
                        assertEquals(2, caps.size)
                        val high = caps.first { it.mirrored == raisedLeft }
                        val low = caps.first { it.mirrored != raisedLeft }
                        assertEquals(2.0 * lift / .3,
                            high.seams!!.armholeMm - low.seams!!.armholeMm, 1e-6)
                        for (cap in caps) {
                            val join = checkNotNull(cap.capJoin)
                            assertEquals(join.front.armholeMm, join.front.capMm, 1.0 / .3 + 1e-6)
                            assertEquals(join.back.armholeMm, join.back.capMm, 1.0 / .3 + 1e-6)
                            assertTrue(cap.design.unbalanced().isEmpty())
                        }
                    }
                }
            }
        }
    }

    @Test fun yokeTurnsWorkOnTheChosenSleeveWithoutChangingTheJoin() {
        for (kind in listOf(Construction.RoundYoke, Construction.Raglan, Construction.TopDown)) {
            for (side in listOf(HigherShoulder.Right, HigherShoulder.Left)) {
                val fit = Tailoring(higher = side, separateSleeves = true)
                for (lift in 2..18 step 2) {
                    val sizes = fitted(kind, fit) + (ShoulderLift to lift)
                    val parts = source.pattern(kind, sizes, tailoring = fit)
                    val yoke = if (kind == Construction.TopDown) parts.first() else parts.last()
                    val turns = checkNotNull(yoke.shoulderTurns)
                    assertEquals(if (side == HigherShoulder.Right) 28 else 176, turns.centre)
                    assertEquals(lift, 2 * turns.distances.size)
                    assertEquals(28, turns.distances.first())
                    assertTrue(turns.distances.last() < 74)
                    assertEquals(69, yoke.design.motif.height)
                    assertEquals(if (kind == Construction.TopDown) 69 else 1, turns.round)
                    assertNotEquals(turns.round, checkNotNull(yoke.neckTurns).round)
                    assertEquals(setOf('A'), yoke.design.workingRow(turns.round).toSet())
                    val row = yoke.design.commands(turns.round)
                    assertEquals(148, row.input)
                    assertEquals(148, row.output)
                    assertTrue(yoke.design.unbalanced().isEmpty())
                }
            }
        }
    }

    @Test fun asymmetricSetsRoundTripWithTheirActualStitchesAndWorkingDirection() = runBlocking {
        for (kind in Construction.entries.filter { it.hasShoulders }) {
            val fit = Tailoring(higher = HigherShoulder.Left, separateSleeves = kind.hasSleeves)
            val sizes = fitted(kind, fit)
            val charts = source.pattern(kind, sizes, tailoring = fit).map { p ->
                val side = if (p.mirrored) "L" else "R"
                NamedChart("${p.part} $side", p.design.copy(yarns = emptyMap()))
            }
            val bytes = ByteArrayOutputStream()
            ChartCodec.backup(bytes, charts.size) { charts[it] }
            val restored = mutableListOf<NamedChart>()
            val count = ChartCodec.restore(bytes.toByteArray().inputStream()) { restored.add(it) }
            assertEquals(charts.size, count)
            assertEquals(charts, restored)
            for ((_, design) in restored) assertTrue(design.unbalanced().isEmpty())
        }
    }

    @Test fun gradingAndLimitsApplyToEachSideIndependently() {
        assertEquals(listOf(120, 126, 132), LeftLength.grades("40", "44", 3, source.gauge))
        assertEquals(listOf(2, 6, 10), ShoulderLift.grades("0.3", "1.3", 3, source.gauge.copy(inches = true)))
        for (kind in Construction.entries.filter { it.hasSleeves }) {
            val fit = Tailoring(higher = HigherShoulder.Left, separateSleeves = true)
            for ((field, value) in listOf(LeftLength to 5, LeftWrist to 74, ShoulderLift to 400)) {
                assertEquals(field, assertThrows(PatternSizeError::class.java) {
                    source.pattern(kind, fitted(kind, fit) + (field to value), tailoring = fit)
                }.field)
            }
        }
    }

    @Test fun waistShapingBalancesBothDirectionsAndPreservesTheJoin() {
        for (kind in Construction.entries.filter { it.circularBody }) {
            val fit = Tailoring(higher = HigherShoulder.Right, separateSleeves = true, waist = true)
            val s = fitted(kind, fit)
            for (hem in listOf(160, 176, 208, 228)) for (waist in listOf(168, 176, 200, 212)) {
                val parts = source.pattern(kind, s + mapOf(Hem to hem, Waist to waist), tailoring = fit)
                val down = kind == Construction.TopDown
                val body = parts.single { it.part == Part.Body || it.part == Part.DownBody }
                val chart = body.design
                assertTrue(chart.unbalanced().isEmpty())
                assertEquals(114, chart.motif.height)
                assertEquals(if (down) 200 else hem, body.first())
                assertEquals(waist, chart.commands(if (down) 66 else 48).output)
                assertEquals(if (down) hem else 200, body.last())
                for (i in 1..chart.motif.height) {
                    val op = chart.commands(i)
                    assertTrue(kotlin.math.abs(op.input - op.output) in listOf(0, 4))
                }
            }
        }
    }

    @Test fun differentUpperArmsKeepSeparateCapsAndACommonShoulderSpan() {
        for (side in HigherShoulder.entries) {
            val fit = Tailoring(Neckline.Round, ArmCut.Front, ArmCut.Back, side,
                separateSleeves = true, differentArms = true)
            val kind = Construction.SetIn
            val sizes = fitted(kind, fit)
            for (upper in listOf(60, 64, 68, 72)) {
                val parts = source.pattern(kind, sizes + (LeftArm to upper), tailoring = fit)
                val sleeves = parts.filter { it.part == Part.Sleeve }
                val caps = parts.filter { it.part == Part.Cap }
                assertEquals(listOf(64, upper), sleeves.map { it.last() })
                assertEquals(listOf(56, upper - 8), caps.map { it.first() })
                if (upper == 72 && side != HigherShoulder.Left) assertTrue(caps.last().last() in 32..36)
                for (cap in caps) {
                    val join = checkNotNull(cap.capJoin)
                    for (edge in listOf(join.front, join.back)) assertEquals(edge.armholeMm, edge.capMm, 1.0 / .3 + 1e-6)
                }
                assertTrue(parts.all { it.design.unbalanced().isEmpty() })
            }
        }
    }

    @Test fun savedMeasurementsRestoreRawValuesForGradingAtAnotherGauge() {
        val fit = Tailoring(higher = HigherShoulder.Left, separateSleeves = true, waist = true)
        val kind = Construction.TopDown
        val raw = fit.dimensions(kind).associateWith { it.exampleCm.toString() } + (Chest to "90,5")
        val profile = PatternMeasurements(kind, fit, HeelStyle.Square, ThumbStyle.Side, 3,
            raw, mapOf(Chest to "98,5"), "9,5")
        val json = kotlinx.serialization.json.Json
        val saved = json.decodeFromString<PatternMeasurements>(json.encodeToString(profile))
        assertEquals(profile, saved)
        assertEquals(listOf(200, 208, 216), saved.counts(source.gauge).map { it[Chest] })
        assertEquals(listOf(250, 260, 270).map { ((it + 2) / 4) * 4 },
            saved.counts(ChartGauge(.25, .35)).map { it[Chest] })
        assertEquals(listOf(176, 184, 192), saved.copy(ease = "-2,5").counts(source.gauge).map { it[Chest] })
        assertEquals(listOf(204), Chest.grades("38", "", 1, source.gauge.copy(inches = true), "2"))
        assertNull(Chest.grades("0", "", 1, source.gauge, "10").single())
        assertNull(Chest.grades("100", "", 1, source.gauge, "abc").single())
        assertThrows(IllegalArgumentException::class.java) { saved.copy(first = raw - Waist) }
        assertThrows(IllegalArgumentException::class.java) { saved.copy(sizes = 6) }
    }

    @Test fun fitMessagesPointToAnAchievableBoundary() {
        val fit = Tailoring(waist = true, separateSleeves = true)
        val kind = Construction.TopDown
        val sizes = fitted(kind, fit)
        for ((key, value) in listOf(WaistHeight to 1, LeftLength to 5, LeftWrist to 80)) {
            val error = assertThrows(PatternSizeError::class.java) {
                source.pattern(kind, sizes + (key to value), tailoring = fit)
            }
            assertEquals(key, error.field)
            val n = if (value < checkNotNull(error.minimum)) error.minimum else checkNotNull(error.maximum)
            assertTrue(source.pattern(kind, sizes + (key to n), tailoring = fit).all { it.design.unbalanced().isEmpty() })
        }
    }

    @Test fun badMeasurementsIdentifyTheFieldAndNeverClipCounts() {
        assertEquals(100, Chest.count("50,1", source.gauge))
        assertEquals(100, Chest.count("19.7", source.gauge.copy(inches = true)))
        assertNull(Chest.count("1e2", source.gauge))
        assertNull(Chest.count("300", source.gauge))
        assertNull(Chest.count("10", ChartGauge()))
        for ((kind, field, n) in listOf(
            Triple(Construction.Raglan, YokeDepth, 3), Triple(Construction.Socks, AfterHeel, 3),
            Triple(Construction.Socks, Foot, 260), Triple(Construction.Mittens, Wedge, 2), Triple(Construction.Mittens, Thumb, 2),
            Triple(Construction.RoundYoke, Underarm, 64), Triple(Construction.Raglan, Chest, 101),
        )) {
            assertEquals(field, assertThrows(PatternSizeError::class.java) {
                source.pattern(kind, sample(kind) + (field to n))
            }.field)
        }
    }
}
