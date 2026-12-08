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
                        val pending =
                            validation.validateAsync(data, dispatcher) {
                                consumed++
                                true
                            }
                        pending.await()
                    }
                oldActivity.cancel()
                runCurrent()

                val restored = validation.validateAsync(data, dispatcher) { error("Token consumed twice") }
                assertTrue(restored.await().isTrustedCounterLaunch)
                val differentProject = validation.validateAsync(data.copy(projectId = 25L), dispatcher) { false }
                assertFalse(differentProject.await().isTrustedCounterLaunch)
                assertEquals(1, consumed)
            } finally {
                Dispatchers.resetMain()
            }
        }
}
