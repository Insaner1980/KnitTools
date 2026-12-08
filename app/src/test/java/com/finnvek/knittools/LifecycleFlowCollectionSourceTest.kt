package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LifecycleFlowCollectionSourceTest {
    @Test
    fun `UI-tapahtumavirrat kerataan vain kaynnissa olevan elinkaaren aikana`() {
        val collector = ProjectSourceFiles.read(LIFECYCLE_COLLECTOR)

        assertTrue(collector.contains("lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED)"))
        assertTrue(collector.contains("flow.collect"))

        FLOW_CONSUMERS.forEach { path ->
            val source = ProjectSourceFiles.read(path)

            assertTrue("Lifecycle-kerain puuttuu tiedostosta $path", source.contains("CollectWithLifecycleEffect("))
            assertFalse("Suora Flow-kerays jai tiedostoon $path", source.contains(".collect {"))
        }
    }

    @Test
    fun `library delete failures are not replayed by a new composition`() {
        DELETE_ERROR_CONSUMERS.forEach { (path, condition) ->
            val source = ProjectSourceFiles.read(path)

            assertTrue(
                "Vanha virhetunniste voidaan toistaa tiedostossa $path",
                source.filterNot(Char::isWhitespace).contains(condition.filterNot(Char::isWhitespace)),
            )
        }
    }

    private companion object {
        private const val LIFECYCLE_COLLECTOR =
            "app/src/main/java/com/finnvek/knittools/ui/components/CollectWithLifecycleEffect.kt"
        private val FLOW_CONSUMERS =
            listOf(
                "app/src/main/java/com/finnvek/knittools/ui/components/ProPromptSheet.kt",
                "app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt",
                "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/WebPatternEditorScreen.kt",
                "app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListScreen.kt",
                "app/src/main/java/com/finnvek/knittools/ui/screens/settings/SettingsScreen.kt",
            )
        private val DELETE_ERROR_CONSUMERS =
            mapOf(
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/AllPhotosScreen.kt" to
                    "LibraryErrorSnackbarEffect(state.deleteErrorId, actions.deliverDeleteError,",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/MyYarnScreen.kt" to
                    "LibraryErrorSnackbarEffect(state.deleteErrorId, actions.deliverDeleteError,",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/SavedPatternDetailScreen.kt" to
                    "LibraryErrorSnackbarEffect(deleteErrorId, deliverDeleteError,",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/SavedPatternsScreen.kt" to
                    "LibraryErrorSnackbarEffect(state.deleteErrorId, actions.deliverDeleteError,",
            )
    }
}
