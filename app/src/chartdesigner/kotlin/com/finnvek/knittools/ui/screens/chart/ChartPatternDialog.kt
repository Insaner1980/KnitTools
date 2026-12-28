package com.finnvek.knittools.ui.screens.chart

import android.net.Uri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.repository.PatternProject
import com.finnvek.knittools.repository.nextPatternRow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.NamedChart
import com.finnvek.knittools.data.local.PatternTemplate
import com.finnvek.knittools.data.storage.PatternBook
import kotlinx.coroutines.CancellationException
import com.finnvek.knittools.domain.calculator.*
import com.finnvek.knittools.ui.theme.ComponentDimens
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Construction.title get() = when (this) {
    Construction.SetIn -> R.string.chart_set_in
    Construction.RoundYoke -> R.string.chart_pullover
    Construction.Raglan -> R.string.chart_raglan
    Construction.Socks -> R.string.chart_pair_socks
    Construction.Mittens -> R.string.chart_pair_mittens
    Construction.TopDown -> R.string.chart_top_down
    Construction.DropShoulder -> R.string.chart_drop
    Construction.Vest -> R.string.chart_vest
    Construction.Cardigan -> R.string.chart_cardigan
    Construction.Mitts -> R.string.chart_mitts
    Construction.Beanie -> R.string.chart_hat
    Construction.Cowl -> R.string.chart_cowl
}

private val HeelStyle.title get() = when (this) {
    HeelStyle.Square -> R.string.chart_square_heel
    HeelStyle.Reinforced -> R.string.chart_strong_heel
    HeelStyle.ShortRows -> R.string.chart_short_heel
    HeelStyle.WasteYarn -> R.string.chart_later_heel
}

private val ThumbStyle.title get() = when (this) {
    ThumbStyle.Side -> R.string.chart_side_thumb
    ThumbStyle.Inset -> R.string.chart_palm_thumb
    ThumbStyle.Slant -> R.string.chart_slant_thumb
    ThumbStyle.WasteYarn -> R.string.chart_later_thumb
}

private val Neckline.title get() = when (this) {
    Neckline.Straight -> R.string.chart_neck_straight
    Neckline.Round -> R.string.chart_neck_round
    Neckline.Scoop -> R.string.chart_neck_scoop
    Neckline.V -> R.string.chart_neck_v
    Neckline.Square -> R.string.chart_neck_square
}

@Composable
private fun ArmCut.label(left: Boolean): String {
    val cut = when (this) {
        ArmCut.Even -> R.string.chart_cut_even
        ArmCut.Front -> R.string.chart_cut_front
        ArmCut.Back -> R.string.chart_cut_back
    }
    return stringResource(if (left) R.string.chart_cut_left else R.string.chart_cut_right, stringResource(cut))
}

private val HigherShoulder.title get() = when (this) {
    HigherShoulder.Level -> R.string.chart_level
    HigherShoulder.Right -> R.string.chart_high_right
    HigherShoulder.Left -> R.string.chart_high_left
}

private val Dimension.title get() = when (this) {
    Dimension.Hem -> R.string.chart_hem
    Dimension.Waist -> R.string.chart_waist
    Dimension.WaistHeight -> R.string.chart_waist_height
    Dimension.LeftArm -> R.string.chart_left_arm
    Dimension.ShoulderLift -> R.string.chart_lift
    Dimension.LeftLength -> R.string.chart_left_length
    Dimension.LeftWrist -> R.string.chart_left_wrist
    Dimension.NeckWidth -> R.string.chart_neck_width
    Dimension.FrontDrop -> R.string.chart_front_drop
    Dimension.BackDrop -> R.string.chart_back_drop
    Dimension.RightShift -> R.string.chart_offset_right
    Dimension.LeftShift -> R.string.chart_offset_left
    Dimension.FlatLength -> R.string.chart_body_length
    Dimension.ShoulderSpan -> R.string.chart_shoulders
    Dimension.Rise -> R.string.chart_rise
    Dimension.Chest -> R.string.chart_chest
    Dimension.BodyLength -> R.string.chart_body_length
    Dimension.Wrist -> R.string.chart_wrist
    Dimension.UpperArm -> R.string.chart_upper_arm
    Dimension.SleeveLength -> R.string.chart_sleeve_length
    Dimension.Underarm -> R.string.chart_underarm
    Dimension.Neck -> R.string.chart_neck
    Dimension.YokeDepth -> R.string.chart_yoke_depth
    Dimension.Foot -> R.string.chart_foot_round
    Dimension.Leg -> R.string.chart_leg
    Dimension.AfterHeel -> R.string.chart_after_heel
    Dimension.Palm -> R.string.chart_palm
    Dimension.Cuff -> R.string.chart_cuff
    Dimension.Wedge -> R.string.chart_wedge_height
    Dimension.Fingers -> R.string.chart_fingers
    Dimension.Thumb -> R.string.chart_thumb_round
    Dimension.ThumbLength -> R.string.chart_thumb_length
    Dimension.Armhole -> R.string.chart_armhole
    Dimension.Circumference -> R.string.chart_circumference
    Dimension.Height -> R.string.measured_height
}

private val Part.title get() = when (this) {
    Part.Body, Part.DownBody -> R.string.chart_body
    Part.Sleeve, Part.DownSleeve, Part.SewSleeve -> R.string.chart_sleeve
    Part.DownYoke -> R.string.chart_top_down
    Part.FrontShoulder -> R.string.chart_front_shoulder
    Part.BackShoulder -> R.string.chart_back_shoulder
    Part.LowerBack -> R.string.chart_lower_back
    Part.UpperBack -> R.string.chart_upper_back
    Part.LowerFront -> R.string.chart_lower_front
    Part.UpperFront -> R.string.chart_upper_front
    Part.Cap -> R.string.chart_sleeve_cap
    Part.Back -> R.string.chart_back_panel
    Part.Front, Part.OpenFront -> R.string.chart_front_panel
    Part.Hat -> R.string.chart_hat
    Part.Cowl -> R.string.chart_cowl
    Part.Pocket -> R.string.chart_later_heel
    Part.Yoke -> R.string.chart_yoke
    Part.Raglan -> R.string.chart_raglan
    Part.Leg -> R.string.chart_leg
    Part.Flap -> R.string.chart_heel
    Part.Foot -> R.string.chart_foot
    Part.Wedge -> R.string.chart_wedge
    Part.Hand -> R.string.chart_hand
    Part.Thumb -> R.string.chart_thumb
}

private val Part.instructions get() = when (this) {
    Part.DownYoke -> R.string.chart_do_down_yoke
    Part.DownBody -> R.string.chart_do_down_body
    Part.DownSleeve -> R.string.chart_do_down_sleeve
    Part.FrontShoulder, Part.BackShoulder -> R.string.chart_do_shoulder
    Part.LowerBack, Part.LowerFront -> R.string.chart_do_lower
    Part.UpperBack, Part.UpperFront -> R.string.chart_do_upper
    Part.Cap -> R.string.chart_do_cap
    Part.Back -> R.string.chart_do_back
    Part.Front -> R.string.chart_do_front
    Part.OpenFront -> R.string.chart_do_open
    Part.SewSleeve -> R.string.chart_do_sew
    Part.Hat -> R.string.chart_do_hat
    Part.Cowl -> R.string.chart_do_cowl
    Part.Pocket -> R.string.chart_do_pocket
    Part.Body -> R.string.chart_do_body
    Part.Sleeve -> R.string.chart_do_sleeve
    Part.Yoke, Part.Raglan -> R.string.chart_do_yoke
    Part.Leg -> R.string.chart_do_leg
    Part.Flap -> R.string.chart_do_heel
    Part.Foot -> R.string.chart_do_foot
    Part.Wedge -> R.string.chart_do_wedge
    Part.Hand -> R.string.chart_do_hand
    Part.Thumb -> R.string.chart_do_thumb
}

@Composable
private fun PatternPanel.steps(
    kind: Construction, heel: HeelStyle, thumb: ThumbStyle, higher: HigherShoulder,
    lift: Int, measure: (Double) -> String,
): String {
    if (capJoin != null) {
        val front = capJoin.front
        val back = capJoin.back
        val edge = stringResource(if (mirrored) R.string.chart_side_left else R.string.chart_side_right)
        return stringResource(R.string.chart_join_cap, numbers[0], numbers[1], edge,
            capJoin.topFront, capJoin.heldFront, numbers[2] - capJoin.heldFront) + "\n" +
            stringResource(R.string.chart_compare_edges, measure(front.armholeMm), measure(front.capMm),
                measure(back.armholeMm), measure(back.capMm))
    }
    if (split != null && part != Part.FrontShoulder && part != Part.BackShoulder) {
        val first = if (part == Part.UpperFront || part == Part.UpperBack)
            stringResource(R.string.chart_work_middle, numbers[0])
        else if (lift > 0) stringResource(R.string.chart_raise_seam, numbers[0],
            numbers[1] + if (higher == HigherShoulder.Right) lift else 0,
            numbers[1] + if (higher == HigherShoulder.Left) lift else 0)
        else stringResource(R.string.chart_start_panel, numbers[0], numbers[1])
        val hold = if (part == Part.OpenFront) split.centre / 2 else split.centre
        val centre = when {
            hold == 0 -> ""
            part == Part.OpenFront -> stringResource(R.string.chart_hold_edge, hold)
            else -> stringResource(R.string.chart_hold_mid, hold)
        }
        val divide = if (part == Part.OpenFront) "" else stringResource(R.string.chart_divide_neck, split.right, split.left)
        return listOf(first, centre, divide).filter { it.isNotEmpty() }.joinToString(" ")
    }
    val gap = thumb == ThumbStyle.WasteYarn
    val resource = when {
        (part == Part.LowerBack || part == Part.LowerFront) && numbers[1] != numbers[2] -> R.string.chart_hold_sides
        gap && part == Part.Hand -> R.string.chart_gap_hold
        gap && part == Part.Thumb -> R.string.chart_gap_open
        gap && part == Part.Wedge -> R.string.chart_do_cuff
        part == Part.Foot && (heel == HeelStyle.ShortRows || heel == HeelStyle.WasteYarn) -> R.string.chart_plain_foot
        else -> part.instructions
    }
    val text = stringResource(resource, *numbers.toTypedArray())
    val extra = when {
        part == Part.FrontShoulder && mirrored -> stringResource(R.string.chart_sew_shoulders)
        neckTurns != null || shoulderTurns != null -> {
            val steps = listOfNotNull(neckTurns, shoulderTurns).sortedBy { it.round }.map { plan ->
                val distances = plan.distances.joinToString(if (plan.distances.size > 12) "·" else " · ")
                val id = if (plan === shoulderTurns) R.string.chart_lift_turns else R.string.chart_neck_turns
                stringResource(id, plan.round, plan.centre, distances, plan.distances.size * 2)
            }
            (steps + stringResource(R.string.chart_work_turns)).joinToString("\n")
        }
        seams != null -> stringResource(R.string.chart_seam_lengths, measure(seams.armholeMm), measure(seams.capMm))
        part == Part.Leg && heel == HeelStyle.ShortRows -> stringResource(R.string.chart_turn_short, *numbers.toTypedArray())
        part == Part.Leg && heel == HeelStyle.WasteYarn -> stringResource(R.string.chart_mark_heel, *numbers.toTypedArray())
        part == Part.Flap && heel == HeelStyle.Reinforced -> stringResource(R.string.chart_slip_yarn)
        part == Part.Hand || part == Part.Thumb -> stringResource(when {
            kind == Construction.Mitts -> R.string.chart_bind_loose
            part == Part.Hand -> R.string.chart_finish_hand
            else -> R.string.chart_finish_thumb
        })
        else -> ""
    }
    return if (extra.isEmpty()) text else "$text\n$extra"
}

@Composable
private fun <T> PatternChoice(value: T, options: List<T>, title: @Composable (T) -> String, choose: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth()) {
            Text(title(value) + "   ▾")
        }
        DropdownMenu(expanded, { expanded = false }) {
            for (choice in options) DropdownMenuItem({ Text(title(choice)) },
                { expanded = false; choose(choice) })
        }
    }
}

@Composable
private fun PanelOutlines(parts: List<PatternPanel>, sleeves: Boolean = false) {
    val pair = remember(parts, sleeves) {
        if (sleeves) parts.sleeveOutlines() else listOf(parts.outline(true), parts.outline(false))
    }
    val width = pair.flatten().maxOf { it.x + it.design.motif.width }
    val height = pair.flatten().maxOf { it.y + it.design.motif.height }
    val invert = sleeves && parts.any { it.part == Part.DownSleeve }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing)) {
        for ((i, blocks) in pair.withIndex()) {
            val ratio = blocks.first().design.gauge.ratio?.toFloat() ?: 1f
            val ink = MaterialTheme.colorScheme.onSurface
            Column(Modifier.weight(1f)) {
                val title = if (sleeves) stringResource(R.string.chart_sleeve) + " · " +
                    stringResource(if (i == 0) R.string.chart_side_right else R.string.chart_side_left)
                else stringResource(if (i == 0) R.string.chart_front_panel else R.string.chart_back_panel)
                Text(title, style = MaterialTheme.typography.labelMedium)
                Canvas(Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 4)) {
                    val dx = minOf(size.width / width, size.height / (height * ratio))
                    val dy = dx * ratio
                    val origin = (size.width - dx * width) / 2
                    for ((d, x, y) in blocks) {
                        val w = d.motif.width
                        for (row in 0 until d.motif.height) {
                            val offset = if (invert) d.motif.height - 1 - row else row
                            val top = size.height - (y + offset + 1) * dy
                            var col = 0
                            while (col < w) {
                                val pos = row * w + col
                                if (d.stitches[pos] == '-') { col++; continue }
                                val colour = d.cells[pos]
                                val first = col++
                                while (col < w && d.cells[row * w + col] == colour && d.stitches[row * w + col] != '-') col++
                                val at = Offset(origin + (x + first) * dx, top)
                                val extent = Size((col - first) * dx, dy)
                                drawRect(Color(d.palette[d.ids.indexOf(colour)]), at, extent)
                                drawRect(ink.copy(alpha = .16f), at, extent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PatternDialog(library: ChartLibraryModel, base: Design?, back: () -> Unit, close: () -> Unit) {
    var selected by rememberSaveable { mutableLongStateOf(0L) }
    var choosing by rememberSaveable { mutableStateOf(base == null) }
    var removing by rememberSaveable { mutableLongStateOf(0L) }
    val forms = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val cancelSelection = { if (base == null) back() else choosing = false }
    if (choosing) {
        val remove = library.profiles.find { it.id == removing }
        if (remove != null) {
            Form(stringResource(R.string.chart_remove_line), { removing = 0 }, {
                library.deleteProfile(remove)
                removing = 0
            }, R.string.chart_remove_line) {
                Text(stringResource(R.string.chart_drop_profile, remove.name))
            }
        } else Form(stringResource(R.string.chart_profiles), cancelSelection, cancelSelection, R.string.back) {
            Text(stringResource(if (base == null) R.string.chart_profile_help else R.string.chart_reuse_help))
            for (item in library.profiles) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton({
                        forms.removeState(selected)
                        selected = item.id
                        choosing = false
                    }, Modifier.weight(1f), enabled = !library.busy) { Text("${item.name} · #${item.id}") }
                    if (base == null) Action(R.string.chart_remove_line) { removing = item.id }
                }
            }
            if (library.error) Text(stringResource(R.string.chart_error))
        }
        return
    }
    val profile = library.profiles.find { it.id == selected }
    val template by produceState<Result<PatternTemplate>?>(null, selected) {
        if (selected != 0L) value = try {
            Result.success(library.template(selected))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val loaded = template?.getOrNull()
    if (selected != 0L && loaded == null) {
        Form(stringResource(R.string.chart_profiles), back, back, R.string.back) {
            if (template == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text(stringResource(R.string.chart_error))
        }
        return
    }
    forms.SaveableStateProvider(selected) {
        val source = if (loaded == null) checkNotNull(base) else base?.copy(gauge = loaded.source.gauge) ?: loaded.source
        PatternForm(library, source, loaded?.measurements, profile?.name.orEmpty(),
            if (base != null && library.profiles.isNotEmpty()) ({ choosing = true }) else null, back, close)
    }
}

@Composable
private fun PatternForm(
    library: ChartLibraryModel, base: Design, seed: PatternMeasurements?, original: String,
    pick: (() -> Unit)?, back: () -> Unit, close: () -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(seed?.kind ?: Construction.RoundYoke) }
    val saved = seed?.takeIf { it.kind == kind }
    var name by rememberSaveable { mutableStateOf(original) }
    var saveProfile by rememberSaveable { mutableStateOf(false) }
    var heel by rememberSaveable(kind) { mutableStateOf(saved?.heel ?: HeelStyle.Square) }
    var thumb by rememberSaveable(kind) { mutableStateOf(saved?.thumb ?: ThumbStyle.Side) }
    var neck by rememberSaveable(kind) { mutableStateOf(saved?.fit?.neck ?: Neckline.Straight) }
    var right by rememberSaveable(kind) { mutableStateOf(saved?.fit?.right ?: ArmCut.Even) }
    var left by rememberSaveable(kind) { mutableStateOf(saved?.fit?.left ?: ArmCut.Even) }
    var higher by rememberSaveable(kind) { mutableStateOf(saved?.fit?.higher ?: HigherShoulder.Level) }
    var separate by rememberSaveable(kind) { mutableStateOf(saved?.fit?.separateSleeves ?: false) }
    var waist by rememberSaveable(kind) { mutableStateOf(saved?.fit?.waist == true) }
    var arms by rememberSaveable(kind) { mutableStateOf(saved?.fit?.differentArms == true) }
    var useEase by rememberSaveable(kind) { mutableStateOf(!saved?.ease.isNullOrBlank()) }
    var ease by rememberSaveable(kind) { mutableStateOf(saved?.ease.orEmpty()) }
    val added = if (useEase) ease else ""
    val fit = Tailoring(neck, right, left, higher, separate, waist, arms && separate)
    val socks = kind == Construction.Socks
    val hands = kind == Construction.Mittens || kind == Construction.Mitts
    var x by rememberSaveable { mutableStateOf(base.gauge.stitchesPerMm) }
    var y by rememberSaveable { mutableStateOf(base.gauge.rowsPerMm) }
    var inches by rememberSaveable { mutableStateOf(base.gauge.inches) }
    var editing by rememberSaveable { mutableStateOf(base.gauge.ratio == null) }
    var review by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf<Uri?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        destination = it
    }
    val gauge = ChartGauge(x, y, inches)
    var values by rememberSaveable(kind) { mutableStateOf(Dimension.entries.map { saved?.first?.get(it).orEmpty() }) }
    var endValues by rememberSaveable(kind) { mutableStateOf(Dimension.entries.map { saved?.last?.get(it).orEmpty() }) }
    var numberOfSizes by rememberSaveable(kind) { mutableIntStateOf(saved?.sizes ?: 1) }
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { NumberFormat.getNumberInstance(locale).apply {
        isGroupingUsed = false
        maximumFractionDigits = 3
    } }
    if (editing) {
        GaugeForm(gauge, { if (gauge.ratio == null) back() else editing = false }, { next ->
            if (next.inches != inches) {
                fun convert(entries: List<String>) = entries.map { entry ->
                    val v = entry.replace(',', '.').toDoubleOrNull()
                    if (v == null) "" else format.format(if (next.inches) v / 2.54 else v * 2.54)
                }
                ease = convert(listOf(ease)).single()
                values = convert(values)
                endValues = convert(endValues)
            }
            x = next.stitchesPerMm
            y = next.rowsPerMm
            inches = next.inches
            editing = false
        }) { if (it.ratio == null) Text(stringResource(R.string.chart_need_both)) }
        return
    }
    fun fieldLabel(field: Dimension) = when {
        fit.differentArms && field == Dimension.UpperArm -> R.string.chart_right_arm
        separate && field == Dimension.SleeveLength -> R.string.chart_right_length
        separate && field == Dimension.Wrist -> R.string.chart_right_wrist
        kind == Construction.Mitts && field == Dimension.Fingers -> R.string.chart_mitt_edge
        field == Dimension.AfterHeel && (heel == HeelStyle.ShortRows || heel == HeelStyle.WasteYarn) ->
            R.string.chart_heel_to_toe
        else -> field.title
    }
    val fields = fit.dimensions(kind)
    val counts = fields.map { field ->
        field.grades(values[field.ordinal], endValues[field.ordinal], numberOfSizes, gauge, added)
    }
    val valid = (!useEase || added.isNotBlank()) && counts.all { series -> series.all { it != null } }
    val allSizes = if (!valid) emptyList() else List(numberOfSizes) { index ->
        fields.mapIndexed { i, field -> field to checkNotNull(counts[i][index]) }.toMap()
    }
    val duplicate = valid && allSizes.distinct().size != numberOfSizes
    val unit = stringResource(if (inches) R.string.chart_inch else R.string.chart_cm)
    val span = if (inches) 101.6 else 100.0
    val density = format.format((x ?: 0.0) * span) + " × " + format.format((y ?: 0.0) * span) +
        " / " + (if (inches) "4" else "10") + " " + unit
    fun measure(mm: Double) = format.format(mm / if (inches) 25.4 else 10.0) + " " + unit
    if (review && gauge.ratio != null && valid && !duplicate) {
        var index by rememberSaveable { mutableIntStateOf(0) }
        val preview by produceState<Result<List<List<PatternPanel>>>?>(null, kind, base, allSizes, gauge, heel, thumb, fit) {
            value = withContext(Dispatchers.Default) {
                val source = base.unitDesign().copy(gauge = gauge)
                try {
                    Result.success(allSizes.mapIndexed { i, sizes ->
                        try { source.pattern(kind, sizes, heel, thumb, fit) }
                        catch (e: PatternSizeError) { throw PatternSizeError(e.field, i + 1, e.minimum, e.maximum) }
                    })
                } catch (e: PatternSizeError) { Result.failure(e) }
            }
        }
        val error = preview?.exceptionOrNull() as? PatternSizeError
        val parts = preview?.getOrNull()
        val collection = name.trim()
        val group = stringResource(kind.title) + when {
            kind.shapedNeck -> " · " + stringResource(neck.title)
            socks -> " · " + stringResource(heel.title)
            hands -> " · " + stringResource(thumb.title)
            else -> ""
        }
        val headings = allSizes.mapIndexed { i, size ->
            stringResource(R.string.chart_grade, i + 1) + " · " +
                measure(checkNotNull(gauge.widthMm(size.getValue(fields.first()))))
        }
        val adjustments = allSizes.map { sizes ->
            val summary = mutableListOf<String>()
            if (higher != HigherShoulder.Level) {
                val rows = sizes.getValue(Dimension.ShoulderLift)
                summary += stringResource(higher.title) + " · " + measure(checkNotNull(gauge.heightMm(rows))) +
                    " · " + stringResource(R.string.chart_row_count) + " +$rows"
            }
            if (separate) {
                for (other in listOf(false, true)) {
                    val n = sizes.getValue(if (other) Dimension.LeftLength else Dimension.SleeveLength)
                    val w = sizes.getValue(if (other) Dimension.LeftWrist else Dimension.Wrist)
                    val side = stringResource(if (other) R.string.chart_side_left else R.string.chart_side_right)
                    summary += stringResource(R.string.chart_arm_summary, side, measure(checkNotNull(gauge.heightMm(n))),
                        n, measure(checkNotNull(gauge.widthMm(w))), w)
                }
            }
            summary.joinToString("\n")
        }
        val sets = parts.orEmpty().mapIndexed { grade, panels ->
            val cuts = if (kind == Construction.SetIn && (right != ArmCut.Even || left != ArmCut.Even))
                " · " + right.label(false) + " · " + left.label(true) else ""
            val heading = (if (numberOfSizes == 1) group else "$group · ${headings[grade]}") + cuts
            panels.mapIndexed { i, panel ->
                val side = when (panel.part) {
                    Part.FrontShoulder, Part.BackShoulder, Part.Sleeve, Part.DownSleeve,
                    Part.SewSleeve, Part.Cap, Part.OpenFront, Part.Wedge, Part.Hand -> " · " +
                        stringResource(if (panel.mirrored) R.string.chart_side_left else R.string.chart_side_right)
                    else -> ""
                }
                val title = when {
                    panel.part == Part.Wedge && thumb == ThumbStyle.WasteYarn -> R.string.chart_later_thumb
                    panel.part == Part.Foot && (heel == HeelStyle.ShortRows || heel == HeelStyle.WasteYarn) -> R.string.chart_sole
                    else -> panel.part.title
                }
                val label = stringResource(title) + side
                val current = allSizes[grade]
                val steps = panel.steps(kind, heel, thumb, higher, current[Dimension.ShoulderLift] ?: 0, ::measure)
                val instructions = if (waist && (panel.part == Part.Body || panel.part == Part.DownBody)) {
                    val level = current.getValue(Dimension.WaistHeight)
                    val row = if (panel.part == Part.DownBody) current.getValue(Dimension.BodyLength) - level else level
                    steps + "\n" + stringResource(R.string.chart_body_shape, current.getValue(Dimension.Hem),
                        current.getValue(Dimension.Waist), row, current.getValue(Dimension.Chest))
                } else steps
                val note = if (adjustments[grade].isBlank()) instructions else adjustments[grade] + "\n" + instructions
                val prefix = if (numberOfSizes == 1) "" else "${grade + 1}/$numberOfSizes · "
                val suffix = " · $prefix${i + 1} · $label"
                val key = collection.take(80 - suffix.length).dropLastWhile(Char::isHighSurrogate) + suffix
                NamedChart(key, panel.design) to "$heading · $density\n$note"
            }
        }
        val entries = sets.flatten()
        val finished = fields.map { field ->
            val n = allSizes[index].getValue(field)
            val mm = if (field.vertical) gauge.heightMm(n) else gauge.widthMm(n)
            val unitLabel = stringResource(if (field.vertical) R.string.chart_row_count else R.string.chart_stitches)
            stringResource(fieldLabel(field)) + "   " + measure(checkNotNull(mm)) + "   ·   $unitLabel $n"
        }
        val book = PatternBook("$collection · $group", (listOf(headings[index], density) + finished).joinToString("\n"),
            sets.getOrNull(index).orEmpty())
        var pdfUri by rememberSaveable { mutableStateOf<Uri?>(null) }
        val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { pdfUri = it }
        LaunchedEffect(pdfUri, parts, library.busy) {
            val uri = pdfUri
            if (uri != null && book.supported && !library.busy) {
                pdfUri = null
                library.exportBook(uri, book)
            }
        }
        LaunchedEffect(destination, parts, library.busy) {
            val uri = destination
            if (uri != null && entries.isNotEmpty() && !library.busy) {
                destination = null
                library.exportPattern(uri, entries)
            }
        }
        var attach by rememberSaveable { mutableStateOf(false) }
        var selectedProject by rememberSaveable { mutableStateOf<Long?>(null) }
        val projects by library.projects.collectAsStateWithLifecycle(emptyList())
        val active = projects.filterNot { it.isCompleted }
        val target = active.find { it.id == selectedProject && attach }
        var confirmed by rememberSaveable(target?.id, target?.mainCounterLabelType, target?.mainCounterCustomLabel) {
            mutableStateOf(false)
        }
        val manual = target != null && !target.standardUnit && !confirmed
        val next by produceState<Long?>(null, target, manual, library.busy) {
            value = null
            if (target != null) value = try {
                if (manual) 1L else library.existing(target.id).nextPatternRow(target)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { -1L }
        }
        val start = next ?: 0L
        val last = start - 1 + sets.getOrNull(index).orEmpty().sumOf { it.first.design.motif.height }
        val canAttach = !attach || (target != null && start > 0 && last <= Int.MAX_VALUE)
        val dismiss = { if (!library.busy) review = false }
        Form(group, dismiss, if (library.busy || parts == null || !canAttach) null else ({
            val profile = if (!saveProfile) null else PatternTemplate(base.copy(gauge = gauge),
                PatternMeasurements(kind, fit, heel, thumb, numberOfSizes, fields.associateWith { values[it.ordinal] },
                    if (numberOfSizes == 1) emptyMap() else fields.associateWith { endValues[it.ordinal] }, added))
            val project = target?.let {
                val offset = sets.take(index).sumOf { size -> size.size }
                PatternProject(it, start, offset until offset + sets[index].size, manual)
            }
            library.savePattern(collection, entries, profile, project, close)
        }), R.string.save) {
            if (error != null) {
                if (numberOfSizes > 1) Text(headings[error.size - 1])
                Text(stringResource(R.string.chart_adjust_size, stringResource(fieldLabel(error.field))),
                    color = MaterialTheme.colorScheme.error)
                val low = error.minimum
                val high = error.maximum
                if (low != null && high != null && low <= high) {
                    fun size(n: Int) = measure(checkNotNull(if (error.field.vertical) gauge.heightMm(n) else gauge.widthMm(n)))
                    Text(stringResource(R.string.chart_fit_range, size(low), size(high), low, high,
                        stringResource(if (error.field.vertical) R.string.chart_row_count else R.string.chart_stitches)))
                }
                Action(R.string.back) { review = false }
            } else if (parts == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                Text("$collection · $density")
                Text(stringResource(R.string.chart_set_help))
                Option(R.string.chart_save_profile, saveProfile) { saveProfile = !saveProfile }
                if (saveProfile) Text(stringResource(R.string.chart_profile_help))
                TextButton({ export.launch("$collection.txt") }, enabled = !library.busy) {
                    Text(stringResource(R.string.chart_pattern_text))
                }
                if (numberOfSizes > 1) {
                    PatternChoice(index, sets.indices.toList(), { headings[it] }) { index = it }
                    Text(stringResource(R.string.chart_save_grades, numberOfSizes, entries.size))
                }
                var showMeasurements by rememberSaveable { mutableStateOf(false) }
                Option(R.string.chart_finished_sizes, showMeasurements) { showMeasurements = !showMeasurements }
                if (showMeasurements) SelectionContainer { Text(finished.joinToString("\n")) }
                if (book.supported) {
                    TextButton({ pdf.launch("$collection-${index + 1}.pdf") }, enabled = !library.busy) {
                        Text(stringResource(R.string.chart_book, book.count))
                    }
                } else Text(stringResource(R.string.chart_book_limit))
                Option(R.string.chart_attach_set, attach) { attach = !attach }
                if (attach) {
                    if (active.isEmpty()) Text(stringResource(R.string.chart_no_project))
                    else {
                        PatternChoice(target, active, { it?.name ?: stringResource(R.string.chart_choose_project) }) {
                            selectedProject = it?.id
                        }
                        if (target != null) {
                            Text(stringResource(R.string.chart_set_sequence, sets[index].size))
                            if (!target.standardUnit) Option(R.string.chart_confirm_unit, confirmed) { confirmed = !confirmed }
                            when {
                                start < 0 -> Text(stringResource(R.string.chart_error))
                                start == 0L -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                manual -> Text(stringResource(R.string.chart_manual_only))
                                !canAttach -> Text(stringResource(R.string.chart_range_error))
                                else -> Text(stringResource(R.string.chart_range, start, last))
                            }
                        }
                    }
                }
                if (adjustments[index].isNotEmpty()) Text(adjustments[index])
                if (kind.hasShoulders) ChartFitting(kind, parts[index], allSizes[index], higher, added, ::measure)
                if (kind.shapedNeck) PanelOutlines(parts[index])
                if (separate || (kind == Construction.SetIn && higher != HigherShoulder.Level)) {
                    PanelOutlines(parts[index], sleeves = true)
                }
                for ((item, note) in sets[index]) {
                    val d = item.design
                    HorizontalDivider()
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(if (d.flat) R.string.chart_rows else R.string.chart_dimensions,
                        d.motif.width, d.motif.height))
                    MiniChart(d, Modifier.fillMaxWidth().height(ComponentDimens.SegmentedItemMinHeight * 3),
                        rowRatio = gauge.ratio?.toFloat() ?: .75f)
                    SelectionContainer { Text(note.substringAfter('\n').removePrefix(adjustments[index] + "\n")) }
                }
                if (library.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (library.error) Text(stringResource(R.string.chart_error), color = MaterialTheme.colorScheme.error)
            }
        }
        return
    }
    val ready = name.isNotBlank() && gauge.ratio != null && valid && !duplicate
    Form(stringResource(R.string.chart_make_whole), back, if (ready) ({ review = true }) else null,
        R.string.chart_show_knit) {
        if (pick != null) Action(R.string.chart_profiles, pick)
        PatternChoice(kind, Construction.entries, { stringResource(it.title) }) { kind = it }
        if (kind.shapedNeck) PatternChoice(neck, Neckline.entries, { stringResource(it.title) }) { neck = it }
        if (kind == Construction.SetIn) {
            PatternChoice(right, ArmCut.entries, { it.label(false) }) { right = it }
            PatternChoice(left, ArmCut.entries, { it.label(true) }) { left = it }
            if (right != ArmCut.Even || left != ArmCut.Even) Text(stringResource(R.string.chart_shift_help))
        }
        if (kind.hasShoulders) {
            PatternChoice(higher, HigherShoulder.entries, { stringResource(it.title) }) { higher = it }
            if (higher != HigherShoulder.Level) Text(stringResource(R.string.chart_lift_help))
        }
        if (kind.hasSleeves) {
            PatternChoice(separate, listOf(false, true), {
                stringResource(if (it) R.string.chart_individual_sleeves else R.string.chart_same_sleeves)
            }) { separate = it }
        }
        if (separate && kind == Construction.SetIn) {
            Option(R.string.chart_different_arms, arms) { arms = !arms }
        }
        if (kind.circularBody) Option(R.string.chart_shape_waist, waist) { waist = !waist }
        if (socks) PatternChoice(heel, HeelStyle.entries, { stringResource(it.title) }) { heel = it }
        if (hands) PatternChoice(thumb, ThumbStyle.entries, { stringResource(it.title) }) { thumb = it }
        Field(R.string.chart_collection, name, KeyboardType.Text) {
            name = it.filterNot(Char::isISOControl).take(36).dropLastWhile(Char::isHighSurrogate)
        }
        TextButton({ editing = true }) { Text(stringResource(R.string.chart_gauge) + "   " + density) }
        if (gauge.ratio == null) Text(stringResource(R.string.chart_need_both), color = MaterialTheme.colorScheme.error)
        if (kind.hasShoulders) {
            Option(R.string.chart_add_ease, useEase) {
                useEase = !useEase
                if (useEase && ease.isBlank()) ease = format.format(if (inches) 10.0 / 2.54 else 10.0)
            }
        }
        if (useEase) {
            Text(stringResource(R.string.chart_ease_help, unit))
            Field(R.string.chart_ease, ease, KeyboardType.Text) { raw ->
                if (raw.length <= 12 && raw.all { it in "0123456789-,." }) ease = raw
            }
        } else Text(stringResource(R.string.chart_finished_help, unit))
        if (fields.any { values[it.ordinal].isBlank() }) Action(R.string.chart_size_example) {
            values = values.toMutableList().apply {
                for (field in fields) {
                    if (get(field.ordinal).isNotBlank()) continue
                    val cm = when {
                        field == Dimension.FrontDrop && neck == Neckline.V -> 18.0
                        field == Dimension.FrontDrop && neck == Neckline.Scoop -> 14.0
                        kind == Construction.Mitts && field == Dimension.Fingers -> 4.0
                        kind == Construction.Mitts && field == Dimension.ThumbLength -> 2.0
                        else -> field.exampleCm
                    }
                    set(field.ordinal, format.format(cm / if (inches) 2.54 else 1.0))
                }
            }
        }
        PatternChoice(numberOfSizes, (1..5).toList(), { stringResource(R.string.chart_grade_count, it) }) {
            numberOfSizes = it
        }
        if (numberOfSizes > 1) Text(stringResource(R.string.chart_grade_help))
        fields.forEachIndexed { index, field ->
            val i = field.ordinal
            val title = if (useEase && field == Dimension.Chest) R.string.chart_body_chest else fieldLabel(field)
            Field(title, values[i], KeyboardType.Decimal) { raw ->
                values = values.toMutableList().apply { set(i, raw) }
            }
            if (numberOfSizes > 1) Field(R.string.chart_grade_end, endValues[i], KeyboardType.Decimal) { raw ->
                endValues = endValues.toMutableList().apply { set(i, raw) }
            }
            if (values[i].isNotEmpty() || (numberOfSizes > 1 && endValues[i].isNotEmpty())) {
                val ns = counts[index].filterNotNull()
                if (ns.size != numberOfSizes) Text(stringResource(R.string.chart_limits), color = MaterialTheme.colorScheme.error)
                else if (gauge.ratio != null) {
                    val measured = ns.joinToString("   ·   ") { n ->
                        val mm = if (field.vertical) gauge.heightMm(n) else gauge.widthMm(n)
                        "$n (${measure(checkNotNull(mm))})"
                    }
                    Text(stringResource(if (field.vertical) R.string.chart_row_count else R.string.chart_stitches) +
                        "  $measured", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (duplicate) Text(stringResource(R.string.chart_grade_duplicate), color = MaterialTheme.colorScheme.error)
    }
}
