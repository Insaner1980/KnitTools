package com.finnvek.knittools.ui.components

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Valittu tila näyttää samalta kaikkialla: tasainen oranssi valinta, himmeä valitsematon. */
class SelectionStateSourceTest {
    @Test
    fun `selected segment is flat primary like other orange buttons`() {
        val toggle = ProjectSourceFiles.read(SEGMENTED_TOGGLE)

        assertTrue(toggle.contains("val primary = MaterialTheme.colorScheme.primary"))
        val selected = toggle.substringAfter("isSelected -> {").substringBefore("}").trim()
        val expected = "Modifier.background(primary).border(1.5.dp, MaterialTheme.colorScheme.onSurface, shape)"
        assertTrue(selected == expected)
        assertFalse(toggle.contains("Brush.linearGradient("))
    }

    private companion object {
        const val SEGMENTED_TOGGLE = "app/src/main/java/com/finnvek/knittools/ui/components/SegmentedToggle.kt"
    }
}
