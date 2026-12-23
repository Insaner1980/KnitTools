package com.finnvek.knittools.ui.components

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.DurationDisplayFormatter
import com.finnvek.knittools.domain.calculator.formatIntegerForDisplay
import kotlinx.coroutines.delay

@Composable
internal fun projectListTargetStatusText(status: MainCounterTargetStatus): String =
    when (status) {
        is MainCounterTargetStatus.Remaining -> {
            stringResource(
                R.string.counter_target_remaining_format,
                formatIntegerForDisplay(status.countSlot.count.toLong(), rememberCurrentLocale()),
            )
        }

        MainCounterTargetStatus.Reached -> {
            stringResource(R.string.counter_target_reached)
        }

        is MainCounterTargetStatus.Past -> {
            stringResource(
                R.string.counter_target_past_format,
                formatIntegerForDisplay(status.countSlot.count.toLong(), rememberCurrentLocale()),
            )
        }
    }

internal fun projectListItemSecondaryLine(
    sectionName: String?,
    patternName: String?,
    projectName: String,
): String? {
    sectionName
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?.let { return it }

    val trimmedName = projectName.trim()
    return patternName
        ?.trim()
        ?.takeIf { it.isNotEmpty() && !it.equals(trimmedName, ignoreCase = true) }
        ?.takeUnless(::isRawPdfFileName)
}

private fun isRawPdfFileName(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)

@Composable
internal fun projectTimestampText(
    timestamp: Long,
    isCompleted: Boolean,
): String {
    val now by produceState(System.currentTimeMillis(), timestamp) {
        while (true) {
            value = System.currentTimeMillis()
            delay(DateUtils.MINUTE_IN_MILLIS)
        }
    }
    val relativeTime =
        if (now - timestamp in 0 until DateUtils.MINUTE_IN_MILLIS) {
            stringResource(R.string.just_now)
        } else {
            DateUtils
                .getRelativeTimeSpanString(
                    timestamp,
                    now,
                    DateUtils.MINUTE_IN_MILLIS,
                ).toString()
        }
    return stringResource(
        if (isCompleted) R.string.project_completed_format else R.string.project_updated_format,
        relativeTime,
    )
}

/** Aktiivisen työskentelyistunnon kompakti tilarivi projektikortissa. */
@Composable
internal fun workSessionStatusText(
    hasActiveSession: Boolean,
    needsReview: Boolean,
): String? =
    if (hasActiveSession) {
        stringResource(if (needsReview) R.string.work_session_recovery_needed else R.string.work_session_active)
    } else {
        null
    }

@Composable
internal fun workSessionHeroStatusText(
    hasActiveSession: Boolean,
    needsReview: Boolean,
    durationSeconds: Long,
): String? {
    if (!hasActiveSession) return null
    if (needsReview) return stringResource(R.string.work_session_recovery_needed)
    val duration = DurationDisplayFormatter.fromWorkSessionSeconds(durationSeconds)
    return if (duration == null) {
        stringResource(R.string.work_session_hero_under_minute)
    } else {
        stringResource(R.string.work_session_hero_duration_format, durationText(duration))
    }
}
