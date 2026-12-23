package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.AssetFileDescriptor
import android.database.MatrixCursor
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import com.finnvek.knittools.domain.model.NormalizedPatternBounds
import com.finnvek.knittools.domain.model.PatternAnnotation
import com.finnvek.knittools.domain.model.PatternAnnotationKind
import com.finnvek.knittools.domain.model.TextBoxPayload
import com.finnvek.knittools.ui.screens.pattern.patternPdfChooser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PatternPdfExporterTest {
    @get:Rule val fixture = TemporaryFolder(ApplicationProvider.getApplicationContext<Context>().cacheDir)
    private lateinit var context: Context
    private lateinit var exporter: PatternPdfExporter

    @Before
    fun setUp() {
        context =
            object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
                override fun getCacheDir(): File = fixture.root
            }
        exporter =
            PatternPdfExporter.createForTest(
                context = context,
                ioDispatcher = Dispatchers.IO,
                cacheSpaceProvider = { Long.MAX_VALUE },
            )
    }

    @Test
    fun exportWritesEveryPageAndUnicodeAnnotation() =
        runBlocking {
            val source = createPdf("source-multi.pdf", pageCount = 2)
            val destination = File(context.cacheDir, "annotated-multi.pdf")
            val progress = mutableListOf<PatternPdfExportProgress>()

            exportShareForTest(
                source = source,
                output = destination,
                annotations = listOf(unicodeTextAnnotation()),
                style = renderStyle(),
                onProgress = progress::add,
            )

            PdfPageRenderer(context, source.toUri()).use { original ->
                PdfPageRenderer(context, destination.toUri()).use { rendered ->
                    assertEquals(2, rendered.pageCount)
                    repeat(
                        rendered.pageCount,
                    ) { page -> assertEquals(original.pageSize(page), rendered.pageSize(page)) }
                    val annotatedPage = rendered.renderPage(0, targetWidth = 300)
                    val plainPage = original.renderPage(0, targetWidth = 300)
                    try {
                        assertTrue(
                            (31..269).any { x ->
                                (41..119).any { y ->
                                    Color.red(annotatedPage.getPixel(x, y)) < 128 &&
                                        Color.red(plainPage.getPixel(x, y)) >= 128
                                }
                            },
                        )
                    } finally {
                        plainPage.recycle()
                        annotatedPage.recycle()
                    }
                }
            }
            assertEquals(PatternPdfExportProgress(2, 2), progress.last())
            assertTrue(destination.length() > 0L)
            assertTempDirectoryEmpty()
        }

    @Test
    fun cancellationCleansTemporaryFile() =
        runBlocking {
            val source = createPdf("source-cancel.pdf", pageCount = 2)
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-cancel.pdf")

            val failure =
                runCatching {
                    exporter.export(
                        sourceUri = source.toUri(),
                        destination = PatternPdfDestination(destination.name, share = true),
                        annotations = emptyList(),
                        trackerHighlights = emptyMap(),
                        style = renderStyle(),
                    ) { progress ->
                        if (progress.completedPages == 1) throw CancellationException("test cancellation")
                    }
                }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertFalse(destination.exists())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun failedExportNeverTouchesExistingMediaStoreEntries() =
        runBlocking {
            val source = createPdf("source-render-failure.pdf", pageCount = 1)
            val resolver = context.contentResolver
            for (input in listOf(source, File(context.cacheDir, "missing-source.pdf"))) {
                for (original in listOf(byteArrayOf(), SENTINEL)) {
                    val values =
                        ContentValues().apply {
                            put(MediaStore.Downloads.DISPLAY_NAME, "knittools-export-test-${UUID.randomUUID()}.pdf")
                            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                            put(MediaStore.Downloads.IS_PENDING, 1)
                        }
                    val destination = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
                    try {
                        requireNotNull(resolver.openOutputStream(destination)).use { it.write(original) }
                        val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                        assertEquals(1, resolver.update(destination, published, null, null))
                        assertEquals(original.isEmpty(), IncompleteDestination.isEmpty(context, destination))

                        val failure =
                            runCatching {
                                exporter.export(
                                    sourceUri = input.toUri(),
                                    destination =
                                        PatternPdfDestination(
                                            values.getAsString(MediaStore.Downloads.DISPLAY_NAME),
                                            share = false,
                                        ),
                                    annotations = emptyList(),
                                    trackerHighlights = emptyMap(),
                                    style = renderStyle(),
                                    onProgress = { throw IOException("Synthetic render failure") },
                                )
                            }.exceptionOrNull()

                        assertTrue("Expected an export failure for ${input.name}", failure is IOException)
                        val cursor = requireNotNull(resolver.query(destination, null, null, null, null))
                        val exists = cursor.use { it.moveToFirst() }
                        assertTrue("Existing item must survive failed export", exists)
                        if (exists) {
                            val actual = requireNotNull(resolver.openInputStream(destination)).use { it.readBytes() }
                            assertArrayEquals(original, actual)
                        }
                    } finally {
                        resolver.delete(destination, null, null)
                    }
                }
            }
            assertTempDirectoryEmpty()
        }

    @Test
    fun cancelledPreparationRemovesAnOwnedEmptyMediaStoreItem() =
        runBlocking {
            val resolver = context.contentResolver
            val values =
                ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, "knittools-cancel-${UUID.randomUUID()}.pdf")
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                }
            val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            try {
                requireNotNull(resolver.openOutputStream(uri)).close()
                val failure =
                    runCatching {
                        IncompleteDestination.writeWithCleanup(context, uri) { throw CancellationException("cancel") }
                    }.exceptionOrNull()
                assertTrue(failure is CancellationException)
                requireNotNull(resolver.query(uri, null, null, null, null)).use { assertFalse(it.moveToFirst()) }
            } finally {
                resolver.delete(uri, null, null)
            }
        }

    @Test
    fun failureBeforeCopyPreservesDestinationThatIsNoLongerEmpty() =
        runBlocking {
            val source = createPdf("source-render-failure.pdf", pageCount = 1)
            val shareDirectory = File(context.cacheDir, "shared_pattern_pdfs").apply { mkdirs() }
            val destination = File(shareDirectory, "existing.pdf").apply { createNewFile() }

            val failure =
                runCatching {
                    exporter.export(
                        sourceUri = source.toUri(),
                        destination = PatternPdfDestination(destination.name, share = true),
                        annotations = emptyList(),
                        trackerHighlights = emptyMap(),
                        style = renderStyle(),
                    ) {
                        destination.writeBytes(SENTINEL)
                        throw IOException("Synthetic render failure")
                    }
                }.exceptionOrNull()

            assertEquals("Synthetic render failure", failure?.message)
            assertEquals(listOf(destination), shareDirectory.listFiles()?.toList())
            assertTrue(destination.isFile)
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertTempDirectoryEmpty()
        }

    @Test
    fun destinationWriteFailureCleansTemporaryFile() =
        runBlocking {
            val source = createPdf("source-error.pdf", pageCount = 1)
            val blocked = File(context.cacheDir, "shared_pattern_pdfs")
            blocked.writeText("blocked")
            val failure =
                runCatching {
                    exporter.export(
                        source.toUri(),
                        PatternPdfDestination("failed.pdf", share = true),
                        emptyList(),
                        emptyMap(),
                        renderStyle(),
                    ) {}
                }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertTempDirectoryEmpty()
        }

    @Test
    fun partialDestinationIsDeletedWhenProviderWriteFails() = verifyPartialDestinationCleanup(allowDelete = true)

    @Test
    fun unknownProviderSizeUsesTheDescriptorToCleanUpAPartialWrite() =
        verifyPartialDestinationCleanup(allowDelete = true, unknownSize = true)

    @Test
    fun providerRefusalPreservesTheCopyFailureAndReportsCleanupFailure() =
        verifyPartialDestinationCleanup(allowDelete = false)

    @Test
    fun overwriteFailureDoesNotDeleteAnExistingDestination() =
        verifyPartialDestinationCleanup(allowDelete = true, original = SENTINEL)

    private fun verifyPartialDestinationCleanup(
        allowDelete: Boolean,
        original: ByteArray = byteArrayOf(),
        unknownSize: Boolean = false,
    ) = runBlocking {
        val source = createPdf("source-copy-error.pdf", pageCount = 1)
        val partial = fixture.newFile("partial.pdf").apply { writeBytes(original) }
        val provider = FailingWriteProvider(source, partial, allowDelete, unknownSize)
        val resolver = ContentResolver.wrap(provider)
        val wrappedContext =
            object : ContextWrapper(context) {
                override fun getContentResolver(): ContentResolver = resolver
            }
        val failure =
            runCatching {
                val uri = "content://knittools.test/partial.pdf".toUri()
                IncompleteDestination.writeWithCleanup(wrappedContext, uri) {
                    val providerIo = ContentResolverBackupProviderIo(wrappedContext, useAssetForWrite = true)
                    it.copy(providerIo, source, source.length())
                }
            }.exceptionOrNull()

        assertEquals("Synthetic destination write failure", failure?.message)
        if (original.isNotEmpty()) {
            assertFalse(provider.deleteAttemptedAfterWrite)
            assertTrue(partial.exists())
        } else if (allowDelete) {
            assertTrue(provider.deleteAttemptedAfterWrite)
            assertFalse(partial.exists())
        } else {
            assertTrue(provider.deleteAttemptedAfterWrite)
            assertEquals(1L, partial.length())
            assertEquals(
                "Content provider did not remove the incomplete destination",
                failure?.suppressed?.single()?.message,
            )
        }
        assertTempDirectoryEmpty()
    }

    @Test
    fun directExporterRejectsPageLimitBeforeRenderingOrDestinationWrite() =
        runBlocking {
            val source =
                createPdf(
                    "source-too-many-pages.pdf",
                    pageCount = DEFAULT_PATTERN_PDF_EXPORT_LIMITS.maxPageCount + 1,
                )
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-page-limit.pdf").apply { writeBytes(SENTINEL) }
            val progress = mutableListOf<PatternPdfExportProgress>()

            val failure = exportEmptyPdfFailure(exporter, source, destination, progress)

            assertLimitReason(PatternPdfExportLimitReason.PAGE_COUNT, failure)
            assertTrue(progress.isEmpty())
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun directExporterRejectsAnnotationLimitBeforeDestinationWrite() =
        runBlocking {
            val source = createPdf("source-annotation-limit.pdf", pageCount = 1)
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-annotation-limit.pdf").apply { writeBytes(SENTINEL) }
            val annotations =
                List(PATTERN_PDF_EXPORT_MAX_ANNOTATIONS + 1) { index ->
                    unicodeTextAnnotation().copy(id = index.toLong(), zIndex = index.toLong())
                }

            val failure =
                runCatching {
                    exporter.export(
                        sourceUri = source.toUri(),
                        destination = PatternPdfDestination(destination.name, share = true),
                        annotations = annotations,
                        trackerHighlights = emptyMap(),
                        style = renderStyle(),
                        onProgress = {},
                    )
                }.exceptionOrNull()

            assertLimitReason(PatternPdfExportLimitReason.ANNOTATIONS, failure)
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun insufficientCacheSpaceRejectsBeforeRendering() =
        runBlocking {
            val limits = DEFAULT_PATTERN_PDF_EXPORT_LIMITS
            val requiredBytes = limits.maxTemporaryOutputBytes + limits.cacheReserveBytes
            val lowSpaceExporter =
                PatternPdfExporter.createForTest(
                    context = context,
                    ioDispatcher = Dispatchers.IO,
                    limits = limits,
                    cacheSpaceProvider = { requiredBytes - 1L },
                )
            val source = createPdf("source-low-cache.pdf", pageCount = 1)
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-low-cache.pdf").apply { writeBytes(SENTINEL) }
            val progress = mutableListOf<PatternPdfExportProgress>()

            val failure = exportEmptyPdfFailure(lowSpaceExporter, source, destination, progress)

            assertLimitReason(PatternPdfExportLimitReason.CACHE_SPACE, failure)
            assertTrue(progress.isEmpty())
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun storageDropDuringExportPreservesReserveAndCleansTemporaryFile() =
        runBlocking {
            val limits = DEFAULT_PATTERN_PDF_EXPORT_LIMITS
            var available = limits.maxTemporaryOutputBytes + limits.cacheReserveBytes
            val exporter =
                PatternPdfExporter.createForTest(
                    context = context,
                    ioDispatcher = Dispatchers.IO,
                    cacheSpaceProvider = { available },
                )
            val source = createPdf("source-storage-drop.pdf", pageCount = 1)
            val original = source.readBytes()
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-storage-drop.pdf").apply { writeBytes(SENTINEL) }

            val failure =
                runCatching {
                    exporter.export(
                        sourceUri = source.toUri(),
                        destination = PatternPdfDestination(destination.name, share = true),
                        annotations = emptyList(),
                        trackerHighlights = emptyMap(),
                        style = renderStyle(),
                        onProgress = { available = limits.cacheReserveBytes },
                    )
                }.exceptionOrNull()

            assertLimitReason(PatternPdfExportLimitReason.CACHE_SPACE, failure)
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertArrayEquals(original, source.readBytes())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun temporaryOutputHardCapRejectsPartialArchiveAndCleansTempFile() =
        runBlocking {
            val cappedExporter =
                PatternPdfExporter.createForTest(
                    context = context,
                    ioDispatcher = Dispatchers.IO,
                    limits =
                        DEFAULT_PATTERN_PDF_EXPORT_LIMITS.copy(
                            maxTemporaryOutputBytes = 1L,
                            cacheReserveBytes = 0L,
                        ),
                    cacheSpaceProvider = { Long.MAX_VALUE },
                )
            val source = createPdf("source-output-cap.pdf", pageCount = 1)
            val sharedBefore = sharedFiles()
            val destination = File(context.cacheDir, "annotated-output-cap.pdf").apply { writeBytes(SENTINEL) }

            val failure =
                runCatching {
                    cappedExporter.export(
                        sourceUri = source.toUri(),
                        destination = PatternPdfDestination(destination.name, share = true),
                        annotations = emptyList(),
                        trackerHighlights = emptyMap(),
                        style = renderStyle(),
                        onProgress = {},
                    )
                }.exceptionOrNull()

            assertLimitReason(PatternPdfExportLimitReason.OUTPUT_BYTES, failure)
            assertArrayEquals(SENTINEL, destination.readBytes())
            assertEquals(sharedBefore, sharedFiles())
            assertTempDirectoryEmpty()
        }

    @Test
    fun downloadWithSourceNamePublishesACompleteNewFileAndPreservesSource() =
        runBlocking {
            val source = createPdf("source-alias.pdf", pageCount = 2)
            val original = source.readBytes()
            val resolver = context.contentResolver
            val uri =
                exporter.export(
                    source.toUri(),
                    PatternPdfDestination(source.name, share = false),
                    emptyList(),
                    emptyMap(),
                    renderStyle(),
                ) {}
            try {
                assertEquals(MediaStore.AUTHORITY, uri.authority)
                val columns = arrayOf(MediaStore.Downloads.IS_PENDING, MediaStore.Downloads.SIZE)
                requireNotNull(resolver.query(uri, columns, null, null, null)).use {
                    assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                    assertTrue(it.getLong(1) > 0L)
                }
                PdfPageRenderer(context, uri).use { assertEquals(2, it.pageCount) }
                assertArrayEquals(original, source.readBytes())
                assertTempDirectoryEmpty()
            } finally {
                resolver.delete(uri, null, null)
            }
        }

    @Test
    fun sharedCopyIsDistinctFromSourceAndReceivesOnlyAReadGrant() =
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<Context>()
            val captures = File(app.filesDir, "pattern_captures").apply { mkdirs() }
            val source = File.createTempFile("export-alias-", ".pdf", captures)
            try {
                createPdf("alias-input.pdf", 1).copyTo(source, overwrite = true)
                val before = source.readBytes()
                val alias = AppFileStorage.fileProviderUri(app, source)
                val uri =
                    PatternPdfExporter(app, Dispatchers.IO).export(
                        alias,
                        PatternPdfDestination(source.name, share = true),
                        emptyList(),
                        emptyMap(),
                        renderStyle(),
                    ) {}
                try {
                    assertTrue(alias != uri)
                    assertEquals("shared_pattern_pdfs", uri.pathSegments.first())
                    assertArrayEquals(before, source.readBytes())
                    val chooser = patternPdfChooser(app, uri)
                    val send =
                        requireNotNull(
                            IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java),
                        )
                    assertEquals(Intent.ACTION_SEND, send.action)
                    assertEquals("application/pdf", send.type)
                    assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
                    assertEquals(uri, IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
                    assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
                    assertTrue(requireNotNull(app.contentResolver.openInputStream(uri)).use { it.read() } >= 0)
                } finally {
                    app.contentResolver.delete(uri, null, null)
                }
            } finally {
                source.delete()
            }
        }

    private class FailingWriteProvider(
        private val source: File,
        private val partial: File,
        private val allowDelete: Boolean,
        private val unknownSize: Boolean,
    ) : PdfTestContentProvider() {
        var deleteAttemptedAfterWrite = false
            private set

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): MatrixCursor? {
            if (!partial.exists()) return null
            return MatrixCursor(arrayOf(OpenableColumns.SIZE)).apply {
                addRow(arrayOf(if (unknownSize) null else partial.length()))
            }
        }

        override fun openFile(
            uri: Uri,
            mode: String,
        ): ParcelFileDescriptor {
            check(mode == "r")
            val file = if (uri.lastPathSegment == source.name) source else partial
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        override fun openAssetFile(
            uri: Uri,
            mode: String,
        ): AssetFileDescriptor =
            if (mode == "r") {
                AssetFileDescriptor(openFile(uri, mode), 0L, source.length())
            } else {
                object : AssetFileDescriptor(
                    ParcelFileDescriptor.open(partial, ParcelFileDescriptor.MODE_WRITE_ONLY),
                    0L,
                    UNKNOWN_LENGTH,
                ) {
                    override fun createOutputStream() =
                        object : ParcelFileDescriptor.AutoCloseOutputStream(parcelFileDescriptor) {
                            override fun write(
                                buffer: ByteArray,
                                offset: Int,
                                count: Int,
                            ) {
                                super.write(buffer, offset, 1)
                                throw IOException("Synthetic destination write failure")
                            }
                        }
                }
            }

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            deleteAttemptedAfterWrite = partial.length() > 0
            return if (allowDelete && partial.delete()) 1 else 0
        }
    }

    private suspend fun exportEmptyPdfFailure(
        pdfExporter: PatternPdfExporter,
        source: File,
        destination: File,
        progress: MutableList<PatternPdfExportProgress>,
    ): Throwable? =
        runCatching {
            pdfExporter.export(
                sourceUri = source.toUri(),
                destination = PatternPdfDestination(destination.name, share = true),
                annotations = emptyList(),
                trackerHighlights = emptyMap(),
                style = renderStyle(),
                onProgress = progress::add,
            )
        }.exceptionOrNull()

    private fun createPdf(
        name: String,
        pageCount: Int,
    ): File {
        val file = File(context.cacheDir, name)
        val document = PdfDocument()
        try {
            repeat(pageCount) { index ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
                page.canvas.drawColor(Color.WHITE)
                document.finishPage(page)
            }
            file.outputStream().use(document::writeTo)
        } finally {
            document.close()
        }
        return file
    }

    private fun unicodeTextAnnotation() =
        PatternAnnotation(
            layerId = 1L,
            page = 0,
            kind = PatternAnnotationKind.TEXT_BOX,
            payload =
                TextBoxPayload(
                    bounds = NormalizedPatternBounds(0.1f, 0.1f, 0.9f, 0.3f),
                    text = "ÄäÖöÅå ✓",
                    textSizeSp = 24f,
                    textArgb = Color.BLACK,
                ),
            zIndex = 0L,
        )

    private fun renderStyle() =
        PatternAnnotationRenderStyle(
            referencePageSize = 1_000f,
            highlighterDefaultAlpha = 96,
            calloutBackgroundAlpha = 0.16f,
            calloutTextSize = 24f,
            calloutCornerRadius = 12f,
            chartGridArgb = Color.DKGRAY,
            chartGridWidth = 2f,
            arrowHeadMultiplier = 4f,
            arrowHeadAngle = 0.55f,
            minimumPressureScale = 0.15f,
        )

    private fun sharedFiles(): Set<String> {
        val directory = File(context.cacheDir, "shared_pattern_pdfs")
        return if (directory.exists()) checkNotNull(directory.list()).toSet() else emptySet()
    }

    private fun exportTempDirectory(): File = File(context.cacheDir, "pattern_exports")

    private fun assertTempDirectoryEmpty() {
        assertTrue(exportTempDirectory().listFiles().isNullOrEmpty())
    }

    private fun assertLimitReason(
        reason: PatternPdfExportLimitReason,
        failure: Throwable?,
    ) {
        assertTrue(failure is PatternPdfExportLimitException)
        assertEquals(reason, (failure as PatternPdfExportLimitException).reason)
    }

    private companion object {
        val SENTINEL = byteArrayOf(1, 2, 3, 4)
    }
}

internal suspend fun exportShareForTest(
    source: File,
    output: File,
    annotations: List<PatternAnnotation>,
    style: PatternAnnotationRenderStyle,
    onProgress: (PatternPdfExportProgress) -> Unit = {},
) {
    val app = ApplicationProvider.getApplicationContext<Context>()
    val exporter = PatternPdfExporter.createForTest(app, Dispatchers.IO, cacheSpaceProvider = { Long.MAX_VALUE })
    val target = PatternPdfDestination(output.name, share = true)
    val temp = File(app.cacheDir, "pattern_exports")
    val before = temp.listFiles().orEmpty().toSet()
    val uri = exporter.export(source.toUri(), target, annotations, emptyMap(), style, onProgress)
    try {
        assertTrue(temp.listFiles().orEmpty().all { it in before })
        requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
            output.outputStream().use { input.copyTo(it) }
        }
    } finally {
        app.contentResolver.delete(uri, null, null)
    }
}
