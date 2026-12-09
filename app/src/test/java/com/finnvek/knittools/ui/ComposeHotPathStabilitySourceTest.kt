package com.finnvek.knittools.ui

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ComposeHotPathStabilitySourceTest {
    @Test
    fun `hot list state wrappers declare immutable contract`() {
        val projectList = ProjectSourceFiles.read(PROJECT_LIST_SCREEN)

        assertTrue(immutableStateDeclaration.containsMatchIn(projectList.codeOnly()))
    }

    @Test
    fun `immutable contract follows declarations through whitespace and other annotations`() {
        val declaration = "@Immutable/* documented */\r\ninternal @Other(3)\r\ndata class ProjectListContentState\r\n("
        assertTrue(immutableStateDeclaration.containsMatchIn(declaration.codeOnly()))
        val commentOnly = "/* @Immutable */ data class ProjectListContentState("
        assertFalse(immutableStateDeclaration.containsMatchIn(commentOnly.codeOnly()))
    }

    @Test
    fun `immutable annotation on an earlier class does not annotate the list state`() {
        val declarations = "@Immutable\nclass Other\n\ndata class ProjectListContentState(val count: Int)"
        assertFalse(immutableStateDeclaration.containsMatchIn(declarations.codeOnly()))
    }

    private companion object {
        val immutableStateDeclaration =
            Regex(
                """@Immutable\b\s+(?:(?:@[\w.]+(?:\([^)]*\))?|""" +
                    """public|internal|private|protected|final|expect|actual)\s+)*""" +
                    """data\s+class\s+ProjectListContentState\s*\(""",
            )

        private const val PROJECT_LIST_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListScreen.kt"
    }
}
