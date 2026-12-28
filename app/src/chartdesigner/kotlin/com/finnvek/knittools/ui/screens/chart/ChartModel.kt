package com.finnvek.knittools.ui.screens.chart

import androidx.compose.ui.geometry.Offset
import com.finnvek.knittools.domain.calculator.ink
import com.finnvek.knittools.domain.calculator.paintInk
import com.finnvek.knittools.domain.calculator.writable
import androidx.compose.ui.geometry.Size
import com.finnvek.knittools.domain.calculator.Region
import com.finnvek.knittools.domain.calculator.ChartEditing
import com.finnvek.knittools.domain.calculator.Design
import com.finnvek.knittools.domain.calculator.Motif
import com.finnvek.knittools.domain.calculator.northStar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.floor
import com.finnvek.knittools.domain.calculator.Brush
import com.finnvek.knittools.domain.calculator.Symmetry
import com.finnvek.knittools.domain.calculator.shape
import com.finnvek.knittools.domain.calculator.stroke
import com.finnvek.knittools.domain.calculator.swapGround

enum class Tool { Pencil, Eraser, Fill, Pick, Pan, Select }
enum class Mode { Draw, Repeat, Knit }
enum class Texture { Smooth, Heather, Marl, Speckled, Tweed, Fuzzy }

data class Viewport(val zoom: Float = 1f, val center: Offset? = null)

class Grid(val size: Size, editor: Editor) {
    val motif = editor.motif
    val columns = motif.width * if (editor.preview) editor.across else 1
    val rows = motif.height * if (editor.preview) editor.down else 1
    private val ratio = if (editor.mode == Mode.Knit) editor.design.gauge.ratio?.toFloat() ?: .75f else 1f
    val step = minOf(size.width / columns, size.height / (rows * ratio)) * editor.viewport.zoom
    val rise = step * ratio

    private fun bound(value: Float?, span: Float, count: Int, pitch: Float): Float {
        val half = minOf(count / 2f, span / (2 * pitch))
        return (value ?: (count / 2f)).coerceIn(half, count - half)
    }

    val middle = Offset(size.width / 2, size.height / 2)
    val center = Offset(
        bound(editor.viewport.center?.x, size.width, columns, step),
        bound(editor.viewport.center?.y, size.height, rows, rise),
    )

    fun bounded(point: Offset, scale: Float) = Offset(
        bound(point.x, size.width, columns, step * scale),
        bound(point.y, size.height, rows, rise * scale),
    )

    fun screen(point: Offset) = middle + Offset((point.x - center.x) * step, (point.y - center.y) * rise)
    fun chart(point: Offset) = center + Offset((point.x - middle.x) / step, (point.y - middle.y) / rise)

    fun clippedEnd(start: Offset, end: Offset): Offset {
        val delta = end - start
        var fraction = 1f
        if (end.x < 0f) fraction = minOf(fraction, -start.x / delta.x)
        if (end.y < 0f) fraction = minOf(fraction, -start.y / delta.y)
        if (end.x > size.width) fraction = minOf(fraction, (size.width - start.x) / delta.x)
        if (end.y > size.height) fraction = minOf(fraction, (size.height - start.y) / delta.y)
        return chart(start + delta * fraction)
    }

    fun hit(point: Offset): Int? {
        if (point.x < 0 || point.y < 0 || point.x >= size.width || point.y >= size.height) return null
        val pos = chart(point)
        return motif.cell(floor(pos.x).toInt(), floor(pos.y).toInt())
    }
}

data class Editor(
    val motif: Motif,
    val design: Design,
    val corner: Int? = null,
    val region: Region? = null,
    val undo: Boolean = false,
    val redo: Boolean = false,
    val tool: Tool = Tool.Pencil,
    val stylusOnly: Boolean = false,
    val loupe: Boolean = false,
    val brush: Brush = Brush.Free,
    val symmetry: Symmetry = Symmetry.None,
    val yarn: Int = 1,
    val cursor: Int = motif.width - 1,
    val mode: Mode = Mode.Draw,
    val texture: Texture = Texture.Smooth,
    val across: Int = 3,
    val down: Int = 3,
    val view: Viewport = Viewport(),
    val repeated: Viewport = Viewport(),
    val fabric: Viewport = Viewport(zoom = 1.5f, center = Offset(motif.width.toFloat(), motif.height * 1.5f)),
) {
    val cells get() = design.cells
    val canAddShade get() = design.palette.size < 16
    val usedSlots get() = design.palette.indices.filter { design.ids[it] in cells }
    val preview get() = mode != Mode.Draw
    val viewport get() = when (mode) {
        Mode.Draw -> view
        Mode.Repeat -> repeated
        Mode.Knit -> fabric
    }
    fun grid(size: Size) = Grid(size, this)
    fun slot(col: Int, row: Int) = design.ids.indexOf(cells[motif.tileIndex(col, row)])
}

class ChartModel(
    size: Motif = Motif(),
    initial: Design = Design("A".repeat(size.width * size.height), shades.take(4), size),
    private val persist: (Design) -> Unit = {},
) {
    private val motif get() = history.design.motif
    private val history = ChartEditing(initial)
    private val state = MutableStateFlow(Editor(initial.motif, initial))
    val editor = state.asStateFlow()
    private var current: Editor
        get() = state.value
        set(value) { state.value = value }
    private var beforePick = Tool.Pencil
    private var origin: Int? = null

    fun drawing(brush: Brush, symmetry: Symmetry, stylusOnly: Boolean = current.stylusOnly,
        loupe: Boolean = current.loupe) {
        cancel()
        tool(Tool.Pencil)
        current = current.copy(brush = brush, symmetry = symmetry, stylusOnly = stylusOnly, loupe = loupe)
    }

    fun example() {
        if (motif == Motif() && current.cells.all { it == 'A' }) {
            change(current.design.copy(cells = northStar))
        }
    }

    fun tool(tool: Tool) {
        if (tool == Tool.Pick && current.tool != Tool.Pick) beforePick = current.tool
        current = current.copy(tool = tool, corner = null, region = null)
    }

    fun select(slot: Int) {
        if (current.tool == Tool.Select) tool(Tool.Pencil)
        current = if (slot == 0) {
            current.copy(tool = Tool.Eraser)
        } else {
            current.copy(yarn = slot, tool = if (current.tool == Tool.Fill) Tool.Fill else Tool.Pencil)
        }
    }

    fun shade(slot: Int, color: Int, label: String = current.design.labels.getOrNull(slot).orEmpty(), yarnId: Long? = current.design.ids.getOrNull(slot)?.let { current.design.yarns[it] }) {
        if (slot == current.design.palette.size && !current.canAddShade) return
        val palette = current.design.palette.toMutableList()
        if (color in palette && palette.getOrNull(slot) != color) return
        val labels = current.design.labels.toMutableList()
        var ids = current.design.ids
        if (slot == palette.size) {
            palette.add(color)
            labels.add(label)
            ids += ('B'..'P').first { it !in ids }
        } else {
            palette[slot] = color
            labels[slot] = label
        }
        val yarns = current.design.yarns.toMutableMap()
        if (yarnId == null) yarns.remove(ids[slot]) else yarns[ids[slot]] = yarnId
        change(current.design.copy(palette = palette, ids = ids, labels = labels, yarns = yarns))
        if (slot > 0) select(slot)
    }

    fun swap(slot: Int = current.yarn) {
        change(current.design.swapGround(slot))
    }

    fun mode(mode: Mode) {
        cancel()
        current = current.copy(mode = mode, corner = null, region = null, tool = if (current.tool == Tool.Pan || current.tool == Tool.Select) Tool.Pencil else current.tool)
    }

    fun texture(value: Texture) {
        current = current.copy(texture = value)
    }

    fun repeats(across: Int, down: Int) {
        current = current.copy(
            across = across.coerceIn(1, 8),
            down = down.coerceIn(1, 8),
            repeated = Viewport(),
            fabric = Viewport(),
        )
    }

    fun undo() {
        if (!history.canUndo) return
        history.undo()
        changed()
    }

    fun redo() {
        if (!history.canRedo) return
        history.redo()
        changed()
    }

    fun change(design: Design) {
        if (design == history.design) return
        history.commit(design)
        changed()
    }

    private fun changed() {
        val old = current
        val next = history.design
        val reset = old.motif != next.motif
        val yarn = next.ids.indexOf(old.design.ids[old.yarn]).coerceAtLeast(1)
        current = old.copy(
            motif = next.motif, design = next, yarn = yarn,
            symmetry = if (next.motif.width != next.motif.height &&
                old.symmetry in listOf(Symmetry.Six, Symmetry.Eight)) Symmetry.None else old.symmetry,
            cursor = if (reset) next.motif.width - 1 else old.cursor,
            view = if (reset) Viewport() else old.view,
            repeated = if (reset) Viewport() else old.repeated,
            fabric = if (reset || old.design.gauge != next.gauge) Viewport() else old.fabric,
            corner = null, region = null,
            tool = if (old.tool == Tool.Select) Tool.Pencil else old.tool,
            undo = history.canUndo, redo = history.canRedo,
        )
        persist(next)
    }

    fun commit() {
        origin = null
        change(current.design)
    }

    fun cancel() {
        origin = null
        current = current.copy(
            design = history.design,
            yarn = current.yarn.coerceAtMost(history.design.palette.lastIndex),
            undo = history.canUndo,
            redo = history.canRedo,
        )
    }

    fun tap(index: Int) {
        if (current.preview) return
        when (current.tool) {
            Tool.Select -> {
                val corner = current.corner
                current = if (corner == null) current.copy(corner = index)
                else current.copy(region = Region.between(motif, corner, index), corner = null)
            }
            Tool.Fill -> change(current.design.paintInk(motif.fill(current.design.ink, index, current.design.ids[current.yarn])))
            Tool.Pick -> {
                val slot = current.design.ids.indexOf(current.cells[index])
                select(slot)
                if (slot > 0 && beforePick == Tool.Fill) tool(Tool.Fill)
            }
            else -> return
        }
        current = current.copy(cursor = index)
    }

    fun paint(start: Offset, end: Offset, erase: Boolean = current.tool == Tool.Eraser) {
        if (current.preview || !current.design.writable) return
        val free = current.brush == Brush.Free
        val cells = (if (free) current.design.ink else history.design.ink).toCharArray()
        val id = if (erase) 'A' else current.design.ids[current.yarn]
        val symmetry = current.symmetry
        var last = current.cursor
        motif.trace(start.x, start.y, end.x, end.y) {
            if (free) motif.stroke(cells, it, id, symmetry)
            else if (origin == null) origin = it
            last = it
        }
        if (!free) origin?.let { first ->
            motif.shape(first, last, current.brush) { motif.stroke(cells, it, id, symmetry) }
        }
        current = current.copy(design = current.design.paintInk(cells.concatToString()), cursor = last)
    }

    fun applyCursor(erase: Boolean) {
        if (current.tool == Tool.Select || !erase && (current.tool == Tool.Pick || current.tool == Tool.Fill)) {
            tap(current.cursor)
            return
        }
        val point = Offset(current.cursor % motif.width + .5f, motif.height - current.cursor / motif.width - .5f)
        paint(point, point, erase)
        commit()
    }

    fun move(dx: Int, dy: Int, size: Size) {
        val index = motif.cell(current.cursor % motif.width + dx, motif.height - 1 - current.cursor / motif.width + dy) ?: return
        current = current.copy(cursor = index)
        val point = Offset(index % motif.width + .5f, motif.height - index / motif.width - .5f)
        val grid = current.grid(size)
        val pos = grid.screen(point)
        if (pos.x !in 0f..size.width || pos.y !in 0f..size.height) setView(current.view.copy(center = point))
    }

    private fun setView(view: Viewport) {
        current = when (current.mode) {
            Mode.Draw -> current.copy(view = view)
            Mode.Repeat -> current.copy(repeated = view)
            Mode.Knit -> current.copy(fabric = view)
        }
    }

    fun fit() {
        if (current.tool == Tool.Pan) tool(Tool.Pencil)
        setView(Viewport())
    }

    fun transform(size: Size, scale: Float, pan: Offset = Offset.Zero, anchor: Offset? = null) {
        if (size.isEmpty()) return
        val old = current.grid(size)
        val pivot = anchor ?: old.middle
        val zoom = (current.viewport.zoom * scale).coerceIn(1f, maxOf(10f, maxOf(old.columns, old.rows) / 4f))
        val ratio = zoom / current.viewport.zoom
        val delta = pivot + pan - old.middle
        val center = old.chart(pivot) - Offset(delta.x / old.step, delta.y / old.rise) / ratio
        setView(Viewport(zoom, old.bounded(center, ratio)))
    }
}
