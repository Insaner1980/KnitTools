package com.finnvek.knittools.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.finnvek.knittools.domain.calculator.CounterValueFormatter
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugDemoHistoryTest {
    @Test
    fun freshDemoStoresProjectUnitsAndCompletionEvents() =
        runBlocking {
            val database =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext(),
                        KnitToolsDatabase::class.java,
                    ).build()
            try {
                coroutineScope {
                    DebugDemoDataSeeder.seedIfNeeded(
                        this,
                        Dispatchers.IO,
                        Lazy { database },
                        Lazy { RoomDatabaseTransactionRunner(database) },
                        { database.projectCounterDao().insert(it.toEntity()) },
                        { database.yarnCardDao().upsert(it.toEntity()) },
                    )
                }
                val projects = database.counterProjectDao().getAllProjectsOnce()
                assertTrue(projects.any { it.isCompleted })
                projects.forEach { project ->
                    val unit =
                        requireNotNull(CounterValueFormatter.mainCounterLabel(project.toDomain()).encodeSessionUnit())
                    val sessions = database.sessionDao().getSessionsForProject(project.id).first()
                    assertEquals(setOf(unit), sessions.map { it.counterUnit }.toSet())

                    val events = database.counterProjectDao().observeCompletions(project.id).first()
                    if (project.isCompleted) {
                        assertEquals(listOf(requireNotNull(project.completedAt)), events.map { it.completedAt })
                    } else {
                        assertTrue(events.isEmpty())
                    }
                }
            } finally {
                database.close()
            }
        }
}
