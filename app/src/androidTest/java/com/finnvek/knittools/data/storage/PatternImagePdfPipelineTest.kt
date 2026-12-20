package com.finnvek.knittools.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.media.ExifInterface
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.ui.screens.pattern.PatternImageImportLimits
import com.finnvek.knittools.ui.screens.pattern.PatternImageSelection
import com.finnvek.knittools.ui.screens.pattern.StagedPatternPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.Base64
import java.util.UUID
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class PatternImagePdfPipelineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val projectId = System.currentTimeMillis()
    private val storage = PatternDocumentStorage(Dispatchers.IO)
    private val fixtureDir = File(context.cacheDir, "pattern-image-test-${UUID.randomUUID()}").apply { mkdirs() }

    @After
    fun cleanUp() {
        File(context.filesDir, "pattern_captures/$projectId/session-a").deleteRecursively()
        fixtureDir.deleteRecursively()
        File(context.filesDir, "pattern_pdfs/$projectId").deleteRecursively()
    }

    @Test
    fun adjustedPagesRenderEveryCornerInTheCorrectOrientation() {
        val source = File(fixtureDir, "corners.png")
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.MAGENTA)
        val corners = floatArrayOf(8f, 8f, 312f, 8f, 8f, 232f, 312f, 232f)
        val image = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(Color.GRAY)
            val canvas = Canvas(image)
            val paint = Paint()
            colors.forEachIndexed { index, color ->
                paint.color = color
                canvas.drawCircle(corners[index * 2], corners[index * 2 + 1], 7f, paint)
            }
            source.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            image.recycle()
        }
        val unchanged = source.readBytes()
        val angles = listOf(0 to 0, 0 to -35, 0 to 35, 1 to 0, 2 to 0, 3 to 0, 3 to -35, 0 to -150, 0 to 150)
        val pages =
            angles.mapIndexed { index, (turns, fine) ->
                page(source, "$index").copy(adjustment = PatternImageAdjustment(turns, fine))
            }
        val pdf = runBlocking { storage.convertImagesToPdf(context, projectId, pages, "corners.pdf") { _, _ -> } }
        assertTrue(source.readBytes().contentEquals(unchanged))
        requireNotNull(context.contentResolver.openFileDescriptor(pdf.first.toUri(), "r")).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertEquals(angles.size, renderer.pageCount)
                angles.forEachIndexed { index, (turns, fine) ->
                    renderer.openPage(index).use { page ->
                        verifyRotatedCorners(page, turns, fine, corners, colors)
                    }
                }
            }
        }
    }

    private fun verifyRotatedCorners(
        page: PdfRenderer.Page,
        turns: Int,
        fine: Int,
        corners: FloatArray,
        colors: List<Int>,
    ) {
        if (fine == 0) {
            assertEquals(if (turns % 2 == 0) 320 else 240, page.width)
            assertEquals(if (turns % 2 == 0) 240 else 320, page.height)
        }
        val points = corners.copyOf()
        Matrix().apply {
            setRotate(turns * 90f + fine / 10f, 160f, 120f)
            postTranslate(page.width / 2f - 160f, page.height / 2f - 120f)
            mapPoints(points)
        }
        val rendered = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
        try {
            page.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            colors.forEachIndexed { index, color ->
                assertColorNear(
                    color,
                    rendered.getPixel(points[index * 2].roundToInt(), points[index * 2 + 1].roundToInt()),
                )
            }
            if (fine != 0) assertColorNear(Color.WHITE, rendered.getPixel(0, 0))
            if (InstrumentationRegistry.getArguments().getString("closedTestingEvidence") == "true") {
                val evidence = File(requireNotNull(context.getExternalFilesDir(null)), "closed-testing-evidence")
                evidence.mkdirs()
                File(evidence, "pdf-corners-${turns}x$fine.png").outputStream().use {
                    assertTrue(rendered.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            }
        } finally {
            rendered.recycle()
        }
    }

    // CPD-OFF: PDF-renderointifixture pidetaan sivujarjestystestin yhteydessa.
    @Test
    fun multiPagePdfPreservesVisiblePageOrder() {
        val red = imageFile("red.png", 40, 20, Color.RED)
        val blue = imageFile("blue.png", 20, 40, Color.BLUE)
        val pages = listOf(page(red, "red"), page(blue, "blue"))

        val result = runBlocking { storage.convertImagesToPdf(context, projectId, pages, "ordered.pdf") { _, _ -> } }

        val resultUri = result.first.toUri()
        val pdfFile = File(resultUri.path ?: "")
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertEquals(2, renderer.pageCount)
                assertColorNear(Color.RED, renderedCenter(renderer, 0))
                assertColorNear(Color.BLUE, renderedCenter(renderer, 1))
            }
        }
    }

    // CPD-ON

    @Test
    fun transparentInputIsPaintedOnWhitePdfPage() {
        val transparent = File(fixtureDir, "transparent.png")
        Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).also { bitmap ->
            for (x in 12..18) for (y in 7..13) bitmap.setPixel(x, y, Color.RED)
            transparent.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }

        val result =
            runBlocking {
                storage.convertImagesToPdf(
                    context,
                    projectId,
                    listOf(page(transparent, "transparent")),
                    "white.pdf",
                ) { _, _ -> }
            }
        val resultUri = result.first.toUri()
        val pdfFile = File(resultUri.path ?: "")

        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                renderer.openPage(0).use { pdfPage ->
                    val rendered = Bitmap.createBitmap(pdfPage.width, pdfPage.height, Bitmap.Config.ARGB_8888)
                    pdfPage.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    assertColorNear(Color.WHITE, rendered.getPixel(1, 1))
                    assertColorNear(Color.RED, rendered.getPixel(rendered.width / 2, rendered.height / 2))
                    rendered.recycle()
                }
            }
        }
    }

    @Test
    fun decoderBoundsLongEdgeAndAppliesExifOrientation() {
        val large = imageFile("large.jpg", 3600, 1800, Color.GREEN, Bitmap.CompressFormat.JPEG)
        val rotated = imageFile("rotated.jpg", 80, 40, Color.MAGENTA, Bitmap.CompressFormat.JPEG)
        ExifInterface(rotated.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val largeInfo = storage.inspectStagedImage(large)
        val rotatedInfo = storage.inspectStagedImage(rotated)

        assertEquals(PatternImageImportLimits.MAX_LONG_EDGE_PIXELS, maxOf(largeInfo.width, largeInfo.height))
        assertEquals(40, rotatedInfo.width)
        assertEquals(80, rotatedInfo.height)
    }

    @Test
    fun animatedInputIsRejectedBeforePdfCreation() {
        val animated = File(fixtureDir, "animated.gif")
        animated.writeBytes(Base64.getDecoder().decode(TWO_FRAME_GIF_BASE64))

        val failure =
            assertThrows(PatternImageValidationException::class.java) {
                storage.inspectStagedImage(animated)
            }

        assertEquals(PatternImageFailureReason.ANIMATED, failure.reason)
    }

    @Test
    fun cameraCaptureUsesTheSameActualByteLimitAsGalleryImport() {
        val oversized = File(fixtureDir, "oversized-camera.jpg")
        RandomAccessFile(oversized, "rw").use { file ->
            file.setLength(PatternImageImportLimits.MAX_BYTES_PER_IMAGE + 1L)
        }

        val failure =
            assertThrows(PatternImageStageException::class.java) {
                storage.inspectCameraCapture(oversized)
            }

        assertEquals(PatternImageStageFailure.IMAGE_TOO_LARGE, failure.reason)
    }

    @Test
    fun selectedImagesAreCopiedImmediatelyIntoOwnedSessionInPickerOrder() {
        val first = imageFile("first.png", 30, 20, Color.RED)
        val second = imageFile("second.png", 20, 30, Color.BLUE)

        val result =
            runBlocking {
                storage.stageSelectedImages(
                    context = context,
                    projectId = projectId,
                    sessionId = "session-a",
                    existingSelection = PatternImageSelection(),
                    sourceUris = listOf(first.toUri(), second.toUri()),
                )
            }

        assertEquals(
            listOf(first.toUri().toString(), second.toUri().toString()),
            result.pages.map { it.sourceUri },
        )
        result.pages.forEach { staged ->
            assertTrue(File(staged.stagedPath).isFile)
            assertTrue(File(staged.stagedPath).canonicalPath.startsWith(context.filesDir.canonicalPath))
        }
    }

    @Test
    fun invalidPickerBatchDoesNotLeavePartiallyStagedPages() {
        val valid = imageFile("valid.png", 30, 20, Color.RED)
        val invalid = File(fixtureDir, "invalid.jpg").apply { writeText("not an image") }
        val sessionId = "session-invalid"

        assertThrows(PatternImageStageException::class.java) {
            runBlocking {
                storage.stageSelectedImages(
                    context = context,
                    projectId = projectId,
                    sessionId = sessionId,
                    existingSelection = PatternImageSelection(),
                    sourceUris = listOf(valid.toUri(), invalid.toUri()),
                )
            }
        }

        val sessionDirectory = PatternImageStagingFiles.sessionDirectory(context.filesDir, projectId, sessionId)
        assertFalse(sessionDirectory.exists())
    }

    @Test
    fun conversionWritesPageDataBeforeStartingTheNextPage() {
        val image = File(fixtureDir, "noise.png")
        val size = 128
        val random = java.util.Random(42)
        val pixels = IntArray(size * size) { random.nextInt() or Color.BLACK }
        val bitmap = Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        try {
            image.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        val directory = File(context.filesDir, "pattern_pdfs/$projectId")
        val pages = List(3) { page(image, "page-$it") }
        val sizes = mutableListOf<Long>()
        runBlocking {
            storage.convertImagesToPdf(context, projectId, pages, "streamed.pdf") { _, _ ->
                val pendingPdf = directory.listFiles().orEmpty().single { it.extension == "tmp" }
                sizes += pendingPdf.length()
            }
        }
        assertEquals(pages.size, sizes.size)
        assertTrue(sizes.first() > 0)
        assertTrue(sizes.zipWithNext().all { (previous, next) -> next > previous })
    }

    @Test
    fun cancellationBeforePublishLeavesNoPartialPdf() {
        val first = imageFile("first.png", 30, 20, Color.RED)
        val second = imageFile("second.png", 20, 30, Color.BLUE)

        assertThrows(CancellationException::class.java) {
            runBlocking {
                storage.convertImagesToPdf(
                    context = context,
                    projectId = projectId,
                    pages = listOf(page(first, "first"), page(second, "second")),
                    fileName = "cancelled.pdf",
                ) { current, _ ->
                    if (current == 1) throw CancellationException("test cancellation")
                }
            }
        }

        val outputDirectory = File(context.filesDir, "pattern_pdfs/$projectId")
        assertTrue(outputDirectory.listFiles().isNullOrEmpty())
    }

    @Test
    fun existingOutputNamePublishesToCollisionSafePdf() {
        val source = imageFile("page.png", 30, 20, Color.GREEN)
        val pages = listOf(page(source, "page"))

        val first = runBlocking { storage.convertImagesToPdf(context, projectId, pages, "same.pdf") { _, _ -> } }
        val second = runBlocking { storage.convertImagesToPdf(context, projectId, pages, "same.pdf") { _, _ -> } }

        assertEquals("same.pdf", first.second)
        assertEquals("same-1.pdf", second.second)
        assertTrue(File(first.first.toUri().path ?: "").isFile)
        assertTrue(File(second.first.toUri().path ?: "").isFile)
    }

    private fun page(
        file: File,
        id: String,
    ): StagedPatternPage {
        val info = storage.inspectStagedImage(file)
        return StagedPatternPage(
            id = id,
            sourceUri = "content://fixture/$id",
            stagedPath = file.absolutePath,
            byteCount = file.length(),
            width = info.width,
            height = info.height,
        )
    }

    private fun imageFile(
        name: String,
        width: Int,
        height: Int,
        color: Int,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG,
    ): File =
        File(fixtureDir, name).also { file ->
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                bitmap.eraseColor(color)
                file.outputStream().use { bitmap.compress(format, 95, it) }
                bitmap.recycle()
            }
        }

    private fun renderedCenter(
        renderer: PdfRenderer,
        pageIndex: Int,
    ): Int =
        renderer.openPage(pageIndex).use { page ->
            val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val color = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            bitmap.recycle()
            color
        }

    private fun assertColorNear(
        expected: Int,
        actual: Int,
    ) {
        assertTrue(kotlin.math.abs(Color.red(expected) - Color.red(actual)) <= 8)
        assertTrue(kotlin.math.abs(Color.green(expected) - Color.green(actual)) <= 8)
        assertTrue(kotlin.math.abs(Color.blue(expected) - Color.blue(actual)) <= 8)
    }

    private companion object {
        const val TWO_FRAME_GIF_BASE64 =
            "R0lGODlhAgABAIEAAP8AAAAAAAAAAAAAACH/C05FVFNDQVBFMi4wAwEAAAAh+QQACgAAACwAAAAAAgABAAAIBQABAAgIACH5BAEKAAEALAAAAAACAAEAgQAA/wAAAAAAAAAAAAgFAAEACAgAOw=="
    }
}
