package com.finnvek.knittools.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlTrackContrastTest {
    @Test
    fun `transparent foreground has the same luminance as its background`() {
        assertEquals(1.0, contrastRatio(Color.White.copy(alpha = 0f), Color.Black), 0.0001)
    }

    @Test
    fun `dialog segmented tracks and labels clear contrast minimums in both themes`() {
        assertTrue(contrastRatio(OnPrimary, Primary) >= 4.5)
        assertTrue(contrastRatio(TextPrimary, DarkSurfaceDialogTrack) >= 4.5)
        assertTrue(contrastRatio(LightTextPrimary, LightSurfaceHighest) >= 4.5)
    }

    @Test
    fun `slider inactive tracks clear contrast minimum against reader palette in both themes`() {
        assertTrue(contrastRatio(DarkSliderInactiveTrack, Background) >= 3.0)
        assertTrue(contrastRatio(LightSliderInactiveTrack, LightBackground) >= 3.0)
        assertTrue(contrastRatio(Primary, Background) > contrastRatio(DarkSliderInactiveTrack, Background))
        assertTrue(contrastRatio(Primary, LightBackground) > contrastRatio(LightSliderInactiveTrack, LightBackground))
    }
}
