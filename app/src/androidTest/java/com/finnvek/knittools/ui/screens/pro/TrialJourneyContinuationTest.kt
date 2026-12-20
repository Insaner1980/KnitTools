package com.finnvek.knittools.ui.screens.pro

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.clickTrialText
import com.finnvek.knittools.pro.findTrialText
import com.finnvek.knittools.pro.waitForTrialUi
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in preview walkthrough. Existing projects, trial state and widgets are never reset. */
class TrialJourneyContinuationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun realActionFormsReturnToJourneyUntilClosed() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("trialJourneyPreview") == "true")
        check(context.packageName == "com.finnvek.knittools.onboardingpreview")
        val intent = Intent(context, MainActivity::class.java)
        val scenario = ActivityScenario.launch<MainActivity>(intent)
        try {
            ProPolicyTestControl.setPurchased(false)
            lateinit var coordinator: TrialJourneyCoordinator
            scenario.onActivity { coordinator = it.trialJourneyCoordinator }
            waitForTrialUi("An existing active trial and project are required") {
                var ready = false
                scenario.onActivity {
                    ready =
                        it.proManager.proState.value.status == ProStatus.TRIAL_ACTIVE &&
                        it.trialJourneyStateRepository.state.value
                            ?.latestActiveProject != null
                }
                ready
            }
            var actionsPending = false
            scenario.onActivity {
                val facts = checkNotNull(it.trialJourneyStateRepository.state.value)
                actionsPending = !facts.repeatCounterAdded && facts.projectsAdded == 0
            }
            assumeTrue(
                "Preview requires unfinished repeat-counter and project steps; existing data is preserved",
                actionsPending,
            )
            scenario.onActivity { coordinator.requestStartedJourney(fromOnboarding = true) }
            waitText(R.string.trial_started_screen_title)
            click(R.string.trial_action_counter)
            waitText(R.string.add_counter)
            waitText(R.string.repeating)
            waitForTrialUi(
                "Journey is hidden while its action is open",
            ) { !hasText(R.string.trial_started_screen_title) }
            assertFalse(hasText(R.string.trial_started_screen_title))
            assertTrue(coordinator.pending.value)
            click(R.string.cancel)
            waitText(R.string.trial_started_screen_title)

            click(R.string.trial_action_project)
            waitText(R.string.new_project_details_title)
            waitForTrialUi(
                "Journey is hidden while its action is open",
            ) { !hasText(R.string.trial_started_screen_title) }
            assertFalse(hasText(R.string.trial_started_screen_title))
            assertTrue(coordinator.pending.value)
            click(R.string.cancel)
            waitText(R.string.trial_started_screen_title)
            scenario.recreate()
            waitText(R.string.trial_started_screen_title)

            click(R.string.completed_close)
            waitForTrialUi("Explicit Close consumes the journey") { !coordinator.pending.value }
            scenario.recreate()
            waitForTrialUi("The restored screen is ready") {
                var ready = false
                scenario.onActivity { ready = it.fullyDrawnReporter.isFullyDrawnReported }
                ready && !hasText(R.string.trial_started_screen_title)
            }
            assertFalse(hasText(R.string.trial_started_screen_title))
        } finally {
            try {
                scenario.close()
            } finally {
                ProPolicyTestControl.reset()
            }
        }
    }

    private fun hasText(id: Int) = findText(context.getString(id)) != null

    private fun waitText(id: Int) = waitForTrialUi("Visible text: ${context.getString(id)}") { hasText(id) }

    private fun click(id: Int) = instrumentation.clickTrialText(context.getString(id))

    private fun findText(value: String) = instrumentation.findTrialText(value)
}
