package com.finnvek.knittools.data.local

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import java.io.File
import java.io.FileDescriptor
import java.io.FileInputStream

/** A completed replacement gets its own SQLite basename, leaving the old database and sidecars together. */
internal class RecoverableOpenHelper(
    private val configuration: SupportSQLiteOpenHelper.Configuration,
    private val syncDirectory: (FileDescriptor) -> Unit = Os::fsync,
    private val renameFile: (String, String) -> Unit = Os::rename,
) : SupportSQLiteOpenHelper {
    override val databaseName = requireNotNull(configuration.name)
    private var generation = 0
    private var helper: SupportSQLiteOpenHelper? = null
    private var walEnabled = false
    private var opened = false

    @Volatile
    private var initialFailure: Exception? = null
    val failedInitialOpen: Boolean get() = initialFailure != null

    private fun path(index: Int): File =
        configuration.context.getDatabasePath(if (index == 0) databaseName else "$databaseName.recovered-$index")

    @Synchronized
    private fun open(writable: Boolean): SupportSQLiteDatabase {
        initialFailure?.let { throw it }
        val current =
            helper ?: run {
                while (path(generation + 1).exists()) generation++
                val file = path(generation)
                // SQLite would initialize an existing zero-byte file and orphan its attachments.
                if (file.isFile && file.length() == 0L) {
                    val failure = SQLiteDatabaseCorruptException("Existing database file is empty")
                    initialFailure = failure
                    throw failure
                }
                val config =
                    SupportSQLiteOpenHelper.Configuration
                        .builder(configuration.context)
                        .name(file.absolutePath)
                        .callback(configuration.callback)
                        .build()
                PreservingSQLiteOpenHelperFactory().create(config).also {
                    it.setWriteAheadLoggingEnabled(walEnabled)
                    helper = it
                }
            }
        val database =
            runCatching { if (writable) current.writableDatabase else current.readableDatabase }
                .onFailure { failure ->
                    if (failure is Exception && !opened && path(generation).isFile) initialFailure = failure
                }.getOrThrow()
        opened = true
        return database
    }

    override val writableDatabase: SupportSQLiteDatabase get() = open(true)
    override val readableDatabase: SupportSQLiteDatabase get() = open(false)

    @Synchronized
    fun retryInitialOpen() {
        initialFailure = null
    }

    @Synchronized
    override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
        walEnabled = enabled
        helper?.setWriteAheadLoggingEnabled(enabled)
    }

    @Synchronized
    override fun close() {
        helper?.close()
    }

    @Synchronized
    fun install(
        staged: File,
        checkCancellation: () -> Unit,
    ) {
        check(failedInitialOpen && !opened)
        // The candidate uses a rollback journal and is closed. Only its complete main file is published.
        FileInputStream(staged).use { it.fd.sync() }
        val next = path(generation + 1)
        check(!next.exists())
        val directory = Os.open(checkNotNull(next.parent), OsConstants.O_RDONLY, 0)
        val inventory = attachmentInventory(next)
        try {
            helper?.close()
            checkCancellation()
            Os.rename(attachmentInventory(staged).path, inventory.path)
            try {
                syncDirectory(directory)
                checkCancellation()
                renameFile(staged.path, next.path)
                try {
                    syncDirectory(directory)
                } catch (failure: ErrnoException) {
                    try {
                        renameFile(next.path, staged.path)
                    } catch (rollbackFailure: ErrnoException) {
                        failure.addSuppressed(rollbackFailure)
                    }
                    if (!next.isFile) throw failure
                    // The published generation is the file that the next process will open too.
                    Log.w("RecoverableOpenHelper", "Could not sync or roll back the published recovery database")
                }
            } finally {
                if (!next.exists() && !inventory.delete() && inventory.exists()) {
                    Log.w("RecoverableOpenHelper", "Could not remove unpublished attachment inventory")
                }
            }
            generation++
            helper = null
            initialFailure = null
        } finally {
            Os.close(directory)
        }
    }

    companion object {
        fun attachmentInventory(database: File): File = File(database.parentFile, "${database.name}.attachments.json")
    }
}
