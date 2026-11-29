package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.runs
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.io.path.createTempFile

class ProgressPhotoStorageTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `bitmap sampling bounds the decoded longest edge before allocation`() {
        assertEquals(1, calculateBitmapInSampleSize(1_920, 1_080, 1_920))
        assertEquals(2, calculateBitmapInSampleSize(3_840, 2_160, 1_920))
        assertEquals(4, calculateBitmapInSampleSize(1, 4_000, 1_920))
        assertEquals(2_097_152, calculateBitmapInSampleSize(Int.MAX_VALUE, 1, 1_920))
    }

    @Test
    fun `external path to a directory is unreachable and a readable file remains available`() {
        val context = mockk<Context>()
        every { context.filesDir } returns temporaryFolder.newFolder()
        val externalDirectory = temporaryFolder.newFolder()
        val externalFile = externalDirectory.resolve("photo.jpg").apply { writeText("photo") }
        val storage = ProgressPhotoStorage()

        withParsedFileUri(externalDirectory) { uri ->
            assertEquals(PhotoAvailability.Unreachable, storage.photoAvailability(context, uri))
        }
        withParsedFileUri(externalFile) { uri ->
            assertEquals(PhotoAvailability.Available, storage.photoAvailability(context, uri))
        }
    }

    @Test
    fun `deletePhoto removes only a file owned by the requested project`() {
        val filesDir = temporaryFolder.newFolder()
        val ownedFile = filesDir.resolve("progress_photos/7/owned.jpg")
        val otherProjectFile = filesDir.resolve("progress_photos/8/other.jpg")
        val outsideFile = filesDir.resolve("pattern_captures/7/outside.jpg")
        listOf(ownedFile, otherProjectFile, outsideFile).forEach { file ->
            checkNotNull(file.parentFile).mkdirs()
            file.writeText("photo")
        }
        val context = mockk<Context>()
        every { context.filesDir } returns filesDir
        val storage = ProgressPhotoStorage()

        withParsedFileUri(ownedFile) { ownedUri ->
            storage.deletePhoto(context, 7L, ownedUri)
        }
        withParsedFileUri(otherProjectFile) { otherUri ->
            storage.deletePhoto(context, 7L, otherUri)
        }
        withParsedFileUri(outsideFile) { outsideUri ->
            storage.deletePhoto(context, 7L, outsideUri)
        }

        assertFalse(ownedFile.exists())
        assertTrue(otherProjectFile.exists())
        assertTrue(outsideFile.exists())
    }

    @Test
    fun `compressAndSave keeps scaled dimensions positive for extreme aspect ratios`() {
        val context = mockk<Context>()
        val contentResolver = mockk<ContentResolver>()
        val sourceUri = mockk<Uri>()
        val original = mockk<Bitmap>()
        val scaled = mockk<Bitmap>()
        val targetFile = createTempFile(suffix = ".jpg").toFile()

        every { context.contentResolver } returns contentResolver
        every { original.width } returns 1
        every { original.height } returns 4_000
        every { original.recycle() } just runs
        every { scaled.compress(Bitmap.CompressFormat.JPEG, any(), any()) } returns true
        every { scaled.recycle() } just runs

        val source = mockk<ImageDecoder.Source>()
        mockkStatic(ImageDecoder::class)
        mockkStatic(Bitmap::class)
        try {
            every { ImageDecoder.createSource(contentResolver, sourceUri) } returns source
            every { ImageDecoder.decodeBitmap(source, any<ImageDecoder.OnHeaderDecodedListener>()) } returns original
            every { Bitmap.createScaledBitmap(original, any(), any(), true) } answers {
                require(secondArg<Int>() > 0) { "Scaled width must be positive" }
                require(thirdArg<Int>() > 0) { "Scaled height must be positive" }
                scaled
            }

            assertTrue(ProgressPhotoStorage().compressAndSave(context, sourceUri, targetFile))
        } finally {
            unmockkStatic(Bitmap::class)
            unmockkStatic(ImageDecoder::class)
            targetFile.delete()
        }
    }

    @Test
    fun `compressAndSave reports failure when jpeg compression fails`() {
        val context = mockk<Context>()
        val contentResolver = mockk<ContentResolver>()
        val sourceUri = mockk<Uri>()
        // CPD-OFF: Pakkausvirhetestin skenaariokohtainen bitmap-asetelma pidetaan testin yhteydessa.
        val bitmap = mockk<Bitmap>()
        val targetFile =
            createTempFile(suffix = ".jpg")
                .toFile()

        every { context.contentResolver } returns contentResolver
        every { bitmap.width } returns 64
        every { bitmap.height } returns 64
        every { bitmap.compress(Bitmap.CompressFormat.JPEG, any(), any()) } returns false
        every { bitmap.recycle() } just runs
        // CPD-ON

        val source = mockk<ImageDecoder.Source>()
        mockkStatic(ImageDecoder::class)
        try {
            every { ImageDecoder.createSource(contentResolver, sourceUri) } returns source
            every { ImageDecoder.decodeBitmap(source, any<ImageDecoder.OnHeaderDecodedListener>()) } returns bitmap

            val saved = ProgressPhotoStorage().compressAndSave(context, sourceUri, targetFile)

            assertFalse(saved)
            verify(exactly = 1) { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, any()) }
            verify(exactly = 1) { bitmap.recycle() }
        } finally {
            unmockkStatic(ImageDecoder::class)
            targetFile.delete()
        }
    }

    private inline fun withParsedFileUri(
        file: java.io.File,
        block: (String) -> Unit,
    ) {
        val uriString = file.toURI().toString()
        val uri = mockk<Uri>()
        mockkStatic(Uri::class)
        try {
            every { Uri.parse(uriString) } returns uri
            every { uri.scheme } returns "file"
            every { uri.path } returns file.absolutePath
            block(uriString)
        } finally {
            unmockkStatic(Uri::class)
        }
    }
}
