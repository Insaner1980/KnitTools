package com.finnvek.knittools.data.backup

import android.content.Context
import android.net.Uri
import android.system.Os
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.validatePhoto
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URI

class BackupFilesTest {
    @get:Rule val temporary = TemporaryFolder()
    private lateinit var context: Context
    private lateinit var files: File
    private lateinit var payload: File

    @Before fun setUp() {
        files = temporary.newFolder()
        payload = temporary.newFolder()
        context =
            mockk {
                every { filesDir } returns files
                every { noBackupFilesDir } returns checkNotNull(payload.parentFile)
            }
        mockkStatic(Uri::class)
        mockkStatic(Os::class)
        every { Uri.parse(any()) } answers { uri(firstArg()) }
        every { Uri.fromFile(any()) } answers { uri(firstArg<File>().toURI().toString()) }
        every { Os.open(any(), any(), any()) } returns FileDescriptor()
        every { Os.fsync(any()) } just Runs
        every { Os.close(any()) } just Runs
    }

    @After fun tearDown() {
        unmockkStatic(Uri::class)
        unmockkStatic(Os::class)
    }

    private fun uri(text: String): Uri {
        val result = mockk<Uri>()
        every { result.scheme } returns URI(text).scheme
        every { result.path } returns URI(text).path
        every { result.authority } returns URI(text).authority
        every { result.toString() } returns text
        return result
    }

    private fun photo(name: String = "image.jpg"): File =
        File(files, "yarn_photos/1/$name").apply {
            requireNotNull(parentFile).mkdirs()
            writeText("photo bytes")
        }

    @Test fun exportCopiesOwnedAndProviderFilesAndDeduplicatesByContent() {
        val providerUri = "content://provider/image"
        val providerFile = temporary.newFile().apply { writeText("photo bytes") }
        val exporter = BackupFiles(context, payload, mapOf(providerUri to providerFile))
        val photo = photo()
        val first = mutableMapOf<String, JsonElement>("photoUri" to JsonPrimitive(photo.toURI().toString()))
        exporter.export("yarn_cards", first) {}
        val stored = File(payload, first.getValue("photoUri").jsonPrimitive.content)
        assertEquals(photo.readText(), stored.readText())
        for (source in listOf(
            photo.toURI().toString(),
            photo("second.jpg").toURI().toString(),
            providerUri,
        )) {
            val row = mutableMapOf<String, JsonElement>("photoUri" to JsonPrimitive(source))
            exporter.export("yarn_cards", row) {}
            assertEquals(first, row)
        }
        assertEquals(1, File(payload, "files").listFiles()?.size)
        assertFalse(File(payload, "file-copy.tmp").exists())
        assertTrue(photo.exists())
    }

    @Test fun roundTripPreservesSharedPdfAndIndependentCopyWithIdenticalBytes() {
        val directory = File(files, "pattern_pdfs/1").apply { mkdirs() }
        val first = File(directory, "first.pdf").apply { writeText("pattern bytes") }
        val second = first.copyTo(File(directory, "second.pdf"))
        val exporter = BackupFiles(context, payload)

        fun export(
            table: String,
            file: File,
        ) = mutableMapOf<String, JsonElement>("localPdfUri" to JsonPrimitive(file.toURI().toString())).also {
            exporter.export(table, it) {}
        }

        val library = export("saved_patterns", first)
        val linked = export("project_documents", first)
        val separate = export("project_documents", second)
        val restore = BackupRestoreFiles(context, payload, dataVersion = exporter.dataVersion)
        restore.rebase("saved_patterns", library)
        restore.rebase("project_documents", linked)
        restore.rebase("project_documents", separate)
        restore.publish {}

        assertEquals(library, linked)
        assertNotEquals(linked, separate)
        for (row in listOf(linked, separate)) {
            val restored = File(URI(row.getValue("localPdfUri").jsonPrimitive.content))
            assertEquals(first.readText(), restored.readText())
        }
    }

    @Test fun absentMetadataIsPreservedAndNonDurableSourcesAreRejected() {
        val exporter = BackupFiles(context, payload)
        for (row in listOf(
            mutableMapOf<String, JsonElement>(),
            mutableMapOf<String, JsonElement>("photoUri" to JsonNull),
            mutableMapOf<String, JsonElement>(
                "photoUri" to JsonPrimitive(" "),
            ),
        )) {
            val before = row.toMap()
            exporter.export("yarn_cards", row) {}
            exporter.export("sessions", row) {}
            assertEquals(before, row)
        }
        for (file in listOf(
            temporary.newFile(),
            files,
            File(files, "preferences.xml").apply {
                writeText("private")
            },
            File(files, "yarn_photos/missing"),
        )) {
            assertThrows(BackupException::class.java) { exporter.requireDurable(file) }
        }
        assertThrows(BackupException::class.java) {
            exporter.export("yarn_cards", mutableMapOf("photoUri" to JsonPrimitive("https://example.com/image"))) {}
        }
        assertThrows(BackupException::class.java) {
            exporter.export("yarn_cards", mutableMapOf("photoUri" to JsonPrimitive("content://provider/missing"))) {}
        }
    }

    @Test fun cancellationRemovesPartialCopyAndTemporaryCleanupDoesNotHideFailure() {
        val row = mutableMapOf<String, JsonElement>("photoUri" to JsonPrimitive(photo().toURI().toString()))
        assertThrows(CancellationException::class.java) {
            BackupFiles(context, payload).export("yarn_cards", row) { throw CancellationException() }
        }
        assertFalse(File(payload, "file-copy.tmp").exists())
        val blocked = temporary.newFolder()
        File(blocked, "retained").writeText("keep")
        BackupFiles.deleteTemporaryFile(blocked)
        assertTrue(File(blocked, "retained").exists())
        val removable = temporary.newFile()
        BackupFiles.deleteTemporaryFile(removable)
        BackupFiles.deleteTemporaryFile(removable)
        assertFalse(removable.exists())
    }

    @Test fun restoreChecksSharedPhotosOnceAndValidatesTheSameBytesSeparatelyAsPdf() {
        val path = "files/${"b".repeat(64)}.bin"
        val source =
            File(payload, path).apply {
                requireNotNull(parentFile).mkdirs()
                writeText("shared photo")
            }
        val restore = BackupRestoreFiles(context, payload)
        for (id in 1..2) {
            restore.rebase("yarn_cards", mutableMapOf("id" to JsonPrimitive(id), "photoUri" to JsonPrimitive(path)))
        }
        mockkStatic(::validatePhoto)
        mockkObject(AppFileStorage)
        try {
            every { validatePhoto(source) } just Runs
            assertThrows(CancellationException::class.java) { restore.validateMedia { throw CancellationException() } }
            restore.validateMedia {}
            verify(exactly = 1) { validatePhoto(source) }

            restore.rebase("project_documents", mutableMapOf("localPdfUri" to JsonPrimitive(path)))
            every { AppFileStorage.openReadDescriptor(context, any()) } throws IOException("not a PDF")
            val failure = assertThrows(BackupException::class.java) { restore.validateMedia {} }
            assertEquals(BackupError.VALIDATION, failure.error)
            verify(exactly = 2) { validatePhoto(source) }
            verify(exactly = 1) { AppFileStorage.openReadDescriptor(context, any()) }
            assertFalse(File(payload, BackupRestoreFiles.JOURNAL).exists())
        } finally {
            unmockkObject(AppFileStorage)
            unmockkStatic(::validatePhoto)
        }
    }

    @Test fun restorePublishesRebasedCopiesAndCleanupPreservesReferencedAndForeignFiles() {
        val source =
            File(payload, "files/${"a".repeat(64)}.bin").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("restored")
            }
        val restore = BackupRestoreFiles(context, payload)
        val rows =
            listOf(
                "yarn_cards" to "photoUri",
                "progress_photos" to "photoUri",
                "project_documents" to "localPdfUri",
            ).map { (table, column) ->
                val row =
                    mutableMapOf<String, JsonElement>(
                        "id" to JsonPrimitive(1),
                        "projectId" to JsonPrimitive(2),
                        column to JsonPrimitive(source.relativeTo(payload).invariantSeparatorsPath),
                    )
                restore.rebase(table, row)
                row.getValue(column).jsonPrimitive.content
            }
        assertEquals(source.length() * 3, restore.requiredBytes)
        val old = photo()
        restore.journal(setOf(old.toURI().toString()))
        restore.publish {}
        rows.forEach { assertEquals("restored", File(URI(it)).readText()) }
        assertTrue(BackupRestoreFiles.cleanup(context, payload, setOf(rows.first())))
        assertTrue(File(URI(rows.first())).exists())
        rows.drop(1).forEach { assertFalse(File(URI(it)).exists()) }
        assertFalse(old.exists())
        assertTrue(BackupRestoreFiles.cleanup(context, payload, emptySet()))
        val foreign = temporary.newFile()
        val private = File(files, "private.txt").apply { writeText("keep") }
        File(
            payload,
            BackupRestoreFiles.JOURNAL,
        ).writeText(
            BackupFormat.json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(kotlinx.serialization.serializer<String>()),
                listOf(foreign.path, private.path),
            ),
        )
        assertTrue(BackupRestoreFiles.cleanup(context, payload, emptySet()))
        assertTrue(foreign.exists())
        assertTrue(private.exists())
    }

    @Test fun restoreRejectsInvalidPathsAndNeverOverwritesPublishedFiles() {
        val restore = BackupRestoreFiles(context, payload)
        restore.rebase("sessions", mutableMapOf())
        restore.rebase("yarn_cards", mutableMapOf<String, JsonElement>("photoUri" to JsonNull))
        restore.rebase("yarn_cards", mutableMapOf("photoUri" to JsonPrimitive("")))
        assertThrows(BackupException::class.java) {
            restore.rebase(
                "yarn_cards",
                mutableMapOf<String, JsonElement>(
                    "photoUri" to JsonPrimitive("../bad"),
                ),
            )
        }
        val source =
            File(payload, "files/${"b".repeat(64)}.bin").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("data")
            }
        val row =
            mutableMapOf<String, JsonElement>(
                "id" to JsonPrimitive(1),
                "photoUri" to JsonPrimitive(source.relativeTo(payload).invariantSeparatorsPath),
            )
        restore.rebase("yarn_cards", row)
        restore.publish {}
        assertThrows(BackupException::class.java) { restore.publish {} }
        assertEquals("data", File(URI(row.getValue("photoUri").jsonPrimitive.content)).readText())
    }

    @Test fun onlyVersionTwoPdfReferencesAcceptBoundedCopyNumbers() {
        val path = "files/${"a".repeat(64)}.bin"
        File(payload, path).apply {
            checkNotNull(parentFile).mkdirs()
            writeText("file bytes")
        }
        val legacy = BackupRestoreFiles(context, payload)
        val current = BackupRestoreFiles(context, payload, dataVersion = 2)

        fun document(reference: String) = mutableMapOf<String, JsonElement>("localPdfUri" to JsonPrimitive(reference))

        val copied = document("$path#2")
        current.rebase("project_documents", copied)
        assertTrue(
            copied
                .getValue("localPdfUri")
                .jsonPrimitive.content
                .startsWith("file:"),
        )
        assertThrows(BackupException::class.java) { legacy.rebase("project_documents", document("$path#2")) }
        for (suffix in listOf("", "1", "02", "2001", "2#3")) {
            assertThrows(BackupException::class.java) { current.rebase("project_documents", document("$path#$suffix")) }
        }
        assertThrows(BackupException::class.java) {
            current.rebase("yarn_cards", mutableMapOf("photoUri" to JsonPrimitive("$path#2")))
        }
    }

    @Test fun restoredProgressPhotoRowsReceiveDistinctFilesForSharedArchiveContent() {
        val source =
            File(payload, "files/${"c".repeat(64)}.bin").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("shared photo")
            }
        val restore = BackupRestoreFiles(context, payload)
        val rows =
            listOf(11, 12).map { id ->
                mutableMapOf<String, JsonElement>(
                    "id" to JsonPrimitive(id),
                    "projectId" to JsonPrimitive(7),
                    "photoUri" to JsonPrimitive(source.relativeTo(payload).invariantSeparatorsPath),
                ).also { restore.rebase("progress_photos", it) }
            }

        val restoredUris = rows.map { it.getValue("photoUri").jsonPrimitive.content }
        assertEquals(2, restoredUris.toSet().size)
        restore.publish {}
        restoredUris.forEach { assertEquals("shared photo", File(URI(it)).readText()) }
    }

    @Test fun restoreFilePlanIsBoundedBeforeRetainingAnotherCopy() {
        val first =
            File(payload, "files/${"d".repeat(64)}.bin").apply {
                requireNotNull(parentFile).mkdirs()
                writeText("1234")
            }
        val second = File(payload, "files/${"e".repeat(64)}.bin").apply { writeText("12") }
        val budget =
            BackupBudget(
                BackupLimits(
                    maxDurableFileBytes = 4,
                    maxDurableFileCount = 1,
                    maxDurableBytes = 4,
                ),
            )
        val restore = BackupRestoreFiles(context, payload, budget)
        restore.rebase(
            "yarn_cards",
            mutableMapOf(
                "id" to JsonPrimitive(1),
                "photoUri" to JsonPrimitive(first.relativeTo(payload).invariantSeparatorsPath),
            ),
        )
        assertEquals(4, restore.requiredBytes)

        assertThrows(BackupException::class.java) {
            restore.rebase(
                "yarn_cards",
                mutableMapOf(
                    "id" to JsonPrimitive(2),
                    "photoUri" to JsonPrimitive(second.relativeTo(payload).invariantSeparatorsPath),
                ),
            )
        }
        assertEquals(4, restore.requiredBytes)
    }

    @Test fun yarnPhotoLimitAcceptsExactBoundaryAndRejectsOneMoreByte() {
        fun source(
            hash: Char,
            bytes: Long,
        ): File =
            File(payload, "files/${hash.toString().repeat(64)}.bin").apply {
                requireNotNull(parentFile).mkdirs()
                RandomAccessFile(this, "rw").use { it.setLength(bytes) }
            }

        val exact = source('f', BackupFormat.durableFileLimit("yarn_cards"))
        BackupRestoreFiles(context, payload).rebase(
            "yarn_cards",
            mutableMapOf(
                "id" to JsonPrimitive(1),
                "photoUri" to JsonPrimitive(exact.relativeTo(payload).invariantSeparatorsPath),
            ),
        )
        val oversized = source('a', BackupFormat.durableFileLimit("yarn_cards") + 1)
        assertThrows(BackupException::class.java) {
            BackupRestoreFiles(context, payload).rebase(
                "yarn_cards",
                mutableMapOf(
                    "id" to JsonPrimitive(2),
                    "photoUri" to JsonPrimitive(oversized.relativeTo(payload).invariantSeparatorsPath),
                ),
            )
        }
    }
}
