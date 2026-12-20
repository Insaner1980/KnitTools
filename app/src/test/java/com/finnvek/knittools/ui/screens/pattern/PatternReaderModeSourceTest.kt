package com.finnvek.knittools.ui.screens.pattern

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternReaderModeSourceTest {
    @Test
    fun `downloaded pdf can be opened or shared straight into the app`() {
        val manifest = ProjectSourceFiles.read(MANIFEST)
        val pdfFilters =
            manifest
                .blockBetween("android:name=\".MainActivity\"", "</activity>")
                .split("</intent-filter>")
                .filter { it.contains("android:mimeType=\"application/pdf\"") }
        val viewFilter = pdfFilters.single { it.contains("android:name=\"android.intent.action.VIEW\"") }
        val sendFilter = pdfFilters.single { it.contains("android:name=\"android.intent.action.SEND\"") }

        assertTrue(viewFilter.contains("android:scheme=\"content\""))
        assertFalse(viewFilter.contains("android.intent.action.SEND"))
        assertFalse(sendFilter.contains("android:scheme="))
    }

    @Test
    fun `reader shows annotation tools only in markup mode`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER)

        // Lukutilassa ohje täyttää näytön; tasot ja vienti ovat valikossa.
        assertTrue(viewer.contains("if (state.patternUri != null && state.annotationMode && annotationPageMatches)"))
        assertTrue(viewer.contains("R.string.pattern_mark_up"))
        assertTrue(viewer.contains("PatternAnnotationLayersSheet("))
        val contentMarker = "private fun PatternViewerContent("
        assertTrue(viewer.contains(contentMarker))
        assertFalse(viewer.substringAfter(contentMarker).contains("PatternAnnotationLayerPanel("))
    }

    @Test
    fun `bookmarks live in the bottom bar instead of the overflow menu`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER)
        val bottomBar = ProjectSourceFiles.read(PATTERN_VIEWER_BOTTOM_BAR)
        val overflowMenu =
            viewer
                .blockBetween("private fun PatternViewerOverflowMenu(", "private fun PatternReadingLineMenuItem(")

        assertFalse(overflowMenu.contains("R.string.pattern_bookmarks"))
        assertTrue(viewer.contains("onOpenBookmarks = {"))
        assertTrue(bottomBar.contains("onClick = actions.onOpenBookmarks"))
    }

    @Test
    fun `mark up is offered only after the page has been rendered`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER)

        assertTrue(viewer.contains("val canAnnotate: Boolean get() = rendererError == null && renderedBitmap != null"))
        assertFalse(viewer.contains("canAnnotate = patternUri != null && renderState.rendererError == null"))
    }

    private companion object {
        const val MANIFEST = "app/src/main/AndroidManifest.xml"
        const val PATTERN_VIEWER =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerScreen.kt"
        const val PATTERN_VIEWER_BOTTOM_BAR =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerBottomBar.kt"
    }
}
