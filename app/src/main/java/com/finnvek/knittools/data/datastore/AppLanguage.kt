package com.finnvek.knittools.data.datastore

import java.util.Locale

enum class AppLanguage(
    val value: String,
    val languageTag: String?,
) {
    SYSTEM("system", null),
    FINNISH("fi", "fi"),
    ENGLISH("en", "en"),
    SWEDISH("sv", "sv"),
    GERMAN("de", "de"),
    FRENCH("fr", "fr"),
    SPANISH("es", "es"),
    PORTUGUESE("pt", "pt"),
    BRAZILIAN_PORTUGUESE("pt-BR", "pt-BR"),
    ITALIAN("it", "it"),
    NORWEGIAN("nb", "nb"),
    DANISH("da", "da"),
    DUTCH("nl", "nl"),
    JAPANESE("ja", "ja"),
    KOREAN("ko", "ko"),
    ;

    companion object {
        fun fromValue(value: String?): AppLanguage = entries.firstOrNull { it.value == value } ?: SYSTEM

        fun fromLanguageTag(languageTag: String?): AppLanguage {
            val primaryTag =
                languageTag
                    ?.split(',')
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
            if (primaryTag.isBlank()) return SYSTEM

            entries.firstOrNull { it.languageTag?.equals(primaryTag, ignoreCase = true) == true }?.let { return it }

            val locale = Locale.forLanguageTag(primaryTag)
            if (locale.language == "pt" && locale.country == "BR") return BRAZILIAN_PORTUGUESE
            return entries.firstOrNull { it.languageTag == locale.language } ?: SYSTEM
        }
    }
}
