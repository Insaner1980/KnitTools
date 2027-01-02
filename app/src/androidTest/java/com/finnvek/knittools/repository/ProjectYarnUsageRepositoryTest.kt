package com.finnvek.knittools.repository

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.ProjectYarnNoteEntity
import com.finnvek.knittools.data.local.ProjectYarnUsageDao
import com.finnvek.knittools.data.local.ProjectYarnUsageEntity
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.data.local.YarnCardEntity
import com.finnvek.knittools.domain.model.ProjectYarnNote
import com.finnvek.knittools.domain.model.ProjectYarnUsage
import com.finnvek.knittools.domain.model.YarnUsageAmounts
import com.finnvek.knittools.domain.model.YarnUsageSource
import com.finnvek.knittools.domain.model.YarnUsageSourceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectYarnUsageRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: KnitToolsDatabase
    private lateinit var repository: ProjectYarnUsageRepository
    private lateinit var yarnRepository: YarnCardRepository
    private val amounts = YarnUsageAmounts(1200.0, 600.0, 350.0, 200.0, 100.0)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, KnitToolsDatabase::class.java).build()
        repository = newRepository()
        yarnRepository =
            YarnCardRepository(
                database.yarnCardDao(),
                database.counterProjectDao(),
                context,
                RoomDatabaseTransactionRunner(database),
                Dispatchers.IO,
            )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun newRepository(
        runner: DatabaseTransactionRunner = RoomDatabaseTransactionRunner(database),
        usageDao: ProjectYarnUsageDao = database.projectYarnUsageDao(),
    ) = ProjectYarnUsageRepository(
        usageDao,
        database.projectYarnNoteDao(),
        database.yarnCardDao(),
        runner,
        Dispatchers.IO,
    )

    private fun noteRepository(runner: DatabaseTransactionRunner = RoomDatabaseTransactionRunner(database)) =
        ProjectYarnNoteRepository(database.projectYarnNoteDao(), yarnRepository, runner, database.projectYarnUsageDao())

    private suspend fun seed(pair: Boolean = false) {
        database.counterProjectDao().insert(CounterProjectEntity(id = 1, name = "Project", count = 7, updatedAt = 10))
        database.counterProjectDao().insert(CounterProjectEntity(id = 2, name = "Other", updatedAt = 20))
        database.yarnCardDao().upsert(
            YarnCardEntity(
                id = 3,
                yarnName = "Wool",
                linkedProjectId = 1,
                quantityInStash = 9,
                lengthMeters = "100 g / 200 m",
            ),
        )
        database.projectYarnNoteDao().upsert(
            ProjectYarnNoteEntity(id = 4, projectId = 1, name = "Mohair", savedYarnCardId = if (pair) 3 else null),
        )
    }

    private suspend fun create(source: YarnUsageSource = YarnUsageSource(projectYarnNoteId = 4)): ProjectYarnUsage =
        (repository.create(1, source, amounts, "Fallback") as YarnUsageResult.Created).usage

    @Test
    fun noteAndCardCreationKeepIndependentNullableAmountsAndNeverParseMetadata() =
        runTest {
            seed()
            val note = create()
            val card =
                repository.create(
                    1,
                    YarnUsageSource(yarnCardId = 3),
                    YarnUsageAmounts(usedMeters = 0.0),
                    "Fallback",
                ) as YarnUsageResult.Created
            assertEquals(amounts, note.amounts)
            assertEquals(YarnUsageAmounts(usedMeters = 0.0), card.usage.amounts)
            assertEquals("Mohair", note.sourceNameSnapshot)
            assertEquals("Wool", card.usage.sourceNameSnapshot)
            assertEquals(9, database.yarnCardDao().getCard(3)?.quantityInStash)
            assertEquals(10L, database.counterProjectDao().getProject(1)?.updatedAt)
            assertEquals(7, database.counterProjectDao().getProject(1)?.count)
        }

    @Test
    fun noteCardPairResolvesOneRecordFromEitherSource() =
        runTest {
            seed(pair = true)
            val usage = create()
            assertEquals(YarnUsageSource(3, 4), usage.source)
            assertEquals(
                YarnUsageResult.AlreadyExists(usage),
                repository.create(1, YarnUsageSource(projectYarnNoteId = 4), amounts, "Other"),
            )
            assertEquals(
                YarnUsageResult.AlreadyExists(usage),
                repository.create(1, YarnUsageSource(yarnCardId = 3), amounts, "Other"),
            )
            assertEquals(
                YarnUsageResult.AlreadyExists(usage),
                repository.create(1, YarnUsageSource(3, 4), amounts, "Other"),
            )
            val items = requireNotNull(repository.observeForProject(1).first())
            assertEquals(1, items.size)
            assertEquals(usage, items.single().usage)
        }

    @Test
    fun concurrentRepeatedSaveIsTransactionSafe() =
        runTest {
            seed()
            val results =
                (1..8)
                    .map {
                        async(
                            Dispatchers.IO,
                        ) { repository.create(1, YarnUsageSource(projectYarnNoteId = 4), amounts, "Yarn") }
                    }.awaitAll()
            assertEquals(1, results.count { it is YarnUsageResult.Created })
            assertEquals(7, results.count { it is YarnUsageResult.AlreadyExists })
        }

    @Test
    fun pausedUsageEditSerializesAnotherEditorAndRejectsItsStaleWholeRow() =
        runTest {
            seed()
            val original = create()
            val beforeItems = requireNotNull(repository.observeForProject(1).first())
            val dao = database.projectYarnUsageDao()
            val read = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            var paused = false
            var firstTransactionActive = false
            val pausedDao =
                object : ProjectYarnUsageDao by dao {
                    override suspend fun getById(id: Long): ProjectYarnUsageEntity? {
                        check(firstTransactionActive)
                        val row = dao.getById(id)
                        if (!paused) {
                            paused = true
                            read.complete(Unit)
                            resume.await()
                        }
                        return row
                    }
                }
            val firstRunner =
                object : DatabaseTransactionRunner {
                    override suspend fun <T> run(block: suspend () -> T): T =
                        database.withTransaction {
                            firstTransactionActive = true
                            try {
                                block()
                            } finally {
                                firstTransactionActive = false
                            }
                        }
                }
            val firstRepository = newRepository(runner = firstRunner, usageDao = pausedDao)
            val first =
                async(Dispatchers.IO) {
                    firstRepository.update(1, original.id, original.updatedAt, amounts.copy(plannedMeters = 1500.0))
                }
            val attempted = CompletableDeferred<Unit>()
            val entered = CompletableDeferred<Unit>()
            val contenderRunner =
                object : DatabaseTransactionRunner {
                    override suspend fun <T> run(block: suspend () -> T): T {
                        attempted.complete(Unit)
                        return database.withTransaction {
                            entered.complete(Unit)
                            block()
                        }
                    }
                }
            val contenderDao =
                object : ProjectYarnUsageDao by dao {
                    override suspend fun getById(id: Long): ProjectYarnUsageEntity? {
                        assertTrue("The contender reads inside its transaction", entered.isCompleted)
                        return dao.getById(id)
                    }
                }
            val contender = newRepository(runner = contenderRunner, usageDao = contenderDao)
            val second =
                try {
                    read.await()
                    async(Dispatchers.IO) {
                        contender.update(1, original.id, original.updatedAt, amounts.copy(usedMeters = 700.0))
                    }.also {
                        attempted.await()
                        assertFalse(
                            "The contender cannot read while the first transaction is held",
                            entered.isCompleted,
                        )
                    }
                } finally {
                    resume.complete(Unit)
                }
            val updated = (first.await() as YarnUsageResult.Updated).usage
            assertEquals(YarnUsageResult.StaleAction, second.await())
            val expected = original.copy(amounts = amounts.copy(plannedMeters = 1500.0), updatedAt = updated.updatedAt)
            assertEquals(expected, dao.getById(original.id)?.toDomain())
            assertEquals(
                beforeItems.map { item -> if (item.usage?.id == original.id) item.copy(usage = expected) else item },
                requireNotNull(repository.observeForProject(1).first()),
            )
        }

    @Test
    fun exhaustedRevisionLeavesUsageAndItsSourcesUnchanged() =
        runTest {
            seed(pair = true)
            val usage = create()
            val usageBefore =
                requireNotNull(
                    database.projectYarnUsageDao().getById(usage.id),
                ).copy(updatedAt = Long.MAX_VALUE)
            assertEquals(1, database.projectYarnUsageDao().update(usageBefore))
            val projectBefore = database.counterProjectDao().getProject(1)
            val cardBefore = database.yarnCardDao().getCard(3)
            val noteBefore = database.projectYarnNoteDao().getById(4)

            val result = repository.update(1, usage.id, Long.MAX_VALUE, amounts.copy(usedMeters = 700.0))

            assertEquals(YarnUsageResult.PersistenceFailure, result)
            assertEquals(usageBefore, database.projectYarnUsageDao().getById(usage.id))
            assertEquals(projectBefore, database.counterProjectDao().getProject(1))
            assertEquals(cardBefore, database.yarnCardDao().getCard(3))
            assertEquals(noteBefore, database.projectYarnNoteDao().getById(4))
        }

    @Test
    fun editDeleteAndStaleRevisionsHaveTypedResults() =
        runTest {
            seed()
            val original = create()
            val updated =
                repository.update(
                    1,
                    original.id,
                    original.updatedAt,
                    amounts.copy(usedMeters = 700.0),
                ) as YarnUsageResult.Updated
            assertTrue(updated.usage.updatedAt > original.updatedAt)
            assertEquals(YarnUsageResult.StaleAction, repository.update(1, original.id, original.updatedAt, amounts))
            assertEquals(YarnUsageResult.StaleAction, repository.delete(1, original.id, original.updatedAt))
            assertEquals(YarnUsageResult.Deleted, repository.delete(1, original.id, updated.usage.updatedAt))
            assertEquals(YarnUsageResult.UsageMissing, repository.delete(1, original.id, updated.usage.updatedAt))
            assertEquals(
                YarnUsageResult.UsageMissing,
                repository.update(1, original.id, updated.usage.updatedAt, amounts),
            )
            assertNotNull(database.projectYarnNoteDao().getById(4))
        }

    @Test
    fun missingAndForeignSourcesCannotStartTracking() =
        runTest {
            seed()
            assertEquals(
                YarnUsageResult.ProjectMissing,
                repository.create(404, YarnUsageSource(projectYarnNoteId = 4), amounts, "Yarn"),
            )
            listOf(
                YarnUsageSource(),
                YarnUsageSource(yarnCardId = 404),
                YarnUsageSource(projectYarnNoteId = 404),
            ).forEach { source ->
                assertEquals(YarnUsageResult.SourceMissing, repository.create(1, source, amounts, "Yarn"))
            }
            assertEquals(
                YarnUsageResult.SourceNotOwnedByProject,
                repository.create(2, YarnUsageSource(yarnCardId = 3), amounts, "Yarn"),
            )
            assertEquals(
                YarnUsageResult.SourceNotOwnedByProject,
                repository.create(2, YarnUsageSource(projectYarnNoteId = 4), amounts, "Yarn"),
            )
            assertEquals(
                YarnUsageResult.SourceNotOwnedByProject,
                repository.create(1, YarnUsageSource(3, 4), amounts, "Yarn"),
            )
            yarnRepository.updateLinkedProjectId(3, null)
            assertEquals(
                YarnUsageResult.SourceNotOwnedByProject,
                repository.create(1, YarnUsageSource(yarnCardId = 3), amounts, "Yarn"),
            )
        }

    @Test
    fun movedCardCannotStartUsageThroughItsOldProjectsNoteUnlessTheNoteIsRequested() =
        runTest {
            seed(pair = true)
            assertTrue(yarnRepository.updateLinkedProjectId(3, 2))
            assertEquals(
                YarnUsageResult.SourceNotOwnedByProject,
                repository.create(1, YarnUsageSource(yarnCardId = 3), amounts, "Wool"),
            )
            assertTrue(requireNotNull(database.projectYarnUsageDao().getProject(1)).usages.isEmpty())
            assertEquals(YarnUsageSource(3, 4), create().source)
        }

    @Test
    fun invalidAmountsAndConversionPairsCannotBePersisted() =
        runTest {
            seed()
            listOf(
                YarnUsageAmounts(),
                YarnUsageAmounts(usedMeters = -1.0),
                YarnUsageAmounts(usedMeters = Double.NaN),
                YarnUsageAmounts(usedMeters = Double.POSITIVE_INFINITY),
            ).forEach { invalid ->
                assertEquals(
                    YarnUsageResult.InvalidAmounts,
                    repository.create(1, YarnUsageSource(projectYarnNoteId = 4), invalid, "Yarn"),
                )
            }
            listOf(
                amounts.copy(gramsPerSkein = null),
                amounts.copy(metersPerSkein = 0.0),
                amounts.copy(gramsPerSkein = -1.0),
            ).forEach { invalid ->
                assertEquals(
                    YarnUsageResult.InvalidConversion,
                    repository.create(1, YarnUsageSource(projectYarnNoteId = 4), invalid, "Yarn"),
                )
            }
        }

    @Test
    fun saveToMyYarnAttachesSameUsageAtomicallyAndRepeatedCallReusesCard() =
        runTest {
            seed()
            val usage = create()
            val cardId = requireNotNull(noteRepository().saveToMyYarn(4))
            val row = requireNotNull(database.projectYarnUsageDao().getById(usage.id)).toDomain()
            assertTrue(row.updatedAt > usage.updatedAt)
            assertEquals(usage.copy(source = YarnUsageSource(cardId, 4), updatedAt = row.updatedAt), row)
            assertEquals(cardId, noteRepository().saveToMyYarn(4))
            assertEquals(row, database.projectYarnUsageDao().getById(usage.id)?.toDomain())
            assertEquals(cardId, database.projectYarnNoteDao().getById(4)?.savedYarnCardId)
            assertEquals(
                YarnUsageResult.AlreadyExists(row),
                repository.create(1, YarnUsageSource(yarnCardId = cardId), amounts, "Yarn"),
            )
        }

    @Test
    fun saveToMyYarnWithoutTrackingDoesNotCreateUsage() =
        runTest {
            seed()
            noteRepository().saveToMyYarn(4)
            assertTrue(requireNotNull(repository.observeForProject(1).first()).all { it.usage == null })
        }

    @Test
    fun mergingRestoredUsagesRejectsAnOlderEditorWithoutLosingMergedAmounts() =
        runTest {
            seed(pair = true)
            val original = create()
            val dao = database.projectYarnUsageDao()
            dao.update(requireNotNull(dao.getById(original.id)).copy(yarnCardId = null, usedMeters = null))
            dao.insert(
                ProjectYarnUsageEntity(
                    projectId = 1,
                    yarnCardId = 3,
                    sourceNameSnapshot = "Wool",
                    usedMeters = amounts.usedMeters,
                    createdAt = original.createdAt,
                    updatedAt = original.updatedAt,
                ),
            )

            assertEquals(3L, noteRepository().saveToMyYarn(4))
            val merged = requireNotNull(dao.getById(original.id))
            assertEquals(amounts, merged.toDomain().amounts)
            assertTrue(merged.updatedAt > original.updatedAt)
            assertEquals(
                YarnUsageResult.StaleAction,
                repository.update(1, original.id, original.updatedAt, amounts.copy(usedMeters = null)),
            )
            assertEquals(listOf(merged), requireNotNull(dao.getProject(1)).usages.map { it.usage })
        }

    @Test
    fun exhaustedMergeRevisionLeavesBothRestoredUsagesUnchanged() =
        runTest {
            seed(pair = true)
            val original = create()
            val dao = database.projectYarnUsageDao()
            val noteUsage = requireNotNull(dao.getById(original.id)).copy(yarnCardId = null, updatedAt = Long.MAX_VALUE)
            dao.update(noteUsage)
            val cardId = dao.insert(noteUsage.copy(id = 0, yarnCardId = 3, projectYarnNoteId = null, updatedAt = 10))
            val before = requireNotNull(dao.getProject(1))

            try {
                noteRepository().saveToMyYarn(4)
                fail("Expected exhausted revision")
            } catch (_: ArithmeticException) {
                assertEquals(before, dao.getProject(1))
                assertNotNull(dao.getById(cardId))
            }
        }

    @Test
    fun concurrentNoteSavesKeepSeparateCardsAndUsageOwners() =
        runTest {
            seed()
            val notes = noteRepository()
            val secondId = notes.save(ProjectYarnNote(projectId = 1, name = "Second note"))
            val firstUsage = create()
            val secondUsage = create(YarnUsageSource(projectYarnNoteId = secondId))
            val cards =
                listOf(4L, secondId, 4L)
                    .map { id ->
                        async(Dispatchers.IO) { requireNotNull(notes.saveToMyYarn(id)) }
                    }.awaitAll()
            assertEquals(cards[0], cards[2])
            assertTrue(cards[0] != cards[1])
            listOf(firstUsage to cards[0], secondUsage to cards[1]).forEach { (usage, cardId) ->
                val row = requireNotNull(database.projectYarnUsageDao().getById(usage.id))
                assertEquals(usage.source.projectYarnNoteId, row.projectYarnNoteId)
                assertEquals(cardId, row.yarnCardId)
                assertEquals(usage.amounts.usedMeters, row.usedMeters)
                assertEquals(
                    cardId,
                    database.projectYarnNoteDao().getById(requireNotNull(row.projectYarnNoteId))?.savedYarnCardId,
                )
            }
        }

    @Test
    fun saveToMyYarnFailureRollsBackCardLinksNoteAndUsage() =
        runTest {
            seed()
            val usage = create()
            val projectBefore = database.counterProjectDao().getProject(1)
            val cardsBefore = database.yarnCardDao().getAllCards().first()
            val noteBefore = requireNotNull(database.projectYarnNoteDao().getById(4))
            try {
                noteRepository(failingRunner()).saveToMyYarn(4)
                fail("Expected rollback")
            } catch (_: IllegalStateException) {
                assertEquals(1, injectedFailures)
                assertEquals(cardsBefore, database.yarnCardDao().getAllCards().first())
            }
            assertEquals(noteBefore, database.projectYarnNoteDao().getById(4))
            assertEquals(projectBefore, database.counterProjectDao().getProject(1))
            assertEquals(usage, database.projectYarnUsageDao().getById(usage.id)?.toDomain())
        }

    @Test
    fun sourceDeletionRetainsAmountsSnapshotAndEditableSourceLessRecord() =
        runTest {
            seed(pair = true)
            val usage = create()
            database.projectYarnNoteDao().delete(4)
            assertEquals(
                YarnUsageSource(yarnCardId = 3),
                database
                    .projectYarnUsageDao()
                    .getById(usage.id)
                    ?.toDomain()
                    ?.source,
            )
            yarnRepository.deleteCard(3)
            val orphan = requireNotNull(repository.observeForProject(1).first()).single()
            assertEquals(YarnUsageSource(), orphan.source)
            assertEquals(YarnUsageSourceStatus.UNAVAILABLE, orphan.status)
            assertEquals("Mohair", orphan.name)
            assertEquals(amounts, orphan.usage?.amounts)
            val updated =
                repository.update(
                    1,
                    usage.id,
                    usage.updatedAt,
                    amounts.copy(plannedMeters = null),
                ) as YarnUsageResult.Updated
            assertEquals(YarnUsageResult.Deleted, repository.delete(1, usage.id, updated.usage.updatedAt))
        }

    @Test
    fun cardDeletionBeforeNoteDeletionKeepsNoteIdentity() =
        runTest {
            seed(pair = true)
            val usage = create()
            yarnRepository.deleteCard(3)
            val row = requireNotNull(database.projectYarnUsageDao().getById(usage.id))
            assertNull(row.yarnCardId)
            assertEquals(4L, row.projectYarnNoteId)
            assertEquals(amounts, row.toDomain().amounts)
            database.projectYarnNoteDao().delete(4)
            val retained = requireNotNull(database.projectYarnUsageDao().getById(usage.id))
            assertNull(retained.projectYarnNoteId)
            assertEquals(amounts, retained.toDomain().amounts)
        }

    @Test
    fun deletedSavedCardCanBeReplacedWithoutReplacingTheNoteOrItsUsage() =
        runTest {
            seed()
            val notes = noteRepository()
            val originalNote = notes.observeForProject(1).first().single()
            val usage = create()
            val firstCard = requireNotNull(notes.saveToMyYarn(originalNote.id))
            val savedNote = notes.observeForProject(1).first().single()
            assertEquals(firstCard, savedNote.savedYarnCardId)

            assertTrue(yarnRepository.deleteCard(firstCard))
            val afterDeletion = notes.observeForProject(1).first().single()
            assertEquals(originalNote.copy(updatedAt = afterDeletion.updatedAt), afterDeletion)

            val replacement = requireNotNull(notes.saveToMyYarn(originalNote.id))
            assertTrue(firstCard != replacement)
            assertEquals(replacement, notes.saveToMyYarn(originalNote.id))
            assertEquals(1L, yarnRepository.getCard(replacement)?.linkedProjectId)
            assertEquals(replacement.toString(), database.counterProjectDao().getProject(1)?.yarnCardIds)
            val tracked = requireNotNull(repository.observeForProject(1).first()).mapNotNull { it.usage }.single()
            assertEquals(
                usage.copy(source = YarnUsageSource(replacement, originalNote.id), updatedAt = tracked.updatedAt),
                tracked,
            )
        }

    @Test
    fun unlinkAndRenameKeepSnapshotAndAmountsWhileCompletionReopeningAndDeletionRespectOwnership() =
        runTest {
            seed()
            val usage = create(YarnUsageSource(yarnCardId = 3))
            yarnRepository.updateLinkedProjectId(3, null)
            val item = requireNotNull(repository.observeForProject(1).first()).single { it.usage != null }
            assertEquals(YarnUsageSourceStatus.UNLINKED, item.status)
            assertEquals(amounts, item.usage?.amounts)
            database.openHelper.writableDatabase.execSQL("UPDATE yarn_cards SET yarnName = 'Renamed' WHERE id = 3")
            assertEquals("Wool", database.projectYarnUsageDao().getById(usage.id)?.sourceNameSnapshot)
            database.counterProjectDao().archiveProject(1, 7, 100, 100)
            assertEquals(usage, database.projectYarnUsageDao().getById(usage.id)?.toDomain())
            database.counterProjectDao().reactivateProject(1, 101)
            assertEquals(usage, database.projectYarnUsageDao().getById(usage.id)?.toDomain())
            database.counterProjectDao().delete(1)
            assertNull(database.projectYarnUsageDao().getById(usage.id))
            assertEquals(9, database.yarnCardDao().getCard(3)?.quantityInStash)
        }

    @Test
    fun databaseIndexesRejectDuplicateSourcesAndForeignKeysRejectInvalidOwners() =
        runTest {
            seed(pair = true)
            val usage = create()
            val row = requireNotNull(database.projectYarnUsageDao().getById(usage.id)).copy(id = 0)
            listOf(
                row.copy(projectYarnNoteId = null),
                row.copy(yarnCardId = null),
                row.copy(projectId = 404),
            ).forEach { duplicate ->
                try {
                    database.projectYarnUsageDao().insert(duplicate)
                    fail("Expected constraint")
                } catch (_: android.database.sqlite.SQLiteConstraintException) {
                }
            }
            assertTrue(
                database.openHelper.writableDatabase
                    .query("PRAGMA foreign_key_check")
                    .use { !it.moveToFirst() },
            )
        }

    @Test
    fun failedMutationRollsBackAndCancellationPropagates() =
        runTest {
            seed()
            val failure =
                newRepository(
                    failingRunner(),
                ).create(1, YarnUsageSource(projectYarnNoteId = 4), amounts, "Yarn")
            assertEquals(1, injectedFailures)
            assertEquals(YarnUsageResult.PersistenceFailure, failure)
            try {
                newRepository(
                    failingRunner(cancel = true),
                ).create(1, YarnUsageSource(projectYarnNoteId = 4), amounts, "Yarn")
                fail("Cancellation must propagate")
            } catch (_: CancellationException) {
                assertEquals(2, injectedFailures)
                assertTrue(requireNotNull(repository.observeForProject(1).first()).all { it.usage == null })
            }
        }

    private var injectedFailures = 0

    private fun failingRunner(cancel: Boolean = false) =
        object : DatabaseTransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T =
                database.withTransaction {
                    block()
                    injectedFailures++
                    if (cancel) throw CancellationException("Fixture cancellation")
                    error("Fixture rollback")
                }
        }
}
