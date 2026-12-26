package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Size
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
    fun `only abandoned camera originals are pruned`() {
        val root = temporaryFolder.newFolder()
        val context = mockk<Context> { every { filesDir } returns root }
        val project = root.resolve("progress_photos/7")
        val pending = project.resolve("pending").apply { mkdirs() }
        val abandoned = pending.resolve("old.jpg").apply { writeText("old") }
        val recent = pending.resolve("live.jpg").apply { writeText("live") }
        val saved = project.resolve("saved.jpg").apply { writeText("saved") }
        assertTrue(abandoned.setLastModified(1000L))
        assertTrue(saved.setLastModified(1000L))

        ProgressPhotoStorage.pruneAbandonedCaptures(context)

        assertFalse(abandoned.exists())
        assertTrue(recent.exists())
        assertTrue(saved.exists())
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
    fun `compressAndSave decodes high resolution photos at the longest edge limit`() {
        assertDecodeTarget(3_072, 4_080, 1_446 to 1_920)
        assertDecodeTarget(4_080, 3_072, 1_920 to 1_446)
    }

    @Test
    fun `compressAndSave keeps extreme dimensions positive and avoids upscaling`() {
        assertDecodeTarget(1, 4_000, 1 to 1_920)
        assertDecodeTarget(4_000, 1, 1_920 to 1)
        assertDecodeTarget(2_048, 2_048, 1_920 to 1_920)
        assertDecodeTarget(1_921, 1_080, 1_920 to 1_079)
        assertDecodeTarget(Int.MAX_VALUE, Int.MAX_VALUE - 1, 1_920 to 1_920)
        assertDecodeTarget(Int.MAX_VALUE, 1, 1_920 to 1)
        assertDecodeTarget(1_920, 1_080, null)
        assertDecodeTarget(1_080, 1_920, null)
        assertDecodeTarget(640, 480, null)
    }

    private fun assertDecodeTarget(
        width: Int,
        height: Int,
        target: Pair<Int, Int>?,
    ) {
        val context = mockk<Context>()
        val contentResolver = mockk<ContentResolver>()
        val sourceUri = mockk<Uri>()
        val source = mockk<ImageDecoder.Source>()
        val decoder = mockk<ImageDecoder>(relaxed = true)
        val info = mockk<ImageDecoder.ImageInfo>()
        val size = mockk<Size>()
        val bitmap = mockk<Bitmap>()
        val targetFile = temporaryFolder.newFile()

        every { context.contentResolver } returns contentResolver
        every { info.size } returns size
        every { size.width } returns width
        every { size.height } returns height
        every { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, any()) } returns true
        every { bitmap.recycle() } just runs

        mockkStatic(ImageDecoder::class)
        try {
            every { ImageDecoder.createSource(contentResolver, sourceUri) } returns source
            every { ImageDecoder.decodeBitmap(source, any<ImageDecoder.OnHeaderDecodedListener>()) } answers {
                secondArg<ImageDecoder.OnHeaderDecodedListener>().onHeaderDecoded(decoder, info, source)
                bitmap
            }
            assertTrue(ProgressPhotoStorage().compressAndSave(context, sourceUri, targetFile))
            verify(exactly = 1) { decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            verify(exactly = 0) { decoder.setTargetSampleSize(any()) }
            if (target == null) {
                verify(exactly = 0) { decoder.setTargetSize(any(), any()) }
            } else {
                verify(exactly = 1) { decoder.setTargetSize(target.first, target.second) }
            }
            verify(exactly = 1) { bitmap.recycle() }
        } finally {
            unmockkStatic(ImageDecoder::class)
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
