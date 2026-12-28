package com.finnvek.knittools.ui.screens.chart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.ceil
import kotlin.math.floor

// A small transparent yarn stamp per shade. The tips extend into the next row.
private fun stitch(color: Color, texture: Texture, seed: Int): Bitmap {
    val random = kotlin.random.Random(seed * 17 + texture.ordinal)
    val bitmap = Bitmap.createBitmap(96, 114, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    val dark = lerp(color, Color.Black, .14f)
    val light = lerp(color, Color.White, .10f)
    repeat(2) { side ->
        canvas.save()
        if (side == 1) canvas.scale(-1f, 1f, 48f, 0f)
        val path = Path().apply {
            moveTo(19f, 21f)
            cubicTo(10f, 52f, 36f, 64f, 41f, 91f)
        }
        paint.color = Color.Black.copy(alpha = .14f).toArgb()
        paint.strokeWidth = 44f
        canvas.drawPath(path, paint)
        paint.alpha = 255
        paint.strokeWidth = 42f
        paint.shader = LinearGradient(
            7f, 59f, 44f, 45f,
            intArrayOf(dark.toArgb(), color.toArgb(), light.toArgb(), color.toArgb(), dark.toArgb()),
            floatArrayOf(0f, .18f, .46f, .78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null
        paint.strokeWidth = 1.5f
        val extent = if (texture == Texture.Fuzzy) 13 else 8
        for (i in -extent..extent) {
            paint.color = (if (i % 2 == 0) Color.White else Color.Black).copy(alpha = .07f).toArgb()
            paint.strokeWidth = 1.5f
            when (texture) {
                Texture.Heather -> paint.color = (if (random.nextBoolean()) Color.White else Color.Black)
                    .copy(alpha = random.nextFloat() * .38f).toArgb()
                Texture.Marl -> {
                    paint.strokeWidth = 3.6f
                    paint.color = (if ((i + 8) % 6 < 3) Color.White else Color.Black).copy(alpha = .27f).toArgb()
                }
                Texture.Fuzzy -> paint.color = light.copy(alpha = random.nextFloat() * .6f).toArgb()
                else -> Unit
            }
            val d = i * 2.2f
            val fibre = Path().apply {
                moveTo(19f + d, 20f)
                cubicTo(9f + d, 50f, 37f + d, 64f, 41f + d * .7f, 91f)
            }
            canvas.drawPath(fibre, paint)
        }
        if (texture == Texture.Speckled || texture == Texture.Tweed) {
            paint.strokeWidth = if (texture == Texture.Tweed) 5f else 3f
            repeat(if (texture == Texture.Tweed) 3 else 8) {
                val y = 20f + random.nextFloat() * 62f
                val x = 17f + (y - 20f) * .31f + random.nextFloat() * 22f - 11f
                paint.color = (if (random.nextBoolean()) Color.White else Color.Black).copy(alpha = .59f).toArgb()
                canvas.drawLine(x, y, x + 2f, y + if (texture == Texture.Tweed) 8f else 1f, paint)
            }
        }
        canvas.restore()
    }
    return bitmap
}

class KnittedFabric(private val colors: List<Color>, texture: Texture = Texture.Smooth) {
    private val stamps = List(if (texture == Texture.Smooth) 1 else 4) { i -> colors.map { stitch(it, texture, i) } }
    private fun stamp(slot: Int, x: Int, y: Int): Bitmap {
        val seed = x * 73856093 xor (y * 19349663)
        return stamps[(seed xor (seed ushr 11)).mod(stamps.size)][slot]
    }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()

    fun draw(scope: DrawScope, grid: Grid, editor: Editor) = with(scope) {
        val origin = grid.screen(Offset.Zero)
        val w = grid.step
        val h = grid.rise
        val canvas = drawContext.canvas.nativeCanvas
        val left = floor(-origin.x / w).toInt().coerceAtLeast(0)
        val right = ceil((size.width - origin.x) / w).toInt().coerceAtMost(grid.columns)
        val top = floor(-origin.y / h).toInt().coerceAtLeast(0)
        val bottom = ceil((size.height - origin.y) / h).toInt().coerceAtMost(grid.rows)
        clipRect(origin.x, origin.y, origin.x + grid.columns * w, origin.y + grid.rows * h) {
            for (row in top until bottom) {
                for (col in left until right) {
                    val pos = origin + Offset(col * w, row * h)
                    drawRect(colors[editor.slot(col, row)], pos, Size(w + 1, h + 1))
                    drawRect(Color.Black.copy(alpha = .10f), pos, Size(w, h))
                }
            }
            for (row in bottom downTo top - 1) {
                val y = origin.y + (row - .29f) * h
                for (col in left until right) {
                    val x = origin.x + col * w
                    target.set(x, y, x + w, y + h * 114f / 72f)
                    canvas.drawBitmap(stamp(editor.slot(col, row.mod(grid.rows)), col, row.mod(grid.rows)), null, target, paint)
                }
            }
        }
    }
    fun drawBand(scope: DrawScope, design: com.finnvek.knittools.domain.calculator.Design, turn: Float) = with(scope) {
        val w = design.motif.width
        val h = design.motif.height
        val ratio = design.gauge.ratio?.toFloat() ?: .75f
        val radius = minOf(size.width * .48f, size.height * w / (2 * Math.PI.toFloat() * ratio * h))
        val rise = radius * 2 * Math.PI.toFloat() * ratio / w
        val top = center.y - h * rise / 2
        val bottom = top + rise * h
        val canvas = drawContext.canvas.nativeCanvas
        val offset = turn * w
        val edge = w / 4f
        fun project(x: Float) = center.x + radius * kotlin.math.sin(x.coerceIn(-edge, edge) * Math.PI.toFloat() * 2 / w)
        clipRect(center.x - radius, top, center.x + radius, bottom) {
            val first = floor(offset - edge).toInt()
            val last = ceil(offset + edge).toInt()
            for (i in first until last) {
                val col = i.mod(w)
                val x = project(i - offset)
                val right = project(i + 1 - offset)
                fun slot(row: Int) = design.ids.indexOf(design.cells[design.motif.tileIndex(col, row.mod(h))])
                for (row in 0 until h) {
                    drawRect(colors[slot(row)], Offset(x, top + row * rise), Size(right - x + 1, rise + 1))
                }
                if (rise >= 3f && right - x >= 1f) for (row in h downTo -1) {
                    val y = top + (row - .29f) * rise
                    target.set(x, y, right, y + rise * 114f / 72f)
                    canvas.drawBitmap(stamp(slot(row), col, row.mod(h)), null, target, paint)
                }
                val distance = ((x + right) * .5f - center.x) / radius
                drawRect(Color.Black.copy(alpha = (.42f * distance * distance).coerceAtMost(.42f)),
                    Offset(x, top), Size(right - x, bottom - top))
            }
        }
        val join = if (turn > .5f) 1f - turn else -turn
        if (kotlin.math.abs(join) <= .25f) {
            val x = project(join * w)
            drawLine(Color.White, Offset(x, top), Offset(x, bottom), 6f)
            drawLine(Color.Black, Offset(x, top), Offset(x, bottom), 2f)
        }
    }
}
