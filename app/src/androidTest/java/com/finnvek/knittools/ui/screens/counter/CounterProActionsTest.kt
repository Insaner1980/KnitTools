package com.finnvek.knittools.ui.screens.counter

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.ProjectCounterDraft
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.pro.ProActionAccess
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.components.proMarkerDescription
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class CounterProActionsTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun requirePolicyProfile() {
        assumeTrue(ProPolicyTestControl.isActive)
    }

    @Test
    fun repeatDiscoveryRequestsHelpAndDisappearsWhenTrialAllowsIt() {
        val state = mutableStateOf(sheetState())
        var requests = 0
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                ProjectActionsBottomSheet(state.value, callbacks(onSecondary = { requests++ }))
            }
        }
        compose.onNodeWithText(context.getString(R.string.pro_repeat_counter_row)).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.runOnIdle { state.value = state.value.copy(proState = ProState(status = ProStatus.TRIAL_ACTIVE)) }
        compose.onNodeWithText(context.getString(R.string.pro_repeat_counter_row)).assertDoesNotExist()
    }

    @Test
    fun unknownAccessKeepsCreationAndPinActionsDisabled() {
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                ProjectActionsBottomSheet(sheetState().copy(proAccessReady = false), callbacks())
            }
        }
        compose.onNodeWithText(context.getString(R.string.add_counter)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.widget_add_row)).assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.pro_repeat_counter_row)).assertDoesNotExist()
    }

    @Test
    fun knownTrialKeepsExistingAddActionUsableWhileMarkerStateLoads() {
        var requests = 0
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                ProjectActionsBottomSheet(
                    sheetState().copy(proState = ProState(status = ProStatus.TRIAL_ACTIVE), proAccessReady = false),
                    callbacks(onAddCounter = { requests++ }),
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.add_counter)).assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.onNodeWithText(context.getString(R.string.widget_add_row)).assertIsNotEnabled()
    }

    @Test
    fun reminderMarkerIsMergedIntoTheAddAction() {
        var requests = 0
        var description = ""
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                description = requireNotNull(proMarkerDescription(ProActionAccess.Trial))
                RemindersSheet(
                    reminders = emptyList(),
                    currentRow = 0,
                    proState = ProState(status = ProStatus.TRIAL_ACTIVE),
                    proAccessReady = true,
                    onAdd = { requests++ },
                    onEdit = {},
                    onDelete = {},
                    onDismiss = {},
                )
            }
        }
        compose.waitForIdle()
        compose
            .onNode(hasText(context.getString(R.string.project_overview_add)) and hasContentDescription(description))
            .assertExists()
            .performClick()
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun lockedShapingAndRepeatSectionRemainDiscoverableAndRequestPro() {
        var requests = 0
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                AddCounterDialog(
                    onSave = {},
                    onDismiss = {},
                    proState = ProState(),
                    proAccessReady = true,
                    onProRequired = { requests++ },
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.shaping)).performClick()
        compose.runOnIdle { assertEquals(1, requests) }
        compose.onNodeWithText(context.getString(R.string.repeat_section)).performClick()
        compose.runOnIdle { assertEquals(2, requests) }
    }

    @Test
    fun expiredTrialKeepsSaveUsableAndUnknownAccessDisablesIt() {
        val pro = mutableStateOf(ProState(status = ProStatus.TRIAL_ACTIVE))
        val ready = mutableStateOf(true)
        var saved: ProjectCounterDraft? = null
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                AddCounterDialog(
                    onSave = { saved = it },
                    onDismiss = {},
                    proState = pro.value,
                    proAccessReady = ready.value,
                    onProRequired = {},
                )
            }
        }
        compose.onAllNodes(hasSetTextAction())[0].performTextReplacement("Sleeve")
        compose.runOnIdle { pro.value = ProState() }
        val save = compose.onNodeWithText(context.getString(R.string.save))
        save.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals("Sleeve", saved?.name)
            ready.value = false
        }
        save.assertIsNotEnabled()
    }

    @Test
    fun trialRepeatActionStartsWithTheRepeatingCounterFields() {
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                AddCounterDialog(
                    onSave = {},
                    onDismiss = {},
                    proState = ProState(status = ProStatus.TRIAL_ACTIVE),
                    proAccessReady = true,
                    onProRequired = {},
                    initialCounterType = ProjectCounterType.REPEATING,
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.repeat_every)).assertIsDisplayed()
    }

    @Test
    fun linkSwitchHasOneNamedTargetAndRepeatSectionIgnoresHiddenStep() {
        var saved: ProjectCounterDraft? = null
        compose.setContent {
            KnitToolsTheme(isDarkTheme = false) {
                AddCounterDialog(
                    onSave = { saved = it },
                    onDismiss = {},
                    proState = ProState(status = ProStatus.TRIAL_ACTIVE),
                    proAccessReady = true,
                    onProRequired = { error("Trial should allow repeat sections") },
                )
            }
        }
        val fields = compose.onAllNodes(hasSetTextAction())
        val save = compose.onNodeWithText(context.getString(R.string.save))
        fields[0].performTextReplacement("Sleeve")
        fields[1].performScrollTo().performTextReplacement("-2")
        compose.onNodeWithText(context.getString(R.string.yarn_usage_nonnegative)).assertExists()
        save.assertIsNotEnabled()
        fields[1].performTextReplacement("0")
        save.assertIsEnabled()
        val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        val label = hasText(context.getString(R.string.linked_counter))
        val description = hasText(context.getString(R.string.linked_counter_description))
        compose.onNode(switch).assertExists()
        val link = compose.onNode(switch and label and description)
        link.performScrollTo().assertIsOff().performClick()
        link.assertIsOn()
        fields[3].performScrollTo().performTextReplacement("")
        save.assertIsNotEnabled()
        compose.onNodeWithText(context.getString(R.string.repeat_section)).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.step_size)).assertDoesNotExist()
        link.assertIsOff().assertIsNotEnabled()
        // Pelkkä käynti kerrosjaksossa ei saa kadottaa tehtyä valintaa.
        compose.onNodeWithText(context.getString(R.string.count_up)).performScrollTo().performClick()
        link.performScrollTo().assertIsOn()
        compose.onNodeWithText(context.getString(R.string.repeat_section)).performScrollTo().performClick()
        fields[1].performScrollTo().performTextReplacement("2")
        fields[2].performScrollTo().performTextReplacement("5")
        fields[3].performScrollTo().performTextReplacement("3")
        save.assertIsEnabled().performClick()
        compose.runOnIdle {
            val draft = requireNotNull(saved)
            assertEquals(ProjectCounterType.REPEAT_SECTION, draft.counterType)
            assertEquals(1, draft.stepSize)
            assertEquals(false, draft.linkedToMainCounter)
            assertEquals(3, draft.totalRepeats)
        }
    }

    private fun sheetState() =
        ProjectActionsSheetState(
            projectId = 7L,
            projectName = "Sample",
            craftType = CraftType.KNITTING,
            photoUri = null,
            projectCounterCount = 0,
            stitchTrackingEnabled = false,
            stitchCount = null,
            proState = ProState(),
            proAccessReady = true,
            secondaryCounterUsed = false,
            isWorkSessionActiveForProject = false,
            isCompleted = false,
        )

    private fun callbacks(
        onSecondary: () -> Unit = {},
        onAddCounter: () -> Unit = {},
    ) = ProjectActionsSheetCallbacks(
        onDismiss = {},
        onOpenOverview = {},
        onOpenCountersList = {},
        onOpenAddCounter = onAddCounter,
        onToggleStitchTracking = {},
        onOpenStitchCount = {},
        onStartWorkSession = {},
        onStopWorkSession = {},
        onShowResetDialog = {},
        onOpenSecondary = onSecondary,
    )
}
