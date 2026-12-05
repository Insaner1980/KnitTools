package com.finnvek.knittools.ui.screens.insights

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.finnvek.knittools.ui.theme.YarnColors
import com.finnvek.knittools.ui.theme.yarnColorForId

internal class InsightsProjectColors(
    projectIds: List<Long>,
    private val palette: List<Color>,
) {
    private val colors =
        buildMap {
            val used = mutableSetOf<Int>()
            for (id in projectIds.distinct().sorted()) {
                if (used.size == palette.size) used.clear()
                var slot = id.mod(palette.size)
                while (slot in used) slot = (slot + 1) % palette.size
                used.add(slot)
                put(id, palette[slot])
            }
        }

    operator fun get(id: Long): Color = colors[id] ?: yarnColorForId(id, palette)
}

internal val LocalInsightsProjectColors = staticCompositionLocalOf { InsightsProjectColors(emptyList(), YarnColors) }
