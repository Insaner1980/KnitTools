package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.storage.StorageManager
import com.finnvek.knittools.ui.screens.pattern.PatternImageImportLimits
import com.finnvek.knittools.ui.screens.pattern.PatternImageSelection
import com.finnvek.knittools.ui.screens.pattern.StagedPatternPage
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PatternDocumentStorageTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `only private browser downloads can be published without another copy`() {
        val context = mockk<Context>()
        every { context.cacheDir } returns temporaryFolder.root
        val download = File(temporaryFolder.newFolder(WEB_PDF_CACHE), "pattern-1.pdf").apply { writeText("PDF") }
        val source = mockk<Uri>()
        every { source.scheme } returns "file"
        every { source.path } returns download.path
        assertNull(pendingWebDownload(context, 1L, source))
        val temp = requireNotNull(pendingWebDownload(context, 0L, source))
        val published =
            PatternDocumentFiles.writeUniquePdfOrThrow(temporaryFolder.newFolder("library"), "chart.pdf", temp) {
                assertEquals(download.canonicalFile, it)
            }
        assertFalse(download.exists())
        assertEquals("PDF", published.readText())
        val other = temporaryFolder.newFile("pattern-1.pdf").apply { writeText("PDF") }
        every { source.path } returns other.path
        assertNull(pendingWebDownload(context, 0L, source))
        assertTrue(other.exists())
    }

    @Test
    fun `unconfirmed shares are limited across activities while saved and unrelated PDFs do not count`() {
        val first = temporaryFolder.newFile("shared-first.pdf")
        val second = temporaryFolder.newFile("shared-second.pdf")
        val other = temporaryFolder.newFile("project.pdf")
        val files = arrayOf(first, second, other)
        assertTrue(sharedPdfSlotsFull(files, emptySet()))
        assertFalse(sharedPdfSlotsFull(files, setOf(first.absolutePath)))
    }

    @Test
    fun `camera decoder failures are recoverable while cancellation propagates`() {
        val storage = PatternDocumentStorage(Dispatchers.Unconfined)
        val file = temporaryFolder.newFile("camera.jpg").apply { writeBytes(byteArrayOf(1)) }
        val source = mockk<ImageDecoder.Source>()
        mockkStatic(ImageDecoder::class)
        try {
            every { ImageDecoder.createSource(file) } returns source
            for (cause in listOf(IllegalStateException(), SecurityException(), OutOfMemoryError())) {
                every { ImageDecoder.decodeBitmap(source, any<ImageDecoder.OnHeaderDecodedListener>()) } throws cause
                val failure =
                    assertThrows(PatternImageStageException::class.java) { storage.inspectCameraCapture(file) }
                assertEquals(PatternImageStageFailure.UNREADABLE, failure.reason)
                assertSame(cause, failure.cause)
            }
            val cancelled = CancellationException()
            every { ImageDecoder.decodeBitmap(source, any<ImageDecoder.OnHeaderDecodedListener>()) } throws cancelled
            val propagated = assertThrows(CancellationException::class.java) { storage.inspectCameraCapture(file) }
            assertSame(cancelled, propagated)
        } finally {
            unmockkStatic(ImageDecoder::class)
        }
    }

    @Test
    fun `copy enforces the smaller remaining session limit before the per-image limit`() =
        runTest {
            val filesDir = temporaryFolder.newFolder()
            val source = temporaryFolder.newFile("selected.img")
            val context = mockk<Context>()
            every { context.filesDir } returns filesDir
            val uri = mockk<Uri>()
            every { uri.scheme } returns ContentResolver.SCHEME_FILE
            every { uri.path } returns source.path
            val storage = PatternDocumentStorage(Dispatchers.Unconfined)
            val remaining = 12L
            val previous =
                PatternImageSelection(
                    List(8) { index ->
                        StagedPatternPage(
                            id = "prev-$index",
                            sourceUri = "file:///prev-$index.img",
                            stagedPath = "prev-$index.img",
                            byteCount =
                                PatternImageImportLimits.MAX_BYTES_PER_IMAGE - if (index == 0) remaining else 0L,
                            width = 1,
                            height = 1,
                        )
                    },
                )
            RandomAccessFile(source, "rw").use { it.setLength(PatternImageImportLimits.MAX_BYTES_PER_IMAGE + 1L) }
            val rejected =
                runCatching { storage.stageSelectedImages(context, 7L, "session", previous, listOf(uri)) }
                    .exceptionOrNull() as PatternImageStageException
            assertEquals(PatternImageStageFailure.TOTAL_TOO_LARGE, rejected.reason)
            assertFalse(File(filesDir, "pattern_captures/7/session").exists())
        }

    @Test
    fun `invalid own provider paths do not fall through to resolver IO`() =
        runTest {
            val context = mockk<Context>()
            val uri = mockk<Uri>()
            val resolver = mockk<ContentResolver>()
            every { context.packageName } returns "com.finnvek.knittools"
            every { context.contentResolver } returns resolver
            every { uri.scheme } returns "content"
            every { uri.authority } returns "com.finnvek.knittools.fileprovider"
            every { uri.pathSegments } returns listOf("unsupported-root", "missing.pdf")

            assertTrue(AppFileStorage.isInternalUri(context, uri))
            assertNull(PatternDocumentStorage(Dispatchers.Unconfined).copyPdfToInternal(context, 7L, uri, "chart.pdf"))
            verify(exactly = 0) { context.getSystemService(StorageManager::class.java) }
            assertNull(AppFileStorage.openReadDescriptor(context, uri))
            verify(exactly = 0) { resolver.openInputStream(any()) }
            verify(exactly = 0) { resolver.openFileDescriptor(any(), any()) }
        }

    @Test
    fun `pdf copy moves storage access to injected dispatcher`() =
        runTest {
            val context = mockk<Context>()
            val storageManager = mockk<StorageManager>()
            val sourceUri =
                mockk<Uri> {
                    every { scheme } returns "https"
                }
            val filesDir = File("files")
            val storageUuid = UUID.randomUUID()
            var storageChecked = false
            every { context.filesDir } returns filesDir
            every { context.getSystemService(StorageManager::class.java) } answers {
                storageChecked = true
                storageManager
            }
            every { storageManager.getUuidForPath(filesDir) } returns storageUuid
            every { storageManager.getAllocatableBytes(storageUuid) } returns 0L
            val storage = PatternDocumentStorage(StandardTestDispatcher(testScheduler))

            val result =
                async(start = CoroutineStart.UNDISPATCHED) {
                    storage.copyPdfToInternal(context, 7L, sourceUri, "pattern.pdf")
                }

            assertFalse(storageChecked)
            assertFalse(result.isCompleted)
            runCurrent()
            assertNull(result.await())
            assertTrue(storageChecked)
        }

    @Test
    fun `cancelled delivery of a published copy deletes only that new PDF`() =
        runTest {
            val filesDir = temporaryFolder.newFolder()
            val source = temporaryFolder.newFile("source.pdf").apply { writeText("source bytes") }
            val targetDirectory = File(filesDir, "pattern_pdfs/7").apply { mkdirs() }
            val existing = File(targetDirectory, "chart.pdf").apply { writeText("existing bytes") }
            val context = mockk<Context>()
            val storageManager = mockk<StorageManager>()
            val sourceUri = mockk<Uri>()
            val copiedUri = mockk<Uri>()
            val storageUuid = UUID.randomUUID()
            val storage = spyk(PatternDocumentStorage(StandardTestDispatcher(testScheduler)), recordPrivateCalls = true)
            every { context.filesDir } returns filesDir
            every { context.packageName } returns "com.finnvek.knittools"
            every { sourceUri.scheme } returns "file"
            every { sourceUri.path } returns source.absolutePath
            every { context.getSystemService(StorageManager::class.java) } returns storageManager
            every { storageManager.getUuidForPath(filesDir) } returns storageUuid
            every { storageManager.getAllocatableBytes(storageUuid) } returns 64L * 1024 * 1024
            every { storage["isReadablePdf"](context, any<File>()) } returns true
            every { copiedUri.toString() } returns "file:///copied.pdf"
            lateinit var copy: Deferred<String?>
            mockkStatic(Uri::class)
            try {
                every { Uri.fromFile(any()) } answers {
                    assertTrue(firstArg<File>().isFile)
                    copy.cancel()
                    copiedUri
                }
                copy = async { storage.copyPdfToInternal(context, 7L, sourceUri, "chart.pdf") }
                advanceUntilIdle()

                assertTrue(copy.isCancelled)
                assertEquals(listOf(existing), targetDirectory.listFiles().orEmpty().toList())
                assertEquals("source bytes", source.readText())
                assertEquals("existing bytes", existing.readText())
            } finally {
                unmockkStatic(Uri::class)
            }
        }

    @Test
    fun `deleteProjectCaptureImages removes only project capture directory`() {
        val filesDir = temporaryFolder.newFolder()
        val targetDir = File(filesDir, "pattern_captures/7").apply { mkdirs() }
        val otherDir = File(filesDir, "pattern_captures/8").apply { mkdirs() }
        File(targetDir, "capture.jpg").writeText("target")
        File(otherDir, "capture.jpg").writeText("other")
        val context = mockk<Context>()
        every { context.filesDir } returns filesDir

        PatternDocumentStorage(Dispatchers.Unconfined).deleteProjectCaptureImages(context, 7L)

        assertFalse(targetDir.exists())
        assertTrue(otherDir.exists())
    }

    @Test
    fun `pruneStaleCaptureImages removes old captures while keeping recent pending capture`() {
        val filesDir = temporaryFolder.newFolder()
        val targetDir = File(filesDir, "pattern_captures/7").apply { mkdirs() }
        val oldCapture = File(targetDir, "old.jpg").apply { writeText("old") }
        val recentCapture = File(targetDir, "recent.jpg").apply { writeText("recent") }
        val unknownAgeCapture = File(targetDir, "unknown.jpg").apply { writeText("unknown") }
        val now = 10L * ONE_DAY_MILLIS
        val newSession =
            File(targetDir, "new-session").apply {
                mkdir()
                setLastModified(now)
            }
        val staleSession =
            File(targetDir, "stale-session").apply {
                mkdir()
                setLastModified(now - TWO_DAYS_MILLIS)
            }
        val futureSession =
            File(targetDir, "future-session").apply {
                mkdir()
                setLastModified(now + ONE_HOUR_MILLIS)
            }
        val occupiedSession = File(targetDir, "occupied-session").apply { mkdir() }
        val pendingCapture =
            File(occupiedSession, "pending.jpg").apply {
                writeText("pending")
                setLastModified(now - ONE_HOUR_MILLIS)
            }
        occupiedSession.setLastModified(now - TWO_DAYS_MILLIS)
        oldCapture.setLastModified(now - TWO_DAYS_MILLIS)
        recentCapture.setLastModified(now - ONE_HOUR_MILLIS)
        unknownAgeCapture.setLastModified(0L)
        val context = mockk<Context>()
        every { context.filesDir } returns filesDir

        PatternDocumentStorage(Dispatchers.Unconfined).pruneStaleCaptureImages(
            context = context,
            nowMillis = now,
            maxAgeMillis = ONE_DAY_MILLIS,
        )

        assertFalse(oldCapture.exists())
        assertTrue(recentCapture.exists())
        assertTrue(unknownAgeCapture.exists())
        assertTrue(newSession.isDirectory)
        assertFalse(staleSession.exists())
        assertTrue(futureSession.isDirectory)
        assertTrue(occupiedSession.isDirectory)
        assertEquals("pending", pendingCapture.readText())
        assertTrue(targetDir.exists())
    }

    private companion object {
        const val ONE_HOUR_MILLIS = 60L * 60L * 1000L
        const val ONE_DAY_MILLIS = 24L * ONE_HOUR_MILLIS
        const val TWO_DAYS_MILLIS = 2L * ONE_DAY_MILLIS
    }
}
