package com.finnvek.knittools.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

internal val USAGE_ANALYTICS_ENABLED = booleanPreferencesKey("usage_analytics_enabled")
internal val USAGE_ANALYTICS_GENERATION = stringPreferencesKey("usage_analytics_generation")
private val CRASH_GENERATION = stringPreferencesKey("crash_reports_generation")
private val CRASH_REPORTS = booleanPreferencesKey("crash_reports_enabled")
private val USAGE_NOTICE = intPreferencesKey("usage_notice_version")
private val CRASH_NOTICE = intPreferencesKey("crash_notice_version")
internal val PRIVACY_UPDATE_DISMISSED = booleanPreferencesKey("privacy_update_dismissed")
private val PRIVACY_REVISION = longPreferencesKey("privacy_revision")
private const val CURRENT_NOTICE = 2
internal val crashTransportAdmission = Mutex()

/** Null means the installation has no recorded decision for that purpose. */
data class PrivacyChoices(
    val usage: Boolean? = null,
    val crash: Boolean? = null,
    val revision: Long = 0,
    val usageNotice: Int? = null,
    val crashNotice: Int? = null,
    val usageGeneration: String? = null,
    val updateDismissed: Boolean = false,
    val crashGeneration: String? = null,
)

internal fun Preferences.readPrivacyChoices(): PrivacyChoices {
    val values = asMap()
    val usage = values[USAGE_ANALYTICS_ENABLED] as? Boolean
    val version = values[USAGE_NOTICE]
    val crashVersion = values[CRASH_NOTICE] as? Int
    val crashGeneration = values[CRASH_GENERATION] as? String
    val crash =
        (values[CRASH_REPORTS] as? Boolean).takeIf {
            crashVersion == CURRENT_NOTICE && (it != true || !crashGeneration.isNullOrEmpty())
        }
    return PrivacyChoices(
        usage = usage.takeIf { version == null || version == CURRENT_NOTICE },
        crash = crash,
        crashGeneration = crashGeneration.takeIf { crash == true },
        revision = values[PRIVACY_REVISION] as? Long ?: 0,
        usageNotice = (version as? Int) ?: 1.takeIf { usage != null && version == null },
        crashNotice = crashVersion,
        usageGeneration = values[USAGE_ANALYTICS_GENERATION] as? String,
        updateDismissed = values[PRIVACY_UPDATE_DISMISSED] == true,
    )
}

private fun MutablePreferences.saveChoices(
    current: PrivacyChoices,
    usage: Boolean? = null,
    crash: Boolean? = null,
) {
    val changeUsage = usage != null && (current.usage != usage || current.usageNotice != CURRENT_NOTICE)
    val changeCrash = crash != null && (current.crash != crash || current.crashNotice != CURRENT_NOTICE)
    if (!changeUsage && !changeCrash) return
    if (changeUsage) {
        if (current.usage == true && usage == false) {
            this[USAGE_ANALYTICS_GENERATION] = UUID.randomUUID().toString()
        }
        this[USAGE_ANALYTICS_ENABLED] = usage
        this[USAGE_NOTICE] = CURRENT_NOTICE
    }
    if (changeCrash) {
        this[CRASH_REPORTS] = crash
        this[CRASH_NOTICE] = CURRENT_NOTICE
        if (crash) this[CRASH_GENERATION] = UUID.randomUUID().toString() else remove(CRASH_GENERATION)
    }
    this[PRIVACY_REVISION] = current.revision + 1
}

internal suspend fun DataStore<Preferences>.writeUsageAnalyticsConsent(enabled: Boolean): Boolean =
    editPreferencesSafely { it.saveChoices(it.readPrivacyChoices(), usage = enabled) }

internal suspend fun DataStore<Preferences>.writeCrashConsent(enabled: Boolean): Boolean =
    editCrashChoices { it.saveChoices(it.readPrivacyChoices(), crash = enabled) }

internal suspend fun DataStore<Preferences>.writeWelcomeChoices(
    expected: PrivacyChoices,
    usage: Boolean,
    crash: Boolean,
): Boolean {
    var accepted = false
    val saved =
        editCrashChoices { prefs ->
            val current = prefs.readPrivacyChoices()
            if (current == expected || (current.usage == usage && current.crash == crash)) {
                prefs.saveChoices(current, usage, crash)
                accepted = true
            }
        }
    return saved && accepted
}

internal suspend fun DataStore<Preferences>.declineUndecidedWelcomeChoices(): Boolean =
    editCrashChoices { prefs ->
        val current = prefs.readPrivacyChoices()
        prefs.saveChoices(current, false.takeIf { current.usage == null }, false.takeIf { current.crash == null })
    }

private suspend fun DataStore<Preferences>.editCrashChoices(transform: (MutablePreferences) -> Unit): Boolean =
    crashTransportAdmission.withLock {
        withContext(NonCancellable) {
            editPreferencesSafely { transform(it) }
        }
    }
