package com.finnvek.knittools.analytics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.security.MessageDigest

internal enum class CameraPhase {
    PROJECT_CAMERA,
    PROJECT_SAVE,
    PATTERN_CAMERA,
    PATTERN_INSPECTION,
}

// Only Android sees the opaque marker. A new consent period cannot match an old exit.
internal fun CameraPhase.marker(generation: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest("$generation:$name".toByteArray())

internal fun cameraExitFor(
    summary: ByteArray?,
    generation: String,
    reason: Int,
): CameraProcessExit? {
    if (summary == null) return null
    val phase = CameraPhase.entries.firstOrNull { it.marker(generation).contentEquals(summary) } ?: return null
    return CameraProcessExit(phase, reason)
}

internal fun markCameraPhase(
    context: Context,
    phase: CameraPhase?,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val generation = processCrashReporting.captureGeneration ?: return
    try {
        context.getSystemService(ActivityManager::class.java)
            ?.setProcessStateSummary(phase?.marker(generation))
    } catch (_: RuntimeException) {
        // Android can throttle process summaries. Never interrupt capture or saving.
    }
}

internal class CameraProcessExit(
    phase: CameraPhase,
    reason: Int,
) : Exception("Camera phase=${phase.name}, Android exit reason=$reason")

internal fun previousCameraExit(
    context: Context,
    generation: String,
): CameraProcessExit? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val manager = context.getSystemService(ActivityManager::class.java) ?: return null
    val exit = manager.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return null
    val report = cameraExitFor(exit.processStateSummary, generation, exit.reason) ?: return null
    val storage = context.getSharedPreferences("crash_reporting_storage", Context.MODE_PRIVATE)
    if (storage.getLong("camera_exit_time", 0L) == exit.timestamp) return null
    storage.edit { putLong("camera_exit_time", exit.timestamp) }
    return report
}
