package com.finnvek.knittools.ui.components

import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalWithComputedDefaultOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.ConfigurationCompat
import java.text.SimpleDateFormat
import java.time.DateTimeException
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import android.text.format.DateFormat as AndroidDateFormat

internal val LocalUse24HourTime =
    compositionLocalWithComputedDefaultOf { AndroidDateFormat.is24HourFormat(LocalContext.currentValue) }

@Composable
internal fun observeUse24HourTime(): Boolean {
    val context = LocalContext.current
    val locale = rememberCurrentLocale()
    val initial = remember(context, locale) { AndroidDateFormat.is24HourFormat(context) }
    return produceState(initial, context, locale) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    value = AndroidDateFormat.is24HourFormat(context)
                }
            }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.TIME_12_24), false, observer)
        value = AndroidDateFormat.is24HourFormat(context)
        awaitDispose { resolver.unregisterContentObserver(observer) }
    }.value
}

@Composable
internal fun rememberLocaleDateFormat(
    dateSkeleton: String,
    includeTime: Boolean = false,
    eventZoneId: String? = null,
): SimpleDateFormat {
    val locale = rememberCurrentLocale()
    val use24HourTime = includeTime && LocalUse24HourTime.current
    val skeleton =
        dateSkeleton +
            when {
                !includeTime -> ""
                use24HourTime -> "Hm"
                else -> "hm"
            }
    val pattern = remember(locale, skeleton) { localizedDateTimePattern(locale, skeleton) }
    val deviceZone = ZoneId.systemDefault()

    return remember(pattern, locale, eventZoneId, deviceZone) {
        val zone =
            try {
                eventZoneId?.let(ZoneId::of) ?: deviceZone
            } catch (_: DateTimeException) {
                deviceZone
            }
        SimpleDateFormat(pattern, locale).apply { timeZone = TimeZone.getTimeZone(zone) }
    }
}

@Composable
internal fun rememberCurrentLocale(): Locale {
    val configuration = LocalConfiguration.current
    return remember(configuration) { configuration.primaryLocale() }
}

internal fun localizedDateTimePattern(
    locale: Locale,
    skeleton: String,
): String = AndroidDateFormat.getBestDateTimePattern(locale, skeleton)

private fun Configuration.primaryLocale(): Locale = ConfigurationCompat.getLocales(this)[0] ?: Locale.ROOT

/**
 * Julkaisutarjouksen päättymishetki: päivä, minuutin tarkkuudella kellonaika ja aikavyöhyke, koska kampanja
 * päättyy Helsingin aikaan. Sekunnit tekivät rivistä muotoa "8:25:44 PM GMT+02:00".
 */
@Composable
internal fun rememberLaunchEndDateFormat(): SimpleDateFormat = rememberLocaleDateFormat("yMMMdz", includeTime = true)
