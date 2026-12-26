package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OnboardingPdfStorageTest {
    @Test fun metadataFailureStillCopiesTheReadablePdfWithFallbackName() =
        runTest {
            assertCopiesWithFallbackName()
            verify(exactly = 0) { resolver.takePersistableUriPermission(uri, any()) }
            verify(exactly = 0) { resolver.releasePersistableUriPermission(uri, any()) }
        }

    private val context = mockk<Context>()
    private val resolver = mockk<ContentResolver>(relaxed = true)
    private val documents = mockk<PatternDocumentStorage>()
    private val uri = mockk<Uri>()

    @Before fun setup() {
        mockkStatic(Uri::class)
        every { Uri.parse("content://provider/pattern") } returns uri
        every { uri.scheme } returns "content"
        every { context.contentResolver } returns resolver
        every { resolver.persistedUriPermissions } returns emptyList()
        coEvery { documents.readSharedPdfDisplayName(context, uri) } returns null
    }

    @After fun teardown() = unmockkStatic(Uri::class)

    @Test fun `provider name is used for copying and trimmed for the label`() =
        runTest {
            coEvery { documents.readSharedPdfDisplayName(context, uri) } returns "  Scarf.pdf  "
            coEvery { documents.copyPdfToInternal(context, 0L, uri, "  Scarf.pdf  ", true) } returns "file:///copy.pdf"
            val storage = OnboardingPdfStorage(context, documents, StandardTestDispatcher(testScheduler))
            assertEquals("file:///copy.pdf" to "Scarf.pdf", storage.copy("content://provider/pattern"))
            coVerify(exactly = 1) { documents.readSharedPdfDisplayName(context, uri) }
        }

    @Test fun `temporary read grant allows a copy when persistence is denied`() =
        runTest {
            every { resolver.takePersistableUriPermission(uri, any()) } throws SecurityException("temporary only")
            assertCopiesWithFallbackName()
            verify(exactly = 0) { resolver.releasePersistableUriPermission(any(), any()) }
        }

    private suspend fun TestScope.assertCopiesWithFallbackName() {
        coEvery { documents.copyPdfToInternal(context, 0L, uri, "pattern.pdf", true) } returns "file:///copy.pdf"
        val storage = OnboardingPdfStorage(context, documents, StandardTestDispatcher(testScheduler))
        assertEquals("file:///copy.pdf" to "pattern.pdf", storage.copy("content://provider/pattern"))
    }

    @Test fun `cancelled copy leaves temporary picker permissions untouched`() =
        runTest {
            coEvery { documents.copyPdfToInternal(any(), any(), any(), any(), true) } throws
                CancellationException("cancelled")
            val storage = OnboardingPdfStorage(context, documents, StandardTestDispatcher(testScheduler))
            assertTrue(
                runCatching { storage.copy("content://provider/pattern") }.exceptionOrNull() is CancellationException,
            )
            verify(exactly = 0) { resolver.takePersistableUriPermission(uri, any()) }
            verify(exactly = 0) { resolver.releasePersistableUriPermission(uri, any()) }
        }

    @Test fun `a provider cleanup failure does not discard a successful private copy`() =
        runTest {
            every { resolver.releasePersistableUriPermission(uri, any()) } throws
                IllegalArgumentException("grant changed")
            assertCopiesWithFallbackName()
        }

    @Test fun `non-content sources never reach the provider or copier`() =
        runTest {
            every { uri.scheme } returns "https"
            val storage = OnboardingPdfStorage(context, documents, StandardTestDispatcher(testScheduler))
            assertNull(storage.copy("content://provider/pattern"))
            coVerify(exactly = 0) { documents.readSharedPdfDisplayName(any(), any()) }
            coVerify(exactly = 0) { documents.copyPdfToInternal(any(), any(), any(), any(), any()) }
        }
}
