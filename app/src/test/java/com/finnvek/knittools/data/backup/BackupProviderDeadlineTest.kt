package com.finnvek.knittools.data.backup

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class BackupProviderDeadlineTest {
    @Test
    fun documentProviderReservationsLeaveBackupTransfersAvailable() {
        val documents = ProviderAdmission()
        val backups = ProviderAdmission()

        assertNull(documents.tryAcquire("first.provider"))
        assertTrue(documents.tryAcquire("first.provider") is IOException)
        assertNull(documents.tryAcquire("second.provider"))
        assertTrue(documents.tryAcquire("third.provider") is IOException)
        assertNull(backups.tryAcquire("first.provider"))

        documents.release("first.provider")
        assertNull(documents.tryAcquire("third.provider"))
    }

    @Test
    fun stalledOptionalMetadataReturnsAndDoesNotBlockDestinationCleanup() =
        runBlocking {
            val releaseLookup = CountDownLatch(1)
            val cancelled = CountDownLatch(1)
            try {
                val name =
                    withTimeout(10_000) {
                        ContentResolverBackupProviderIo.readOptionalMetadata(cancelled::countDown) {
                            check(releaseLookup.await(15, TimeUnit.SECONDS))
                            "late result"
                        }
                    }
                assertNull(name)
                assertTrue(cancelled.await(5, TimeUnit.SECONDS))
                assertNull(ContentResolverBackupProviderIo.readOptionalMetadata({}) { "second lookup" })
                assertEquals("removed", ContentResolverBackupProviderIo.runProviderCleanup { "removed" })
            } finally {
                releaseLookup.countDown()
            }
        }

    @Test fun providerResultAfterDeadlineIsRejectedEvenWhenWatchdogHasNotRun() {
        var now = 0L
        val closer = mockk<ExecutorService>(relaxed = true)
        val deadline = deadlineWithQuietWatchdog(closer) { now }

        assertThrows(IOException::class.java) {
            deadline.call<Int> {
                now = TimeUnit.MILLISECONDS.toNanos(31)
                42
            }
        }
        verify(exactly = 2) { closer.execute(any()) }
        deadline.finish()
    }

    @Test fun lateWatchdogFromCompletedCallCannotExpireTheNextCall() {
        val callbacks = mutableListOf<Runnable>()
        val scheduler = mockk<ScheduledExecutorService>()
        every { scheduler.schedule(any<Runnable>(), any<Long>(), TimeUnit.NANOSECONDS) } answers {
            callbacks += firstArg<Runnable>()
            mockk<ScheduledFuture<*>>(relaxed = true)
        }
        val closer = mockk<ExecutorService>(relaxed = true)
        val deadline =
            ProviderDeadline(
                cancelOpen = {},
                timeoutMillis = 30_000,
                scheduler = scheduler,
                descriptorCloser = closer,
                onFinished = {},
                closeDescriptor = {},
                onStopped = {},
            )
        deadline.call { Unit }

        val result =
            deadline.call {
                callbacks.first().run()
                42
            }

        assertEquals(42, result)
        verify(exactly = 0) { closer.execute(any()) }
        assertThrows(IOException::class.java) {
            deadline.call { callbacks.last().run() }
        }
        verify(exactly = 2) { closer.execute(any()) }
        deadline.finish()
    }

    @Test fun zeroProgressExpiresEvenWhenWatchdogHasNotRun() {
        var now = 0L
        val closer = mockk<ExecutorService>(relaxed = true)
        val deadline = deadlineWithQuietWatchdog(closer) { now }
        deadline.call { Unit }

        assertEquals(0, deadline.call { 0 })
        now = TimeUnit.MILLISECONDS.toNanos(29)
        assertEquals(0, deadline.call(resetDeadline = false) { 0 })
        now = TimeUnit.MILLISECONDS.toNanos(30)
        assertThrows(IOException::class.java) {
            deadline.call(resetDeadline = false) { error("Expired operation must not read again") }
        }
        verify(exactly = 2) { closer.execute(any()) }
        deadline.finish()
    }

    private fun deadlineWithQuietWatchdog(
        closer: ExecutorService,
        nanoTime: () -> Long,
    ): ProviderDeadline {
        val scheduler = mockk<ScheduledExecutorService>()
        every { scheduler.schedule(any<Runnable>(), any<Long>(), TimeUnit.NANOSECONDS) } returns
            mockk<ScheduledFuture<*>>(relaxed = true)
        return ProviderDeadline(
            cancelOpen = {},
            timeoutMillis = 30,
            scheduler = scheduler,
            descriptorCloser = closer,
            onFinished = {},
            closeDescriptor = {},
            nanoTime = nanoTime,
            onStopped = {},
        )
    }
}
