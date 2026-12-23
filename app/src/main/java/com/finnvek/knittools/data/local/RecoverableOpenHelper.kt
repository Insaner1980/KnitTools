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
    private var publicationPending = false

    @Synchronized
    fun confirmPublication() {
        if (!publicationPending) return
        val directory = Os.open(checkNotNull(path(generation).parent), OsConstants.O_RDONLY, 0)
        try {
            syncDirectory(directory)
            publicationPending = false
        } finally {
            Os.close(directory)
        }
    }

    @Volatile
    private var initialFailure: Exception? = null
    val failedInitialOpen: Boolean get() = initialFailure != null

    private fun path(index: Int): File =
        configuration.context.getDatabasePath(if (index == 0) databaseName else "$databaseName.recovered-$index")

    @Synchronized
    private fun open(writable: Boolean): SupportSQLiteDatabase {
        initialFailure?.let { throw it }
        return runCatching { openCurrent(writable) }
            .onFailure { failure -> if (!opened && failure is Exception) initialFailure = failure }
            .getOrThrow()
            .also { opened = true }
    }

    private fun openCurrent(writable: Boolean): SupportSQLiteDatabase {
        val current =
            helper ?: run {
                while (path(generation + 1).exists()) generation++
                val file = path(generation)
                // SQLite would initialize an existing zero-byte file and orphan its attachments.
                if (file.isFile && file.length() == 0L) {
                    throw SQLiteDatabaseCorruptException("Existing database file is empty")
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
        return if (writable) current.writableDatabase else current.readableDatabase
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
                    publicationPending = true
                }
            } finally {
                if (!next.exists() && !inventory.delete() && inventory.exists()) {
                    Log.w("RecoverableOpenHelper", "Could not remove unpublished attachment inventory")
                }
            }
            generation++
            helper = null
            initialFailure = null
            // A failed rollback leaves the new database live. Retry the pending sync before cleanup.
        } finally {
            Os.close(directory)
        }
    }

    companion object {
        fun attachmentInventory(database: File): File = File(database.parentFile, "${database.name}.attachments.json")
    }
}
