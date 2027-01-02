package com.finnvek.knittools.ui.screens.counter

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CounterEditorFormTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val settings = CounterSettings("Sock 1", 42, 120, 1, MainCounterLabelType.ROUNDS, null)
    private val sock = ProjectCounter(id = 19L, projectId = 7L, name = "Sock 2", count = 36)
    private val editor = mutableStateOf<CounterEditor?>(CounterEditor.Main(7L, settings))
    private val saved = mutableListOf<CounterSettings>()
    private val fields get() = compose.onAllNodes(hasSetTextAction())

    @Test
    fun draftFollowsItsOwnEditorThroughRestorationAndNeverAnotherCounter() {
        val restoration = showSheet()
        fields[1].performScrollTo().performTextReplacement("50")
        restoration.emulateSavedInstanceStateRestore()
        fields[0].assertTextContains("Sock 1")
        fields[1].assertTextContains("50")

        // Palautus, jossa lomake ei ollut enää auki: luonnos ei saa ilmestyä toiseen laskuriin.
        compose.runOnIdle { editor.value = CounterEditor.Extra(sock) }
        restoration.emulateSavedInstanceStateRestore()
        fields[0].assertTextContains("Sock 2")
        fields[1].assertTextContains("36")
        compose.runOnIdle { editor.value = CounterEditor.Main(7L, settings) }
        fields[1].assertTextContains("42")
    }

    @Test
    fun changeElsewhereKeepsTheDraftAndExplainsTheNextSave() {
        showSheet()
        fields[1].performScrollTo().performTextReplacement("50")
        compose.runOnIdle {
            editor.value =
                (editor.value as CounterEditor.Main).copy(original = settings.copy(count = 44), changedElsewhere = true)
        }
        compose.onNodeWithText(context.getString(R.string.counter_changed_elsewhere, "44")).assertIsDisplayed()
        fields[1].assertTextContains("50")
        compose.onNodeWithText(context.getString(R.string.save)).performClick()
        compose.runOnIdle { assertEquals(50, saved.single().count) }
    }

    @Test
    fun failedRenameFromTheCardKeepsTheTypedName() {
        val requests = mutableListOf<Pair<String, () -> Unit>>()
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                CounterListItem(sock, CounterItemActions({}, {}, { name, done -> requests += name to done }, {}, {}))
            }
        }
        compose.onNode(hasContentDescription(context.getString(R.string.counter_actions, "Sock 2"))).performClick()
        compose.onNodeWithText(context.getString(R.string.rename_counter)).performClick()
        fields[0].performTextReplacement("Left sock")
        compose.onNodeWithText(context.getString(R.string.save)).performClick()
        compose.runOnIdle { assertEquals("Left sock", requests.single().first) }
        compose.onNode(hasText("Left sock") and hasSetTextAction()).assertIsDisplayed()

        compose.runOnIdle { requests.single().second() }
        compose.onNodeWithText(context.getString(R.string.rename_counter_title)).assertDoesNotExist()
    }

    @Test
    fun lateRenameCannotCloseTheNextDialogOnTheSameCard() {
        var complete: (() -> Unit)? = null
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                CounterListItem(sock, CounterItemActions({}, {}, { _, done -> complete = done }, {}, {}))
            }
        }

        fun openRename() {
            compose.onNode(hasContentDescription(context.getString(R.string.counter_actions, "Sock 2"))).performClick()
            compose.onNodeWithText(context.getString(R.string.rename_counter)).performClick()
        }
        openRename()
        fields[0].performTextReplacement("First")
        compose.onNodeWithText(context.getString(R.string.save)).performClick()
        compose.onNodeWithText(context.getString(R.string.cancel)).performClick()
        openRename()
        fields[0].performTextReplacement("Second")
        compose.runOnIdle { requireNotNull(complete).invoke() }
        fields[0].assertTextContains("Second")
    }

    private fun showSheet(): StateRestorationTester =
        StateRestorationTester(compose).also { restoration ->
            restoration.setContent {
                val state = remember { CounterUiState(projectId = 7L, projectCounters = listOf(sock)) }
                KnitToolsTheme(isDarkTheme = false) {
                    CounterManagementSheet(
                        state = state,
                        editor = editor.value,
                        onEditorChange = { editor.value = it },
                        onEditMain = { _, edited -> saved += edited },
                        onEditExtra = { _, edited -> saved += edited },
                        onRename = { _, _ -> },
                        onAdd = {},
                        onDismiss = {},
                    )
                }
            }
        }
}
