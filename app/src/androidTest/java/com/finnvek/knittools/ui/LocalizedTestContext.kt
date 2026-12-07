package com.finnvek.knittools.ui

import android.content.Context
import android.content.res.Configuration
import com.finnvek.knittools.data.datastore.AppLanguage
import java.util.Locale

internal fun Context.localizedTestContext(language: String): Context =
    createConfigurationContext(
        Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
    )

internal fun localeThemeCases(): List<Array<Any>> =
    AppLanguage.entries.mapNotNull { it.languageTag }.flatMap { language ->
        listOf(false, true).map { dark -> arrayOf(language, dark) }
    }
