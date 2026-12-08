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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CounterLaunchValidationTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a recreated activity can claim the validated request without consuming the token twice`() =
        runTest {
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
        }

    @Test
    fun `a non-counter request or missing launch ID clears the previous validation`() =
        runTest {
            val validation = CounterLaunchValidation()
            val original = CounterLaunchIntentData(shouldOpenCounter = true, projectId = 24L, launchId = "original")
            val incomplete =
                listOf(
                    original.copy(shouldOpenCounter = false),
                    original.copy(launchId = null),
                    original.copy(launchId = ""),
                    original.copy(launchId = "   "),
                )
            for (request in incomplete) {
                validation.clear()
                assertTrue(validation.validateAsync(original, dispatcher) { true }.await().isTrustedCounterLaunch)
                val skipped = validation.validateAsync(request, dispatcher) { error("Unexpected token consumption") }
                assertEquals(request, skipped.await())
                assertFalse(validation.validateAsync(original, dispatcher) { false }.await().isTrustedCounterLaunch)
            }
        }

    @Test
    fun `a different launch ID is validated even for the same project`() =
        runTest {
            val validation = CounterLaunchValidation()
            val first = CounterLaunchIntentData(shouldOpenCounter = true, projectId = 24L, launchId = "first")
            val second = first.copy(launchId = "second")
            val tokens = mutableListOf<String?>()
            val consume: (String?) -> Boolean = { id ->
                tokens.add(id)
                id == first.launchId
            }

            assertTrue(validation.validateAsync(first, dispatcher, consume).await().isTrustedCounterLaunch)
            assertFalse(validation.validateAsync(second, dispatcher, consume).await().isTrustedCounterLaunch)
            assertEquals(listOf("first", "second"), tokens)
        }
}
