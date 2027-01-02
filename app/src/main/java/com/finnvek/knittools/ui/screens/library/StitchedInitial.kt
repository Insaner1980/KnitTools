package com.finnvek.knittools.ui.screens.library

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.finnvek.knittools.ui.theme.TitleAccent
import com.finnvek.knittools.ui.theme.knitToolsColors

private const val GRID = 12

@Composable
internal fun StitchedInitial(name: String) {
    val letter = remember(name) { name.substring(0, name.offsetByCodePoints(0, 1)).uppercase() }
    val accents = listOf(TitleAccent.Teal, TitleAccent.Rose, TitleAccent.Secondary, TitleAccent.Primary)
    val color = MaterialTheme.knitToolsColors.titleAccent(accents[letter.codePointAt(0) % accents.size])
    val stitches = remember(letter) { stitchPositions(letter) }
    Canvas(
        Modifier
            .size(62.dp)
            .background(color.copy(alpha = 0.14f), MaterialTheme.shapes.small),
    ) {
        val step = size.width / GRID
        val arm = Offset(step * 0.32f, step * 0.32f)
        val reverse = Offset(arm.x, -arm.y)
        stitches.forEach {
            val center = it * step
            drawLine(color, center - arm, center + arm, step * 0.33f, StrokeCap.Round)
            drawLine(color, center - reverse, center + reverse, step * 0.33f, StrokeCap.Round)
        }
    }
}

// Sample the device font so accented names and non-Latin initials also get a stitched glyph.
private fun stitchPositions(letter: String): List<Offset> {
    val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            textSize = 64f
        }
    val bounds = Rect()
    paint.getTextBounds(letter, 0, letter.length, bounds)
    val scale = (GRID - 3f) / maxOf(1, bounds.width(), bounds.height())
    val bitmap = createBitmap(GRID, GRID)
    val canvas = android.graphics.Canvas(bitmap)
    canvas.translate(GRID / 2f, GRID / 2f)
    canvas.scale(scale, scale)
    canvas.drawText(letter, -bounds.exactCenterX(), -bounds.exactCenterY(), paint)
    return buildList {
        for (y in 0 until GRID) {
            for (x in 0 until GRID) {
                if (bitmap[x, y] ushr 24 >= 86) add(Offset(x + 0.5f, y + 0.5f))
            }
        }
        bitmap.recycle()
    }
}
