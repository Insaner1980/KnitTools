package com.finnvek.knittools.ui.screens.chart

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.Primary
import com.finnvek.knittools.ui.theme.SurfaceHigh
import com.finnvek.knittools.ui.theme.TextPrimary
import com.finnvek.knittools.ui.theme.YarnColors

val shades = (listOf(TextPrimary, Primary, YarnColors[1], Color(0xFF536B94), SurfaceHigh, Color.White) +
    YarnColors.drop(2) + listOf(Color(0xFF902C40), Color(0xFF263B59), Color(0xFF69A8CF), Color(0xFFE6AD87))).map { it.toArgb() }

fun Color.ink() = if (luminance() > .179f) Color.Black else Color.White

private fun Modifier.gestures(model: ChartModel, editor: Editor, bounds: Size, top: Dp, lens: (Int?) -> Unit) =
    pointerInput(editor.motif, editor.mode, editor.tool, editor.brush, editor.symmetry, editor.stylusOnly, editor.loupe, editor.yarn, editor.across, editor.down, bounds) {
        if (bounds.isEmpty()) return@pointerInput
        // Include the rulers in pinches, but hit-test and paint in grid coordinates only.
        val inset = Offset(ComponentDimens.CompactSpacing.roundToPx().toFloat(), top.roundToPx().toFloat())
        awaitEachGesture {
            val down = awaitFirstDown()
            val grid = model.editor.value.grid(bounds)
            var previous = down.position - inset
            var navigating = editor.preview || editor.tool == Tool.Pan ||
                (editor.stylusOnly && down.type != PointerType.Stylus && down.type != PointerType.Eraser)
            val index = grid.hit(previous)
            val tapTool = editor.tool == Tool.Fill || editor.tool == Tool.Pick || editor.tool == Tool.Select
            val startedInside = index != null && !tapTool
            down.consume()
            try {
                if (editor.loupe && !navigating) lens(index)
                if (!navigating && startedInside) model.paint(grid.chart(previous), grid.chart(previous))
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.any { it.isConsumed }) break
                    if (event.changes.size > 1 && !navigating) {
                        model.cancel()
                        navigating = true
                    }
                    val pos = event.changes.first().position - inset
                    if (editor.loupe) lens(if (navigating) null else grid.hit(pos))
                    if (navigating) {
                        val anchor = event.calculateCentroid(useCurrent = false)
                        if (anchor != Offset.Unspecified) {
                            model.transform(bounds, event.calculateZoom(), event.calculatePan(), anchor - inset)
                        }
                    } else if (startedInside) {
                        if (grid.hit(previous) != null) {
                            model.paint(grid.chart(previous), grid.clippedEnd(previous, pos))
                        } else if (grid.hit(pos) != null) {
                            model.paint(grid.chart(pos), grid.chart(pos))
                        }
                    }
                    previous = pos
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) {
                        if (!navigating && startedInside) model.commit()
                        if (!navigating && tapTool && index != null && grid.hit(pos) == index) model.tap(index)
                        break
                    }
                } while (true)
            } finally {
                lens(null)
                model.cancel()
            }
        }
    }

@Composable
fun ChartCanvas(
    model: ChartModel,
    editor: Editor,
    description: String,
    bounds: Size,
    onSize: (Size) -> Unit,
    modifier: Modifier,
    showCursor: Boolean,
) {
    var magnified by remember(editor.motif) { mutableStateOf<Int?>(null) }
    var focused by remember { mutableStateOf(false) }
    val glyph = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    val ink = MaterialTheme.colorScheme.onSurface
    val style = MaterialTheme.typography.labelLarge.copy(color = ink)
    val measure = rememberTextMeasurer()
    val colors = remember(editor.design.palette) { editor.design.palette.map { Color(it) } }
    val thumbnail = remember(editor.design) { lazy(LazyThreadSafetyMode.NONE) { editor.design.thumbnail() } }
    val fabric = remember(colors, editor.texture) { lazy(LazyThreadSafetyMode.NONE) { KnittedFabric(colors, editor.texture) } }
    val padding = if (editor.preview) ComponentDimens.CompactSpacing else ComponentDimens.LargeContentPadding
    val gutter = if (editor.preview) padding else padding + ComponentDimens.StandardSpacing * if (editor.motif.height >= 100) 3 else 1
    Canvas(
        modifier.gestures(model, editor, bounds, padding) { magnified = it }
            .absolutePadding(left = ComponentDimens.CompactSpacing, top = padding, bottom = padding, right = gutter)
            .onSizeChanged { onSize(it.toSize()) }
            .semantics { contentDescription = description }
            .onKeyEvent {
                if (editor.preview || it.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (it.key) {
                    Key.DirectionLeft -> model.move(-1, 0, bounds)
                    Key.DirectionRight -> model.move(1, 0, bounds)
                    Key.DirectionUp -> model.move(0, -1, bounds)
                    Key.DirectionDown -> model.move(0, 1, bounds)
                    Key.Enter, Key.DirectionCenter -> model.applyCursor(editor.tool == Tool.Eraser)
                    else -> return@onKeyEvent false
                }
                true
            }.onFocusChanged { focused = it.isFocused }.focusable(),
    ) {
        if (size.isEmpty()) return@Canvas
        val grid = editor.grid(size)
        // onSizeChanged updates Compose state after this first draw. Use the actual canvas immediately.
        val visible = minOf(grid.columns.toFloat(), size.width / grid.step) *
            minOf(grid.rows.toFloat(), size.height / grid.rise)
        val overview = visible > 12000 || (editor.mode == Mode.Knit && minOf(grid.step, grid.rise) < 5f)
        val bitmap = if (overview) thumbnail.value else null
        if (editor.mode == Mode.Knit && bitmap == null) {
            clipRect { fabric.value.draw(this, grid, editor) }
            return@Canvas
        }
        val step = grid.step
        val origin = grid.screen(Offset.Zero)
        val tile = Size(step, step)
        clipRect {
            if (bitmap != null) {
                // Keep neighbouring yarns distinct when scaling a one-pixel-per-stitch overview.
                val paint = Paint(0).apply { isFilterBitmap = false }
                val w = step * bitmap.width
                val h = grid.rise * bitmap.height
                repeat(grid.rows / bitmap.height) { r ->
                    repeat(grid.columns / bitmap.width) { c ->
                        val x = origin.x + c * w
                        val y = origin.y + r * h
                        drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null, RectF(x, y, x + w, y + h), paint)
                    }
                }
                if (editor.mode == Mode.Knit) return@clipRect
            } else for (row in maxOf(0, (-origin.y / step).toInt()) until minOf(grid.rows, ((size.height - origin.y) / step).toInt() + 1)) {
                val y = origin.y + row * step
                if (y + step < 0 || y > size.height) continue
                for (col in maxOf(0, (-origin.x / step).toInt()) until minOf(grid.columns, ((size.width - origin.x) / step).toInt() + 1)) {
                    val x = origin.x + col * step
                    if (x + step < 0 || x > size.width) continue
                    val p = Offset(x, y)
                    val color = colors[editor.slot(col, row)]
                    drawRect(color, p, tile)
                    drawRect(color.ink().copy(alpha = .45f), p, tile, style = Stroke(if (editor.preview) 1f else 1.6f))
                    val index = editor.motif.tileIndex(col, row)
                    if (step >= 21f && editor.design.stitches.isNotEmpty()) {
                        glyph.color = color.ink().toArgb()
                        glyph.textSize = step * .58f
                        drawContext.canvas.nativeCanvas.drawText(editor.design.stitches[index].toString(),
                            x + step / 2, y + step * .7f, glyph)
                    }
                    if (index in editor.design.catches) drawCircle(color.ink(), step * .105f,
                        Offset(x + step * .18f, y + step * .18f))
                    if ((showCursor || focused) && !editor.preview && editor.motif.tileIndex(col, row) == editor.cursor) {
                        drawRect(color.ink(), p, tile, style = Stroke(6f))
                    }
                }
            }
            if (editor.corner != null) {
                val i = editor.corner
                val point = origin + Offset(i % grid.columns * step, (grid.rows - 1 - i / grid.columns) * step)
                drawRect(colors[editor.design.ids.indexOf(editor.cells[i])].ink(), point, tile, style = Stroke(7f))
            }
            val intervalX = if (editor.preview) editor.motif.width else 5
            val intervalY = if (editor.preview) editor.motif.height else 5
            if (intervalX * step >= 20f) for (col in grid.columns - intervalX downTo 1 step intervalX) {
                val x = origin.x + col * step
                drawLine(SurfaceHigh.copy(alpha = .85f), Offset(x, origin.y), Offset(x, origin.y + grid.rows * step), 3f)
            }
            if (intervalY * step >= 20f) for (row in grid.rows - intervalY downTo 1 step intervalY) {
                val y = origin.y + row * step
                drawLine(SurfaceHigh.copy(alpha = .85f), Offset(origin.x, y), Offset(origin.x + grid.columns * step, y), 3f)
            }
        }
        if (editor.mode == Mode.Knit) return@Canvas
        val edge = ComponentDimens.ResultCardBorderWidth.toPx()
        drawRect(
            ink.copy(alpha = .8f),
            size = Size(minOf(size.width, grid.columns * step), minOf(size.height, grid.rows * step)),
            topLeft = Offset(maxOf(0f, origin.x), maxOf(0f, origin.y)),
            style = Stroke(edge),
        )
        if (editor.preview) return@Canvas
        val gap = ComponentDimens.CompactSpacing.toPx()
        val label = measure.measure(grid.columns.toString(), style)
        val span = maxOf(label.size.width + gap, label.size.height.toFloat())
        val stride = listOf(1, 5, 10, 20, 50, 100, 200, 400).firstOrNull { it * step >= span } ?: 400
        val bottom = minOf(size.height, origin.y + grid.rows * step) + gap
        val right = minOf(size.width, origin.x + grid.columns * step) + gap
        for (i in 1..grid.columns) {
            val x = origin.x + (if (editor.design.fromLeft) i - .5f else grid.columns - i + .5f) * step
            if (x in 0f..size.width && i % stride == 0) {
                val text = measure.measure(i.toString(), style)
                drawText(text, topLeft = Offset(x - text.size.width / 2f, bottom))
            }
        }
        for (i in 1..grid.rows) {
            val y = origin.y + (grid.rows - i + .5f) * step
            if (y in 0f..size.height && (step >= label.size.height || i % stride == 0)) {
                val text = measure.measure(if (editor.design.startsLeft(i)) "→$i" else "←$i", style)
                drawText(text, topLeft = Offset(right, y - text.size.height / 2f))
            }
        }
        magnified?.let { index ->
            val col = index % grid.columns
            val row = grid.rows - 1 - index / grid.columns
            val pitch = minOf(ComponentDimens.LargeContentPadding.toPx(), size.minDimension / 12)
            val x = if (origin.x + (col + .5f) * step < size.width / 2) size.width - pitch * 5 else 0f
            val start = Offset(x, 0f)
            drawRect(SurfaceHigh, start, Size(pitch * 5, pitch * 5))
            val tileSize = Size(pitch, pitch)
            for (dy in -2..2) for (dx in -2..2) {
                if (col + dx !in 0 until grid.columns || row + dy !in 0 until grid.rows) continue
                val colour = colors[editor.slot(col + dx, row + dy)]
                val point = start + Offset((dx + 2) * pitch, (dy + 2) * pitch)
                drawRect(colour, point, tileSize)
                drawRect(colour.ink(), point, tileSize, style = Stroke(if (dx == 0 && dy == 0) pitch * .14f else 1f))
            }
            drawRect(ink, start, Size(pitch * 5, pitch * 5), style = Stroke(edge))
        }
    }
}
