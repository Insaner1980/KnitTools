package com.finnvek.knittools.analytics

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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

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
            reporting.applyConsent(app, GRANT)
            assertTrue(current.exists())
            assertEquals(GRANT, reporting.captureGeneration)
            verify(exactly = 3) { editor.commit() }
        }

    @Test
    fun partialSetupCanRecoverOnlyForTheOriginalGrant() =
        runTest {
            var available = false
            every { FirebaseCrashlytics.getInstance() } answers {
                if (!available) throw IllegalStateException("SDK not ready")
                client
            }
            reporting.applyConsent(app, GRANT)
            assertNull(reporting.captureGeneration)
            available = true
            reporting.applyConsent(app, GRANT)
            assertEquals(GRANT, reporting.captureGeneration)
            verify(exactly = 1) { client.setCrashlyticsCollectionEnabled(true) }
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

    private companion object {
        const val GRANT = "current grant"
    }
}
