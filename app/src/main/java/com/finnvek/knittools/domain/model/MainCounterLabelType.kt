package com.finnvek.knittools.domain.model

import java.text.BreakIterator
import java.util.Locale

const val MAIN_COUNTER_CUSTOM_LABEL_MAX_LENGTH = 32

enum class MainCounterLabelType(
    val persistedValue: String,
) {
    ROWS("ROWS"),
    ROUNDS("ROUNDS"),
    REPEATS("REPEATS"),
    CUSTOM("CUSTOM"),
    ;

    companion object {
        fun fromPersistedValue(value: String?): MainCounterLabelType =
            entries.firstOrNull { it.persistedValue == value } ?: ROWS
    }
}

fun sanitizeMainCounterCustomLabel(label: String?): String? {
    val trimmed = label?.trim() ?: return null
    val limit = MAIN_COUNTER_CUSTOM_LABEL_MAX_LENGTH
    val end =
        if (trimmed.length <= limit) {
            trimmed.length
        } else {
            val characters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(trimmed) }
            if (characters.isBoundary(limit)) limit else characters.preceding(limit + 1)
        }
    return trimmed.takeWithoutSplittingSurrogatePair(end).trimEnd().ifEmpty { null }
}

fun resolvedMainCounterLabelType(
    craftType: CraftType,
    labelType: MainCounterLabelType,
    customLabel: String?,
): MainCounterLabelType =
    if (labelType == MainCounterLabelType.CUSTOM && sanitizeMainCounterCustomLabel(customLabel) == null) {
        craftType.defaultMainCounterLabelType()
    } else {
        labelType
    }
