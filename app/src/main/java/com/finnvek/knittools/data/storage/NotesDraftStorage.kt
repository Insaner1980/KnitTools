package com.finnvek.knittools.data.storage

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.finnvek.knittools.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@Serializable
internal data class NotesDraft(
    val notes: String,
    val baseNotes: String?,
    val revision: Long = 0,
    val recoverable: Boolean = false,
)

class NotesDraftStorage
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        internal suspend fun claimRecoverable(
            projectId: Long,
            owner: Job,
        ): UUID? =
            withContext(ioDispatcher) {
                publicationLock.withLock {
                    val previous = findRecoverable(projectId) ?: return@withLock null
                    // The closing editor can only delete its own path after its final save.
                    val claimed = UUID.randomUUID()
                    Files.move(file(projectId, previous).toPath(), file(projectId, claimed).toPath(), ATOMIC_MOVE)
                    // Luonnoksen voi palauttaa prosessin päätyttyä. Jokaisella avoimella editorilla on oma tiedosto.
                    activeClaims.add(claimed)
                    owner.invokeOnCompletion { activeClaims.remove(claimed) }
                    claimed
                }
            }

        private suspend fun findRecoverable(projectId: Long): UUID? {
            val prefix = projectPrefix(projectId)
            var unreadable: IOException? = null
            return context.noBackupFilesDir
                .listFiles()
                .orEmpty()
                .filter { it.name.startsWith(prefix) && (it.name.endsWith(".json") || it.name.endsWith(".json.bak")) }
                .sortedByDescending(File::lastModified)
                .distinctBy { it.name.removeSuffix(".bak") }
                .firstNotNullOfOrNull { candidate ->
                    val key =
                        candidate.name
                            .removePrefix(prefix)
                            .removeSuffix(".bak")
                            .removeSuffix(".json")
                    val id = runCatching { UUID.fromString(key) }.getOrNull()
                    try {
                        id?.takeIf { it !in activeClaims && read(projectId, it)?.recoverable == true }
                    } catch (failure: IOException) {
                        unreadable = failure
                        null
                    }
                } ?: unreadable?.let { throw it }
        }

        internal suspend fun read(
            projectId: Long,
            id: UUID,
        ): NotesDraft? =
            withContext(ioDispatcher) {
                try {
                    Json.decodeFromString<NotesDraft>(AtomicFile(file(projectId, id)).readFully().decodeToString())
                } catch (failure: IOException) {
                    val destination = file(projectId, id)
                    if (Files.notExists(destination.toPath()) &&
                        Files.notExists(File(destination.path + ".bak").toPath())
                    ) {
                        null
                    } else {
                        throw failure
                    }
                } catch (_: SerializationException) {
                    null
                }
            }

        internal suspend fun write(
            projectId: Long,
            id: UUID,
            draft: NotesDraft,
        ): Boolean =
            withContext(ioDispatcher) {
                val destination = file(projectId, id)
                val staged = File(destination.path + ".new")
                val legacyBackup = File(destination.path + ".bak")
                try {
                    if (legacyBackup.exists()) {
                        Files.move(legacyBackup.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                    }
                    FileOutputStream(staged).use { output ->
                        output.write(Json.encodeToString(draft).encodeToByteArray())
                        output.fd.sync()
                    }
                    Files.move(staged.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                    true
                } catch (_: IOException) {
                    deleteDraftFile(staged)
                    false
                }
            }

        internal suspend fun delete(
            projectId: Long,
            id: UUID,
        ) {
            withContext(ioDispatcher) { AtomicFile(file(projectId, id)).delete() }
        }

        private fun file(
            projectId: Long,
            id: UUID,
        ): File = File(context.noBackupFilesDir, "${projectPrefix(projectId)}$id.json")

        companion object {
            internal val publicationLock = Mutex()
            private val activeClaims = ConcurrentHashMap.newKeySet<UUID>()
            private const val DRAFT_PREFIX = "notes-draft-"

            private fun projectPrefix(projectId: Long): String = "$DRAFT_PREFIX$projectId-"

            /**
             * Poistaa projektin kaikki luonnokset. Kutsutaan vasta projektin tietokantapoiston jälkeen;
             * AtomicFile voi jättää .new- tai .bak-tiedoston, joten etuliite kattaa ne myös.
             */
            fun deleteProjectDrafts(
                context: Context,
                projectId: Long,
            ) = deleteDraftsWithPrefix(context, projectPrefix(projectId))

            internal fun deleteOrphanedDrafts(
                context: Context,
                projectExists: (Long) -> Boolean,
            ) {
                context.noBackupFilesDir.listFiles().orEmpty().forEach { file ->
                    if (!file.isFile || !file.name.startsWith(DRAFT_PREFIX)) return@forEach
                    val projectId =
                        file.name
                            .removePrefix(DRAFT_PREFIX)
                            .substringBefore('-')
                            .toLongOrNull()
                    if (projectId != null && !projectExists(projectId)) deleteDraftFile(file)
                }
            }

            private fun deleteDraftsWithPrefix(
                context: Context,
                prefix: String,
            ) {
                context.noBackupFilesDir
                    .listFiles { file -> file.isFile && file.name.startsWith(prefix) }
                    ?.forEach(::deleteDraftFile)
            }

            private fun deleteDraftFile(file: File) {
                if (!file.delete() && file.exists()) Log.w("NotesDraftStorage", "Could not remove notes draft")
            }
        }
    }
