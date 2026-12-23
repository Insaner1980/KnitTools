package com.finnvek.knittools.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

internal const val PDF_RENDER_MAX_BITMAP_DIMENSION = 4096

internal data class PdfRenderBitmapSize(
    val width: Int,
    val height: Int,
)

internal fun calculatePdfRenderBitmapSize(
    pageWidth: Int,
    pageHeight: Int,
    targetWidth: Int,
    maxBitmapDimension: Int = PDF_RENDER_MAX_BITMAP_DIMENSION,
): PdfRenderBitmapSize {
    val safePageWidth = pageWidth.coerceAtLeast(1).toDouble()
    val safePageHeight = pageHeight.coerceAtLeast(1).toDouble()
    val safeMaxBitmapDimension = maxBitmapDimension.coerceAtLeast(1)
    val targetScale = targetWidth.coerceAtLeast(1).toDouble() / safePageWidth
    val maxScale = safeMaxBitmapDimension.toDouble() / max(safePageWidth, safePageHeight)
    val scale = min(targetScale, maxScale)
    return PdfRenderBitmapSize(
        width = (safePageWidth * scale).toInt().coerceIn(1, safeMaxBitmapDimension),
        height = (safePageHeight * scale).toInt().coerceIn(1, safeMaxBitmapDimension),
    )
}

class PdfPageRenderer private constructor(
    private val fileDescriptor: ParcelFileDescriptor,
) : Closeable {
    constructor(context: Context, uri: Uri) : this(
        requireNotNull(AppFileStorage.openReadDescriptor(context, uri)) { "PDF could not be opened" },
    )

    companion object {
        internal suspend fun open(
            context: Context,
            uri: Uri,
        ): PdfPageRenderer {
            if (uri.scheme != "content" || AppFileStorage.isInternalUri(context, uri)) {
                return PdfPageRenderer(context, uri)
            }
            val staged = File.createTempFile("legacy-pattern-", ".pdf", context.cacheDir)
            try {
                withTimeoutOrNull(PDF_COPY_TIMEOUT_MILLIS) {
                    ContentResolverBackupProviderIo
                        .forDocumentImport(context)
                        .read(uri, staged, PATTERN_PDF_IMPORT_MAX_BYTES) {}
                } ?: throw IOException("PDF open timed out")
                return PdfPageRenderer(ParcelFileDescriptor.open(staged, ParcelFileDescriptor.MODE_READ_ONLY))
            } finally {
                if (!staged.delete()) staged.deleteOnExit()
            }
        }
    }

    private val renderer = createRenderer(fileDescriptor)
    private var closed = false

    val pageCount: Int
        get() = renderer.pageCount

    @Synchronized
    internal fun pageSize(pageIndex: Int): PatternPdfSourcePageSize {
        require(pageIndex in 0 until pageCount) { "PDF page index is outside the document" }
        return renderer.openPage(pageIndex).use { page ->
            PatternPdfSourcePageSize(width = page.width, height = page.height)
        }
    }

    @Synchronized
    fun renderPage(
        pageIndex: Int,
        targetWidth: Int,
        maxBitmapDimension: Int = PDF_RENDER_MAX_BITMAP_DIMENSION,
    ): Bitmap {
        // Sivua ei vaihdeta hiljaa: merkinnät ja rivimäppäys viittaavat pyydettyyn sivunumeroon.
        require(pageIndex in 0 until pageCount) { "PDF page index is outside the document" }
        renderer.openPage(pageIndex).use { page ->
            val (width, height) =
                calculatePdfRenderBitmapSize(
                    pageWidth = page.width,
                    pageHeight = page.height,
                    targetWidth = targetWidth,
                    maxBitmapDimension = maxBitmapDimension,
                )
            val bitmap = createBitmap(width, height)
            return runCatching {
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }.onFailure { bitmap.recycle() }
                .getOrThrow()
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        try {
            renderer.close()
        } finally {
            fileDescriptor.close()
        }
    }

    private fun createRenderer(fileDescriptor: ParcelFileDescriptor): PdfRenderer =
        runCatching { PdfRenderer(fileDescriptor) }
            .getOrElse { failure ->
                runCatching { fileDescriptor.close() }
                throw failure
            }
}
