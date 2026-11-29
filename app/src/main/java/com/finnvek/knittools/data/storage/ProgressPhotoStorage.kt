package com.finnvek.knittools.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.graphics.scale
import androidx.core.net.toUri
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProgressPhotoStorage
    @Inject
    constructor() {
        fun createPhotoFile(
            context: Context,
            projectId: Long,
        ): Pair<File, Uri> {
            val dir = File(context.filesDir, "progress_photos/$projectId")
            dir.mkdirs()
            val file = createUniquePhotoFile(dir)
            val uri = AppFileStorage.fileProviderUri(context, file)
            return file to uri
        }

        fun compressAndSave(
            context: Context,
            sourceUri: Uri,
            targetFile: File,
        ): Boolean {
            val original = decodeBoundedBitmap(context, sourceUri, MAX_DIMENSION) ?: return false

            val scaled = scaleDown(original, MAX_DIMENSION)
            return try {
                runCatching {
                    targetFile.outputStream().use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                }.getOrDefault(false)
            } finally {
                if (scaled !== original) scaled.recycle()
                original.recycle()
            }
        }

        fun deleteProjectPhotos(
            context: Context,
            projectId: Long,
        ) {
            val dir = File(context.filesDir, "progress_photos/$projectId")
            if (dir.exists()) {
                AppFileStorage.deleteFileOrDirectory(
                    file = dir,
                    failureMessagePrefix = "Progress photo file delete failed",
                )
            }
        }

        private fun createUniquePhotoFile(dir: File): File = StorageFileNames.uniqueTimestampedFile(dir, "", ".jpg")

        fun deletePhoto(
            context: Context,
            projectId: Long,
            photoUri: String,
        ) {
            val uri = photoUri.toUri()
            val file = AppFileStorage.resolveAppOwnedFile(context, uri) ?: return
            val projectRoot = File(context.filesDir, "progress_photos/$projectId")
            if (!file.isInside(projectRoot)) return
            AppFileStorage.deleteFileOrDirectory(
                file = file,
                failureMessagePrefix = "Progress photo file delete failed",
            )
        }

        fun deletePendingPhotoFile(filePath: String?) {
            val file = filePath?.let(::File) ?: return
            if (file.exists() && !file.delete()) {
                file.deleteOnExit()
            }
        }

        /**
         * Vain sovelluksen oman tiedoston puuttuminen on varma [PhotoAvailability.Missing].
         * Ulkoisen URIn lukuvirhe voi olla ohimenevä (lupa, irrotettu tallennustila), joten se on
         * [PhotoAvailability.Unreachable] eikä oikeuta tietokantarivin poistoa.
         */
        fun photoAvailability(
            context: Context,
            photoUri: String,
        ): PhotoAvailability {
            if (photoUri.isBlank()) return PhotoAvailability.Missing
            val uri = photoUri.toUri()
            val appOwnedFile = AppFileStorage.resolveAppOwnedFile(context, uri)
            if (appOwnedFile != null) {
                return if (appOwnedFile.exists()) PhotoAvailability.Available else PhotoAvailability.Missing
            }
            val readable =
                when (uri.scheme) {
                    "file" -> {
                        val file = uri.path?.let(::File)
                        file?.isFile == true && runCatching { file.inputStream().use { true } }.getOrDefault(false)
                    }

                    "content" -> {
                        runCatching {
                            context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
                        }.getOrDefault(false)
                    }

                    else -> {
                        false
                    }
                }
            return if (readable) PhotoAvailability.Available else PhotoAvailability.Unreachable
        }

        fun deleteTemporarySource(
            context: Context,
            sourceUri: Uri,
        ) {
            AppFileStorage.deleteIfAppOwned(context, sourceUri)
        }

        private fun scaleDown(
            bitmap: Bitmap,
            maxDimension: Int,
        ): Bitmap {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= maxDimension && height <= maxDimension) return bitmap

            val ratio = maxDimension.toFloat() / maxOf(width, height)
            val newWidth = (width * ratio).toInt().coerceAtLeast(1)
            val newHeight = (height * ratio).toInt().coerceAtLeast(1)
            return bitmap.scale(newWidth, newHeight)
        }

        private fun decodeBoundedBitmap(
            context: Context,
            sourceUri: Uri,
            maxDimension: Int,
        ): Bitmap? =
            runCatching {
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.contentResolver, sourceUri),
                ) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setTargetSampleSize(
                        calculateBitmapInSampleSize(info.size.width, info.size.height, maxDimension),
                    )
                }
            }.getOrNull()

        private companion object {
            const val MAX_DIMENSION = 1920
            const val JPEG_QUALITY = 80
        }

        private fun File.isInside(root: File): Boolean {
            val canonicalFile = canonicalFile
            val canonicalRoot = root.canonicalFile
            return canonicalFile == canonicalRoot ||
                canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
        }
    }

internal fun calculateBitmapInSampleSize(
    width: Int,
    height: Int,
    maxDimension: Int,
): Int {
    val safeMaxDimension = maxDimension.coerceAtLeast(1)
    val longestEdge = maxOf(width, height).coerceAtLeast(1)
    var sampleSize = 1
    while (longestEdge / sampleSize > safeMaxDimension && sampleSize <= Int.MAX_VALUE / 2) {
        sampleSize *= 2
    }
    return sampleSize
}

enum class PhotoAvailability {
    Available,

    /** Sovelluksen oma tiedosto puuttuu varmasti; rivin voi poistaa. */
    Missing,

    /** Ulkoista kuvaa ei juuri nyt voi lukea; piilotetaan, mutta rivi säilyy. */
    Unreachable,
}
