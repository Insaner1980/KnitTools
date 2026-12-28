package com.finnvek.knittools.repository

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadingLinePersistenceSourceTest {
    @Test
    fun `project document dao has focused viewer state update query`() {
        val dao = ProjectSourceFiles.read(DAO)

        val declaration = "suspend fun updateViewerState("
        assertTrue(dao.contains(declaration))
        val query = dao.substringBefore(declaration).substringAfterLast("@Query(")
        assertTrue(query.contains("UPDATE project_documents SET"))
        assertTrue(query.contains("readingLineEnabled = :readingLineEnabled,"))
        assertTrue(query.contains("readingLineYFraction = :readingLineYFraction,"))
        assertTrue(query.contains("WHERE id = :documentId AND projectId = :projectId"))
    }

    @Test
    fun `counter ui state carries reading line fields from observed active document`() {
        val viewModel = ProjectSourceFiles.read(VIEW_MODEL)

        assertTrue(viewModel.contains("val readingLineEnabled: Boolean = false"))
        assertTrue(viewModel.contains("val readingLineYFraction: Float = DEFAULT_READING_LINE_Y_FRACTION"))
        assertTrue(viewModel.contains("readingLineEnabled = activeDocument?.readingLineEnabled ?: false"))
        assertTrue(viewModel.contains("activeDocument?.readingLineYFraction ?: DEFAULT_READING_LINE_Y_FRACTION"))
    }

    private companion object {
        const val DAO = "app/src/main/java/com/finnvek/knittools/data/local/ProjectDocumentDao.kt"
        const val VIEW_MODEL = "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt"
    }
}
