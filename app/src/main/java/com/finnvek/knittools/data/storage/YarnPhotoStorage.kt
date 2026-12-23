package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.storage.StorageManager
import androidx.core.net.toUri
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class YarnPhotoStorage
    @Inject
    constructor() {
        suspend fun copyPhoto(
            context: Context,
            cardId: Long,
            sourceUri: Uri,
        ): String {
            val dir = yarnPhotoDir(context, cardId)
            dir.mkdirs()
            val targetFile = StorageFileNames.uniqueTimestampedFile(dir, "yarn-", ".jpg")
            var copied = false
            try {
                if (!hasYarnPhotoSpace(context)) {
                    throw IOException("Not enough storage for yarn photo")
                }
                copyPhotoSource(context, sourceUri, targetFile)
                validatePhoto(targetFile)
                copied = true
                return targetFile.toUri().toString()
            } finally {
                if (!copied) AppFileStorage.deleteIfAppOwned(context, targetFile.toUri())
            }
        }

        fun pruneUnreferencedPhotos(
            context: Context,
            referencedPhotoUris: Set<String>,
        ) {
            val root = yarnPhotoRoot(context)
            if (!root.exists()) return

            val referencedFiles =
                referencedPhotoUris
                    .mapNotNull { uriString ->
                        runCatching {
                            AppFileStorage.resolveAppOwnedFile(context, uriString.toUri())?.canonicalFile
                        }.getOrNull()
                    }.toSet()

            root
                .walkBottomUp()
                .filterNot { file -> file == root }
                .forEach { file ->
                    when {
                        file.isFile -> {
                            val canonical = file.safeCanonicalFile()
                            if (canonical != null && canonical !in referencedFiles) deleteIfPossible(file)
                        }

                        file.isDirectory && file.listFiles()?.isEmpty() == true -> {
                            deleteIfPossible(file)
                        }
                    }
                }
        }

        private fun yarnPhotoDir(
            context: Context,
            cardId: Long,
        ): File = File(yarnPhotoRoot(context), cardId.toString())

        private fun yarnPhotoRoot(context: Context): File = File(context.filesDir, YARN_PHOTO_ROOT)

        private suspend fun copyPhotoSource(
            context: Context,
            sourceUri: Uri,
            targetFile: File,
        ) {
            if (sourceUri.scheme == ContentResolver.SCHEME_CONTENT) {
                copyProviderPhoto(context, sourceUri, targetFile)
            } else {
                runInterruptible {
                    val input =
                        context.contentResolver.openInputStream(sourceUri)
                            ?: throw IOException("Unable to open yarn photo")
                    input.use { stream ->
                        targetFile.outputStream().use { output ->
                            copyYarnPhotoWithLimit(stream, output, usableSpace = targetFile::getUsableSpace)
                        }
                    }
                }
            }
        }

        private suspend fun copyProviderPhoto(
            context: Context,
            sourceUri: Uri,
            targetFile: File,
        ) {
            val caller = currentCoroutineContext()
            ContentResolverBackupProviderIo.forDocumentImport(context).readTo(
                sourceUri,
                YARN_PHOTO_MAX_BYTES,
                { PatternImageStagingFiles.openSpaceCheckedOutput(targetFile) },
                { caller.ensureActive() },
            ) { throw IOException("Yarn photo exceeds size limit") }
            if (targetFile.length() == 0L) throw IOException("Yarn photo is empty")
        }

        private fun hasYarnPhotoSpace(context: Context): Boolean =
            try {
                val storageManager = context.getSystemService(StorageManager::class.java)
                val storageUuid = storageManager.getUuidForPath(context.filesDir)
                storageManager.getAllocatableBytes(storageUuid) >=
                    YARN_PHOTO_MAX_BYTES + YARN_PHOTO_FREE_SPACE_RESERVE_BYTES
            } catch (_: IOException) {
                false
            }

        private fun File.safeCanonicalFile(): File? = runCatching { canonicalFile }.getOrNull()

        private fun deleteIfPossible(file: File) {
            runCatching {
                AppFileStorage.deleteFileOrDirectory(
                    file = file,
                    failureMessagePrefix = "Yarn photo file delete failed",
                )
            }
        }

        internal companion object {
            const val YARN_PHOTO_ROOT = "yarn_photos"
            const val YARN_PHOTO_MAX_BYTES = 25L * 1_024L * 1_024L
            const val YARN_PHOTO_FREE_SPACE_RESERVE_BYTES = 32L * 1_024L * 1_024L
        }
    }

internal fun copyYarnPhotoWithLimit(
    input: InputStream,
    output: OutputStream,
    maxBytes: Long = YarnPhotoStorage.YARN_PHOTO_MAX_BYTES,
    usableSpace: () -> Long = { Long.MAX_VALUE },
): Long {
    require(maxBytes >= 0L)
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var copied = 0L
    while (true) {
        val read = readYarnPhotoChunk(input, buffer)
        if (read < 0) {
            if (copied == 0L) throw IOException("Yarn photo is empty")
            return copied
        }
        val failure =
            when {
                read > maxBytes - copied -> {
                    "Yarn photo exceeds size limit"
                }

                usableSpace() - read < YarnPhotoStorage.YARN_PHOTO_FREE_SPACE_RESERVE_BYTES -> {
                    "Not enough storage for yarn photo"
                }

                else -> {
                    null
                }
            }
        if (failure != null) throw IOException(failure)
        output.write(buffer, 0, read)
        copied += read
    }
}

private fun readYarnPhotoChunk(
    input: InputStream,
    buffer: ByteArray,
): Int {
    if (Thread.currentThread().isInterrupted) {
        throw IOException("Yarn photo import cancelled")
    }
    return input.read(buffer)
}

private const val PHOTO_VALIDATION_MAX_EDGE = 256

internal fun validatePhoto(file: File) {
    try {
        ImageDecoder
            .decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val longEdge = maxOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize(((longEdge - 1) / PHOTO_VALIDATION_MAX_EDGE + 1).coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }.recycle()
    } catch (failure: IOException) {
        throw IOException("Yarn photo is not a readable image", failure)
    } catch (failure: OutOfMemoryError) {
        throw IOException("Yarn photo could not be decoded", failure)
    }
}
