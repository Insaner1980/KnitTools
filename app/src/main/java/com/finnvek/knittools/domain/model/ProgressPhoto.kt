package com.finnvek.knittools.domain.model

data class ProgressPhoto(
    val id: Long = 0,
    val projectId: Long,
    val photoUri: String,
    val rowNumber: Int,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val historyIdAtCapture: Long? = null,
) {
    val recordedCount: Int?
        get() = rowNumber.takeUnless { it == 0 && historyIdAtCapture == null }
}
