package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.ui.components.extraCounterStepperColors
import com.finnvek.knittools.ui.theme.LightPrimaryReadable
import com.finnvek.knittools.ui.theme.LightSurfaceHigh
import com.finnvek.knittools.ui.theme.LightSurfaceHighest
import com.finnvek.knittools.ui.theme.LightTextSecondary
import com.finnvek.knittools.ui.theme.PrimaryReadable
import com.finnvek.knittools.ui.theme.SurfaceHigh
import com.finnvek.knittools.ui.theme.TextSecondary
import com.finnvek.knittools.ui.theme.contrastRatio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterStepperButtonColorsTest {
    @Test
    fun `light theme steppers use highest surface circles and action-specific symbols`() {
        val plus =
            extraCounterStepperColors(
                isLightTheme = true,
                isIncrement = true,
                primaryReadable = LightPrimaryReadable,
                neutralContent = LightTextSecondary,
                surfaceVariant = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
            )
        val minus =
            extraCounterStepperColors(
                isLightTheme = true,
                isIncrement = false,
                primaryReadable = LightPrimaryReadable,
                neutralContent = LightTextSecondary,
                surfaceVariant = LightSurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
            )

        assertEquals(LightSurfaceHighest, plus.container)
        assertEquals(LightPrimaryReadable, plus.content)
        assertEquals(LightSurfaceHighest, minus.container)
        assertEquals(LightTextSecondary, minus.content)
        assertTrue(contrastRatio(plus.content, plus.container) >= 3.0)
        assertTrue(contrastRatio(minus.content, minus.container) >= 3.0)
    }

    @Test
    fun `dark theme steppers use primary plus and neutral minus symbols`() {
        val plus =
            extraCounterStepperColors(
                isLightTheme = false,
                isIncrement = true,
                primaryReadable = PrimaryReadable,
                neutralContent = TextSecondary,
                surfaceVariant = SurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
            )
        val minus =
            extraCounterStepperColors(
                isLightTheme = false,
                isIncrement = false,
                primaryReadable = PrimaryReadable,
                neutralContent = TextSecondary,
                surfaceVariant = SurfaceHigh,
                surfaceContainerHighest = LightSurfaceHighest,
            )

        assertEquals(SurfaceHigh, plus.container)
        assertEquals(PrimaryReadable, plus.content)
        assertEquals(SurfaceHigh, minus.container)
        assertEquals(TextSecondary, minus.content)
        assertTrue(contrastRatio(plus.content, plus.container) >= 3.0)
        assertTrue(contrastRatio(minus.content, minus.container) >= 3.0)
    }
}
