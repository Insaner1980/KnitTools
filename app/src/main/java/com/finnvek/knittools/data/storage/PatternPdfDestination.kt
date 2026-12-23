package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.system.Os
import com.finnvek.knittools.domain.model.takeWithoutSplittingSurrogatePair
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

internal data class PatternPdfDestination(
    val fileName: String,
    val share: Boolean,
    val volume: String = MediaStore.VOLUME_EXTERNAL_PRIMARY,
    val onSaved: () -> Unit = {},
) {
    val displayName: String
        get() {
            val clean = fileName.trim().replace(unsafeCharacters, "_")
            val name = if (clean.endsWith(".pdf", ignoreCase = true)) clean.dropLast(4) else clean
            return name.takeWithoutSplittingSurrogatePair(MAX_NAME_LENGTH).trimEnd().ifBlank { "pattern" } + ".pdf"
        }

    suspend fun publish(
        context: Context,
        completed: File,
        limits: PatternPdfExportLimits,
    ): Uri {
        coroutineContext.ensureActive()
        if (completed.length() == 0L) throw IOException("Empty PDF")
        if (share) return shareCopy(context, completed, displayName)
        return saveDownload(context, completed, displayName, limits)
    }

    private fun shareCopy(
        context: Context,
        completed: File,
        displayName: String,
    ): Uri {
        pruneShares(context.cacheDir)
        val directory = File(context.cacheDir, SHARE_DIRECTORY).apply { mkdirs() }
        val copy = File(directory, UUID.randomUUID().toString() + ".pdf")
        if (!completed.renameTo(copy)) throw IOException("Could not stage PDF for sharing")
        return runCatching { AppFileStorage.fileProviderUri(context, copy, displayName) }
            .onFailure { AppFileStorage.deleteFile(copy) }
            .getOrThrow()
    }

    private suspend fun saveDownload(
        context: Context,
        completed: File,
        displayName: String,
        limits: PatternPdfExportLimits,
    ): Uri {
        val resolver = context.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            resolver.insert(MediaStore.Downloads.getContentUri(volume), values)
                ?: throw IOException("Could not create pending PDF")
        return writePendingDownload(resolver, uri, values) {
            copyDownload(resolver, uri, completed, limits)
        }
    }

    internal suspend fun writePendingDownload(
        resolver: ContentResolver,
        uri: Uri,
        values: ContentValues,
        copy: suspend () -> Unit,
    ): Uri {
        runCatching {
            copy()
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            coroutineContext.ensureActive()
            if (resolver.update(uri, values, null, null) != 1) throw IOException("Could not publish PDF")
        }.onFailure { failure ->
            // Only our unpublished entry is eligible for cleanup.
            runCatching {
                if (resolver.delete(uri, MediaStore.Downloads.IS_PENDING + " = 1", null) != 1) {
                    throw IOException("Could not remove pending PDF")
                }
            }.onFailure { cleanup -> if (cleanup !== failure) failure.addSuppressed(cleanup) }
        }.getOrThrow()
        // The row is committed. Queue confirmation even if the viewer was closed during update().
        onSaved()
        return uri
    }

    private suspend fun copyDownload(
        resolver: ContentResolver,
        uri: Uri,
        completed: File,
        limits: PatternPdfExportLimits,
    ) {
        coroutineContext.ensureActive()
        val descriptor = resolver.openFileDescriptor(uri, "w") ?: throw IOException("Could not open pending PDF")
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
            completed.inputStream().use { input ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                var remaining = completed.length()
                while (remaining > 0) {
                    coroutineContext.ensureActive()
                    val stat = Os.fstatvfs(output.fd)
                    requireDownloadSpace(stat.f_bavail * stat.f_frsize, remaining, limits)
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    remaining -= count
                }
                output.fd.sync()
            }
        }
        val written = resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        if (written != completed.length()) throw IOException("Incomplete PDF download")
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 256 * 1024
        private const val SHARE_DIRECTORY = "shared_pattern_pdfs"
        private const val MAX_NAME_LENGTH = 60
        private val unsafeCharacters = Regex("""[\\/:*?"<>|\p{Cc}]""")

        fun requireDownloadSpace(
            available: Long,
            remaining: Long,
            limits: PatternPdfExportLimits,
        ) {
            if (available < limits.cacheReserveBytes || remaining > available - limits.cacheReserveBytes) {
                throw PatternPdfExportLimitException(PatternPdfExportLimitReason.CACHE_SPACE)
            }
        }

        fun additionalVolumes(context: Context): Map<String, String> {
            val storage = context.getSystemService(StorageManager::class.java) ?: return emptyMap()
            val mounted: Set<String> = MediaStore.getExternalVolumeNames(context)
            return buildMap {
                for (device in storage.storageVolumes) {
                    if (device.isPrimary || device.state != Environment.MEDIA_MOUNTED) continue
                    val name =
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            device.mediaStoreVolumeName
                        } else {
                            device.uuid?.lowercase()
                        }
                    if (name != null && name in mounted) put(name, device.getDescription(context))
                }
            }
        }

        // Receivers can open a granted URI asynchronously, even after the chooser closes.
        fun pruneShares(cache: File) {
            val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
            File(cache, SHARE_DIRECTORY).listFiles()?.forEach { file ->
                if (file.isFile && file.extension == "pdf" && file.lastModified() < cutoff) {
                    AppFileStorage.deleteFile(file)
                }
            }
        }
    }
}
