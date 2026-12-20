package com.finnvek.knittools.domain.model

import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot

data class KnitSession(
    val id: Long = 0,
    val projectId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startRow: Int,
    val endRow: Int,
    val durationMinutes: Int,
    val durationSeconds: Long = durationMinutes.toLong() * 60L,
    val rowsWorked: Int = (endRow.toLong() - startRow).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    val zoneId: String? = null,
    val counterUnit: MainCounterLabelSlot? = null,
)
