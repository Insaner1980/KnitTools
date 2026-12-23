package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DispatcherDisciplineSourceTest {
    @Test
    fun `blocking storage work is dispatched away from main`() {
        val app = ProjectSourceFiles.read(APP)
        val activity = ProjectSourceFiles.read(MAIN_ACTIVITY)
        val picker = ProjectSourceFiles.read(PATTERN_PICKER)
        val imageImportViewModel = ProjectSourceFiles.read(PATTERN_IMAGE_IMPORT_VIEW_MODEL)
        val repository = ProjectSourceFiles.read(SAVED_PATTERN_REPOSITORY)

        assertTrue(app.contains("applicationScope.launch(ioDispatcher)"))
        assertTrue(activity.contains("withContext(ioDispatcher)"))
        assertFalse(picker.contains("PatternDocumentStorage("))
        assertFalse(picker.contains("contentResolver"))
        val createCapture =
            imageImportViewModel
                .substringAfter("suspend fun createCameraCaptureTarget(")
                .substringBefore("fun discardCameraCapture(")
        assertTrue(
            createCapture.indexOf("withContext(ioDispatcher)") in
                0 until createCapture.indexOf("storage.createCaptureImageFile(context, projectId, sessionId)"),
        )
        val availabilityCheck =
            repository
                .substringAfter("suspend fun isLocalPdfAvailable(")
                .substringBefore("suspend fun save(")
        assertTrue(availabilityCheck.contains("return withContext(ioDispatcher)"))
        assertTrue(availabilityCheck.contains("PdfPageRenderer.open(context, uri)"))
    }

    @Test
    fun `viewmodel cleanup uses the owned application scope`() {
        val dispatchers = ProjectSourceFiles.read(DISPATCHERS_MODULE)
        val counterViewModel = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val notesViewModel = ProjectSourceFiles.read(NOTES_VIEW_MODEL)

        assertTrue(dispatchers.contains("annotation class ApplicationScope"))
        assertTrue(dispatchers.contains("fun provideApplicationScope(): CoroutineScope"))
        listOf(counterViewModel, notesViewModel).forEach { source ->
            assertTrue(source.contains("@param:ApplicationScope private val applicationScope: CoroutineScope"))
            assertTrue(source.contains("applicationScope.launch"))
            assertFalse(source.contains("CoroutineScope(ioDispatcher + NonCancellable)"))
        }
    }

    private companion object {
        const val APP = "app/src/main/java/com/finnvek/knittools/App.kt"
        const val MAIN_ACTIVITY = "app/src/main/java/com/finnvek/knittools/MainActivity.kt"
        const val PATTERN_PICKER =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternPickerSheet.kt"
        const val PATTERN_IMAGE_IMPORT_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModel.kt"
        const val SAVED_PATTERN_REPOSITORY =
            "app/src/main/java/com/finnvek/knittools/repository/SavedPatternRepository.kt"
        const val DISPATCHERS_MODULE = "app/src/main/java/com/finnvek/knittools/di/DispatchersModule.kt"
        const val COUNTER_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt"
        const val NOTES_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModel.kt"
    }
}
