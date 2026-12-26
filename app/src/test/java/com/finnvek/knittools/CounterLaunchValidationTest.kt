package com.finnvek.knittools

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.BadParcelableException
import com.finnvek.knittools.data.storage.CounterLaunchTokenStore
import com.finnvek.knittools.ui.navigation.CounterLaunchIntentData
import com.finnvek.knittools.ui.navigation.CounterLaunchRequest
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Assert.assertNull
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
    fun `missing counter intent data clears the saved activity attempt`() =
        runTest {
            val validation = CounterLaunchValidation()
            val context = mockk<Context>()
            val unreadable = mockk<Intent>()
            every { unreadable.getBooleanExtra(EXTRA_OPEN_COUNTER, false) } throws BadParcelableException("bad extras")
            val invalidIntents =
                listOf(
                    null,
                    unreadable,
                    counterIntent("launch", opensCounter = false),
                    counterIntent(null),
                    counterIntent(" "),
                )

            for (intent in invalidIntents) {
                validation.activityAttempt = "prior-attempt"
                val request = validation.requestFrom(intent, context, dispatcher, null)
                assertTrue(request.isCompleted)
                assertNull(request.await())
                assertNull(validation.activityAttempt)
            }
        }

    @Test
    fun `handled launch ID returns without reading token storage`() =
        runTest {
            val validation = CounterLaunchValidation()
            val intent = counterIntent("handled")
            val request = validation.requestFrom(intent, mockk<Context>(), dispatcher, "handled")
            assertTrue(request.isCompleted)
            assertNull(request.await())
        }

    @Test
    fun `issued intent can resume its saved activity attempt and project`() =
        runTest {
            val context = counterTokenContext()
            val launchId = requireNotNull(CounterLaunchTokenStore.issueLaunchId(context))
            val intent = counterIntent(launchId, projectId = 24L)
            val validation = CounterLaunchValidation()
            val expected = CounterLaunchRequest(requestId = launchId, projectId = 24L)

            assertEquals(expected, validation.requestFrom(intent, context, dispatcher, null).await())
            val savedAttempt = requireNotNull(validation.activityAttempt)
            val resumed = CounterLaunchValidation().apply { activityAttempt = savedAttempt }
            assertEquals(expected, resumed.requestFrom(intent, context, dispatcher, null).await())

            val differentProject = CounterLaunchValidation().apply { activityAttempt = savedAttempt }
            val mismatchedIntent = counterIntent(launchId, projectId = 25L)
            assertNull(differentProject.requestFrom(mismatchedIntent, context, dispatcher, null).await())

            val noProjectId = requireNotNull(CounterLaunchTokenStore.issueLaunchId(context))
            assertEquals(
                CounterLaunchRequest(requestId = noProjectId),
                validation.requestFrom(counterIntent(noProjectId, projectId = -1L), context, dispatcher, null).await(),
            )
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

    private fun counterIntent(
        launchId: String?,
        projectId: Long = 0L,
        opensCounter: Boolean = true,
    ): Intent =
        mockk<Intent>().also { intent ->
            every { intent.getStringExtra(EXTRA_COUNTER_LAUNCH_ID) } returns launchId
            every { intent.getBooleanExtra(EXTRA_OPEN_COUNTER, false) } returns opensCounter
            every { intent.getLongExtra(EXTRA_PROJECT_ID, 0L) } returns projectId
        }

    private fun counterTokenContext(): Context {
        val context = mockk<Context>()
        val preferences = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>()
        var storedTokens: String? = null
        every { context.applicationContext } returns context
        every { context.getSharedPreferences("counter_launch_tokens", Context.MODE_PRIVATE) } returns preferences
        every { preferences.getString("launch_ids", null) } answers { storedTokens }
        every { preferences.edit() } returns editor
        every { editor.putString("launch_ids", any()) } answers {
            storedTokens = secondArg()
            editor
        }
        every { editor.commit() } returns true
        return context
    }
}
