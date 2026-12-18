package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import com.finnvek.knittools.domain.model.PatternImageAdjustment

internal fun Painter.withPatternAdjustment(adjustment: PatternImageAdjustment): Painter =
    if (adjustment == PatternImageAdjustment()) this else RotatedPatternImagePainter(this, adjustment)

private class RotatedPatternImagePainter(
    private val source: Painter,
    private val adjustment: PatternImageAdjustment,
) : Painter() {
    override val intrinsicSize: Size =
        adjustment
            .bounds(source.intrinsicSize.width.toDouble(), source.intrinsicSize.height.toDouble())
            .let { Size(it.width.toFloat(), it.height.toFloat()) }

    override fun DrawScope.onDraw() {
        val sourceSize = source.intrinsicSize
        val fit = minOf(size.width / intrinsicSize.width, size.height / intrinsicSize.height)
        val rendered = sourceSize * fit
        val origin = Offset((size.width - rendered.width) / 2f, (size.height - rendered.height) / 2f)
        rotate(adjustment.degrees) {
            translate(origin.x, origin.y) {
                with(source) { draw(rendered) }
            }
        }
    }
}
