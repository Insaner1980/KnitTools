package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class PatternPdfDestinationTest {
    @get:Rule val folder = TemporaryFolder()

    private val resolver = mockk<ContentResolver>()
    private val uri = mockk<Uri>()
    private val values = mockk<ContentValues>(relaxed = true)
    private var saved = 0
    private val target = PatternPdfDestination("pattern.pdf", share = false, onSaved = { saved++ })
    private val pending = MediaStore.Downloads.IS_PENDING + " = 1"

    @Test
    fun `display name preserves whole characters and a single extension`() {
        val prefix = "A".repeat(59)
        assertEquals("$prefix.pdf", target.copy(fileName = "$prefix🧶.PDF").displayName)
        assertEquals("Wool.pdf", target.copy(fileName = " Wool .Pdf ").displayName)
    }

    @Test
    fun `download admits only the remaining bytes above the reserve`() {
        val limits = DEFAULT_PATTERN_PDF_EXPORT_LIMITS
        val reserve = limits.cacheReserveBytes
        PatternPdfDestination.requireDownloadSpace(reserve + 100L, 100L, limits)
        for (available in listOf(reserve + 99L, reserve - 1L, -1L)) {
            assertThrows(PatternPdfExportLimitException::class.java) {
                PatternPdfDestination.requireDownloadSpace(available, 100L, limits)
            }
        }
    }

    @Test
    fun `short copy or failed storage check cannot publish even when cleanup is refused`() =
        runTest {
            every { resolver.delete(uri, pending, null) } returns 0
            val failure = IOException("short copy")
            val result =
                runCatching {
                    target.writePendingDownload(resolver, uri, values) { throw failure }
                }.exceptionOrNull()
            assertSame(failure, result)
            assertEquals(1, failure.suppressed.size)
            verify(exactly = 1) { resolver.delete(uri, pending, null) }
            verify(exactly = 0) { resolver.update(uri, values, null, null) }
            assertEquals(0, saved)
        }

    @Test
    fun `cancellation before publication deletes only the pending row`() =
        runTest {
            every { resolver.delete(uri, pending, null) } returns 1
            val export = launch { target.writePendingDownload(resolver, uri, values) { cancel() } }
            export.join()
            assertTrue(export.isCancelled)
            verify(exactly = 1) { resolver.delete(uri, pending, null) }
            verify(exactly = 0) { resolver.update(uri, values, null, null) }
            assertEquals(0, saved)
        }

    @Test
    fun `cancellation during successful update still confirms the committed PDF exactly once`() =
        runTest {
            lateinit var export: Job
            every { resolver.update(uri, values, null, null) } answers {
                export.cancel(CancellationException("reader closed"))
                1
            }
            export = launch { target.writePendingDownload(resolver, uri, values) {} }
            export.join()
            assertTrue(export.isCancelled)
            verify(exactly = 1) { values.put(MediaStore.Downloads.IS_PENDING, 0) }
            verify(exactly = 0) { resolver.delete(uri, any(), null) }
            assertEquals(1, saved)
        }

    @Test
    fun `an unsuccessful publish never confirms the download`() =
        runTest {
            every { resolver.update(uri, values, null, null) } returns 0
            every { resolver.delete(uri, pending, null) } returns 1
            val result = runCatching { target.writePendingDownload(resolver, uri, values) {} }
            assertTrue(result.exceptionOrNull() is IOException)
            verify(exactly = 1) { resolver.delete(uri, pending, null) }
            assertEquals(0, saved)
        }

    @Test
    fun `share grants only a completed private copy and expires old copies without touching the source`() =
        runTest {
            val cache = folder.root
            val context = mockk<Context>()
            every { context.cacheDir } returns cache
            val bytes = "complete PDF".toByteArray()
            val source = folder.newFile("original.pdf").apply { writeBytes(bytes) }
            val temp = source.copyTo(File(cache, "render.tmp"))
            val directory = folder.newFolder("shared_pattern_pdfs")
            val old = File(directory, "old.pdf").apply { writeBytes(bytes) }
            assertTrue(old.setLastModified(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2)))
            mockkObject(AppFileStorage)
            try {
                every { AppFileStorage.fileProviderUri(context, any(), "a_b.pdf") } answers {
                    val file = secondArg<File>()
                    assertEquals(directory, file.parentFile)
                    assertArrayEquals(bytes, file.readBytes())
                    uri
                }
                val share = PatternPdfDestination("a/b.pdf", share = true)
                assertSame(uri, share.publish(context, temp, DEFAULT_PATTERN_PDF_EXPORT_LIMITS))
                assertFalse(temp.exists())
                assertFalse(old.exists())
                PatternPdfDestination.pruneShares(cache)
                assertArrayEquals(bytes, requireNotNull(directory.listFiles()).single().readBytes())
                assertArrayEquals(bytes, source.readBytes())
            } finally {
                unmockkObject(AppFileStorage)
            }
        }
}
