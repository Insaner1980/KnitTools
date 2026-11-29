package com.finnvek.knittools.data.storage

import android.annotation.SuppressLint
import com.finnvek.knittools.ui.screens.pattern.PatternImageImportLimits
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal class PatternImageTooLargeException : Exception()

internal class PatternImageInsufficientSpaceException : IOException("Insufficient space for pattern image import")

internal object PatternImageStagingFiles {
    fun sessionDirectory(
        filesDir: File,
        projectId: Long,
        sessionId: String,
    ): File = File(filesDir, "pattern_captures/$projectId/$sessionId")

    @SuppressLint("UsableSpace")
    fun openSpaceCheckedOutput(target: File): OutputStream =
        object : FilterOutputStream(target.outputStream()) {
            override fun write(value: Int) {
                requireSpace(1)
                out.write(value)
            }

            override fun write(
                buffer: ByteArray,
                offset: Int,
                length: Int,
            ) {
                requireSpace(length)
                out.write(buffer, offset, length)
            }

            private fun requireSpace(bytes: Int) {
                // Allocatable space also includes reclaimable caches.
                if (target.usableSpace - bytes < PatternImageImportLimits.MIN_FREE_SPACE_RESERVE_BYTES) {
                    throw PatternImageInsufficientSpaceException()
                }
            }
        }

    @Synchronized
    fun copyBounded(
        input: InputStream,
        target: File,
        maxBytes: Long,
        onChunk: () -> Unit = {},
    ): Long {
        target.parentFile?.mkdirs()
        var copiedBytes = 0L
        var completed = false
        try {
            openSpaceCheckedOutput(target).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    onChunk()
                    val read = input.read(buffer)
                    if (read < 0) break
                    copiedBytes += read
                    if (copiedBytes > maxBytes) throw PatternImageTooLargeException()
                    output.write(buffer, 0, read)
                }
            }
            completed = true
            return copiedBytes
        } finally {
            if (!completed && target.exists() && !target.delete()) target.deleteOnExit()
        }
    }
}
