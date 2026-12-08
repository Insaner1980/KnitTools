package com.finnvek.knittools.ui.navigation

import android.graphics.Rect
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.window.layout.FoldingFeature
import androidx.window.testing.layout.FoldingFeature
import androidx.window.testing.layout.TestWindowLayoutInfo
import androidx.window.testing.layout.WindowLayoutInfoPublisherRule
import com.finnvek.knittools.App
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.data.datastore.AppLanguage
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.repository.onboardingDataStore
import com.finnvek.knittools.ui.TestContentSplashRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.rules.ExternalResource

abstract class AdaptiveRouteTestFixture {
    @get:Rule(order = 0)
    val windowInfo = WindowLayoutInfoPublisherRule()

    @get:Rule(order = 1)
    val splash = TestContentSplashRule()

    @get:Rule(order = 2)
    val welcome =
        object : ExternalResource() {
            private var previous: Preferences? = null

            override fun before() {
                if (InstrumentationRegistry.getArguments().getString("adaptiveResizeAllowed") != "true") return
                check(app.packageName == "com.finnvek.knittools.activepolicytest")
                runBlocking(Dispatchers.IO) {
                    previous = app.onboardingDataStore.data.first()
                    app.onboardingStateRepository.get().dismissWelcome()
                }
            }

            override fun after() {
                previous?.let { saved ->
                    runBlocking(Dispatchers.IO) { app.onboardingDataStore.updateData { saved } }
                }
            }
        }

    @get:Rule(order = 3)
    val rule = createAndroidComposeRule<MainActivity>()

    protected val app: App = ApplicationProvider.getApplicationContext()
    protected val db get() = app.database.get()
    protected var originalSize: String? = null
    protected var initialized = false

    protected fun prepareResize() {
        assumeTrue(
            "Display-resize suite requires -e adaptiveResizeAllowed true on a dedicated test device",
            InstrumentationRegistry.getArguments().getString("adaptiveResizeAllowed") == "true",
        )
        check(app.packageName == "com.finnvek.knittools.activepolicytest")
        originalSize =
            shell("wm size")
                .lineSequence()
                .firstOrNull { it.startsWith("Override size:") }
                ?.substringAfter(":")
                ?.trim()
        initialized = true
        ProPolicyTestControl.setPurchased(true)
    }

    protected fun text(value: String) = rule.findText(value)

    protected suspend fun setAdaptivePreferences() {
        app.preferencesManager.get().setAppLanguage(AppLanguage.ENGLISH)
        app.preferencesManager.get().setThemeMode(ThemeMode.LIGHT)
    }

    protected fun showFold(
        bounds: Rect,
        orientation: FoldingFeature.Orientation,
    ): FoldingFeature {
        val fold = FoldingFeature(bounds, size = 24, orientation = orientation)
        windowInfo.overrideWindowLayoutInfo(TestWindowLayoutInfo(listOf(fold)))
        rule.waitForIdle()
        return fold
    }
}
