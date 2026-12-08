package com.finnvek.knittools

import com.finnvek.knittools.ui.navigation.CounterLaunchIntentData
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CounterLaunchValidationTest {
    @Test
    fun `a recreated activity can claim the validated request without consuming the token twice`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val validation = CounterLaunchValidation()
                val data = CounterLaunchIntentData(shouldOpenCounter = true, projectId = 24L, launchId = "test-launch")
                var consumed = 0
                val oldActivity =
                    launch(start = CoroutineStart.UNDISPATCHED) {
                        validation.validate(data, dispatcher) {
                            consumed++
                            true
                        }
                    }
                oldActivity.cancel()
                runCurrent()

                assertTrue(
                    validation.validate(data, dispatcher) { error("Token consumed twice") }.isTrustedCounterLaunch,
                )
                assertFalse(
                    validation.validate(data.copy(projectId = 25L), dispatcher) { false }.isTrustedCounterLaunch,
                )
                assertEquals(1, consumed)
            } finally {
                Dispatchers.resetMain()
            }
        }
}
