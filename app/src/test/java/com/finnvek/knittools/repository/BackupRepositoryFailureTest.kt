package com.finnvek.knittools.repository

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteFullException
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.data.backup.BackupError
import com.finnvek.knittools.data.backup.BackupException
import com.finnvek.knittools.data.backup.BackupFormat
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.data.backup.BackupTables
import com.finnvek.knittools.data.backup.ProviderNoProgressException
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.RecoverableOpenHelper
import com.finnvek.knittools.data.storage.IncompleteDestination
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class BackupRepositoryFailureTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun recoveredDatabaseKeepsOnlyPreexistingAttachmentsAcrossPruningPasses() =
        runTest {
            val files = temporary.newFolder().canonicalFile
            val pdfs = File(files, "pattern_pdfs/1").apply { mkdirs() }
            val original = File(pdfs, "original.pdf").apply { writeText("original") }
            val restored = File(pdfs, "restored.pdf").apply { writeText("restored") }
            val active = temporary.newFile("knittools.db.recovered-1")
            val inventory = File(active.parentFile, "${active.name}.attachments.json")
            val context = mockk<Context> { every { filesDir } returns files }
            val helper = mockk<RecoverableOpenHelper>()
            val database = mockk<KnitToolsDatabase> { every { openHelper } returns helper }
            every { helper.databaseName } returns "knittools.db"
            val sql = mockk<SupportSQLiteDatabase>()
            every { helper.writableDatabase } returns sql
            every { sql.path } returns active.absolutePath
            val yarnCards = mockk<YarnCardRepository>()
            coEvery { yarnCards.withPhotoStorageLock<Set<String>>(any()) } coAnswers {
                firstArg<suspend () -> Set<String>>().invoke()
            }
            val repository =
                BackupRepository(
                    context,
                    database,
                    PatternFileReferenceCoordinator(),
                    yarnCards,
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    FakeProviderIo(),
                )
            val restoredUri = restored.toURI().toString()
            val originalUri = original.toURI().toString()
            withParsedFileUri(restoredUri, restored.absolutePath) {
                val uri = mockk<Uri>()
                every { uri.toString() } returns originalUri
                every { Uri.fromFile(original) } returns uri
                mockkObject(BackupTables)
                mockkConstructor(AtomicFile::class)
                try {
                    every { BackupTables.references(sql) } returns setOf(restoredUri)
                    every { anyConstructed<AtomicFile>().baseFile } returns inventory
                    every { anyConstructed<AtomicFile>().startWrite() } answers { inventory.outputStream() }
                    every { anyConstructed<AtomicFile>().finishWrite(any()) } answers {
                        firstArg<FileOutputStream>().close()
                    }
                    every { anyConstructed<AtomicFile>().readFully() } answers { inventory.readBytes() }

                    assertEquals(setOf(originalUri), repository.preservedAttachmentUris())
                    File(pdfs, "later.pdf").writeText("new attachment")
                    assertEquals(setOf(originalUri), repository.preservedAttachmentUris())
                    inventory.writeText(
                        """["pattern_pdfs/1/original.pdf","pattern_pdfs/1/../1/later.pdf","../outside","/outside"]""",
                    )
                    assertEquals(setOf(originalUri), repository.preservedAttachmentUris())
                    verify(exactly = 1) { BackupTables.references(sql) }

                    every { sql.path } returns File(active.parentFile, "knittools.db").absolutePath
                    assertTrue(repository.preservedAttachmentUris().isEmpty())
                } finally {
                    unmockkConstructor(AtomicFile::class)
                    unmockkObject(BackupTables)
                }
            }
        }

    @Test fun failedExportPreparationRemovesOnlyAnInitiallyEmptyDestination() =
        runTest {
            val root = temporary.newFolder()
            val context = mockk<Context>(relaxed = true) { every { noBackupFilesDir } returns root }
            val yarnCards = mockk<YarnCardRepository>()
            coEvery { yarnCards.withPhotoStorageLock<Any?>(any()) } throws IOException("cannot stage references")
            val repository =
                BackupRepository(
                    context,
                    mockk(),
                    PatternFileReferenceCoordinator(),
                    yarnCards,
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    FakeProviderIo(),
                )
            val file = temporary.newFile()
            val destination =
                mockk<Uri> {
                    every { scheme } returns "file"
                    every { path } returns file.path
                }

            for (contents in listOf("", "existing backup")) {
                file.writeText(contents)
                val failure = runCatching { repository.export(destination) }.exceptionOrNull()
                assertEquals(BackupError.WRITE, (failure as BackupException).error)
                assertEquals(contents.isNotEmpty(), file.exists())
                if (file.exists()) assertEquals(contents, file.readText())
                assertTrue(File(root, "manual-backup").listFiles().orEmpty().isEmpty())
            }
        }

    @Test fun failedPreparationPreservesContentAddedByAnotherWriter() =
        runTest {
            val file = temporary.newFile()
            val destination = mockk<Uri>()
            every { destination.scheme } returns "file"
            every { destination.path } returns file.path
            val failure =
                runCatching {
                    IncompleteDestination.writeWithCleanup(mockk(), destination) {
                        file.writeText("other content")
                        throw IOException("preparation failed")
                    }
                }
            assertTrue(failure.exceptionOrNull() is IOException)
            assertEquals("other content", file.readText())
        }

    @Test fun stalledOpenOfExistingBackupReportsPossibleTruncationWithoutDeletingIt() =
        runTest {
            val file = temporary.newFile().apply { writeText("existing backup") }
            val destination =
                mockk<Uri> {
                    every { scheme } returns "file"
                    every { path } returns file.path
                }
            val provider = mockk<BackupProviderIo>()
            val timeout = ProviderNoProgressException()
            coEvery { provider.write(any(), any(), any(), any(), any()) } coAnswers {
                file.writeText("")
                throw timeout
            }
            val failure =
                runCatching {
                    IncompleteDestination.writeWithCleanup(mockk(), destination) {
                        it.copy(provider, temporary.newFile(), 128L)
                    }
                }.exceptionOrNull()
            assertTrue(failure === timeout)
            assertEquals(
                "Incomplete export may remain at the selected destination",
                timeout.suppressed.single().message,
            )
            assertTrue(file.exists())
        }

    @Test fun unverifiedProviderDestinationIsNeverOpenedForWritingOrDeleted() =
        runTest {
            val destination =
                mockk<Uri> {
                    every { scheme } returns "content"
                    every { authority } returns "export.test"
                }
            val resolver = mockk<ContentResolver>()
            val context = mockk<Context> { every { contentResolver } returns resolver }
            every { resolver.query(destination, any(), null, null, null, any()) } returns null
            every { resolver.openFileDescriptor(destination, "r", any()) } returns null
            val provider = mockk<BackupProviderIo>()
            val source = temporary.newFile()
            val failure =
                runCatching {
                    IncompleteDestination.writeWithCleanup(context, destination) { it.copy(provider, source, 128L) }
                }.exceptionOrNull()
            assertTrue(failure is IOException)
            coVerify(exactly = 0) { provider.write(any(), any(), any(), any(), any()) }
            verify(exactly = 0) { resolver.delete(destination, null, null) }
        }

    @Test fun providerSizeMustBeAnIntegerBeforeZeroCanAuthorizeCleanup() =
        runTest {
            val destination =
                mockk<Uri> {
                    every { scheme } returns "content"
                    every { authority } returns "backup.test"
                }
            val resolver = mockk<ContentResolver>()
            every { resolver.openFileDescriptor(destination, "r", any()) } returns null
            val context = mockk<Context> { every { contentResolver } returns resolver }
            val cursor =
                mockk<Cursor>(relaxed = true) {
                    every { moveToFirst() } returns true
                    every { getLong(0) } returns 0L
                }
            every { resolver.query(destination, arrayOf(OpenableColumns.SIZE), null, null, null, any()) } returns cursor

            for (columnType in listOf(Cursor.FIELD_TYPE_NULL, Cursor.FIELD_TYPE_FLOAT, Cursor.FIELD_TYPE_STRING)) {
                every { cursor.getType(0) } returns columnType
                assertFalse(IncompleteDestination.isEmpty(context, destination))
            }
            every { cursor.getType(0) } returns Cursor.FIELD_TYPE_INTEGER
            assertTrue(IncompleteDestination.isEmpty(context, destination))
            every { cursor.getLong(0) } returns 1L
            assertFalse(IncompleteDestination.isEmpty(context, destination))
        }

    @Test fun failedReadsAndInvalidArchivesLeaveNoPreviewOrTemporaryFiles() =
        runTest {
            val root = temporary.newFolder()
            val context =
                mockk<Context> {
                    every { noBackupFilesDir } returns root
                }
            val database = mockk<KnitToolsDatabase>()
            val providerIo = FakeProviderIo()
            val repository =
                BackupRepository(
                    context,
                    database,
                    PatternFileReferenceCoordinator(),
                    mockk(),
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    providerIo,
                )
            val uri = mockk<Uri>()
            val selection = UUID.randomUUID()
            providerIo.readAction = { target, _ ->
                target.writeText("partial archive")
                throw IOException("provider no-progress timeout")
            }
            assertPrepareError(BackupError.READ, repository, uri, selection)
            assertTrue(File(root, "manual-backup").listFiles().orEmpty().isEmpty())
            providerIo.readAction = { target, _ -> target.writeText("invalid zip") }
            assertPrepareError(BackupError.INVALID, repository, uri, selection)
            providerIo.readAction = { _, _ -> throw IllegalStateException("provider unavailable") }
            assertPrepareError(BackupError.READ, repository, uri, selection)
            assertTrue(File(root, "manual-backup").listFiles().orEmpty().isEmpty())
            assertEquals(
                BackupError.RESTORE,
                (
                    runCatching {
                        repository.restore(selection)
                    }.exceptionOrNull() as BackupException
                ).error,
            )
            repository.cancelPreview(null)
            repository.cancelPreview(selection)
            repository.releasePreview(null)
            repository.releasePreview(selection)
            runCurrent()
            repository.recoverInterruptedOperations()
            verify(exactly = 0) { database.openHelper }
        }

    @Test fun preparationPreservesCancellationAndClassifiedFailures() =
        runTest {
            val root = temporary.newFolder()
            val context =
                mockk<Context> {
                    every { noBackupFilesDir } returns root
                }
            val providerIo = FakeProviderIo()
            val repository =
                BackupRepository(
                    context,
                    mockk(),
                    PatternFileReferenceCoordinator(),
                    mockk(),
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    providerIo,
                )
            val uri = mockk<Uri>()
            for (failure in listOf(CancellationException("cancel"), BackupException(BackupError.SPACE))) {
                providerIo.readAction = { _, _ -> throw failure }
                val actual = runCatching { repository.prepare(uri, UUID.randomUUID()) }.exceptionOrNull()
                if (failure is CancellationException) {
                    assertTrue(actual is CancellationException)
                    assertEquals(failure.message, actual?.message)
                } else {
                    assertSame(failure, actual)
                }
                assertTrue(File(root, "manual-backup").listFiles().orEmpty().isEmpty())
            }
            providerIo.readAction = { _, _ -> throw mockk<SQLiteFullException>(relaxed = true) }
            assertEquals(
                BackupError.SPACE,
                (
                    runCatching {
                        repository.prepare(uri, UUID.randomUUID())
                    }.exceptionOrNull() as BackupException
                ).error,
            )
        }

    @Test fun stalledProviderDoesNotHoldOperationMutexAndCancellationCleansStaging() =
        runTest {
            val root = temporary.newFolder()
            val context = mockk<Context> { every { noBackupFilesDir } returns root }
            val providerIo = FakeProviderIo()
            val started = CompletableDeferred<Unit>()
            providerIo.readAction = { _, _ ->
                started.complete(Unit)
                awaitCancellation()
            }
            val repository =
                BackupRepository(
                    context,
                    mockk(),
                    PatternFileReferenceCoordinator(),
                    mockk(),
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    providerIo,
                )
            val selection = UUID.randomUUID()
            val preparation = backgroundScope.async { repository.prepare(mockk(), selection) }
            runCurrent()
            started.await()

            val cancellation = backgroundScope.async { repository.cancelPreview(selection) }
            runCurrent()

            assertTrue(cancellation.isCompleted)
            cancellation.await()
            preparation.cancelAndJoin()
            runCurrent()
            assertTrue(File(root, "manual-backup").listFiles().orEmpty().isEmpty())
        }

    @Test fun interruptedRecoveryStopsAtCancelledCleanupAndPreservesStaging() =
        runTest {
            val root = temporary.newFolder()
            val staging = List(2) { File(root, "manual-backup/${UUID.randomUUID()}").apply { mkdirs() } }
            val context = mockk<Context> { every { noBackupFilesDir } returns root }
            val yarnCards = mockk<YarnCardRepository>()
            val database = mockk<KnitToolsDatabase>()
            val cancellation = CancellationException("Recovery cancelled before acquiring the photo lock")
            coEvery { yarnCards.withPhotoStorageLock<Unit>(any()) } throws cancellation
            val repository =
                BackupRepository(
                    context,
                    database,
                    PatternFileReferenceCoordinator(),
                    yarnCards,
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    FakeProviderIo(),
                )

            val actual = runCatching { repository.recoverInterruptedOperations() }.exceptionOrNull()
            assertTrue(actual is CancellationException)
            assertEquals(cancellation.message, actual?.message)
            coVerify(exactly = 1) { yarnCards.withPhotoStorageLock<Unit>(any()) }
            verify(exactly = 0) { database.openHelper }
            assertTrue(staging.all(File::isDirectory))
        }

    @Test fun interruptedRecoveryDiscardsUnpublishedCandidateWithoutOpeningDamagedDatabase() =
        runTest {
            val root = temporary.newFolder()
            val files = temporary.newFolder()
            val pdfs = File(files, "pattern_pdfs/1").apply { mkdirs() }
            val original = File(pdfs, "original.pdf").apply { writeText("keep") }
            val imported = File(pdfs, "incoming.pdf").apply { writeText("uncommitted") }
            val candidate = File(root, "manual-backup/${UUID.randomUUID()}").apply { mkdirs() }
            val payload = File(candidate, "payload").apply { mkdirs() }
            File(candidate, "recovered.db").writeText("unpublished")
            val journal = File(payload, "restore-files.json")
            journal.writeText(BackupFormat.json.encodeToString(listOf(imported.absolutePath)))
            val abandoned = File(root, "manual-backup/${UUID.randomUUID()}").apply { mkdirs() }
            val context =
                mockk<Context> {
                    every { noBackupFilesDir } returns root
                    every { filesDir } returns files
                }
            val helper = mockk<RecoverableOpenHelper>()
            every { helper.confirmPublication() } throws IOException("Directory sync failed") andThen Unit
            val database = mockk<KnitToolsDatabase> { every { openHelper } returns helper }
            val yarnCards = mockk<YarnCardRepository>()
            coEvery { yarnCards.withPhotoStorageLock<Unit>(any()) } coAnswers {
                firstArg<suspend () -> Unit>().invoke()
            }
            val repository =
                BackupRepository(
                    context,
                    database,
                    PatternFileReferenceCoordinator(),
                    yarnCards,
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    FakeProviderIo(),
                )

            assertFalse(repository.recoverInterruptedOperations())
            assertTrue(journal.exists())
            assertTrue(imported.exists())
            assertTrue(repository.recoverInterruptedOperations())
            assertEquals("keep", original.readText())
            assertFalse(imported.exists())
            assertFalse(candidate.exists())
            assertFalse(abandoned.exists())
            verify(exactly = 2) { helper.confirmPublication() }
            verify(exactly = 0) { helper.writableDatabase }
            verify(exactly = 0) { helper.readableDatabase }
        }

    @Test fun interruptedRecoveryKeepsIndependentPruningBlockedWhileJournalRemains() =
        runTest {
            val root = temporary.newFolder()
            val payload = File(root, "manual-backup/${UUID.randomUUID()}/payload").apply { mkdirs() }
            val journal = File(payload, "restore-files.json").apply { writeText("[]") }
            val stagedFile = File(payload, "staged.pdf").apply { writeText("staged bytes") }
            val context = mockk<Context> { every { noBackupFilesDir } returns root }
            val database = mockk<KnitToolsDatabase>()
            val yarnCards = mockk<YarnCardRepository>()
            coEvery { yarnCards.withPhotoStorageLock<Unit>(any()) } coAnswers {
                firstArg<suspend () -> Unit>().invoke()
            }
            val checkpoint =
                mockk<Cursor>(relaxed = true) {
                    every { moveToFirst() } returns true
                    every { getInt(0) } returns 1
                }
            every { database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)") } returns checkpoint
            val repository =
                BackupRepository(
                    context,
                    database,
                    PatternFileReferenceCoordinator(),
                    yarnCards,
                    StandardTestDispatcher(testScheduler),
                    backgroundScope,
                    FakeProviderIo(),
                )

            assertEquals(false, repository.recoverInterruptedOperations())
            verify { database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)") }
            assertTrue(journal.isFile)
            assertEquals("staged bytes", stagedFile.readText())
        }

    private suspend fun assertPrepareError(
        expected: BackupError,
        repository: BackupRepository,
        uri: Uri,
        selection: UUID,
    ) {
        val exception = runCatching { repository.prepare(uri, selection) }.exceptionOrNull() as BackupException
        assertEquals(expected, exception.error)
    }

    private class FakeProviderIo : BackupProviderIo {
        var readAction: suspend (File, () -> Unit) -> Unit = { _, _ -> }

        override suspend fun read(
            source: Uri,
            target: File,
            maxBytes: Long,
            check: () -> Unit,
        ) = readAction(target, check)

        override suspend fun write(
            source: File,
            destination: Uri,
            maxBytes: Long,
            check: () -> Unit,
            onFirstWrite: () -> Unit,
        ) = error("Unexpected write")
    }
}
