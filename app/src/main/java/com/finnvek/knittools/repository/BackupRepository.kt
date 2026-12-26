package com.finnvek.knittools.repository

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import androidx.core.net.toUri
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.finnvek.knittools.BuildConfig
import com.finnvek.knittools.data.backup.BackupArchive
import com.finnvek.knittools.data.backup.BackupBudget
import com.finnvek.knittools.data.backup.BackupEntry
import com.finnvek.knittools.data.backup.BackupError
import com.finnvek.knittools.data.backup.BackupException
import com.finnvek.knittools.data.backup.BackupFiles
import com.finnvek.knittools.data.backup.BackupFormat
import com.finnvek.knittools.data.backup.BackupIdentityMap
import com.finnvek.knittools.data.backup.BackupLimits
import com.finnvek.knittools.data.backup.BackupManifest
import com.finnvek.knittools.data.backup.BackupPreview
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.data.backup.BackupRestoreFiles
import com.finnvek.knittools.data.backup.BackupTables
import com.finnvek.knittools.data.local.ActiveSessionSchemaConstraints
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.PatternAnnotationSchemaConstraints
import com.finnvek.knittools.data.local.ProjectDocumentSchemaConstraints
import com.finnvek.knittools.data.local.RecoverableOpenHelper
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.IncompleteDestination
import com.finnvek.knittools.data.storage.NotesDraftStorage
import com.finnvek.knittools.di.ApplicationScope
import com.finnvek.knittools.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

private const val BACKUP_ARCHIVE_NAME = "backup.zip"
private const val RECOVERY_DATABASE = "recovered.db"
private const val CLEANUP_RETRY_ATTEMPTS = 5
private const val CLEANUP_RETRY_DELAY_MS = 2_000L

@Singleton
class BackupRepository
    @Inject
    internal constructor(
        @param:ApplicationContext private val context: Context,
        private val database: KnitToolsDatabase,
        private val patternFiles: PatternFileReferenceCoordinator,
        private val yarnCards: YarnCardRepository,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        @param:ApplicationScope private val applicationScope: CoroutineScope,
        private val providerIo: BackupProviderIo,
    ) {
        private val operation = Mutex()
        private val root get() = File(context.noBackupFilesDir, "manual-backup").apply { mkdirs() }
        private val activeDirectories = mutableSetOf<File>()

        @Volatile private var pending: File? = null
        private var latestSelectionId: UUID? = null

        suspend fun export(
            destination: Uri,
            onWritten: () -> Unit = {},
        ) = withContext(ioDispatcher) {
            val coroutine = currentCoroutineContext()
            val check = { coroutine.ensureActive() }
            IncompleteDestination.writeWithCleanup(context, destination, requireNewDocument = true) { transfer ->
                val directory =
                    operation.withLock {
                        newDirectory().also { activeDirectories += it }
                    }
                try {
                    val externalFiles = operationResult(BackupError.WRITE) { stageExternalFiles(directory, check) }
                    val archive =
                        operation.withLock {
                            operationResult(BackupError.WRITE) {
                                buildLocalArchive(directory, externalFiles, check)
                            }
                        }
                    operationResult(BackupError.WRITE) {
                        transfer.copy(providerIo, archive, BackupFormat.MAX_TOTAL, check)
                        onWritten()
                    }
                } finally {
                    withContext(NonCancellable) {
                        operation.withLock {
                            activeDirectories -= directory
                            directory.deleteRecursively()
                        }
                    }
                }
            }
        }

        suspend fun prepare(
            source: Uri,
            selectionId: UUID,
        ): BackupPreview =
            try {
                prepareOnIo(source, selectionId)
            } catch (failure: CancellationException) {
                withContext(NonCancellable) { cancelPreview(selectionId) }
                throw failure
            }

        private suspend fun prepareOnIo(
            source: Uri,
            selectionId: UUID,
        ): BackupPreview =
            withContext(ioDispatcher) {
                val coroutine = currentCoroutineContext()
                val check = { coroutine.ensureActive() }
                val directory =
                    operation.withLock {
                        check()
                        discardPending()
                        latestSelectionId = null
                        newDirectory(selectionId).also {
                            activeDirectories += it
                            latestSelectionId = selectionId
                        }
                    }
                try {
                    val archive = File(directory, BACKUP_ARCHIVE_NAME)
                    operationResult(BackupError.READ) {
                        providerIo.read(source, archive, BackupFormat.MAX_TOTAL) {
                            check()
                            BackupFormat.space(directory, 64 * 1024)
                        }
                    }
                    operation.withLock {
                        if (latestSelectionId != selectionId) {
                            throw CancellationException("Backup selection was replaced")
                        }
                        operationResult(BackupError.CORRUPT) {
                            val payload = File(directory, "payload").apply { mkdirs() }
                            val preview = validate(BackupArchive.extract(archive, payload, check), payload, check)
                            if (latestSelectionId != selectionId) {
                                throw CancellationException("Backup selection was replaced")
                            }
                            pending = directory
                            preview
                        }
                    }
                } finally {
                    releasePreparation(directory, selectionId)
                }
            }

        private suspend fun releasePreparation(
            directory: File,
            selectionId: UUID,
        ) {
            withContext(NonCancellable) {
                operation.withLock {
                    activeDirectories -= directory
                    if (pending != directory) {
                        if (latestSelectionId == selectionId) latestSelectionId = null
                        directory.deleteRecursively()
                    }
                }
            }
        }

        suspend fun restore(selectionId: UUID) {
            var committed = false
            try {
                withContext(ioDispatcher) {
                    operation.withLock {
                        val directory = pending ?: throw BackupException(BackupError.RESTORE)
                        BackupFormat.requireValid(directory.name == selectionId.toString(), BackupError.VALIDATION)
                        pending = null
                        if (latestSelectionId == selectionId) latestSelectionId = null
                        try {
                            operationResult(BackupError.RESTORE) {
                                restoreValidated(directory) { committed = true }
                            }
                            // Korvattujen projektien keskeneräiset muistiinpanot eivät kuulu palautettuun dataan.
                            database.pruneOrphanedDrafts(context)
                        } finally {
                            withContext(NonCancellable) {
                                cleanup(directory)
                                if (directory.exists()) scheduleCleanupRetry(directory)
                            }
                        }
                    }
                }
            } catch (failure: CancellationException) {
                if (!committed) throw failure
            }
        }

        private suspend fun restoreValidated(
            directory: File,
            onCommitted: () -> Unit,
        ) {
            val coroutine = currentCoroutineContext()
            val check = { coroutine.ensureActive() }
            val payload = File(directory, "payload")
            // Tarkistetaan valmistellut tavut uudelleen juuri ennen vahvistettua palautusta.
            val manifest = BackupArchive.extract(File(directory, BACKUP_ARCHIVE_NAME), payload, check)
            validate(manifest, payload, check)
            withContentLocks {
                withShadow(payload) { source ->
                    source.withTransaction {
                        BackupTables.import(
                            source.openHelper.writableDatabase,
                            payload,
                            check = check,
                            schemaVersion = manifest.schemaVersion,
                        )
                    }

                    suspend fun replace(
                        target: KnitToolsDatabase,
                        minimumId: Long = 0L,
                    ) {
                        target.withTransaction {
                            check()
                            val sql = target.openHelper.writableDatabase
                            val identities =
                                BackupIdentityMap(source.openHelper.writableDatabase, sql, minimumId = minimumId)
                            replaceData(sql, identities, directory, payload, source, manifest.dataVersion, check)
                            check()
                        }
                    }

                    // Honor cancellation until commit and schedule the refresh even if the caller leaves during commit.
                    withContext(NonCancellable) {
                        val recovery = database.openHelper as? RecoverableOpenHelper
                        if (recovery?.failedInitialOpen == true) {
                            val staged = File(directory, RECOVERY_DATABASE)
                            val candidate = shadow(staged, RoomDatabase.JournalMode.TRUNCATE)
                            try {
                                // Old widget and navigation IDs cannot be read from the damaged database.
                                replace(candidate, Random.nextLong(1L shl 40, 1L shl 52))
                                preservedAttachmentUris(context, candidate.openHelper.readableDatabase, staged)
                            } finally {
                                candidate.close()
                            }
                            recovery.install(staged, check)
                        } else {
                            recovery?.confirmPublication()
                            replace(database)
                        }
                        onCommitted()
                        refreshWidgets()
                    }
                }
            }
        }

        private suspend fun replaceData(
            live: SupportSQLiteDatabase,
            identities: BackupIdentityMap,
            directory: File,
            payload: File,
            source: KnitToolsDatabase,
            dataVersion: Int,
            check: () -> Unit,
        ) {
            val replacementBudget = BackupBudget(trackEmbeddedIdentities = false)
            val files = BackupRestoreFiles(context, payload, replacementBudget, dataVersion)
            val replacement = buildReplacement(directory, source, identities, files, replacementBudget, check)
            BackupFormat.space(context.filesDir, restoreSpace(payload, live.path.orEmpty(), files.requiredBytes))
            files.journal(BackupTables.references(live))
            files.publish(check)
            check()
            BackupTables.clear(live)
            BackupTables.import(
                live,
                replacement,
                check = check,
                budget = BackupBudget(trackEmbeddedIdentities = false),
            )
            identities.reserveIds(live)
            BackupTables.references(live).forEach { uri ->
                val file = AppFileStorage.resolveAppOwnedFile(context, uri.toUri())
                BackupFormat.requireValid(file?.isFile == true, BackupError.RESTORE)
            }
        }

        private suspend fun buildReplacement(
            directory: File,
            source: KnitToolsDatabase,
            identities: BackupIdentityMap,
            files: BackupRestoreFiles,
            budget: BackupBudget,
            check: () -> Unit,
        ): File =
            File(directory, "replacement").apply {
                mkdirs()
                source.withTransaction {
                    BackupTables.export(
                        source.openHelper.writableDatabase,
                        this@apply,
                        { table, row ->
                            identities.apply(table, row)
                            files.rebase(table, row)
                        },
                        budget,
                        check,
                    )
                }
            }

        private fun restoreSpace(
            payload: File,
            livePath: String,
            fileBytes: Long,
        ): Long {
            val liveBytes =
                BackupFormat.addWithinLimit(
                    File(livePath).length(),
                    File("$livePath-wal").length(),
                    Long.MAX_VALUE,
                    BackupError.SPACE,
                )
            return BackupFormat.addWithinLimit(
                BackupFormat.addWithinLimit(fileBytes, databaseSpace(payload), Long.MAX_VALUE, BackupError.SPACE),
                liveBytes,
                Long.MAX_VALUE,
                BackupError.SPACE,
            )
        }

        suspend fun cancelPreview(selectionId: UUID?) =
            withContext(ioDispatcher) {
                operation.withLock {
                    if (selectionId != null) {
                        if (latestSelectionId == selectionId) latestSelectionId = null
                        if (pending?.name == selectionId.toString()) discardPending()
                    }
                }
            }

        /**
         * Avoimet tietokantahavainnoijat voivat pitää WAL-checkpointin kiireisenä heti palautuksen jälkeen.
         * Vanhat tiedostot siivotaan silloin hetken päästä eikä vasta seuraavassa käynnistyksessä.
         */
        private fun scheduleCleanupRetry(directory: File) {
            applicationScope.launch(ioDispatcher) {
                repeat(CLEANUP_RETRY_ATTEMPTS) {
                    delay(CLEANUP_RETRY_DELAY_MS)
                    val done =
                        operation.withLock {
                            if (directory.exists() && directory != pending && directory !in activeDirectories) {
                                cleanup(directory)
                            }
                            !directory.exists()
                        }
                    if (done) return@launch
                }
            }
        }

        private fun refreshWidgets() {
            applicationScope.launch {
                try {
                    com.finnvek.knittools.widget.CounterWidgetState
                        .refreshAll(context)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    // Widgetin piirron virhe ei peruuta jo vahvistettua sisällön palautusta.
                }
            }
        }

        fun releasePreview(selectionId: UUID?) {
            if (selectionId == null) return
            applicationScope.launch {
                cancelPreview(selectionId)
            }
        }

        /** Returns whether startup pruning can proceed without removing files needed by a restore journal. */
        suspend fun recoverInterruptedOperations(): Boolean =
            withContext(ioDispatcher) {
                operation.withLock {
                    database.pruneOrphanedDrafts(context)
                    val directories = root.listFiles()?.filter(File::isDirectory) ?: return@withLock false
                    directories
                        .filter { it != pending && it !in activeDirectories }
                        .forEach { cleanup(it) }
                    directories.none { File(it, "payload/${BackupRestoreFiles.JOURNAL}").exists() }
                }
            }

        suspend fun preservedAttachmentUris(): Set<String> =
            withContext(ioDispatcher) {
                operation.withLock {
                    withContentLocks {
                        database.preservedAttachmentUris(context, database.openHelper.writableDatabase)
                    }
                }
            }

        private suspend fun buildLocalArchive(
            directory: File,
            externalFiles: Map<String, File>,
            check: () -> Unit,
        ): File {
            val payload = File(directory, "payload").apply { mkdirs() }
            val budget = BackupBudget()
            val files = BackupFiles(context, payload, externalFiles, budget)
            withContentLocks {
                database.withTransaction {
                    BackupTables.export(
                        database.openHelper.writableDatabase,
                        payload,
                        { table, row -> files.export(table, row, check) },
                        budget,
                        check,
                    )
                }
            }
            val entries =
                payload
                    .walkTopDown()
                    .filter { it.isFile }
                    .map { file ->
                        BackupEntry(
                            file.relativeTo(payload).invariantSeparatorsPath,
                            file.length(),
                            BackupFormat.digest(file, check),
                        )
                    }.sortedBy { it.path }
                    .toList()
            val manifest =
                BackupManifest(
                    dataVersion = files.dataVersion,
                    createdAt = System.currentTimeMillis(),
                    versionCode = BuildConfig.VERSION_CODE.toLong(),
                    versionName = BuildConfig.VERSION_NAME,
                    entries = entries,
                )
            val payloadBytes =
                entries.fold(0L) { current, entry ->
                    BackupFormat.addWithinLimit(current, entry.size, BackupLimits.MAX_EXTRACTED_BYTES)
                }
            BackupFormat.space(
                directory,
                BackupFormat.addWithinLimit(payloadBytes, BackupFormat.MAX_MANIFEST, Long.MAX_VALUE),
            )
            val archive = File(directory, BACKUP_ARCHIVE_NAME)
            BackupArchive.write(payload, archive, manifest, check)
            val validation = File(directory, "validation").apply { mkdirs() }
            validate(BackupArchive.extract(archive, validation, check), validation, check)
            return archive
        }

        private suspend fun stageExternalFiles(
            directory: File,
            check: () -> Unit,
        ): Map<String, File> {
            val references =
                withContentLocks {
                    database.withTransaction {
                        BackupFiles.boundedReferences(database.openHelper.writableDatabase)
                    }
                }
            val external =
                references
                    .map { (reference, limit) -> Triple(reference, reference.toUri(), limit) }
                    .filter { (_, uri, _) ->
                        AppFileStorage.resolveAppOwnedFile(context, uri) == null && uri.scheme == "content"
                    }
            if (external.isEmpty()) return emptyMap()
            val staging = File(directory, "provider-staging").apply { mkdirs() }
            val budget = BackupBudget()
            return external
                .mapIndexed { index, (reference, uri, maxBytes) ->
                    check()
                    val file = File(staging, "$index.tmp")
                    operationResult(BackupError.READ) {
                        providerIo.read(uri, file, maxBytes) {
                            check()
                            BackupFormat.space(directory, 64 * 1024)
                        }
                    }
                    budget.addDurableCopy("external:$reference", file.length())
                    reference to file
                }.toMap()
        }

        private suspend fun validate(
            manifest: BackupManifest,
            payload: File,
            check: () -> Unit,
        ): BackupPreview {
            val entries =
                manifest.entries
                    .filter { it.path.startsWith("files/") }
                    .map { it.path }
                    .toSet()
            BackupFormat.space(payload, databaseSpace(payload))
            return withShadow(payload) { db ->
                db.withTransaction {
                    val sql = db.openHelper.writableDatabase
                    val preflightBudget = BackupBudget()
                    val preflightFiles = BackupRestoreFiles(context, payload, preflightBudget, manifest.dataVersion)
                    BackupTables.preflight(sql, payload, manifest.schemaVersion, preflightBudget, check) { table, row ->
                        preflightFiles.rebase(table, row)
                    }
                    BackupFormat.requireValid(preflightFiles.archivePaths == entries, BackupError.VALIDATION)
                    preflightFiles.validateMedia(check)
                    BackupTables.import(
                        sql,
                        payload,
                        check = check,
                        budget = BackupBudget(trackEmbeddedIdentities = false),
                        schemaVersion = manifest.schemaVersion,
                    )
                    val references = BackupTables.references(sql).mapTo(mutableSetOf()) { it.substringBefore('#') }
                    BackupFormat.requireValid(references == entries, BackupError.VALIDATION)
                    val identities = BackupIdentityMap(sql, sql)
                    val remapBudget = BackupBudget(trackEmbeddedIdentities = false)
                    BackupFormat.tables.forEach { table ->
                        BackupTables.read(
                            payload,
                            table,
                            BackupTables.columns(sql, table).map { it.name },
                            check,
                            remapBudget,
                            manifest.schemaVersion,
                        ) { row ->
                            identities.apply(table, row)
                        }
                    }

                    fun count(table: String): Int =
                        sql.query("SELECT COUNT(*) FROM `$table`").use {
                            it.moveToFirst()
                            it.getInt(0)
                        }
                    BackupPreview(
                        manifest.createdAt,
                        manifest.versionName,
                        count("counter_projects"),
                        count("saved_patterns"),
                        count("yarn_cards"),
                        entries.size,
                    )
                }
            }
        }

        private fun shadow(
            file: File,
            journalMode: RoomDatabase.JournalMode = RoomDatabase.JournalMode.AUTOMATIC,
        ): KnitToolsDatabase =
            Room
                .databaseBuilder(context, KnitToolsDatabase::class.java, file.absolutePath)
                .setJournalMode(journalMode)
                .addCallback(PatternAnnotationSchemaConstraints.callback)
                .addCallback(ActiveSessionSchemaConstraints.callback)
                .addCallback(ProjectDocumentSchemaConstraints.callback)
                .build()

        private suspend fun <T> withShadow(
            directory: File,
            block: suspend (KnitToolsDatabase) -> T,
        ): T {
            val db = shadow(File(directory, "validation-${UUID.randomUUID()}.db"))
            var path: String? = null
            try {
                path = db.openHelper.writableDatabase.path
                return block(db)
            } finally {
                try {
                    db.close()
                } catch (_: Exception) {
                    // Tarkistuskannan sulkeminen ei saa raportoida vahvistettua palautusta peruuntuneeksi.
                }
                path?.let { name ->
                    listOf(name, "$name-wal", "$name-shm", "$name-journal").forEach {
                        BackupFiles.deleteTemporaryFile(File(it))
                    }
                }
            }
        }

        private suspend fun <T> withContentLocks(block: suspend () -> T): T =
            patternFiles.withReferenceLock { yarnCards.withPhotoStorageLock(block) }

        private suspend fun cleanup(directory: File) {
            try {
                withContentLocks {
                    val payload = File(directory, "payload")
                    val candidate = File(directory, RECOVERY_DATABASE)
                    if (!File(payload, BackupRestoreFiles.JOURNAL).exists()) {
                        directory.deleteRecursively()
                        return@withContentLocks
                    }
                    // Confirm either publication or its rollback before removing any journaled attachments.
                    (database.openHelper as? RecoverableOpenHelper)?.confirmPublication()
                    if (candidate.isFile) {
                        // An unpublished recovery candidate only journals new files. The old DB may still be unreadable.
                        if (BackupRestoreFiles.cleanup(context, payload, emptySet())) directory.deleteRecursively()
                        return@withContentLocks
                    }
                    // WAL NORMAL can lose a recent commit after a power loss.
                    // Keep the journal and both file sets if SQLite cannot complete the checkpoint.
                    val checkpointed =
                        database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use {
                            it.moveToFirst() && it.getInt(0) == 0 && it.getLong(1) == it.getLong(2)
                        }
                    if (!checkpointed) return@withContentLocks
                    database.withTransaction {
                        val sql = database.openHelper.writableDatabase
                        if (BackupRestoreFiles.cleanup(
                                context,
                                payload,
                                BackupTables.references(sql) + database.preservedAttachmentUris(context, sql),
                            )
                        ) {
                            directory.deleteRecursively()
                        }
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                // Loki säilyy seuraavaan käynnistykseen; vahvistettu tietokanta määrää säilytettävät tiedostot.
            }
        }

        private fun newDirectory(id: UUID = UUID.randomUUID()): File {
            val parent = root
            BackupFormat.space(parent, 0)
            return File(parent, id.toString()).apply {
                BackupFormat.requireValid(mkdirs(), BackupError.SPACE)
            }
        }

        private fun databaseSpace(payload: File): Long {
            val tableBytes =
                BackupFormat.tablePaths.fold(0L) { current, path ->
                    BackupFormat.addWithinLimit(current, File(payload, path).length(), Long.MAX_VALUE)
                }
            return BackupFormat.multiplyWithinLimit(tableBytes, 4L)
        }

        private fun discardPending() {
            pending?.deleteRecursively()
            pending = null
        }
    }

private fun KnitToolsDatabase.pruneOrphanedDrafts(context: Context) {
    runCatching {
        NotesDraftStorage.deleteOrphanedDrafts(context) { id ->
            val sql = openHelper.readableDatabase
            sql.query("SELECT 1 FROM counter_projects WHERE id = ?", arrayOf(id)).use {
                it.moveToFirst()
            }
        }
    }
}

private fun KnitToolsDatabase.preservedAttachmentUris(
    context: Context,
    sql: SupportSQLiteDatabase,
): Set<String> {
    val helper = openHelper as? RecoverableOpenHelper ?: return emptySet()
    val active = File(checkNotNull(sql.path))
    if (active.name == File(helper.databaseName).name) return emptySet()

    return preservedAttachmentUris(context, sql, active)
}

private fun preservedAttachmentUris(
    context: Context,
    sql: SupportSQLiteDatabase,
    active: File,
): Set<String> {
    val inventory = AtomicFile(RecoverableOpenHelper.attachmentInventory(active))
    val root = context.filesDir.canonicalFile
    val paths =
        if (inventory.baseFile.exists()) {
            BackupFormat.json.decodeFromString<List<String>>(inventory.readFully().decodeToString())
        } else {
            val restored: Set<File> =
                BackupTables.references(sql).mapNotNullTo(mutableSetOf()) {
                    AppFileStorage.resolveAppOwnedFile(context, it.toUri())?.canonicalFile
                }
            val existing =
                BackupFiles.roots.flatMap { name ->
                    File(root, name)
                        .walkTopDown()
                        .onEnter { it.canonicalFile == it }
                        .onFail { _, error -> throw error }
                        .filter { it.isFile && it.canonicalFile == it && it !in restored }
                        .map { it.relativeTo(root).invariantSeparatorsPath }
                        .toList()
                }
            val output = inventory.startWrite()
            var written = false
            try {
                output.write(BackupFormat.json.encodeToString(existing).encodeToByteArray())
                output.fd.sync()
                inventory.finishWrite(output)
                written = true
            } finally {
                if (!written) inventory.failWrite(output)
            }
            existing
        }
    return paths.mapNotNullTo(mutableSetOf()) { path ->
        if ('/' !in path || path.substringBefore('/') !in BackupFiles.roots) return@mapNotNullTo null
        val file = File(root, path)
        if (file != file.canonicalFile || file.relativeTo(root).invariantSeparatorsPath != path) {
            return@mapNotNullTo null
        }
        file.toUri().toString()
    }
}

private suspend fun <T> operationResult(
    error: BackupError,
    block: suspend () -> T,
): T =
    runCatching { block() }.getOrElse { failure ->
        if (failure is Exception && failure !is CancellationException) throw classified(failure, error)
        throw failure
    }

private fun classified(
    failure: Exception,
    fallback: BackupError,
): BackupException =
    failure as? BackupException ?: BackupException(
        if (failure is android.database.sqlite.SQLiteFullException) BackupError.SPACE else fallback,
        failure,
    )
