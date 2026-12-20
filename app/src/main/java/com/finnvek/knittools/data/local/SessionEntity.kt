package com.finnvek.knittools.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sessions",
    foreignKeys = [
        ForeignKey(
            entity = CounterProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["projectId"]),
        Index(value = ["startedAt"]),
        Index(value = ["endedAt", "startedAt"]),
        Index(value = ["projectId", "endedAt", "startedAt"]),
    ],
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val projectId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val startRow: Int,
    val endRow: Int,
    val durationMinutes: Int,
    @ColumnInfo(defaultValue = "0")
    val durationSeconds: Long = durationMinutes.toLong() * 60L,
    @ColumnInfo(defaultValue = "0")
    val rowsWorked: Int = (endRow.toLong() - startRow).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    val zoneId: String? = null,
    val counterUnit: String? = null,
)
