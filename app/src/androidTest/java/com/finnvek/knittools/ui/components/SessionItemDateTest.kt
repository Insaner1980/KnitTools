package com.finnvek.knittools.ui.components

import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.ui.localizedTestContext
import com.finnvek.knittools.ui.navigation.shell
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SessionItemDateTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun visibleSessionTracksSystemClockFormatChanges() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("clockFormatChangeAllowed") == "true")
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        check(target.packageName == "com.finnvek.knittools.activepolicytest")
        val original = shell("settings get system time_12_24").trim()
        val instant = Instant.parse("2026-01-02T18:00:00Z")
        val context = rule.activity.localizedTestContext("en")

        fun expected(skeleton: String) =
            SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.ENGLISH, skeleton), Locale.ENGLISH)
                .apply { timeZone = TimeZone.getTimeZone("UTC") }
                .format(Date.from(instant))

        try {
            shell("settings put system time_12_24 12")
            rule.setContent {
                CompositionLocalProvider(
                    LocalContext provides context,
                    LocalConfiguration provides context.resources.configuration,
                    LocalResources provides context.resources,
                ) {
                    KnitToolsTheme { SessionItem(instant.toEpochMilli(), 12, 1, 4, zoneId = "UTC") }
                }
            }
            rule.onNodeWithText(expected("MMMdhm")).assertIsDisplayed()
            shell("settings put system time_12_24 24")
            val newLabel = expected("MMMdHm")
            rule.waitUntil(5_000) { rule.onAllNodesWithText(newLabel).fetchSemanticsNodes().isNotEmpty() }
        } finally {
            if (original == "null") {
                shell("settings delete system time_12_24")
            } else {
                shell("settings put system time_12_24 $original")
            }
        }
    }

    @Test
    fun storedZoneAndAppLanguageIndependentlyDetermineTheDisplayedDate() {
        val start = Instant.parse("2026-01-02T12:00:00Z")
        val deviceZone = ZoneId.systemDefault()
        val nextDayZone = ZoneId.of("Pacific/Kiritimati")
        val sessionZone =
            if (start.atZone(deviceZone).toLocalDate() == start.atZone(nextDayZone).toLocalDate()) {
                ZoneId.of("UTC")
            } else {
                nextDayZone
            }
        val zoneId = mutableStateOf<String?>(sessionZone.id)
        val spanish = rule.activity.localizedTestContext("es")
        val finnish = rule.activity.localizedTestContext("fi")
        val appContext = mutableStateOf(spanish)
        rule.setContent {
            val context = appContext.value
            CompositionLocalProvider(
                LocalContext provides context,
                LocalConfiguration provides context.resources.configuration,
                LocalResources provides context.resources,
            ) {
                KnitToolsTheme {
                    SessionItem(start.toEpochMilli(), 12, 1, 4, zoneId = zoneId.value)
                }
            }
        }

        fun expectDate(
            language: String,
            zone: ZoneId,
        ) {
            val context = appContext.value
            val locale = Locale.forLanguageTag(language)
            val skeleton = if (DateFormat.is24HourFormat(context)) "MMMdHm" else "MMMdhm"
            val expected = SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
            expected.timeZone = TimeZone.getTimeZone(zone)
            rule.onNodeWithText(expected.format(Date.from(start))).assertIsDisplayed()
        }

        expectDate("es", sessionZone)
        rule.runOnIdle { appContext.value = finnish }
        expectDate("fi", sessionZone)
        rule.runOnIdle { zoneId.value = null }
        expectDate("fi", deviceZone)
        rule.runOnIdle { zoneId.value = "not/a/zone" }
        expectDate("fi", deviceZone)
    }
}
