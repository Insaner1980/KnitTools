package com.finnvek.knittools.ui.theme

import androidx.compose.ui.graphics.compositeOver
import com.finnvek.knittools.ui.components.PROJECT_PROGRESS_TRACK_ALPHA
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectListContrastTest {
    @Test
    fun `progress fill clears the graphical contrast minimum against its track`() {
        val darkContainers = listOf(SurfaceHigh, ActionContainer, Primary.copy(alpha = 0.07f).compositeOver(Background))
        val lightContainers =
            listOf(LightCardContainer, LightActionContainer, Primary.copy(alpha = 0.07f).compositeOver(LightBackground))
        darkContainers.forEach { container ->
            val track = TextPrimary.copy(alpha = PROJECT_PROGRESS_TRACK_ALPHA).compositeOver(container)
            assertTrue(contrastRatio(PrimaryReadable, track) >= MINIMUM_GRAPHICAL_CONTRAST)
        }
        lightContainers.forEach { container ->
            val track = LightTextPrimary.copy(alpha = PROJECT_PROGRESS_TRACK_ALPHA).compositeOver(container)
            assertTrue(contrastRatio(LightPrimaryReadable, track) >= MINIMUM_GRAPHICAL_CONTRAST)
        }
    }

    @Test
    fun `readable accent supports small text on background and buttons`() {
        listOf(Background, Surface, SurfaceHigh, SurfaceHighest, ActionContainer).forEach {
            assertTrue(contrastRatio(PrimaryReadable, it) >= 4.5)
        }
        listOf(LightBackground, LightSurface, LightSurfaceHigh, LightActionContainer).forEach {
            assertTrue(
                contrastRatio(LightPrimaryReadable, it) >= 4.5,
            )
        }
    }

    @Test
    fun `hub title accents meet the standard text contrast on both card colors`() {
        // titleLarge uses 22 sp semibold, so apply the standard text threshold.
        listOf(LightExtendedColors, DarkExtendedColors).forEach { colors ->
            TitleAccent.entries.forEach { role ->
                val ratio = contrastRatio(colors.titleAccent(role), colors.cardContainer)
                assertTrue("$role title contrast is $ratio on ${colors.cardContainer}", ratio >= 4.5)
            }
        }
    }

    @Test
    fun selectedSegmentHasReadableTextAndAnOutlineAgainstBothTracks() {
        assertTrue(contrastRatio(OnPrimary, Primary) >= 4.5)
        listOf(KnitToolsDarkColorScheme, KnitToolsLightColorScheme).forEach { scheme ->
            assertTrue(contrastRatio(scheme.onSurfaceVariant, scheme.surfaceVariant) >= 4.5)
            assertTrue(contrastRatio(scheme.onSurface, scheme.surfaceVariant) >= MINIMUM_GRAPHICAL_CONTRAST)
            assertTrue(contrastRatio(scheme.onSurface, scheme.primary) >= MINIMUM_GRAPHICAL_CONTRAST)
        }
    }

    private companion object {
        const val MINIMUM_GRAPHICAL_CONTRAST = 3.0
    }
}
