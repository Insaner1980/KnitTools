package com.finnvek.knittools.ui

import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.unit.Dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

// Dedicated device tests must measure the dialog, which has its own window.
internal fun SemanticsNodeInteraction.assertDialogLayout(
    fontScale: Float,
    maxWidth: Dp? = null,
) {
    val layout = fetchSemanticsNode().layoutInfo
    val density = layout.density
    assertEquals("Effective dialog font scale", fontScale, density.fontScale, 0.01f)
    if (maxWidth != null) {
        val root = layout.coordinates.findRootCoordinates()
        val width = root.size.width
        val limit = with(density) { maxWidth.roundToPx() }
        assertTrue("Expected a dialog window at most $maxWidth wide, got $width px at $density", width in 1..limit)
    }
}
