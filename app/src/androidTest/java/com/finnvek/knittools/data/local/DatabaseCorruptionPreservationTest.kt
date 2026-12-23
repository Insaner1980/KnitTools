package com.finnvek.knittools.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID

class DatabaseCorruptionPreservationTest {
    @Test
    fun existingEmptyFileAndSidecarsSurviveColdOpenAndRetry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "empty-preservation-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)

        fun withColdHelper(block: (RecoverableOpenHelper) -> Unit) {
            val database =
                Room
                    .databaseBuilder(context, KnitToolsDatabase::class.java, name)
                    .openHelperFactory(::RecoverableOpenHelper)
                    .build()
            try {
                block(database.openHelper as RecoverableOpenHelper)
            } finally {
                database.close()
            }
        }

        try {
            assertFalse(file.exists())
            withColdHelper { assertTrue(it.writableDatabase.version > 0) }
            withColdHelper { assertTrue(it.readableDatabase.version > 0) }
            file.writeBytes(byteArrayOf())
            val sidecars =
                listOf("-wal", "-shm", "-journal").associate { suffix ->
                    File(file.path + suffix) to "original $suffix".encodeToByteArray()
                }
            sidecars.forEach { (sidecar, bytes) -> sidecar.writeBytes(bytes) }
            withColdHelper { helper ->
                assertThrows(SQLiteDatabaseCorruptException::class.java) { helper.readableDatabase }
                assertTrue(helper.failedInitialOpen)
                helper.retryInitialOpen()
                assertThrows(SQLiteDatabaseCorruptException::class.java) { helper.writableDatabase }
                assertTrue(helper.failedInitialOpen)
            }
            assertArrayEquals(byteArrayOf(), file.readBytes())
            sidecars.forEach { (sidecar, bytes) -> assertArrayEquals(bytes, sidecar.readBytes()) }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun firstOpenFailureBeforeFileCreationAllowsRetry() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val parent = File(context.cacheDir, "blocked-database-parent-" + UUID.randomUUID())
        check(parent.createNewFile())
        val target = File(parent, "new.db")
        val database =
            Room
                .databaseBuilder(context, KnitToolsDatabase::class.java, target.absolutePath)
                .openHelperFactory(::RecoverableOpenHelper)
                .build()
        try {
            val helper = database.openHelper as RecoverableOpenHelper
            assertThrows(RuntimeException::class.java) { helper.writableDatabase }
            assertFalse(target.exists())
            assertTrue(helper.failedInitialOpen)
            check(parent.delete() && parent.mkdir())
            helper.retryInitialOpen()
            assertTrue(helper.writableDatabase.version > 0)
            assertFalse(helper.failedInitialOpen)
        } finally {
            database.close()
            parent.deleteRecursively()
        }
    }

    @Test
    fun cancellationAtPublicationKeepsOriginalDatabaseAndSidecars() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.cacheDir, "cancel-recovery-${UUID.randomUUID()}")
        check(directory.mkdir())
        val original = File(directory, "live.db")
        val db =
            Room
                .databaseBuilder(context, KnitToolsDatabase::class.java, original.path)
                .openHelperFactory(::RecoverableOpenHelper)
                .build()
        try {
            original.writeBytes(ByteArray(4096) { 0x5a })
            val helper = db.openHelper as RecoverableOpenHelper
            assertThrows(Exception::class.java) { helper.writableDatabase }
            assertTrue(helper.failedInitialOpen)

            val originals =
                listOf("", "-wal", "-shm", "-journal").associate { suffix ->
                    val file = File(directory, original.name + suffix)
                    if (suffix.isNotEmpty()) file.writeText("original $suffix")
                    file to file.readBytes()
                }
            val staged = File(directory, "candidate.db")
            staged.writeText("staged bytes")
            RecoverableOpenHelper.attachmentInventory(staged).writeText("[]")
            val next = File(directory, "live.db.recovered-1")
            val inventory = RecoverableOpenHelper.attachmentInventory(next)
            assertThrows(CancellationException::class.java) {
                helper.install(staged) {
                    if (inventory.exists()) {
                        assertFalse(next.exists())
                        throw CancellationException("Cancelled before publication")
                    }
                }
            }
            originals.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
            assertFalse(next.exists())
            assertFalse(inventory.exists())
            assertTrue(helper.failedInitialOpen)
        } finally {
            db.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun publishedReplacementOpensWhenSyncAndRollbackFail() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val directory = File(context.cacheDir, "failed-recovery-rollback-${UUID.randomUUID()}")
            check(directory.mkdir())
            val original = File(directory, "live.db")
            val staged = File(directory, "candidate.db")
            val published = File(directory, "live.db.recovered-1")
            val originalBytes = ByteArray(4096) { 0x5a }
            var rollbackAttempted = false
            val database =
                Room
                    .databaseBuilder(context, KnitToolsDatabase::class.java, original.path)
                    .openHelperFactory { configuration ->
                        RecoverableOpenHelper(
                            configuration,
                            syncDirectory = {
                                if (published.isFile) throw ErrnoException("fsync", OsConstants.EIO)
                                Os.fsync(it)
                            },
                            renameFile = { from, to ->
                                if (from == published.path) {
                                    rollbackAttempted = true
                                    throw ErrnoException("rename", OsConstants.EIO)
                                }
                                Os.rename(from, to)
                            },
                        )
                    }.build()
            try {
                val candidate =
                    Room
                        .databaseBuilder(context, KnitToolsDatabase::class.java, staged.path)
                        .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                        .build()
                val projectId =
                    try {
                        candidate.counterProjectDao().insert(CounterProjectEntity(name = "Recovered fixture"))
                    } finally {
                        candidate.close()
                    }
                RecoverableOpenHelper.attachmentInventory(staged).writeText("[]")
                original.writeBytes(originalBytes)
                val helper = database.openHelper as RecoverableOpenHelper
                assertThrows(Exception::class.java) { helper.writableDatabase }
                assertTrue(helper.failedInitialOpen)

                helper.install(staged) {}
                assertThrows(ErrnoException::class.java) { helper.confirmPublication() }

                assertTrue(rollbackAttempted)
                assertFalse(helper.failedInitialOpen)
                assertArrayEquals(originalBytes, original.readBytes())
                assertEquals("[]", RecoverableOpenHelper.attachmentInventory(published).readText())
                assertEquals("Recovered fixture", database.counterProjectDao().getProject(projectId)?.name)
                database.close()

                val reopened =
                    Room
                        .databaseBuilder(context, KnitToolsDatabase::class.java, original.path)
                        .openHelperFactory { configuration ->
                            RecoverableOpenHelper(
                                configuration,
                                syncDirectory = { throw ErrnoException("fsync", OsConstants.EIO) },
                            )
                        }.build()
                try {
                    val restarted = reopened.openHelper as RecoverableOpenHelper
                    assertThrows(ErrnoException::class.java) { restarted.confirmPublication() }
                    assertEquals("Recovered fixture", reopened.counterProjectDao().getProject(projectId)?.name)
                } finally {
                    reopened.close()
                }
            } finally {
                database.close()
                directory.deleteRecursively()
            }
        }

    @Test
    fun validDatabaseReopensAndCorruptDatabaseIsNotReplaced() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val databaseName = "corruption-preservation-${UUID.randomUUID()}.db"
            val file = context.getDatabasePath(databaseName)

            fun open() =
                Room
                    .databaseBuilder(context, KnitToolsDatabase::class.java, databaseName)
                    .openHelperFactory(PreservingSQLiteOpenHelperFactory())
                    .build()

            try {
                val initial = open()
                val projectId =
                    try {
                        initial.counterProjectDao().insert(CounterProjectEntity(name = "Synthetic project"))
                    } finally {
                        initial.close()
                    }
                val reopened = open()
                try {
                    assertEquals("Synthetic project", reopened.counterProjectDao().getProject(projectId)?.name)
                } finally {
                    reopened.close()
                }

                val corruptBytes = ByteArray(4096) { 0x5a.toByte() }
                file.writeBytes(corruptBytes)
                repeat(2) {
                    val database = open()
                    try {
                        val failure = runCatching { database.openHelper.writableDatabase }.exceptionOrNull()
                        assertTrue("Corruption must fail instead of creating an empty database", failure != null)
                    } finally {
                        database.close()
                    }
                    assertTrue(file.exists())
                    assertArrayEquals(corruptBytes, file.readBytes())
                }
            } finally {
                context.deleteDatabase(databaseName)
            }
        }
}
