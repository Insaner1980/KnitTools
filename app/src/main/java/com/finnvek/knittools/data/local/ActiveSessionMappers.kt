package com.finnvek.knittools.data.local

import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.model.ActiveSessionRecoveryReason
import com.finnvek.knittools.domain.model.ActiveSessionTimingAnchors
import com.finnvek.knittools.domain.model.ActiveWorkSession
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.sanitizeMainCounterCustomLabel

internal fun MainCounterLabelSlot.encodeSessionUnit(): String? =
    if (labelType ==
        MainCounterLabelType.CUSTOM
    ) {
        customLabel?.takeIf { it.isNotBlank() }?.let { "CUSTOM:$it" }
    } else {
        labelType.persistedValue
    }

internal fun String?.toSessionLabel(): MainCounterLabelSlot? {
    if (this == null) return null
    if (startsWith("CUSTOM:")) {
        return sanitizeMainCounterCustomLabel(removePrefix("CUSTOM:"))?.let {
            MainCounterLabelSlot(MainCounterLabelType.CUSTOM, it)
        }
    }
    return MainCounterLabelType.entries
        .find { it != MainCounterLabelType.CUSTOM && it.persistedValue == this }
        ?.let { MainCounterLabelSlot(it) }
}

fun ActiveSessionEntity.toDomain(): ActiveWorkSession =
    ActiveWorkSession(
        sessionToken = sessionToken,
        projectId = projectId,
        startedAtWallMillis = startedAtWallMillis,
        startZoneId = startZoneId,
        counterUnit = counterUnit.toSessionLabel(),
        startRow = startRow,
        lastObservedRow = lastObservedRow,
        trustedLastObservedRow = trustedLastObservedRow,
        trustedRowsWorked = trustedRowsWorked,
        pendingRowsWorked = pendingRowsWorked,
        reviewedRowsWorked = reviewedRowsWorked,
        reviewedLastObservedRow = reviewedLastObservedRow,
        unreviewedRowsWorked = unreviewedRowsWorked,
        timingAnchors =
            ActiveSessionTimingAnchors(
                segmentStartedAtWallMillis = segmentStartedAtWallMillis,
                segmentStartedElapsedRealtimeMillis = segmentStartedElapsedRealtimeMillis,
                bootCount = bootCount,
                checkpointedDurationSeconds = checkpointedDurationSeconds,
                reviewedDurationBaselineSeconds = reviewedDurationBaselineSeconds,
            ),
        recoveryReason =
            recoveryReason?.let { value ->
                ActiveSessionRecoveryReason.entries.firstOrNull { it.name == value }
                    ?: ActiveSessionRecoveryReason.INVALID_ANCHORS
            },
        recoveryIntervalToken = recoveryIntervalToken,
        recoverySuggestedDurationSeconds = recoverySuggestedDurationSeconds,
        recoveryPromptShown = recoveryPromptShown,
    )
