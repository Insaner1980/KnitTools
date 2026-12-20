package com.finnvek.knittools.data.datastore

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.ProjectSortOrder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(
    name = "knittools_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

internal suspend fun setPlatformAppLanguage(
    finishMigration: suspend () -> Boolean,
    applyLocale: () -> Boolean,
    syncMirror: suspend () -> Boolean,
): Boolean = finishMigration() && applyLocale() && syncMirror()

enum class ThemeMode(
    val value: Int,
) {
    SYSTEM(0),
    LIGHT(1),
    DARK(2),
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val hapticFeedback: Boolean = true,
    val keepScreenAwake: Boolean = false,
    val useImperial: Boolean = false,
    val showCompletedProjects: Boolean = false,
    val projectSortOrder: ProjectSortOrder = ProjectSortOrder.DEFAULT,
    val privacyChoices: PrivacyChoices = PrivacyChoices(),
    val lastProjectCraftType: CraftType = CraftType.KNITTING,
) {
    val usageAnalyticsEnabled: Boolean get() = privacyChoices.usage == true
}

@Singleton
class PreferencesManager
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        private val _storedAppLanguageApplied = MutableStateFlow(false)
        val storedAppLanguageApplied: StateFlow<Boolean> = _storedAppLanguageApplied.asStateFlow()
        private val _startupLanguageFallback = MutableStateFlow(false)
        val startupLanguageFallback: StateFlow<Boolean> = _startupLanguageFallback.asStateFlow()
        private val languageMutex = Mutex()
        private var systemLanguageHandoffStarted = false

        val preferences: Flow<AppPreferences> =
            context.dataStore.safePreferencesData.map { prefs ->
                AppPreferences(
                    themeMode =
                        ThemeMode.entries.firstOrNull {
                            it.value == (prefs[KEY_THEME_MODE] ?: 1)
                        } ?: ThemeMode.LIGHT,
                    appLanguage = AppLanguage.fromValue(prefs[KEY_APP_LANGUAGE]),
                    hapticFeedback = prefs[KEY_HAPTIC_FEEDBACK] ?: true,
                    keepScreenAwake = prefs[KEY_KEEP_SCREEN_AWAKE] ?: false,
                    useImperial = prefs[KEY_USE_IMPERIAL] ?: false,
                    showCompletedProjects = prefs[KEY_SHOW_COMPLETED] ?: false,
                    projectSortOrder = ProjectSortOrder.fromPersistedValue(prefs[KEY_SORT_ORDER]),
                    privacyChoices = prefs.readPrivacyChoices(),
                    lastProjectCraftType = CraftType.fromPersistedValue(prefs[KEY_LAST_PROJECT_CRAFT]),
                )
            }

        val privacyChoices: Flow<PrivacyChoices?> =
            context.dataStore.data
                .map<Preferences, PrivacyChoices?> { it.readPrivacyChoices() }
                .retryWhen { error, attempt ->
                    if (error !is java.io.IOException) return@retryWhen false
                    emit(null)
                    delay(100L shl attempt.coerceAtMost(5L).toInt())
                    true
                }.distinctUntilChanged()

        val showPrivacyUpdate: Flow<Boolean> =
            privacyChoices.map {
                it != null && it.crash == null &&
                    !it.updateDismissed
            }

        suspend fun dismissPrivacyUpdate(): Boolean =
            context.dataStore.editPreferencesSafely { it[PRIVACY_UPDATE_DISMISSED] = true }

        suspend fun confirmWelcome(
            expected: PrivacyChoices,
            usage: Boolean,
            crash: Boolean,
        ): Boolean = context.dataStore.writeWelcomeChoices(expected, usage, crash)

        suspend fun skipWelcome(): Boolean = context.dataStore.declineUndecidedWelcomeChoices()

        suspend fun setCrashReportsEnabled(enabled: Boolean): Boolean = context.dataStore.writeCrashConsent(enabled)

        suspend fun setUsageAnalyticsEnabled(enabled: Boolean): Boolean =
            context.dataStore.writeUsageAnalyticsConsent(enabled)

        suspend fun setThemeMode(mode: ThemeMode) {
            context.dataStore.editPreferencesSafely {
                it[KEY_THEME_MODE] = mode.value
            }
        }

        suspend fun setAppLanguage(language: AppLanguage): Boolean =
            languageMutex.withLock {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // The platform locale change can recreate the activity before the mirror commit.
                    return@withLock withContext(NonCancellable) {
                        val prefs = context.dataStore.readPreferencesOrNull() ?: return@withContext false
                        // Finish the one-time transfer before an explicit reset can empty the platform locales.
                        setPlatformAppLanguage(
                            finishMigration = {
                                prefs[KEY_APP_LANGUAGE_MIGRATED_TO_SYSTEM] == true ||
                                    migrateStoredLanguageToSystemIfNeeded(prefs)
                            },
                            applyLocale = { applyAppLanguage(language) },
                            syncMirror = ::syncAppLanguageMirror,
                        )
                    }
                }
                val saved = context.dataStore.editPreferencesSafely { it[KEY_APP_LANGUAGE] = language.value }
                if (saved) applyAppLanguage(language)
                saved
            }

        suspend fun setHapticFeedback(enabled: Boolean) {
            context.dataStore.editPreferencesSafely {
                it[KEY_HAPTIC_FEEDBACK] = enabled
            }
        }

        suspend fun setKeepScreenAwake(enabled: Boolean) {
            context.dataStore.editPreferencesSafely {
                it[KEY_KEEP_SCREEN_AWAKE] = enabled
            }
        }

        suspend fun setUseImperial(imperial: Boolean) {
            context.dataStore.editPreferencesSafely {
                it[KEY_USE_IMPERIAL] = imperial
            }
        }

        suspend fun toggleShowCompletedProjects() {
            context.dataStore.editPreferencesSafely {
                it[KEY_SHOW_COMPLETED] = !(it[KEY_SHOW_COMPLETED] ?: false)
            }
        }

        suspend fun setProjectSortOrder(order: ProjectSortOrder) {
            context.dataStore.editPreferencesSafely {
                it[KEY_SORT_ORDER] = order.persistedValue
            }
        }

        suspend fun setLastProjectCraftType(type: CraftType) {
            context.dataStore.editPreferencesSafely {
                it[KEY_LAST_PROJECT_CRAFT] = type.name
            }
        }

        suspend fun applyStoredAppLanguage() {
            var retryDelay = 100L
            var attempts = 0
            while (true) {
                val applied =
                    languageMutex.withLock {
                        val prefs = context.dataStore.readPreferencesOrNull() ?: return@withLock false
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            return@withLock applyAppLanguage(AppLanguage.fromValue(prefs[KEY_APP_LANGUAGE]))
                        }
                        if (prefs[KEY_APP_LANGUAGE_MIGRATED_TO_SYSTEM] == true) {
                            syncAppLanguageMirror()
                        } else {
                            migrateStoredLanguageToSystemIfNeeded(prefs)
                        }
                    }
                if (applied) {
                    _storedAppLanguageApplied.value = true
                    return
                }
                // After three failed reads, allow startup in the current locale and continue retrying.
                attempts++
                if (attempts == 3) _startupLanguageFallback.value = true
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(5_000L)
            }
        }

        suspend fun syncAppLanguageFromSystem() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

            languageMutex.withLock { syncAppLanguageMirror() }
        }

        private suspend fun syncAppLanguageMirror(): Boolean =
            context.dataStore.editPreferencesSafely { prefs ->
                if (prefs[KEY_APP_LANGUAGE_MIGRATED_TO_SYSTEM] != true && !systemLanguageHandoffStarted) {
                    return@editPreferencesSafely
                }
                val currentLanguage = AppLanguage.fromLanguageTag(currentAppLanguageTags())
                if (AppLanguage.fromValue(prefs[KEY_APP_LANGUAGE]) != currentLanguage) {
                    prefs[KEY_APP_LANGUAGE] = currentLanguage.value
                }
                prefs[KEY_APP_LANGUAGE_MIGRATED_TO_SYSTEM] = true
            }

        private fun applyAppLanguage(language: AppLanguage): Boolean {
            val languageTags = language.languageTag.orEmpty()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val localeManager = context.getSystemService(LocaleManager::class.java) ?: return false
                localeManager.applicationLocales = LocaleList.forLanguageTags(languageTags)
            } else {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags))
            }
            return true
        }

        private suspend fun migrateStoredLanguageToSystemIfNeeded(prefs: Preferences): Boolean {
            if (!systemLanguageHandoffStarted) {
                val storedLanguage = AppLanguage.fromValue(prefs[KEY_APP_LANGUAGE])
                if (storedLanguage != AppLanguage.SYSTEM &&
                    currentAppLanguageTags().isEmpty() &&
                    !applyAppLanguage(storedLanguage)
                ) {
                    return false
                }
                systemLanguageHandoffStarted = true
            }
            return syncAppLanguageMirror()
        }

        private fun currentAppLanguageTags(): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context
                    .getSystemService(LocaleManager::class.java)
                    ?.applicationLocales
                    ?.toLanguageTags()
                    .orEmpty()
            } else {
                AppCompatDelegate.getApplicationLocales().toLanguageTags()
            }

        private companion object {
            val KEY_THEME_MODE = intPreferencesKey("theme_mode")
            val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
            val KEY_APP_LANGUAGE_MIGRATED_TO_SYSTEM =
                booleanPreferencesKey("app_language_migrated_to_system")
            val KEY_HAPTIC_FEEDBACK = booleanPreferencesKey("haptic_feedback")
            val KEY_KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake")
            val KEY_USE_IMPERIAL = booleanPreferencesKey("use_imperial")
            val KEY_SHOW_COMPLETED = booleanPreferencesKey("show_completed_projects")
            val KEY_SORT_ORDER = stringPreferencesKey("project_sort_order")
            val KEY_LAST_PROJECT_CRAFT = stringPreferencesKey("last_project_craft_type")
        }
    }
