package com.finnvek.knittools.ui.navigation

import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BottomNavigationLabelFitTest {
    @Test
    fun `shared label size stops at the readable minimum when the layout needs more space`() {
        val measuredSizes = mutableListOf<Float>()

        val result =
            sharedBottomNavigationLabelFontSize(
                maxFontSize = 13.sp,
                step = 0.5.sp,
                allLabelsFit = { candidate ->
                    measuredSizes += candidate.value
                    candidate <= 5.5.sp
                },
            )

        assertNull(result)
        assertEquals(listOf(13f, 12.5f, 12f, 11.5f, 11f), measuredSizes)
    }

    @Test
    fun `shared label size prefers the largest readable size that fits`() {
        assertEquals(12.sp, sharedBottomNavigationLabelFontSize(13.sp, 0.5.sp) { it.value <= 12f })
    }
}
