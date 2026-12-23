package com.finnvek.knittools.analytics

import android.content.ComponentName
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.google.android.datatransport.cct.CCTDestination
import com.google.android.datatransport.runtime.TransportContext
import com.google.android.datatransport.runtime.TransportRuntime
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PrivacyStartupRuntimeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun requireIsolated() {
        check(context.packageName == "com.finnvek.knittools.activepolicytest")
        for (pkg in listOf(context.packageName, instrumentation.context.packageName)) {
            val permissions =
                context.packageManager
                    .getPackageInfo(
                        pkg,
                        PackageManager.GET_PERMISSIONS,
                    ).requestedPermissions
            check("android.permission.INTERNET" !in permissions.orEmpty())
        }
    }

    @Test fun coldStartKeepsFirebaseUninitializedAndDiscoversFilteredTransport() {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("crashBoundaryProbe") != "true")
        assumeTrue(arguments.getString("crashConsentPhase") == null)
        assumeTrue(arguments.getString("legacyQueueProbe") != "true")
        requireIsolated()
        assertTrue(FirebaseApp.getApps(context).isEmpty())
        val service =
            ComponentName(context, "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery")
        val meta = context.packageManager.getServiceInfo(service, PackageManager.GET_META_DATA).metaData
        assertEquals("cct", meta.getString("backend:" + PrivacyTransportBackendFactory::class.java.name))
        assertFalse(meta.containsKey("backend:com.google.android.datatransport.cct.CctBackendFactory"))
    }

    /** The compatible previous offline test installation seeds these records before installing the update. */
    @Test fun migratedTransportQueueDropsLegacyDiagnosticsAndPreservesBilling() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("legacyQueueProbe") == "true")
        requireIsolated()
        val destination = CCTDestination("https://127.0.0.1/privacy-probe", null)
        val transportContext =
            TransportContext
                .builder()
                .setBackendName(
                    destination.name,
                ).setExtras(destination.extras)
                .build()
        val dbFile = context.getDatabasePath("com.google.android.datatransport.events")
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val extras = Base64.encodeToString(destination.extras, Base64.DEFAULT)
            db
                .rawQuery(
                    "SELECT _id FROM transport_contexts WHERE extras = ?",
                    arrayOf(extras),
                ).use { assertTrue(it.moveToFirst()) }

            fun count(
                predicate: String,
                destinationExtras: String = extras,
            ) = db
                .rawQuery(
                    "SELECT COUNT(*) FROM events WHERE context_id IN (SELECT _id FROM transport_contexts WHERE extras = ?) AND ($predicate)",
                    arrayOf(destinationExtras),
                ).use {
                    it.moveToFirst()
                    it.getInt(0)
                }
            val diagnostics = "transport_name IN ('FIREBASE_CRASHLYTICS_REPORT','FIREBASE_APPQUALITY_SESSION')"
            val billing = "transport_name='PLAY_BILLING_LIBRARY'"
            assertTrue(count(diagnostics) > 0)
            // BillingClient uses the default CCT destination independently of the diagnostics transport.
            val billingExtras = Base64.encodeToString(CCTDestination.INSTANCE.extras, Base64.DEFAULT)
            val billingCount = count(billing, billingExtras)
            assertTrue(billingCount > 0)
            TransportRuntime.initialize(context)
            TransportRuntime.getInstance().uploader.logAndUpdateState(transportContext, 1)
            assertEquals(0, count(diagnostics))
            assertEquals(billingCount, count(billing, billingExtras))
        }
        assertTrue(FirebaseApp.getApps(context).isEmpty())
    }

    /** Multi-launch acceptance. Run only in the isolated package, with a real OS crash between phases. */
    @Test fun crashConsentAcrossProcessRestarts() {
        val phase = InstrumentationRegistry.getArguments().getString("crashConsentPhase")
        assumeTrue(phase != null)
        requireIsolated()
        val app = context.applicationContext as App
        val preferences = app.preferencesManager.get()
        val folder = app.filesDir.resolve(".crashlytics.v3").resolve(app.packageName)
        val preConsent = folder.resolve("priority-reports/legacy-probe")
        runBlocking {
            when (phase) {
                "grant" -> {
                    assertTrue(FirebaseApp.getApps(context).isEmpty())
                    requireNotNull(preConsent.parentFile).mkdirs()
                    preConsent.writeText("legacy diagnostic")
                    assertTrue(preferences.setCrashReportsEnabled(true))
                    val sameGrant = requireNotNull(preferences.privacyChoices.first()?.crashGeneration)
                    awaitActiveGrant(sameGrant)
                    assertFalse(preConsent.exists())
                    processCrashReporting.applyConsent(app, null)
                    assertNull(processCrashReporting.captureGeneration)
                    processCrashReporting.applyConsent(app, sameGrant)
                    assertEquals(sameGrant, processCrashReporting.captureGeneration)
                    // Model the cached response a connected installation normally receives from Firebase.
                    folder.resolve("com.crashlytics.settings.json").writeText(
                        """{"settings_version":3,"features":{"collect_reports":true,"collect_anrs":true}}""",
                    )
                }

                "withdraw" -> {
                    val original = requireNotNull(preferences.privacyChoices.first()?.crashGeneration)
                    awaitActiveGrant(original)
                    assertTrue(preferences.setCrashReportsEnabled(false))
                    withTimeout(5_000) { while (processCrashReporting.captureGeneration != null) delay(50) }
                    assertNull(preferences.privacyChoices.first()?.crashGeneration)
                }

                "regrant" -> {
                    assertTrue(FirebaseApp.getApps(context).isEmpty())
                    assertTrue(preferences.setCrashReportsEnabled(true))
                    val current = requireNotNull(preferences.privacyChoices.first()?.crashGeneration)
                    awaitActiveGrant(current)
                    assertFalse(preConsent.exists())
                    // Re-grant in this SDK process must not relabel any work from the previous grant.
                    assertTrue(preferences.setCrashReportsEnabled(false))
                    assertTrue(preferences.setCrashReportsEnabled(true))
                    val next = requireNotNull(preferences.privacyChoices.first()?.crashGeneration)
                    assertFalse(current == next)
                    withTimeout(5_000) { while (processCrashReporting.appliedConsentGeneration != next) delay(50) }
                    assertNull(processCrashReporting.captureGeneration)
                }

                "resumed" -> {
                    val current = requireNotNull(preferences.privacyChoices.first()?.crashGeneration)
                    awaitActiveGrant(current)
                }

                else -> {
                    error("Unknown isolated consent probe")
                }
            }
        }
    }

    private suspend fun awaitActiveGrant(generation: String) {
        withTimeout(20_000) {
            while (processCrashReporting.captureGeneration != generation ||
                FirebaseApp.getApps(context).isEmpty() ||
                !FirebaseCrashlytics.getInstance().isCrashlyticsCollectionEnabled
            ) {
                delay(50)
            }
        }
    }

    /** Opt-in local feasibility probe. The installed application has no network permission. */
    @Test fun stockSdkKeepsItsHandlerAfterWithdrawal() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("crashBoundaryProbe") == "true")
        requireIsolated()
        assertTrue(FirebaseApp.getApps(context).isEmpty())
        assertNotNull(FirebaseApp.initializeApp(context))
        val sdk = FirebaseCrashlytics.getInstance()
        sdk.setCrashlyticsCollectionEnabled(true)
        val installed = Thread.getDefaultUncaughtExceptionHandler()
        assertTrue(
            installed
                ?.javaClass
                ?.name
                .orEmpty()
                .contains("Crashlytics"),
        )
        sdk.setCrashlyticsCollectionEnabled(false)
        assertSame(installed, Thread.getDefaultUncaughtExceptionHandler())
    }
}
