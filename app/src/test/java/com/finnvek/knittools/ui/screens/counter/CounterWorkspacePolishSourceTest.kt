package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterWorkspacePolishSourceTest {
    @Test
    fun `extra counters stack the name above the centered control row with visible overflow actions`() {
        val source = ProjectSourceFiles.read(MULTI_COUNTER_COMPONENTS)

        val nameBlock = source.substringAfter("fun CounterListItem(").substringBefore("CounterOverflowMenu(")
        assertTrue(nameBlock.contains("text = counter.name,"))
        assertTrue(nameBlock.contains("MaterialTheme.typography.counterExtraName"))
        assertFalse(nameBlock.contains("maxLines"))
        assertFalse(nameBlock.contains("TextOverflow.Ellipsis"))
        assertTrue(source.contains("textAlign = TextAlign.Center"))
        assertTrue(source.contains("Icons.Filled.MoreVert"))
        assertTrue(source.contains("contentDescription = stringResource(R.string.counter_actions, counterName)"))
        assertTrue(source.contains("CounterOverflowMenu("))
        assertFalse(source.contains("Kontekstivalikko pitkällä painalluksella"))
    }

    @Test
    fun `extra counter steppers use counter specific accessibility labels`() {
        val source = ProjectSourceFiles.read(MULTI_COUNTER_COMPONENTS)

        assertTrue(source.contains("R.string.counter_decrease_named"))
        assertTrue(source.contains("R.string.counter_increase_named"))
        assertTrue(source.contains("counter.name"))
    }

    @Test
    fun `section action and stitch tracker context stay lightweight but explicit`() {
        val workspace = ProjectSourceFiles.read(COUNTER_WORKSPACE_SECTIONS)
        val projectCards = ProjectSourceFiles.read(COUNTER_PROJECT_CONTENT_CARDS)
        val stitchCounter = ProjectSourceFiles.read(STITCH_COUNTER)

        val management = ProjectSourceFiles.read(COUNTER_MANAGEMENT_SHEET)
        assertTrue(management.contains("R.string.counter_main_role"))
        assertTrue(management.contains("state.projectCounters.forEach"))
        assertTrue(projectCards.contains("SectionLabel("))
        assertTrue(management.contains("onClick = onAdd"))
        assertTrue(management.contains("R.string.add_counter"))
        assertTrue(management.contains("ProMarker(access, filled = true)"))
        assertTrue(management.contains("Icons.Default.Add"))
        assertTrue(workspace.contains("R.string.stitch_tracker_label"))
        assertTrue(stitchCounter.contains("label: String"))
    }

    @Test
    fun `stitch tracker uses named actions and a large font layout`() {
        val stitchCounter = ProjectSourceFiles.read(STITCH_COUNTER)

        assertTrue(stitchCounter.contains("R.string.counter_decrease_named, label"))
        assertTrue(stitchCounter.contains("R.string.counter_increase_named, label"))
        assertTrue(stitchCounter.contains("LocalDensity.current.fontScale >= FontScaleThresholds.LARGE"))
        assertTrue(stitchCounter.contains("if (useLargeFontLayout)"))
        assertTrue(stitchCounter.contains("Column("))
    }

    private companion object {
        const val MULTI_COUNTER_COMPONENTS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/MultiCounterComponents.kt"
        const val COUNTER_MANAGEMENT_SHEET =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterManagementSheet.kt"
        const val COUNTER_WORKSPACE_SECTIONS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterWorkspaceSections.kt"
        const val COUNTER_PROJECT_CONTENT_CARDS =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterProjectContentCards.kt"
        const val STITCH_COUNTER =
            "app/src/main/java/com/finnvek/knittools/ui/components/StitchCounter.kt"
    }
}
