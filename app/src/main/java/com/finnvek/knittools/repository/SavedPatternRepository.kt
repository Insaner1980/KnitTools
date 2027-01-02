package com.finnvek.knittools.repository

import android.content.Context
import androidx.core.net.toUri
import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ProjectDocumentDao
import com.finnvek.knittools.data.local.SavedPatternDao
import com.finnvek.knittools.data.local.SavedPatternEntity
import com.finnvek.knittools.data.local.distinctSqliteQueryChunks
import com.finnvek.knittools.data.local.toDomain
import com.finnvek.knittools.data.local.toEntity
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.PdfPageRenderer
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.PatternAnnotationDocumentKey
import com.finnvek.knittools.domain.model.PatternAvailability
import com.finnvek.knittools.domain.model.ProjectDocumentLabelValidation
import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.SavedPatternSource
import com.finnvek.knittools.domain.model.WebPatternDesignerValidation
import com.finnvek.knittools.domain.model.WebPatternTitleValidation
import com.finnvek.knittools.domain.model.WebPatternUrl
import com.finnvek.knittools.domain.model.WebPatternUrlValidation
import com.finnvek.knittools.domain.model.isWebPatternCompatible
import com.finnvek.knittools.domain.model.validateProjectDocumentLabel
import com.finnvek.knittools.domain.model.validateWebPatternDesigner
import com.finnvek.knittools.domain.model.validateWebPatternTitle
import com.finnvek.knittools.domain.model.validateWebPatternUrl
import com.finnvek.knittools.domain.model.webPatternUrlOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@Suppress("TooManyFunctions") // Yksi repository säilyttää Saved Pattern -lähteiden yhteiset invariantit.
class SavedPatternRepository
    @Inject
    constructor(
        private val dao: SavedPatternDao,
        @param:ApplicationContext private val context: Context,
        private val counterProjectDao: CounterProjectDao,
        private val transactionRunner: DatabaseTransactionRunner,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        private val projectDocumentDao: ProjectDocumentDao? = null,
        private val fileReferenceCoordinator: PatternFileReferenceCoordinator = PatternFileReferenceCoordinator(),
    ) {
        private val saveMutex = Mutex()

        fun getAll(): Flow<List<SavedPattern>> =
            dao
                .getAll()
                .map { patterns -> patterns.map { it.toDomain() } }
                .retryOnRepositoryReadFailure()

        fun getCount(): Flow<Int> = dao.getCount().retryOnRepositoryReadFailure()

        suspend fun getById(id: Long): SavedPattern? = dao.getById(id)?.toDomain()

        fun observeById(id: Long): Flow<SavedPattern?> =
            dao
                .observeById(id)
                .map { it?.toDomain() }
                .retryOnRepositoryReadFailure()

        suspend fun getByIds(ids: List<Long>): List<SavedPattern> =
            ids
                .distinctSqliteQueryChunks()
                .flatMap { chunk -> dao.getByIds(chunk) }
                .map { it.toDomain() }

        suspend fun isLocalPdfAvailable(pattern: SavedPattern): Boolean {
            val uri = pattern.localPdfUri?.takeIf(String::isNotBlank)?.toUri() ?: return false
            return withContext(ioDispatcher) {
                try {
                    PdfPageRenderer.open(context, uri).use { it.pageCount > 0 }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    false
                }
            }
        }

        suspend fun save(pattern: SavedPattern): Long = dao.insert(pattern.toEntity())

        suspend fun createWebPattern(input: WebPatternInput): WebPatternMutationResult {
            val validated = validateWebPatternInput(input) ?: return invalidWebPatternInputResult(input)
            if (validated.url.isRavelryPattern) return WebPatternMutationResult.RavelryOwnedUrl

            return persistWebPatternMutation {
                saveMutex.withLock {
                    transactionRunner.run {
                        findWebPatternDuplicate(validated.url)?.let { duplicate ->
                            return@run WebPatternMutationResult.Duplicate(duplicate.id)
                        }
                        val now = System.currentTimeMillis()
                        val patternId =
                            dao.insert(
                                SavedPatternEntity(
                                    source = SavedPatternSource.WebLink.persistedValue,
                                    ravelryPatternId = null,
                                    name = validated.title,
                                    designerName = validated.designer,
                                    thumbnailUrl = null,
                                    difficulty = null,
                                    gaugeStitches = null,
                                    gaugeRows = null,
                                    needleSize = null,
                                    yarnWeight = null,
                                    yardage = null,
                                    availability = PatternAvailability.Unknown.persistedValue,
                                    originalUrl = validated.url.originalUrl,
                                    canonicalUrl = validated.url.canonicalUrl,
                                    localPdfUri = null,
                                    isAvailableOffline = false,
                                    savedAt = now,
                                    updatedAt = now,
                                    lastSyncedAt = null,
                                ),
                            )
                        WebPatternMutationResult.Created(patternId)
                    }
                }
            }
        }

        suspend fun renamePdf(
            patternId: Long,
            expectedUpdatedAt: Long,
            name: String,
        ): Boolean {
            val valid = validateProjectDocumentLabel(name) as? ProjectDocumentLabelValidation.Valid
            val label = valid?.label ?: return false
            return withContext(ioDispatcher) {
                saveMutex.withLock {
                    transactionRunner.run {
                        val current = dao.getById(patternId) ?: return@run false
                        if (current.updatedAt != expectedUpdatedAt || current.localPdfUri.isNullOrBlank()) {
                            return@run false
                        }
                        if (current.name == label) return@run true
                        val updatedAt = maxOf(System.currentTimeMillis(), Math.addExact(current.updatedAt, 1L))
                        dao.update(current.copy(name = label, updatedAt = updatedAt))
                        // Project documents have independent labels. Only linked metadata mirrors the library title.
                        counterProjectDao.updateLinkedPatternName(patternId, label, updatedAt)
                        true
                    }
                }
            }
        }

        suspend fun updateWebPattern(
            patternId: Long,
            expectedUpdatedAt: Long,
            input: WebPatternInput,
        ): WebPatternMutationResult {
            val validated = validateWebPatternInput(input) ?: return invalidWebPatternInputResult(input)
            if (patternId <= 0L) return WebPatternMutationResult.PatternMissing

            return persistWebPatternMutation {
                saveMutex.withLock {
                    transactionRunner.run {
                        val current = dao.getById(patternId) ?: return@run WebPatternMutationResult.PatternMissing
                        if (current.updatedAt != expectedUpdatedAt) return@run WebPatternMutationResult.StaleAction
                        val existingUrl =
                            current.toDomain().webPatternUrlOrNull
                                ?: return@run WebPatternMutationResult.NotEditableAsWebPattern
                        webPatternUrlChangeError(existingUrl, validated.url, patternId)?.let { return@run it }

                        val now = System.currentTimeMillis()
                        val updatedAt = if (now > current.updatedAt) now else Math.addExact(current.updatedAt, 1L)
                        dao.update(
                            current.copy(
                                source = SavedPatternSource.WebLink.persistedValue,
                                name = validated.title,
                                designerName = validated.designer,
                                originalUrl = validated.url.originalUrl,
                                canonicalUrl = validated.url.canonicalUrl,
                                updatedAt = updatedAt,
                            ),
                        )
                        counterProjectDao.updateLinkedPatternName(patternId, validated.title, updatedAt)
                        WebPatternMutationResult.Updated(patternId)
                    }
                }
            }
        }

        suspend fun saveImportedPatternIfMissing(
            patternUrl: String,
            name: String,
        ): Long? {
            if (!patternUrl.startsWith("content://") && !patternUrl.startsWith("file://")) return null
            return fileReferenceCoordinator.withReferenceLock {
                val exists =
                    withContext(ioDispatcher) {
                        AppFileStorage.resolveAppOwnedFile(context, patternUrl.toUri())?.isFile == true
                    }
                if (!exists) return@withReferenceLock null
                saveMutex.withLock {
                    transactionRunner.run { saveImportedPatternIfMissingInCurrentTransaction(patternUrl, name) }
                }
            }
        }

        internal suspend fun findSavedPatternIdByLocalPdfUri(localPdfUri: String): Long? =
            dao.getByLocalPdfUri(localPdfUri)?.id

        internal suspend fun saveImportedPatternIfMissingInCurrentTransaction(
            patternUrl: String,
            name: String,
        ): Long? {
            if (!patternUrl.startsWith("content://") && !patternUrl.startsWith("file://")) return null
            val existing = dao.getByLocalPdfUri(patternUrl)
            if (existing != null) return existing.id

            return dao.insert(
                SavedPatternEntity(
                    source = SavedPatternSource.LocalFile.persistedValue,
                    name = name,
                    designerName = null,
                    originalUrl = patternUrl,
                    localPdfUri = patternUrl,
                    isAvailableOffline = true,
                ),
            )
        }

        internal suspend fun pdfContentKey(uri: String): String? =
            withContext(ioDispatcher) {
                val file = AppFileStorage.resolveAppOwnedFile(context, uri.toUri()) ?: return@withContext null
                try {
                    file.takeIf { it.isFile && it.length() > 0L }?.let(::pdfDocumentKey)
                } catch (_: IOException) {
                    null
                }
            }

        suspend fun findReusableImportedPatternUrl(
            candidatePatternUrl: String,
            name: String,
            projectId: Long? = null,
        ): String? {
            val candidateFile =
                withContext(ioDispatcher) {
                    AppFileStorage
                        .resolveAppOwnedFile(context, candidatePatternUrl.toUri())
                        ?.takeIf(File::exists)
                }
                    ?: return null
            val priority =
                projectId
                    ?.let { projectDocumentDao?.preferredImportKeys(it) }
                    .orEmpty()
                    .withIndex()
                    .associate { it.value to it.index }
            val candidates =
                dao
                    .getImportedPatternsOnce()
                    .filter { pattern ->
                        pattern.patternUrl != candidatePatternUrl && pattern.patternUrl.isNotBlank()
                    }.sortedWith(
                        compareBy<SavedPatternEntity> {
                            priority[PatternAnnotationDocumentKey.savedPattern(it.id)] ?: Int.MAX_VALUE
                        }.thenByDescending { it.name == name },
                    )

            return withContext(ioDispatcher) {
                val reusablePattern =
                    candidates.firstOrNull { pattern ->
                        val existingFile =
                            AppFileStorage
                                .resolveAppOwnedFile(context, pattern.patternUrl.toUri())
                                ?.takeIf(File::exists)
                        existingFile != null && filesHaveSameContent(candidateFile, existingFile)
                    }
                reusablePattern?.patternUrl
            }
        }

        suspend fun deleteById(id: Long) = deleteByIds(listOf(id))

        suspend fun deleteWebPattern(id: Long): SavedPatternDeleteResult = deleteSingleWebPattern(id)

        suspend fun deleteByIds(ids: List<Long>) {
            val idChunks = ids.distinctSqliteQueryChunks()
            if (idChunks.isEmpty()) return
            val patterns =
                transactionRunner.run {
                    val currentPatterns = idChunks.flatMap { chunk -> dao.getByIds(chunk) }
                    val updatedAt = System.currentTimeMillis()
                    idChunks.forEach { chunk ->
                        counterProjectDao.clearLinkedPatternIds(chunk, updatedAt)
                        dao.deleteByIds(chunk)
                    }
                    currentPatterns
                }
            try {
                deleteUnusedLocalPatternFiles(patterns)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // Tietokantapoisto on jo valmis; fyysinen jälkisiivous on best effort.
            }
        }

        suspend fun deleteLocalPatternFileIfUnused(patternUrl: String) {
            fileReferenceCoordinator.withReferenceLock {
                if (patternUrl.isBlank()) return@withReferenceLock
                val uri = patternUrl.toUri()
                val file =
                    withContext(ioDispatcher) { AppFileStorage.resolveAppOwnedFile(context, uri)?.canonicalFile }
                        ?: return@withReferenceLock

                val savedPatternStillReferencesFile = dao.getByLocalPdfUri(patternUrl) != null
                val projectStillReferencesFile = counterProjectDao.countProjectsUsingPatternUri(patternUrl) > 0
                val projectDocumentStillReferencesFile = projectDocumentDao?.isUriReferenced(patternUrl) == true
                if (!savedPatternStillReferencesFile &&
                    !projectStillReferencesFile &&
                    !projectDocumentStillReferencesFile
                ) {
                    val references = dao.getReferencedPdfUris()
                    withContext(ioDispatcher) {
                        val hasAlias =
                            references.any { reference ->
                                AppFileStorage.resolveAppOwnedFile(context, reference.toUri())?.canonicalFile == file
                            }
                        if (!hasAlias) AppFileStorage.deleteIfAppOwned(context, uri)
                    }
                }
            }
        }

        /**
         * Jaettu PDF kopioidaan projektiriippumattomaan pattern_pdfs/0-hakemistoon ennen kuin käyttäjä
         * valitsee kohteen. Jos sovellus suljetaan siinä välissä, kopion ainoa viite (tallennettu tila)
         * katoaa. Vuorokautta vanhemmat kopiot, joihin mikään ei viittaa, poistetaan käynnistyksessä.
         * [keepUris] sisältää tietokannan ulkopuoliset pysyvät viitteet, kuten perehdytysluonnoksen PDF:n.
         */
        suspend fun pruneUnreferencedStagedPdfs(
            keepUris: Set<String> = emptySet(),
            nowMillis: Long = System.currentTimeMillis(),
        ) {
            val candidates =
                withContext(ioDispatcher) {
                    val keptFiles =
                        buildSet(keepUris.size) {
                            keepUris.mapNotNullTo(this) { uri ->
                                AppFileStorage.resolveAppOwnedFile(context, uri.toUri())?.canonicalFile
                            }
                        }
                    File(context.filesDir, STAGED_PDF_DIRECTORY)
                        .listFiles { file ->
                            file.isFile &&
                                nowMillis - file.lastModified() >= STAGED_PDF_MAX_AGE_MILLIS &&
                                file.canonicalFile !in keptFiles
                        }.orEmpty()
                        .toList()
                }
            candidates.forEach { file -> deleteLocalPatternFileIfUnused(file.toUri().toString()) }
        }

        private suspend fun deleteUnusedLocalPatternFiles(patterns: List<SavedPatternEntity>) {
            patterns
                .map { it.patternUrl }
                .filter { it.isNotBlank() }
                .distinct()
                .forEach { patternUrl ->
                    try {
                        deleteLocalPatternFileIfUnused(patternUrl)
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        // The committed removal still owns cleanup of the remaining files.
                    }
                }
        }

        private suspend fun deleteSingleWebPattern(id: Long): SavedPatternDeleteResult {
            if (id <= 0L) return SavedPatternDeleteResult.PatternMissing
            val transactionResult =
                try {
                    saveMutex.withLock {
                        transactionRunner.run {
                            val pattern =
                                dao.getById(id)
                                    ?: return@run SavedPatternDeleteTransactionResult.PatternMissing
                            if (!pattern.toDomain().isWebPatternCompatible) {
                                return@run SavedPatternDeleteTransactionResult.NotWebPattern
                            }
                            counterProjectDao.clearLinkedPatternIds(listOf(id), System.currentTimeMillis())
                            dao.deleteById(id)
                            SavedPatternDeleteTransactionResult.Deleted(pattern)
                        }
                    }
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    return SavedPatternDeleteResult.PersistenceFailure
                }

            return when (transactionResult) {
                is SavedPatternDeleteTransactionResult.Deleted -> {
                    try {
                        deleteUnusedLocalPatternFiles(listOf(transactionResult.pattern))
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (_: Exception) {
                        // Tietokantapoisto on jo valmis; fyysinen jälkisiivous on best effort.
                    }
                    SavedPatternDeleteResult.Deleted
                }

                SavedPatternDeleteTransactionResult.PatternMissing -> {
                    SavedPatternDeleteResult.PatternMissing
                }

                SavedPatternDeleteTransactionResult.NotWebPattern -> {
                    SavedPatternDeleteResult.NotWebPattern
                }
            }
        }

        private suspend fun webPatternUrlChangeError(
            current: WebPatternUrl,
            replacement: WebPatternUrl,
            patternId: Long,
        ): WebPatternMutationResult? {
            if (replacement.originalUrl == current.originalUrl) return null
            if (replacement.isRavelryPattern) return WebPatternMutationResult.RavelryOwnedUrl
            return findWebPatternDuplicate(replacement, excludingPatternId = patternId)?.let {
                WebPatternMutationResult.Duplicate(it.id)
            }
        }

        private suspend fun findWebPatternDuplicate(
            url: WebPatternUrl,
            excludingPatternId: Long? = null,
        ): SavedPatternEntity? {
            val exactMatch =
                if (excludingPatternId == null) {
                    dao.getByCanonicalUrl(url.canonicalUrl)
                } else {
                    dao.getByCanonicalUrlExcludingId(url.canonicalUrl, excludingPatternId)
                }
            if (exactMatch?.matchesCanonicalWebPatternUrl(url.canonicalUrl) == true) return exactMatch

            return dao.getAllOnce().firstOrNull { candidate ->
                candidate.id != excludingPatternId && candidate.matchesCanonicalWebPatternUrl(url.canonicalUrl)
            }
        }

        private fun SavedPatternEntity.matchesCanonicalWebPatternUrl(canonicalUrl: String): Boolean {
            val storedUrl =
                (validateWebPatternUrl(originalUrl) as? WebPatternUrlValidation.Valid)
                    ?: (validateWebPatternUrl(this.canonicalUrl) as? WebPatternUrlValidation.Valid)
            return storedUrl?.value?.canonicalUrl == canonicalUrl
        }

        private suspend fun persistWebPatternMutation(
            mutation: suspend () -> WebPatternMutationResult,
        ): WebPatternMutationResult =
            try {
                mutation()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                WebPatternMutationResult.PersistenceFailure
            }

        private fun validateWebPatternInput(input: WebPatternInput): ValidatedWebPatternInput? {
            val title = (validateWebPatternTitle(input.title) as? WebPatternTitleValidation.Valid)?.value ?: return null
            val designer =
                (validateWebPatternDesigner(input.designer) as? WebPatternDesignerValidation.Valid)?.value
                    ?: return null
            val url = (validateWebPatternUrl(input.url) as? WebPatternUrlValidation.Valid)?.value ?: return null
            return ValidatedWebPatternInput(title, designer, url)
        }

        private fun invalidWebPatternInputResult(input: WebPatternInput): WebPatternMutationResult =
            when {
                validateWebPatternTitle(input.title) !is WebPatternTitleValidation.Valid -> {
                    WebPatternMutationResult.InvalidTitle
                }

                validateWebPatternDesigner(input.designer) !is WebPatternDesignerValidation.Valid -> {
                    WebPatternMutationResult.InvalidDesigner
                }

                else -> {
                    WebPatternMutationResult.InvalidUrl
                }
            }

        private fun filesHaveSameContent(
            first: File,
            second: File,
        ): Boolean {
            if (first.length() != second.length()) return false
            return first.inputStream().use { firstInput ->
                second.inputStream().use { secondInput ->
                    streamsHaveSameContent(firstInput, secondInput)
                }
            }
        }

        private fun streamsHaveSameContent(
            firstInput: InputStream,
            secondInput: InputStream,
        ): Boolean {
            val firstBuffer = ByteArray(DEFAULT_BUFFER_SIZE)
            val secondBuffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val firstRead = firstInput.read(firstBuffer)
                val secondRead = secondInput.read(secondBuffer)
                if (firstRead != secondRead) return false
                if (firstRead == -1) return true
                if (!buffersHaveSameContent(firstBuffer, secondBuffer, firstRead)) return false
            }
        }

        private fun buffersHaveSameContent(
            first: ByteArray,
            second: ByteArray,
            byteCount: Int,
        ): Boolean =
            (0 until byteCount).all { index ->
                first[index] == second[index]
            }

        private companion object {
            const val STAGED_PDF_DIRECTORY = "pattern_pdfs/0"
            const val STAGED_PDF_MAX_AGE_MILLIS = 24L * 60L * 60L * 1_000L
        }
    }

internal fun pdfDocumentKey(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            digest.update(buffer, 0, size)
        }
    }
    return "pdf-sha256:" + digest.digest().toHexString()
}

private data class ValidatedWebPatternInput(
    val title: String,
    val designer: String,
    val url: WebPatternUrl,
)

private sealed interface SavedPatternDeleteTransactionResult {
    data class Deleted(
        val pattern: SavedPatternEntity,
    ) : SavedPatternDeleteTransactionResult

    data object PatternMissing : SavedPatternDeleteTransactionResult

    data object NotWebPattern : SavedPatternDeleteTransactionResult
}
