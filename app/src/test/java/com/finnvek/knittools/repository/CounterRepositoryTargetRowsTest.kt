package com.finnvek.knittools.repository

import android.content.Context
import com.finnvek.knittools.data.local.ActiveSessionEntity
import com.finnvek.knittools.data.local.CounterHistoryEntity
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.ImmediateDatabaseTransactionRunner
import com.finnvek.knittools.data.local.SessionDao
import com.finnvek.knittools.data.local.SessionEntity
import com.finnvek.knittools.domain.calculator.MAX_TARGET_ROWS
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterRepositoryTargetRowsTest {
    @Test
    fun `undoLastChange palauttaa count previousValue-arvoon ja poistaa history-entryn`() =
        runTest {
            val fake =
                FakeCounterProjectDao(
                    latestHistory =
                        CounterHistoryEntity(
                            id = 5,
                            projectId = 1,
                            action = "increment",
                            previousValue = 41,
                            newValue = 42,
                        ),
                )
            val repository = buildRepository(fake)

            repository.undoLastChange(projectId = 1)

            assertEquals(41, fake.lastUpdateCount)
            assertEquals(5L, fake.lastDeletedHistoryId)
        }

    @Test
    fun `undoLastChange on no-op jos historiaa ei ole`() =
        runTest {
            val fake = FakeCounterProjectDao(latestHistory = null)
            val repository = buildRepository(fake)

            repository.undoLastChange(projectId = 1)

            assertNull(fake.lastUpdateCount)
            assertNull(fake.lastDeletedHistoryId)
        }

    @Test
    fun `setTargetRows delegoi daoon ja hyvaksyy nullin`() =
        runTest {
            val fake = FakeCounterProjectDao(latestHistory = null)
            val repository = buildRepository(fake)

            repository.setTargetRows(projectId = 1, targetRows = 150)
            repository.setTargetRows(projectId = 1, targetRows = null)
            assertEquals(listOf(1L to 150, 1L to null), fake.targetRowWrites)
        }

    @Test
    fun `setTargetRows hylkaa rajojen ulkopuolisen tavoitteen kirjoittamatta`() =
        runTest {
            val fake = FakeCounterProjectDao(latestHistory = null)
            val repository = buildRepository(fake)

            for (target in listOf(-1, 0, MAX_TARGET_ROWS + 1)) {
                val failure =
                    runCatching {
                        repository.setTargetRows(
                            projectId = 1,
                            targetRows = target,
                        )
                    }.exceptionOrNull()
                assertTrue("$target", failure is IllegalArgumentException)
            }
            repository.setTargetRows(projectId = 1, targetRows = MAX_TARGET_ROWS)
            assertEquals(listOf<Pair<Long, Int?>>(1L to MAX_TARGET_ROWS), fake.targetRowWrites)
        }
}

// ---------------------------------------------------------------------------
// Apurakenteet
// ---------------------------------------------------------------------------

// CPD-OFF: Testin repository-kooste pidetaan laskurifixturen yhteydessa.
private fun buildRepository(dao: FakeCounterProjectDao): CounterRepository {
    val projectCounterDao = mockk<com.finnvek.knittools.data.local.ProjectCounterDao>(relaxed = true)
    every { projectCounterDao.getCountersForProject(any()) } returns flowOf(emptyList())
    return CounterRepository(
        dao = dao,
        projectCounterDao = projectCounterDao,
        sessionDao = StubSessionDao(),
        photoStorage = mockk(relaxed = true),
        patternDocumentStorage = mockk(relaxed = true),
        context = mockk<Context>(relaxed = true),
        yarnCardRepository = mockk(relaxed = true),
        savedPatternRepository = mockk(relaxed = true),
        projectDocumentRepository = mockk(relaxed = true),
        projectFolderDao = mockk(relaxed = true),
        transactionRunner = ImmediateDatabaseTransactionRunner,
        ioDispatcher = Dispatchers.Unconfined,
    )
}
// CPD-ON

private class FakeCounterProjectDao(
    private val latestHistory: CounterHistoryEntity?,
) : StubCounterProjectDao() {
    override fun observeHasAnyProject(): Flow<Boolean> = flowOf(true)

    override suspend fun hasAnyProject(): Boolean = true

    var lastUpdateCount: Int? = null
    var lastDeletedHistoryId: Long? = null
    val targetRowWrites = mutableListOf<Pair<Long, Int?>>()

    override suspend fun getProject(id: Long): CounterProjectEntity =
        CounterProjectEntity(
            id = id,
            name = "Test project",
            count = latestHistory?.newValue ?: 0,
        )

    override suspend fun getLatestHistory(projectId: Long): CounterHistoryEntity? = latestHistory

    override suspend fun deleteHistoryById(id: Long) {
        lastDeletedHistoryId = id
    }

    override suspend fun updateCount(
        id: Long,
        count: Int,
        updatedAt: Long,
    ) {
        lastUpdateCount = count
    }

    override suspend fun updateTargetRows(
        id: Long,
        targetRows: Int?,
        updatedAt: Long,
    ) {
        targetRowWrites += id to targetRows
    }
}

private class StubSessionDao : SessionDao {
    override fun observeActiveSession(): Flow<ActiveSessionEntity?> = flowOf(null)

    override suspend fun getActiveSession(): ActiveSessionEntity? = null

    override suspend fun insertActiveSession(session: ActiveSessionEntity) = Unit

    override suspend fun updateActiveSession(session: ActiveSessionEntity): Int = 0

    override suspend fun deleteActiveSession(sessionToken: String): Int = 0

    override fun getSessionsForProject(projectId: Long): Flow<List<SessionEntity>> = flowOf(emptyList())

    override suspend fun insert(session: SessionEntity): Long = 0L

    override suspend fun countCompletedSessions(): Long = 0L

    override suspend fun deleteById(id: Long) = Unit

    override suspend fun getTotalMinutes(projectId: Long): Int = 0

    override suspend fun hasSessions(projectId: Long): Boolean = false

    override fun getAllSessions(projectId: Long?): Flow<List<SessionEntity>> = flowOf(emptyList())

    override suspend fun getFirstSessionStart(): Long? = null

    override suspend fun getProjectFirstSessionStart(projectId: Long): Long? = null

    override suspend fun getInsightFirstDateBatch(
        afterId: Long,
        latestStart: Long,
    ): List<com.finnvek.knittools.data.local.SessionStart> = emptyList()

    override suspend fun getProjectInsightFirstDateBatch(
        projectId: Long,
        afterId: Long,
        latestStart: Long,
    ): List<com.finnvek.knittools.data.local.SessionStart> = emptyList()

    override fun observeSessionChanges(): Flow<Boolean> = flowOf(false)

    override suspend fun hasAnySessions(): Boolean = false

    override suspend fun getAllSessionProjectActivity(): List<com.finnvek.knittools.data.local.SessionProjectActivity> =
        emptyList()

    override suspend fun getProjectSessionActivity(
        projectId: Long,
    ): List<com.finnvek.knittools.data.local.SessionProjectActivity> = emptyList()

    override suspend fun getInsightSessionBatch(afterId: Long): List<SessionEntity> = emptyList()

    override suspend fun getInsightSessionBatchSince(
        afterId: Long,
        start: Long,
    ): List<SessionEntity> = emptyList()

    override suspend fun getProjectInsightSessionBatch(
        projectId: Long,
        afterId: Long,
    ): List<SessionEntity> = emptyList()

    override suspend fun getProjectInsightSessionBatchSince(
        projectId: Long,
        afterId: Long,
        start: Long,
    ): List<SessionEntity> = emptyList()

    override suspend fun getLatestSession(projectId: Long): SessionEntity? = null
}
