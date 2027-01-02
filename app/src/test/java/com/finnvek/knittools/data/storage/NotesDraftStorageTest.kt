package com.finnvek.knittools.data.storage

import android.content.Context
import android.util.AtomicFile
import io.mockk.EqMatcher
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.unmockkConstructor
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class NotesDraftStorageTest {
    @get:Rule val temporary = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val context = mockk<Context>()
    private val id = UUID.randomUUID()
    private lateinit var cache: File

    @Before
    fun setUp() {
        cache = temporary.newFolder("cache")
        val privateFiles = temporary.newFolder("no-backup")
        every { context.cacheDir } returns cache
        every { context.noBackupFilesDir } returns privateFiles
        mockkConstructor(AtomicFile::class)
        for (directory in listOf(cache, privateFiles)) {
            val target = File(directory, "notes-draft-1-$id.json")
            every { constructedWith<AtomicFile>(EqMatcher(target)).readFully() } answers { target.readBytes() }
            every { constructedWith<AtomicFile>(EqMatcher(target)).delete() } answers {
                target.delete()
            }
        }
    }

    @After
    fun tearDown() {
        unmockkConstructor(AtomicFile::class)
    }

    @Test
    fun `unsaved draft survives cache eviction and storage recreation`() =
        runTest(dispatcher) {
            val draft = NotesDraft("long draft ".repeat(3_000), "Saved notes")
            assertTrue(NotesDraftStorage(context, dispatcher).write(1, id, draft))
            cache.listFiles().orEmpty().forEach { it.delete() }

            assertEquals(draft, NotesDraftStorage(context, dispatcher).read(1, id))
        }

    @Test
    fun recoverableLegacyBackupIsFoundWhenMainFileIsMissing() =
        runTest(dispatcher) {
            val storage = NotesDraftStorage(context, dispatcher)
            val target = File(context.noBackupFilesDir, "notes-draft-1-$id.json")
            val backup = File(target.path + ".bak")
            assertTrue(storage.write(1, id, NotesDraft("Recover me", "Base", recoverable = true)))
            assertTrue(target.renameTo(backup))
            every { constructedWith<AtomicFile>(EqMatcher(target)).readFully() } answers {
                check(backup.renameTo(target))
                target.readBytes()
            }
            val claimed = requireNotNull(storage.claimRecoverable(1, coroutineContext.job))
            assertTrue(File(context.noBackupFilesDir, "notes-draft-1-$claimed.json").isFile)
        }

    @Test
    fun finalDraftIsDiscoverableWithoutThePreviousEditorState() =
        runTest(dispatcher) {
            val storage = NotesDraftStorage(context, dispatcher)
            assertTrue(storage.write(1, id, NotesDraft("Active", "Base")))
            assertNull(storage.claimRecoverable(1, coroutineContext.job))
            val final = NotesDraft("Final", "Base", recoverable = true)
            assertTrue(storage.write(1, id, final))
            val other = NotesDraftStorage(context, dispatcher)
            val claimed = requireNotNull(other.claimRecoverable(1, coroutineContext.job))
            assertNull(storage.claimRecoverable(1, coroutineContext.job))
            assertTrue(claimed != id)
            assertNull(storage.claimRecoverable(2, coroutineContext.job))
            val target = File(context.noBackupFilesDir, "notes-draft-1-$claimed.json")
            every { constructedWith<AtomicFile>(EqMatcher(target)).readFully() } answers { target.readBytes() }
            assertEquals(final, storage.read(1, claimed))
            val edited = NotesDraft("New edits", "Base")
            assertTrue(storage.write(1, claimed, edited))
            storage.delete(1, id)
            assertEquals(edited, storage.read(1, claimed))
            assertNull(storage.claimRecoverable(1, coroutineContext.job))
        }

    @Test
    fun unreadableNewestDraftDoesNotHideOlderRecoverableDraft() =
        runTest(dispatcher) {
            val storage = NotesDraftStorage(context, dispatcher)
            val older = UUID.randomUUID()
            val oldFile = File(context.noBackupFilesDir, "notes-draft-1-$older.json")
            every { constructedWith<AtomicFile>(EqMatcher(oldFile)).readFully() } answers { oldFile.readBytes() }
            assertTrue(storage.write(1, older, NotesDraft("Recover me", "Base", recoverable = true)))
            assertTrue(oldFile.setLastModified(1000L))
            val newest = File(context.noBackupFilesDir, "notes-draft-1-$id.json")
            newest.writeText("unreadable")
            every { constructedWith<AtomicFile>(EqMatcher(newest)).readFully() } throws IOException("read failed")

            val claimed = requireNotNull(storage.claimRecoverable(1, coroutineContext.job))
            assertTrue(File(context.noBackupFilesDir, "notes-draft-1-$claimed.json").readText().contains("Recover me"))
            assertTrue(newest.exists())
        }

    @Test
    fun `failed replacement keeps the last committed draft`() =
        runTest(dispatcher) {
            val storage = NotesDraftStorage(context, dispatcher)
            val saved = NotesDraft("Original draft", "Base")
            assertTrue(storage.write(1, id, saved))
            val staged = File(context.noBackupFilesDir, "notes-draft-1-$id.json.new")
            assertTrue(staged.mkdir())

            assertFalse(storage.write(1, id, NotesDraft("New draft", "Base")))
            assertEquals(saved, storage.read(1, id))
        }

    @Test
    fun `saved or discarded draft is removed from persistent storage`() =
        runTest(dispatcher) {
            val storage = NotesDraftStorage(context, dispatcher)
            storage.write(1, id, NotesDraft("Draft", "Base"))
            storage.delete(1, id)

            assertNull(NotesDraftStorage(context, dispatcher).read(1, id))
        }
}
