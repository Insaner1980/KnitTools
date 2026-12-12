package com.finnvek.knittools.analytics

import android.app.ApplicationExitInfo
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.finnvek.knittools.App
import com.finnvek.knittools.data.datastore.PreferencesManager
import com.finnvek.knittools.data.datastore.PrivacyChoices
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.coroutines.ContinuationInterceptor

@OptIn(ExperimentalCoroutinesApi::class)
class CrashReportingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app = mockk<App>()
    private val marker = mockk<SharedPreferences>()
    private val editor = mockk<SharedPreferences.Editor>()
    private val preferences = mockk<PreferencesManager>()
    private val choices = MutableStateFlow<PrivacyChoices?>(PrivacyChoices(crash = true, crashGeneration = GRANT))
    private val client = mockk<FirebaseCrashlytics>(relaxed = true)
    private val reporting = CrashReporting()

    @Before
    fun setup() {
        every { app.getSharedPreferences("crash_reporting_storage", Context.MODE_PRIVATE) } returns marker
        every { marker.getString("prepared_generation", null) } returns null
        every { marker.edit() } returns editor
        every { editor.putString("prepared_generation", GRANT) } returns editor
        every { editor.commit() } returns true
        every { app.filesDir } returns folder.root
        every { app.preferencesManager } returns dagger.Lazy { preferences }
        every { preferences.privacyChoices } returns choices
        mockkStatic(FirebaseApp::class, FirebaseCrashlytics::class, Log::class)
        every { Log.w("CrashReporting", any<String>()) } returns 0
        every { FirebaseApp.initializeApp(app) } returns mockk()
        every { FirebaseCrashlytics.getInstance() } returns client
    }

    @After
    fun tearDown() {
        unmockkStatic(FirebaseApp::class, FirebaseCrashlytics::class, Log::class)
    }

    @Test
    fun `a grant prepares only crash storage and cannot tag a second grant in this process`() =
        runTest {
            val old = folder.newFolder(".crashlytics.v3")
            old.resolve("report").writeText("old")
            val sessions = folder.newFolder("datastore", "firebaseSessions")
            val other = folder.newFile("datastore/other.preferences_pb")
            reporting.applyConsent(app, null)
            verify(exactly = 0) { FirebaseApp.initializeApp(any()) }
            assertTrue(old.exists())

            reporting.applyConsent(app, GRANT)
            reporting.applyConsent(app, GRANT)
            assertFalse(old.exists())
            assertFalse(sessions.exists())
            assertTrue(other.exists())
            assertEquals(GRANT, reporting.captureGeneration)
            reporting.applyConsent(app, null)
            assertNull(reporting.captureGeneration)
            reporting.applyConsent(app, GRANT)
            assertEquals(GRANT, reporting.captureGeneration)
            choices.value = PrivacyChoices(crash = true, crashGeneration = "another grant")
            reporting.applyConsent(app, "another grant")
            reporting.applyConsent(app, "another grant")
            assertNull(reporting.captureGeneration)
            verify(exactly = 1) { FirebaseApp.initializeApp(app) }
            verify(exactly = 2) { client.setCrashlyticsCollectionEnabled(true) }
            verify(exactly = 2) { client.setCrashlyticsCollectionEnabled(false) }
        }

    @Test
    fun `one revocation retries past three failures with diagnostic tagging blocked`() =
        runTest {
            val ioDispatcher = StandardTestDispatcher(testScheduler)
            every { app.ioDispatcher } returns ioDispatcher
            every { preferences.privacyChoices } returns
                choices.onStart { assertSame(ioDispatcher, currentCoroutineContext()[ContinuationInterceptor]) }
            var attempts = 0
            every { client.setCrashlyticsCollectionEnabled(false) } answers {
                assertNull(reporting.captureGeneration)
                if (++attempts <= 3) throw IllegalStateException("Could not disable collection yet")
            }
            backgroundScope.launch { reporting.observeConsent(app) }
            runCurrent()
            choices.value = PrivacyChoices(crash = false)
            runCurrent()
            assertEquals(1, attempts)
            advanceTimeBy(60_000L)
            runCurrent()

            assertEquals(4, attempts)
            assertNull(reporting.captureGeneration)
            verify(exactly = 1) { client.setCrashlyticsCollectionEnabled(true) }
        }

    @Test
    fun `restored consent and observer cancellation stop pending disable retries`() =
        runTest {
            every { app.ioDispatcher } returns StandardTestDispatcher(testScheduler)
            every { client.setCrashlyticsCollectionEnabled(false) } throws IllegalStateException("Unavailable")
            val observer = backgroundScope.launch { reporting.observeConsent(app) }
            runCurrent()
            val grant = choices.value
            choices.value = null
            runCurrent()
            assertNull(reporting.captureGeneration)
            choices.value = grant
            runCurrent()
            advanceTimeBy(60_000L)
            assertEquals(GRANT, reporting.captureGeneration)
            verify(exactly = 1) { client.setCrashlyticsCollectionEnabled(false) }

            choices.value = PrivacyChoices(crash = true, crashGeneration = "replacement")
            runCurrent()
            assertNull(reporting.captureGeneration)
            observer.cancelAndJoin()
            advanceTimeBy(60_000L)
            verify(exactly = 2) { client.setCrashlyticsCollectionEnabled(false) }
            verify(exactly = 2) { client.setCrashlyticsCollectionEnabled(true) }
        }

    @Test
    fun `revocation disables the SDK following an unsuccessful enable response`() =
        runTest {
            val enableFailure = IllegalStateException("Enable response failed")
            every { client.setCrashlyticsCollectionEnabled(true) } throws enableFailure

            reporting.applyConsent(app, GRANT)
            assertNull(reporting.captureGeneration)
            choices.value = PrivacyChoices(crash = false)
            reporting.applyConsent(app, null)

            verify(exactly = 1) { client.setCrashlyticsCollectionEnabled(false) }
        }

    @Test
    fun `initialization waits for durable preparation and a matching current grant`() =
        runTest {
            every { editor.commit() } returns false
            reporting.applyConsent(app, GRANT)
            assertNull(reporting.captureGeneration)
            verify(exactly = 0) { FirebaseApp.initializeApp(any()) }

            every { marker.getString("prepared_generation", null) } returns GRANT
            val current = folder.newFolder(".crashlytics.v3")
            choices.value = PrivacyChoices(crash = false)
            reporting.applyConsent(app, GRANT)
            choices.value = null
            reporting.applyConsent(app, GRANT)
            assertNull(reporting.captureGeneration)
            verify(exactly = 0) { FirebaseApp.initializeApp(any()) }

            choices.value = PrivacyChoices(crash = true, crashGeneration = GRANT)
            every { editor.commit() } returns true
            reporting.applyConsent(app, GRANT)
            assertTrue(current.exists())
            assertEquals(GRANT, reporting.captureGeneration)
            verify(exactly = 4) { editor.commit() }
        }

    @Test
    fun `a failed commit cannot use its cached generation on the next attempt`() =
        runTest {
            var cached: String? = null
            every { marker.getString("prepared_generation", null) } answers { cached }
            every { editor.commit() } answers {
                cached = GRANT
                false
            }

            reporting.applyConsent(app, GRANT)

            assertNull(reporting.captureGeneration)
            verify(exactly = 3) { editor.commit() }
            verify(exactly = 0) { FirebaseApp.initializeApp(any()) }
        }

    @Test
    fun partialSetupRetriesForTheSameCommittedGrantWithoutPreparingStorageAgain() =
        runTest {
            var attempts = 0
            every { FirebaseCrashlytics.getInstance() } answers {
                if (++attempts == 1) throw IllegalStateException("SDK not ready")
                client
            }

            reporting.applyConsent(app, GRANT)

            assertEquals(GRANT, reporting.captureGeneration)
            assertEquals(2, attempts)
            verify(exactly = 1) { editor.commit() }
            verify(exactly = 1) { client.setCrashlyticsCollectionEnabled(true) }
        }

    @Test
    fun partialSetupNeverRetriesForAReplacementGrant() =
        runTest {
            var attempts = 0
            every { FirebaseCrashlytics.getInstance() } answers {
                if (++attempts == 1) {
                    choices.value = PrivacyChoices(crash = true, crashGeneration = "replacement")
                    throw IllegalStateException("SDK not ready")
                }
                client
            }

            reporting.applyConsent(app, GRANT)
            reporting.applyConsent(app, "replacement")

            assertNull(reporting.captureGeneration)
            assertEquals(1, attempts)
            verify(exactly = 0) { client.setCrashlyticsCollectionEnabled(true) }
        }

    @Test
    fun `cancellation before initialization propagates without enabling capture`() {
        every { preferences.privacyChoices } returns flow { throw CancellationException("cancelled") }
        assertThrows(CancellationException::class.java) {
            runTest { reporting.applyConsent(app, GRANT) }
        }
        assertNull(reporting.captureGeneration)
        verify(exactly = 0) { FirebaseApp.initializeApp(any()) }
    }

    @Test
    fun `camera exit accepts only the current grant and reports only phase and reason`() {
        val reason = ApplicationExitInfo.REASON_LOW_MEMORY
        assertNull(cameraExitFor(null, GRANT, reason))
        assertNull(cameraExitFor("unrelated".toByteArray(), GRANT, reason))
        for (phase in CameraPhase.entries) {
            val marker = phase.marker(GRANT)
            assertNull(cameraExitFor(marker, "new grant", reason))
            assertEquals(
                "Camera phase=${phase.name}, Android exit reason=$reason",
                cameraExitFor(marker, GRANT, reason)?.message,
            )
        }
    }

    private companion object {
        const val GRANT = "current grant"
    }
}
