package com.finnvek.knittools.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.net.toUri
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class ProgressPhotoStorage
    @Inject
    constructor() {
        fun createPhotoFile(
            context: Context,
            projectId: Long,
            pending: Boolean = false,
        ): Pair<File, Uri> {
            val project = File(context.filesDir, "progress_photos/$projectId")
            val dir = if (pending) File(project, "pending") else project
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
            val bitmap = decodeBoundedBitmap(context, sourceUri) ?: return false

            return try {
                runCatching {
                    targetFile.outputStream().use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                    }
                }.getOrDefault(false)
            } finally {
                bitmap.recycle()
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

        internal fun isDecodablePhoto(
            context: Context,
            photoUri: String,
        ): Boolean {
            val photo = decodeBoundedBitmap(context, photoUri.toUri(), maxDimension = 64) ?: return false
            photo.recycle()
            return true
        }

        private fun decodeBoundedBitmap(
            context: Context,
            sourceUri: Uri,
            maxDimension: Int = MAX_DIMENSION,
        ): Bitmap? =
            runCatching {
                ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.contentResolver, sourceUri),
                ) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val size = info.size
                    val longestEdge = maxOf(size.width, size.height)
                    if (longestEdge > maxDimension) {
                        val scale = maxDimension.toDouble() / longestEdge
                        decoder.setTargetSize(
                            (size.width * scale).roundToInt().coerceAtLeast(1),
                            (size.height * scale).roundToInt().coerceAtLeast(1),
                        )
                    }
                }
            }.getOrNull()

        companion object {
            internal fun pruneAbandonedCaptures(context: Context) {
                val root = File(context.filesDir.canonicalFile, "progress_photos")
                val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
                for (project in root.listFiles().orEmpty()) {
                    if (project.name.toLongOrNull() == null) continue
                    val pending = File(project, "pending")
                    if (pending.canonicalFile != pending.absoluteFile) continue
                    pending.listFiles().orEmpty().forEach { file ->
                        if (file.extension == "jpg" && file.isFile && file.lastModified() in 1L until cutoff) {
                            AppFileStorage.deleteFile(file)
                        }
                    }
                }
            }

            private const val MAX_DIMENSION = 1920
            private const val JPEG_QUALITY = 80
        }

        private fun File.isInside(root: File): Boolean {
            val canonicalFile = canonicalFile
            val canonicalRoot = root.canonicalFile
            return canonicalFile == canonicalRoot ||
                canonicalFile.path.startsWith(canonicalRoot.path + File.separator)
        }
    }

enum class PhotoAvailability {
    Available,

    /** Sovelluksen oma tiedosto puuttuu varmasti; rivin voi poistaa. */
    Missing,

    /** Ulkoista kuvaa ei juuri nyt voi lukea; piilotetaan, mutta rivi säilyy. */
    Unreachable,
}
