package com.finnvek.knittools.repository

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finnvek.knittools.data.local.ActiveSessionSchemaConstraints
import com.finnvek.knittools.data.local.CounterProjectDao
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.PatternAnnotationSchemaConstraints
import com.finnvek.knittools.data.local.ProjectCompletionEntity
import com.finnvek.knittools.data.local.ProjectDocumentSchemaConstraints
import com.finnvek.knittools.data.storage.writeOnePagePdf
import com.finnvek.knittools.domain.calculator.ProjectStartValues
import com.finnvek.knittools.domain.model.MainCounterChange
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ActiveProjectPolicyRoomTest {
    private val context: android.content.Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: KnitToolsDatabase
    private lateinit var repository: CounterRepository

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(context, KnitToolsDatabase::class.java)
                .addCallback(PatternAnnotationSchemaConstraints.callback)
                .addCallback(ActiveSessionSchemaConstraints.callback)
                .addCallback(ProjectDocumentSchemaConstraints.callback)
                .build()
        repository = newCounterRepository()
    }

    @After
    fun close() {
        database.close()
    }

    @Test
    fun startingCountAndTargetAreInitialStateWithoutUndoHistory() =
        runBlocking {
            val result =
                repository.createProject(
                    "Already started",
                    canCreateAdditionalProjects = false,
                    options = ProjectCreationOptions(ProjectStartValues(37, 120)),
                )
            assertTrue(result is ProjectCreationResult.Created)
            val project = repository.getAllProjects().first().single()
            assertEquals(37, project.count)
            assertEquals(120, project.targetRows)
            assertTrue(repository.observeCounterHistory(project.id).first().isEmpty())
            assertFalse(repository.applyMainCounterChange(project.id, MainCounterChange.Undo))
            assertEquals(37, repository.getProject(project.id)?.count)
            assertEquals(ProjectCreationResult.LimitReached, create("Second active project"))
        }

    @Test
    fun invalidStartingValuesDoNotInsertAnyProject() =
        runBlocking {
            listOf(-1 to null, 100_000 to null, 0 to 0, 0 to 100_000).forEach { (count, target) ->
                assertEquals(
                    ProjectCreationResult.InvalidProject,
                    repository.createProject(
                        "Invalid",
                        canCreateAdditionalProjects = false,
                        options = ProjectCreationOptions(ProjectStartValues(count, target)),
                    ),
                )
            }
            assertFalse(repository.hasAnyProject())
        }

    @Test
    fun completedHistoryDoesNotBlockCreation() =
        runBlocking {
            val first = seed("Completed 1", completed = true)
            seed("Completed 2", completed = true)
            val before = database.counterProjectDao().getProject(first)
            assertTrue(create("Next") is ProjectCreationResult.Created)
            assertEquals(1, repository.getActiveProjectCount())
            assertEquals(3, repository.getProjectCount())
            assertEquals(before, database.counterProjectDao().getProject(first))
        }

    @Test
    fun activeProjectBlocksCreationWithoutAnyDatabaseChange() =
        runBlocking {
            seed("Active")
            val before = database.counterProjectDao().getAllProjectsOnce()
            assertEquals(ProjectCreationResult.LimitReached, create("Blocked"))
            assertEquals(before, database.counterProjectDao().getAllProjectsOnce())
        }

    @Test
    fun replayingAnAlreadyPublishedPdfReturnsTheSameProjectWithoutTakingAnotherSlot() =
        runBlocking {
            val stagingDir = File(context.filesDir, "pattern_pdfs/0").apply { mkdirs() }
            val firstPdf = File.createTempFile("create-project-first-", ".pdf", stagingDir)
            var replayPdf: File? = null
            try {
                val secondPdf =
                    File
                        .createTempFile(
                            "create-project-second-",
                            ".pdf",
                            stagingDir,
                        ).also { replayPdf = it }
                writeOnePagePdf(firstPdf)
                writeOnePagePdf(secondPdf)
                val firstUri = Uri.fromFile(firstPdf).toString()
                val secondUri = Uri.fromFile(secondPdf).toString()
                val created = repository.createProjectWithImportedPdf("Cardigan", false, firstUri, "Chart")
                val restoredOwner = newCounterRepository()

                assertTrue(created is ProjectCreationResult.Created)
                val existing = (created as ProjectCreationResult.Created).copy(alreadyExisted = true)
                assertFalse(created.alreadyExisted)
                assertEquals(existing, restoredOwner.createProjectWithImportedPdf("Cardigan", false, firstUri, "Chart"))
                assertEquals(existing, restoredOwner.createProjectWithImportedPdf("Cardigan", true, firstUri, "Chart"))
                assertEquals(1, repository.getProjectCount())
                assertEquals(
                    ProjectCreationResult.LimitReached,
                    restoredOwner.createProjectWithImportedPdf("Cardigan", false, secondUri, "Chart"),
                )
                val second = restoredOwner.createProjectWithImportedPdf("Cardigan", true, secondUri, "Chart")
                assertTrue(second is ProjectCreationResult.Created)
                assertTrue(second != created)
                assertEquals(2, repository.getProjectCount())
            } finally {
                firstPdf.delete()
                replayPdf?.delete()
            }
        }

    @Test
    fun reactivationRequiresAnEmptyActiveSlotAndPreservesOtherFields() =
        runBlocking {
            val first = seed("Completed 1", completed = true)
            val second = seed("Completed 2", completed = true)
            val before = requireNotNull(database.counterProjectDao().getProject(first))
            val secondBefore = database.counterProjectDao().getProject(second)
            assertEquals(ProjectReactivationResult.Reactivated, reactivate(first))
            val after = requireNotNull(database.counterProjectDao().getProject(first))
            assertEquals(
                before.copy(isCompleted = false, completedAt = null, totalRows = null, updatedAt = after.updatedAt),
                after,
            )
            assertEquals(ProjectReactivationResult.LimitReached, reactivate(second))
            assertEquals(secondBefore, database.counterProjectDao().getProject(second))
            assertNull(database.sessionDao().getActiveSession())
        }

    @Test
    fun legacyMultipleActiveProjectsRemainUsableUntilTheLastOneCompletes() =
        runBlocking {
            val first = seed("Legacy 1")
            val second = seed("Legacy 2")
            assertTrue(repository.applyMainCounterChange(first, MainCounterChange.Increment))
            assertTrue(repository.applyMainCounterChange(second, MainCounterChange.Increment))
            assertTrue(repository.applyMainCounterChange(first, MainCounterChange.Decrement))
            assertEquals(2, repository.getActiveProjectCount())
            repository.archiveProject(first, 200L)
            assertEquals(1, repository.getActiveProjectCount())
            assertEquals(ProjectCreationResult.LimitReached, create("Blocked"))
            repository.archiveProject(second, 300L)
            assertEquals(0, repository.getActiveProjectCount())
            assertTrue(create("Allowed") is ProjectCreationResult.Created)
            assertNotNull(repository.getProject(first))
            assertNotNull(repository.getProject(second))
        }

    @Test
    fun createCreateRaceAdmitsOnlyOneActiveProject() =
        runBlocking {
            race(
                { createProject("First", canCreateAdditionalProjects = false) },
                { createProject("Second", canCreateAdditionalProjects = false) },
            )
        }

    @Test
    fun createReactivateRaceAdmitsOnlyOneActiveProject() =
        runBlocking {
            val completed = seed("Completed", completed = true)
            race(
                { createProject("New", canCreateAdditionalProjects = false) },
                { reactivateProject(completed, 100L, canCreateAdditionalProjects = false) },
            )
        }

    @Test
    fun reactivateReactivateRaceAdmitsOnlyOneActiveProject() =
        runBlocking {
            val first = seed("First", completed = true)
            val second = seed("Second", completed = true)
            race(
                { reactivateProject(first, 100L, canCreateAdditionalProjects = false) },
                { reactivateProject(second, 100L, canCreateAdditionalProjects = false) },
            )
        }

    @Test
    fun reactivationPreservesMalformedCompletedProjectActiveSession() =
        runBlocking {
            val id = seed("Legacy session")
            assertTrue(repository.startSession(id) is StartSessionResult.Started)
            database.counterProjectDao().archiveProject(id, 0, 100L, 100L)
            val session = database.sessionDao().getActiveSession()
            assertNotNull(session)
            assertEquals(ProjectReactivationResult.Reactivated, reactivate(id))
            assertEquals(session, database.sessionDao().getActiveSession())
        }

    @Test
    fun staleCompletionAndGenericUpdateCannotBypassReactivation() =
        runBlocking {
            val id = seed("Completed", completed = true)
            val before = requireNotNull(repository.getProject(id))
            assertEquals(ProjectReactivationResult.ProjectUnavailable, repository.reactivateProject(id, 99L, false))
            repository.updateProject(before.copy(isCompleted = false))
            assertEquals(before, repository.getProject(id))
            assertEquals(0, repository.getActiveProjectCount())
        }

    @Test
    fun oldSessionCompletionChoiceCannotCompleteReopenedProject() =
        runBlocking {
            val id = seed("Stale completion choice")
            val started = repository.startSession(id) as StartSessionResult.Started
            assertTrue(
                repository.completeProjectWithSessionChoice(
                    id,
                    null,
                ) is ProjectCompletionResult.NeedsActiveSessionChoice,
            )
            assertTrue(
                repository.completeProjectWithSessionChoice(
                    id,
                    ActiveSessionCompletionChoice.DISCARD,
                    completedAtMillis = 200L,
                    expectedSession = started.session,
                ) is ProjectCompletionResult.CompletedNow,
            )
            assertEquals(ProjectReactivationResult.Reactivated, repository.reactivateProject(id, 200L, true))
            val before = repository.getProject(id)
            val events = repository.observeCompletions(id).first()

            for (choice in ActiveSessionCompletionChoice.entries) {
                assertEquals(
                    ProjectCompletionResult.ProjectUnavailable,
                    repository.completeProjectWithSessionChoice(id, choice, expectedSession = started.session),
                )
                assertEquals(before, repository.getProject(id))
                assertEquals(events, repository.observeCompletions(id).first())
                assertNull(database.sessionDao().getActiveSession())
            }
        }

    @Test
    fun completionHistoryPreservesCyclesFiltersAndCascades() =
        runBlocking {
            val first = seed("Cycles")
            val second = seed("Other")
            assertTrue(repository.observeCompletions().first().isEmpty())
            assertTrue(
                repository.completeProjectWithSessionChoice(first, null, 200L) is ProjectCompletionResult.CompletedNow,
            )
            repository.archiveProject(first, 300L)
            assertEquals(1, repository.observeCompletions(first).first().size)
            assertEquals(
                java.time.ZoneId
                    .systemDefault()
                    .id,
                repository
                    .observeCompletions(first)
                    .first()
                    .single()
                    .zoneId,
            )
            assertEquals(ProjectReactivationResult.Reactivated, repository.reactivateProject(first, 200L, true))
            assertEquals(1, repository.observeCompletions(first).first().size)
            repository.archiveProject(first, 400L)
            repository.archiveProject(second, 500L)
            assertEquals(listOf(400L, 200L), repository.observeCompletions(first).first().map { it.completedAt })
            assertEquals(3, repository.observeCompletions().first().size)
            repository.deleteProject(first)
            assertEquals(listOf(second), repository.observeCompletions().first().map { it.projectId })
        }

    @Test
    fun completionEventFailureRollsBackProjectAndSession() =
        runBlocking {
            val id = seed("Rollback")
            val started = repository.startSession(id) as StartSessionResult.Started
            val before = repository.getProject(id)
            val session = database.sessionDao().getActiveSession()
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_completion BEFORE INSERT ON project_completions " +
                    "BEGIN SELECT RAISE(ABORT, 'test'); END",
            )
            assertEquals(
                ProjectCompletionResult.PersistenceFailure,
                repository.completeProjectWithSessionChoice(
                    id,
                    ActiveSessionCompletionChoice.DISCARD,
                    expectedSession = started.session,
                ),
            )
            assertEquals(before, repository.getProject(id))
            assertEquals(session, database.sessionDao().getActiveSession())
            assertTrue(repository.observeCompletions().first().isEmpty())
        }

    @Test
    fun bulkCompletionRecordsOnlySuccessfulTransitions() =
        runBlocking {
            val first = seed("First")
            val blocked = seed("Needs choice")
            repository.startSession(blocked)
            val results =
                listOf(
                    first,
                    blocked,
                    first,
                    999L,
                ).map { repository.completeProjectWithSessionChoice(it, null) }
            assertTrue(results[0] is ProjectCompletionResult.CompletedNow)
            assertTrue(results[1] is ProjectCompletionResult.NeedsActiveSessionChoice)
            assertEquals(ProjectCompletionResult.ProjectUnavailable, results[3])
            assertEquals(listOf(first), repository.observeCompletions().first().map { it.projectId })
        }

    @Test
    fun cancelledCompletionRollsBackBothWritesAndPropagates() =
        runBlocking {
            val id = seed("Cancelled")
            val before = repository.getProject(id)
            val dao = database.counterProjectDao()
            val cancelling =
                object : CounterProjectDao by dao {
                    override suspend fun insertCompletion(event: ProjectCompletionEntity): Long {
                        dao.insertCompletion(event)
                        throw CancellationException("test cancellation")
                    }
                }
            var cancelled = false
            try {
                newCounterRepository(cancelling).completeProjectWithSessionChoice(id, null)
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            assertEquals(before, repository.getProject(id))
            assertTrue(repository.observeCompletions().first().isEmpty())
        }

    @Test
    fun concurrentCompletionCreatesExactlyOneEvent() =
        runBlocking {
            val id = seed("Concurrent")
            kotlinx.coroutines.withTimeout(20_000) {
                listOf(
                    async(Dispatchers.IO) {
                        repository.completeProjectWithSessionChoice(id, null)
                    },
                    async(Dispatchers.IO) { repository.completeProjectWithSessionChoice(id, null) },
                ).awaitAll()
            }
            assertEquals(1, repository.observeCompletions(id).first().size)
        }

    @Test
    fun pausedCompletionSerializesAnotherAttemptAndPreservesTheFirstWholeRecord() =
        runBlocking {
            kotlinx.coroutines.withTimeout(20_000) {
                val id = seed("Paused completion")
                val before = requireNotNull(database.counterProjectDao().getProject(id))
                val dao = database.counterProjectDao()
                val read = CompletableDeferred<Unit>()
                val resume = CompletableDeferred<Unit>()
                var paused = false
                val pausedDao =
                    object : CounterProjectDao by dao {
                        override suspend fun getProject(id: Long): CounterProjectEntity? {
                            val row = dao.getProject(id)
                            if (!paused) {
                                paused = true
                                read.complete(Unit)
                                resume.await()
                            }
                            return row
                        }
                    }
                val first =
                    async(Dispatchers.IO) {
                        newCounterRepository(pausedDao).completeProjectWithSessionChoice(id, null, 200L)
                    }
                try {
                    kotlinx.coroutines.withTimeout(10_000) { read.await() }
                } catch (failure: Throwable) {
                    resume.complete(Unit)
                    throw failure
                }
                val attempted = CompletableDeferred<Unit>()
                val entered = CompletableDeferred<Unit>()
                val fixture = RoomCounterTestFixture(database, context)
                val secondRunner =
                    object : DatabaseTransactionRunner {
                        override suspend fun <T> run(block: suspend () -> T): T {
                            attempted.complete(Unit)
                            return fixture.transactionRunner.run {
                                entered.complete(Unit)
                                block()
                            }
                        }
                    }
                val secondDao =
                    object : CounterProjectDao by dao {
                        override suspend fun getProject(id: Long): CounterProjectEntity? {
                            assertTrue("The contender reads inside its transaction", entered.isCompleted)
                            return dao.getProject(id)
                        }
                    }
                val contender = fixture.counterRepository(projectDao = secondDao, transactions = secondRunner)
                val second = async(Dispatchers.IO) { contender.completeProjectWithSessionChoice(id, null, 300L) }
                try {
                    kotlinx.coroutines.withTimeout(10_000) { attempted.await() }
                    assertFalse("The contender cannot enter before the first transaction commits", entered.isCompleted)
                    assertFalse(second.isCompleted)
                } finally {
                    resume.complete(Unit)
                }
                assertTrue(first.await() is ProjectCompletionResult.CompletedNow)
                assertEquals(ProjectCompletionResult.Completed, second.await())
                assertEquals(
                    before.copy(isCompleted = true, completedAt = 200L, totalRows = before.count, updatedAt = 200L),
                    dao.getProject(id),
                )
                val event = repository.observeCompletions(id).first().single()
                assertEquals(id, event.projectId)
                assertEquals(200L, event.completedAt)
                assertEquals(
                    java.time.ZoneId
                        .systemDefault()
                        .id,
                    event.zoneId,
                )
                assertNull(database.sessionDao().getActiveSession())
            }
        }

    private suspend fun race(
        first: suspend CounterRepository.() -> Any,
        second: suspend CounterRepository.() -> Any,
    ) = coroutineScope {
        val fixture = RoomCounterTestFixture(database, context)
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val secondAttempted = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Unit>()

        fun runner(
            onAttempt: () -> Unit = {},
            onEntry: suspend () -> Unit,
        ) = object : DatabaseTransactionRunner {
            override suspend fun <T> run(block: suspend () -> T): T {
                onAttempt()
                return fixture.transactionRunner.run {
                    onEntry()
                    block()
                }
            }
        }
        val firstRepository =
            fixture.counterRepository(
                transactions =
                    runner {
                        firstEntered.complete(Unit)
                        releaseFirst.await()
                    },
            )
        val secondRepository =
            fixture.counterRepository(
                transactions = runner(onAttempt = { secondAttempted.complete(Unit) }) { secondEntered.complete(Unit) },
            )
        val firstResult = async(Dispatchers.IO) { firstRepository.first() }
        val completed =
            try {
                withTimeout(10_000) {
                    firstEntered.await()
                    val secondResult = async(Dispatchers.IO) { secondRepository.second() }
                    secondAttempted.await()
                    assertFalse(
                        "The contender cannot enter Room while first admission holds the transaction",
                        secondEntered.isCompleted,
                    )
                    releaseFirst.complete(Unit)
                    listOf(firstResult.await(), secondResult.await())
                }
            } finally {
                releaseFirst.complete(Unit)
            }
        assertEquals(
            1,
            completed.count {
                it is ProjectCreationResult.Created ||
                    it == ProjectReactivationResult.Reactivated
            },
        )
        assertEquals(
            1,
            completed.count {
                it == ProjectCreationResult.LimitReached ||
                    it == ProjectReactivationResult.LimitReached
            },
        )
        assertEquals(1, repository.getActiveProjectCount())
    }

    private suspend fun seed(
        name: String,
        completed: Boolean = false,
    ): Long =
        database.counterProjectDao().insert(
            CounterProjectEntity(name = name, isCompleted = completed, completedAt = if (completed) 100L else null),
        )

    private suspend fun create(name: String) = repository.createProject(name, canCreateAdditionalProjects = false)

    private suspend fun reactivate(id: Long) =
        repository.reactivateProject(id, 100L, canCreateAdditionalProjects = false)

    private fun newCounterRepository(projectDao: CounterProjectDao = database.counterProjectDao()): CounterRepository =
        counterHistoryTestRepository(database, context, projectDao)
}
