package com.finnvek.knittools.ui.screens.insights

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.finnvek.knittools.ui.theme.YarnColors
import com.finnvek.knittools.ui.theme.yarnColorForId

internal class InsightsProjectColors(
    private val palette: List<Color>,
) {
    operator fun get(id: Long): Color = yarnColorForId(id, palette)
}

internal val LocalInsightsProjectColors = staticCompositionLocalOf { InsightsProjectColors(YarnColors) }
