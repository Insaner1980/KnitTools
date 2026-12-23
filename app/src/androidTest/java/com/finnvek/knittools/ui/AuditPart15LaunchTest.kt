package com.finnvek.knittools.ui

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.time.AndroidSessionTimeSource
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.pro.TrialState
import com.finnvek.knittools.pro.describeAccessibilityWindows
import com.finnvek.knittools.pro.findForegroundAppRoot
import com.finnvek.knittools.pro.seedTrialClock
import com.finnvek.knittools.pro.trialTestDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Explicit launches must not be overlaid by the passive expired-trial notice. */
class AuditPart15LaunchTest {
    @Test fun explicitCounterWidgetAndShareLaunchesSuppressPassiveTrialNotice() {
        val app = ApplicationProvider.getApplicationContext<App>()
        check(app.packageName.endsWith(".activepolicytest") && ProPolicyTestControl.isActive)
        val store = trialTestDataStore(app)
        val previous = runBlocking(Dispatchers.IO) { store.data.first() }
        val preferences = app.preferencesManager.get()
        val previousLanguage = runBlocking { preferences.preferences.first().appLanguage }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val originalFlags = automation.serviceInfo.flags
        try {
            automation.serviceInfo =
                automation.serviceInfo.apply {
                    flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                }
            verifyExplicitLaunches(app)
        } finally {
            try {
                runBlocking(Dispatchers.IO) {
                    store.updateData { previous }
                    check(preferences.setAppLanguage(previousLanguage))
                }
            } finally {
                try {
                    ProPolicyTestControl.reset()
                } finally {
                    automation.serviceInfo = automation.serviceInfo.apply { flags = originalFlags }
                }
            }
        }
    }

    private fun verifyExplicitLaunches(app: App) {
        val store = trialTestDataStore(app)
        val noticeClaim = booleanPreferencesKey("trial_end_notice_shown")
        val id =
            runBlocking(Dispatchers.IO) {
                app.database.get().clearAllTables()
                app.preferencesManager.get().setAppLanguage(AppLanguage.ENGLISH)
                store.seedTrialClock(AndroidSessionTimeSource(app).snapshot(), TimeUnit.DAYS.toMillis(15))
                ProPolicyTestControl.setPurchased(false)
                ProPolicyTestControl.setTrialState(TrialState(hasStarted = true))
                withTimeout(10_000) {
                    app.proManager
                        .get()
                        .proState
                        .first { it.status == ProStatus.TRIAL_EXPIRED }
                }
                app.database
                    .get()
                    .counterProjectDao()
                    .insert(CounterProjectEntity(name = "Launch target"))
            }
        val launches =
            listOf(
                LaunchCase(
                    MainActivity.createCounterLaunchIntent(app, id),
                    listOf("Launch target", app.getString(R.string.counter_add_row)),
                ),
                LaunchCase(
                    MainActivity.createWidgetProPromptLaunchIntent(app),
                    listOf(app.getString(R.string.pro_prompt_widget_pin_title)),
                    expectsContextualNoticeMark = true,
                ),
                LaunchCase(
                    Intent(app, MainActivity::class.java).apply {
                        action = Intent.ACTION_SEND
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "https://example.com/synthetic-pattern")
                    },
                    listOf(app.getString(R.string.web_pattern_confirm_details)),
                ),
            )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        for ((intent, expectedContent, expectsContextualNoticeMark) in launches) {
            runBlocking(Dispatchers.IO) { store.edit { it.remove(noticeClaim) } }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            // Consumed launch intents change action, so observe MainActivity by class.
            val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
            val activity =
                try {
                    app.startActivity(intent)
                    checkNotNull(monitor.waitForActivityWithTimeout(15_000) as? MainActivity) {
                        "MainActivity did not launch"
                    }
                } finally {
                    instrumentation.removeMonitor(monitor)
                }
            try {
                var ready = false
                val deadline = SystemClock.elapsedRealtime() + 15_000
                while (!ready && SystemClock.elapsedRealtime() < deadline) {
                    instrumentation.runOnMainSync {
                        ready =
                            MainActivity::class.java
                                .getDeclaredMethod("getLaunchRequestsReady")
                                .apply { isAccessible = true }
                                .invoke(activity) as Boolean
                    }
                    SystemClock.sleep(50)
                }
                assertTrue("Launch requests loaded", ready)
                var root = instrumentation.findForegroundAppRoot()
                while (
                    (root == null || !expectedContent.all { containsText(requireNotNull(root), it) }) &&
                    SystemClock.elapsedRealtime() < deadline
                ) {
                    SystemClock.sleep(50)
                    root = instrumentation.findForegroundAppRoot()
                }
                val appRoot =
                    checkNotNull(root) {
                        "No foreground app accessibility window (${instrumentation.describeAccessibilityWindows()})"
                    }
                assertTrue(
                    "Expected launch content: $expectedContent",
                    expectedContent.all { containsText(appRoot, it) },
                )
                assertFalse(containsText(appRoot, app.getString(R.string.trial_ended_screen_title)))
                instrumentation.runOnMainSync {
                    assertTrue(
                        MainActivity::class.java
                            .getDeclaredMethod("getSuppressPassiveTrialNotice")
                            .apply { isAccessible = true }
                            .invoke(activity) as Boolean,
                    )
                }
                if (expectsContextualNoticeMark) {
                    // The visible expired widget prompt records the notice through ProPromptViewModel.
                    runBlocking(Dispatchers.IO) {
                        withTimeout(10_000) { store.data.first { it[noticeClaim] == true } }
                    }
                }
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
                instrumentation.waitForIdleSync()
            }
            if (!expectsContextualNoticeMark) {
                assertFalse(
                    "Suppressed launch must leave the trial notice unclaimed: $expectedContent",
                    runBlocking(Dispatchers.IO) { store.data.first()[noticeClaim] == true },
                )
            }
        }
    }

    private data class LaunchCase(
        val intent: Intent,
        val expectedContent: List<String>,
        val expectsContextualNoticeMark: Boolean = false,
    )

    private fun containsText(
        node: AccessibilityNodeInfo,
        text: String,
    ): Boolean =
        node.text?.toString() == text ||
            node.contentDescription?.toString() == text ||
            (0 until node.childCount).any { index ->
                node.getChild(index)?.let { containsText(it, text) } == true
            }
}
