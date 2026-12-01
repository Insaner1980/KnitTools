package com.finnvek.knittools.domain.model

import java.io.Serializable

data class RowReminder(
    val id: Long = 0,
    val projectId: Long,
    val targetRow: Int,
    val repeatInterval: Int? = null,
    val message: String,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) : Serializable {
    private companion object {
        // Keep compatibility with reminders saved before the UID was declared.
        private const val serialVersionUID = -3195380273810613013L
    }
}
