package com.finnvek.knittools.ui.screens.counter

import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.domain.model.ProjectYarnNote
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.repository.ProjectYarnNoteEditResult
import com.finnvek.knittools.repository.ProjectYarnNoteRepository
import com.finnvek.knittools.repository.RoomCounterTestFixture
import com.finnvek.knittools.repository.auditDatabase
import com.finnvek.knittools.ui.components.rememberSaveableText
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProjectYarnNoteCreationRestoreTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun longDraftSurvivesActivityRecreation() {
        lateinit var field: MutableState<String>
        val content: @Composable () -> Unit = {
            val current = rememberSaveableText()
            SideEffect { field = current }
        }
        compose.runOnUiThread { compose.activity.setContent(content = content) }
        val large = "a".repeat(524_289)
        compose.runOnIdle { field.value = large }
        compose.activityRule.scenario.recreate()
        compose.runOnUiThread { compose.activity.setContent(content = content) }
        compose.runOnIdle { assertTrue(field.value == large) }
    }

    @Test
    fun oversizedNoteDoesNotGrowTheSavedForm() {
        val registry = SaveableStateRegistry(null) { true }
        var submitted = ""
        compose.setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                KnitToolsTheme(isDarkTheme = false) {
                    ProjectYarnForm(onSave = { _, _, _, notes -> submitted = notes }, onCancel = {})
                }
            }
        }
        compose.onNodeWithTag("project-yarn-name").performTextReplacement("Synthetic wool")
        val sizeBefore = compose.runOnIdle { parcelSize(registry) }
        val longText = "wool ".repeat(2_000)
        compose.onNodeWithTag("project-yarn-notes").performTextReplacement(longText)
        val sizeAfter = compose.runOnIdle { parcelSize(registry) }
        assertTrue("Saved state grew from $sizeBefore to $sizeAfter bytes", sizeAfter <= sizeBefore + 1024)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.save)).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(longText, submitted) }
    }

    private fun parcelSize(registry: SaveableStateRegistry): Int {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeMap(registry.performSave())
            parcel.dataSize()
        } finally {
            parcel.recycle()
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun restoredFormWaitsForOriginalSaveAndClosesWithoutDuplicate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue(context.packageName == "com.finnvek.knittools.activepolicytest")
        val database = auditDatabase(context)
        try {
            runBlocking {
                val projectId = database.counterProjectDao().insert(CounterProjectEntity(name = "Synthetic project"))
                val fixture = RoomCounterTestFixture(database, context)
                val repository =
                    ProjectYarnNoteRepository(
                        database.projectYarnNoteDao(),
                        fixture.yarnCardRepository,
                        fixture.transactionRunner,
                        database.projectYarnUsageDao(),
                    )
                val allowWrite = CompletableDeferred<Unit>()
                var retained: Deferred<ProjectYarnNoteEditResult>? = null
                var attempts = 0
                val actions =
                    YarnManagementSheetActions(
                        onUnlinkYarn = {},
                        onAddYarn = {},
                        onSaveProjectYarnNote = { name, description, quantity, notes ->
                            attempts++
                            async {
                                allowWrite.await()
                                val id =
                                    repository.save(
                                        ProjectYarnNote(
                                            projectId = projectId,
                                            name = name,
                                            description = description,
                                            quantity = quantity,
                                            notes = notes,
                                        ),
                                    )
                                if (id > 0L) ProjectYarnNoteEditResult.Saved else ProjectYarnNoteEditResult.Failed
                            }.also { retained = it }
                        },
                        onDeleteProjectYarnNote = {},
                        onSaveProjectYarnNoteToMyYarn = {},
                        onDismiss = {},
                        pendingProjectYarnNoteCreation = { retained },
                        consumeProjectYarnNoteCreation = { if (retained === it) retained = null },
                    )
                val restoration = StateRestorationTester(compose)
                restoration.setContent {
                    KnitToolsTheme(isDarkTheme = false) {
                        YarnManagementSheet(emptyList(), emptyList(), ProState(), true, actions)
                    }
                }
                compose.onNodeWithText(context.getString(R.string.add_yarn_to_project)).performScrollTo().performClick()
                compose.onNodeWithTag("project-yarn-name").performTextReplacement("Synthetic wool")
                compose.onNodeWithText(context.getString(R.string.save)).assertIsDisplayed().performClick()
                restoration.emulateSavedInstanceStateRestore()
                compose.onNodeWithText(context.getString(R.string.cancel)).assertIsNotEnabled()
                val request =
                    compose.runOnIdle {
                        assertEquals(1, attempts)
                        checkNotNull(retained)
                    }
                assertFalse(request.isCancelled)
                assertTrue(repository.observeForProject(projectId).first().isEmpty())
                allowWrite.complete(Unit)
                assertEquals(ProjectYarnNoteEditResult.Saved, request.await())
                compose.onNodeWithTag("project-yarn-name").assertDoesNotExist()
                compose.runOnIdle {
                    assertEquals(1, attempts)
                    assertNull(retained)
                }
                assertEquals(listOf("Synthetic wool"), repository.observeForProject(projectId).first().map { it.name })
            }
        } finally {
            database.close()
        }
    }
}
