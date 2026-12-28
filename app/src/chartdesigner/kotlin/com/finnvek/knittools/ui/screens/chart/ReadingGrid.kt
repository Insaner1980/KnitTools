package com.finnvek.knittools.ui.screens.chart

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.Design
import kotlin.math.roundToInt

@Composable
internal fun ReadingGrid(design: Design, row: Int?, total: Int, finished: Boolean, modifier: Modifier, select: (Int) -> Unit) {
    val width = design.motif.width
    val height = design.motif.height
    val density = LocalDensity.current.density
    val margin = 41f * density
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val background = MaterialTheme.colorScheme.background
    val active by rememberUpdatedState(row)
    val pick by rememberUpdatedState(select)
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true } }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var center by rememberSaveable { mutableFloatStateOf(if (design.fromLeft) 0f else width.toFloat()) }
    fun pitch(span: Float) = ((span - 2 * margin) / width).coerceIn(20 * density, 42 * density) * zoom
    fun bounded(step: Float, span: Float): Float {
        val half = (span - 2 * margin).coerceAtLeast(0f) / (2 * step)
        return if (2 * half >= width) width / 2f else center.coerceIn(half, width - half)
    }
    fun mid() = active ?: if (finished) total else 1
    fun verticalCenter(span: Float, step: Float): Double {
        val half = span.toDouble() / (2 * step)
        return if (total <= 2 * half) (total + 1.0) / 2
        else mid().toDouble().coerceIn(half + .5, total + .5 - half)
    }
    val description = stringResource(if (design.flat) R.string.chart_rows else R.string.chart_dimensions, width, height)
    val focus = row?.let { stringResource(R.string.chart_focus, (it - 1) % height + 1) }
    Canvas(modifier.clipToBounds().semantics {
        contentDescription = description
        if (focus != null) stateDescription = focus
    }
        .pointerInput(design, total, finished) {
            detectTapGestures { point ->
                val step = pitch(size.width.toFloat())
                val choice = verticalCenter(size.height.toFloat(), step) + (size.height * .5f - point.y) / step
                if (choice >= .5 && choice < total + .5) pick(choice.roundToInt())
            }
        }.pointerInput(design, total, finished) {
            var anchorRow = 0
            var drift = 0f
            detectTransformGestures { focus, pan, scale, _ ->
                val span = size.width.toFloat()
                val step = pitch(span)
                val x = focus.x - span / 2
                val point = bounded(step, span) + x / step
                zoom = (zoom * scale).coerceIn(.6f, 3f)
                val next = pitch(span)
                center = point - (x + pan.x) / next
                center = bounded(next, span)
                if (scale == 1f) {
                    if (anchorRow != mid()) {
                        anchorRow = mid()
                        drift = 0f
                    }
                    drift += pan.y / step
                    val delta = drift.roundToInt()
                    if (delta != 0) {
                        anchorRow = (anchorRow.toLong() + delta).coerceIn(1, total.toLong()).toInt()
                        pick(anchorRow)
                        drift -= delta
                    }
                }
            }
        }) {
        val step = pitch(size.width)
        val start = size.width / 2 - bounded(step, size.width) * step
        val middle = verticalCenter(size.height, step)
        val half = size.height / step / 2 + 1
        val low = maxOf(1, (middle - half).toInt())
        val high = minOf(total, (middle + half).toInt())
        val first = maxOf(0, (-start / step).toInt())
        val last = minOf(width - 1, ((size.width - start) / step).toInt())
        for (r in low..high) {
            val motifRow = (r - 1) % height
            val y = size.height * .5f + (middle - r - .5).toFloat() * step
            for (col in first..last) {
                val x = start + col * step
                val id = design.cells[motifRow * width + col]
                val yarn = Color(design.palette[design.ids.indexOf(id)])
                drawRect(yarn, Offset(x, y), Size(step + .5f, step + .5f))
                drawRect(yarn.ink().copy(alpha = .36f), Offset(x, y), Size(step, step), style = Stroke(1f))
                if (step >= 17.dp.toPx() || r == row) {
                    paint.textSize = minOf(step * (if (r == row) .61f else .45f), 24.dp.toPx())
                    paint.color = yarn.ink().toArgb()
                    val index = motifRow * width + col
                    if (index in design.catches) drawCircle(yarn.ink(), step * .105f, Offset(x + step * .18f, y + step * .18f))
                    val glyph = design.stitches.getOrNull(index) ?: id
                    drawContext.canvas.nativeCanvas.drawText(glyph.toString(), x + step / 2, y + step / 2 + paint.textSize * .35f, paint)
                }
            }
            val left = design.startsLeft(r)
            for (edge in listOf(0f, size.width - margin)) {
                drawRect(background, Offset(edge, y), Size(margin, step + 1f))
            }
            if (motifRow == 0 && total > height) {
                if (r > 1) {
                    drawLine(background, Offset(margin, y + step), Offset(size.width - margin, y + step), 3.dp.toPx())
                    drawLine(ink, Offset(margin, y + step), Offset(size.width - margin, y + step), 1.dp.toPx())
                }
                val label = "×${(r - 1) / height + 1}"
                paint.color = ink.toArgb()
                paint.textSize = minOf(step * .6f, 12.dp.toPx())
                paint.textSize *= minOf(1f, margin * .92f / paint.measureText(label))
                val labelX = if (left) size.width - margin / 2 else margin / 2
                drawContext.canvas.nativeCanvas.drawText(label, labelX, y + step / 2 + paint.textSize * .35f, paint)
            }
            val x = if (left) 0f else size.width - margin
            drawRect(if (r == row) accent else background, Offset(x, y), Size(margin, step))
            paint.color = (if (r == row) onAccent else ink).toArgb()
            paint.textSize = minOf(step * .68f, 13.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText(if (left) "${motifRow + 1}→" else "←${motifRow + 1}", x + margin / 2, y + step / 2 + paint.textSize * .35f, paint)
        }
        if (row != null) {
            val y = size.height * .5f + (middle - row - .5).toFloat() * step
            for (edge in listOf(y, y + step)) {
                drawLine(background, Offset(0f, edge), Offset(size.width, edge), 5.dp.toPx())
                drawLine(accent, Offset(0f, edge), Offset(size.width, edge), 2.dp.toPx())
            }
        }
    }
}
