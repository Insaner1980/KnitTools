package com.finnvek.knittools.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.performTouchInput

internal fun SemanticsNodeInteraction.pinchZoomIn() =
    performTouchInput {
        down(0, center - Offset(40f, 0f))
        down(1, center + Offset(40f, 0f))
        for (distance in 50..100 step 10) {
            updatePointerTo(0, center - Offset(distance.toFloat(), 0f))
            updatePointerTo(1, center + Offset(distance.toFloat(), 0f))
            move()
        }
        up(0)
        up(1)
    }
