package com.finnvek.knittools.data.storage

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.io.IOException

object AppFileStorage {
    fun fileProviderAuthority(context: Context): String = "${context.packageName}.fileprovider"

    fun fileProviderUri(
        context: Context,
        file: File,
        displayName: String? = null,
    ): Uri =
        if (displayName == null) {
            FileProvider.getUriForFile(context, fileProviderAuthority(context), file)
        } else {
            FileProvider.getUriForFile(context, fileProviderAuthority(context), file, displayName)
        }

    fun shareUriForAppOwnedFile(
        context: Context,
        uri: Uri,
    ): Uri? = resolveAppOwnedFile(context, uri)?.let { file -> fileProviderUri(context, file) }

    fun openReadDescriptor(
        context: Context,
        uri: Uri,
    ): ParcelFileDescriptor? {
        val appOwnedFile = resolveAppOwnedFile(context, uri)
        if (appOwnedFile != null) {
            return appOwnedFile
                .takeIf(File::isFile)
                ?.let { file -> ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY) }
        }
        if (isInternalUri(context, uri)) return null
        return context.contentResolver.openFileDescriptor(uri, "r")
    }

    fun deleteUri(
        context: Context,
        uriString: String,
    ) {
        if (uriString.isBlank()) return
        deleteUri(context, uriString.toUri())
    }

    fun deleteUri(
        context: Context,
        uri: Uri,
    ) {
        runCatching {
            resolveAppOwnedFile(context, uri)?.let { file ->
                deleteFile(file)
                return@runCatching
            }
            when (uri.scheme) {
                "file" -> deleteFile(File(uri.path ?: return))
                "content" -> context.contentResolver.delete(uri, null, null)
            }
        }
    }

    fun deleteIfAppOwned(
        context: Context,
        uriString: String,
    ) {
        if (uriString.isBlank()) return
        deleteIfAppOwned(context, uriString.toUri())
    }

    fun deleteIfAppOwned(
        context: Context,
        uri: Uri,
    ) {
        if (isAppOwnedUri(context, uri)) {
            deleteUri(context, uri)
        }
    }

    fun isAppOwnedUri(
        context: Context,
        uri: Uri,
    ): Boolean = resolveAppOwnedFile(context, uri) != null

    // Reject incoming links to our own provider, including shared exports forwarded by another app.
    internal fun isInternalUri(
        context: Context,
        uri: Uri,
    ): Boolean =
        when (uri.scheme) {
            "content" -> {
                uri.authority == fileProviderAuthority(context)
            }

            "file" -> {
                val path = uri.path.orEmpty()
                val root = context.filesDir.absolutePath
                path == root || path.startsWith(root + File.separator) || isAppOwnedUri(context, uri)
            }

            else -> {
                false
            }
        }

    internal fun deleteFileOrDirectory(
        file: File,
        failureMessagePrefix: String,
    ) {
        if (!file.exists()) return
        val deleted =
            if (file.isDirectory) {
                file.deleteRecursively()
            } else {
                file.delete()
            }
        if (!deleted && file.exists()) {
            scheduleDeleteOnExit(file)
            throw IOException(failureMessagePrefix)
        }
    }

    fun resolveAppOwnedFile(
        context: Context,
        uri: Uri,
    ): File? =
        runCatching {
            when (uri.scheme) {
                "file" -> uri.path?.let(::File)?.takeIf { it.isInside(context.filesDir) }
                "content" -> resolveFileProviderUri(context, uri)
                else -> null
            }
        }.getOrNull()

    private fun resolveFileProviderUri(
        context: Context,
        uri: Uri,
    ): File? {
        if (uri.authority != fileProviderAuthority(context)) return null
        val segments: List<String> = uri.pathSegments
        val root = segments.firstOrNull() ?: return null
        val rootDir =
            when (root) {
                "yarn_photos" -> File(context.filesDir, "yarn_photos")
                "progress_photos" -> File(context.filesDir, "progress_photos")
                "pattern_captures" -> File(context.filesDir, "pattern_captures")
                "pattern_pdfs" -> File(context.filesDir, "pattern_pdfs")
                "patterns" -> File(context.filesDir, "patterns")
                else -> return null
            }
        val file = segments.drop(1).fold(rootDir) { parent, segment -> File(parent, segment) }
        return file.takeIf { it.isInside(rootDir) && it.isInside(context.filesDir) }
    }

    internal fun deleteFile(file: File) {
        if (file.exists() && !file.delete()) {
            file.deleteOnExit()
        }
    }

    private fun scheduleDeleteOnExit(file: File) {
        if (file.isDirectory) {
            file.listFiles()?.forEach(::scheduleDeleteOnExit)
        }
        file.deleteOnExit()
    }
}

private fun File.isInside(root: File): Boolean {
    val canonicalFile = canonicalFile
    val canonicalRoot = root.canonicalFile
    return canonicalFile == canonicalRoot ||
        canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
}
