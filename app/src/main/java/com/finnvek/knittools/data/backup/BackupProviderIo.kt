package com.finnvek.knittools.data.backup

import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.Semaphore
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

internal interface BackupProviderIo {
    suspend fun read(
        source: Uri,
        target: File,
        maxBytes: Long,
        check: () -> Unit = {},
    )

    suspend fun write(
        source: File,
        destination: Uri,
        maxBytes: Long,
        check: () -> Unit = {},
        onFirstWrite: () -> Unit = {},
    )
}

// Dagger-moduuli ei ole SAM-tyyppi: fun interface sallisi turhat lambda-toteutukset.
@Suppress("kotlin:S6517")
@Module
@InstallIn(SingletonComponent::class)
internal interface BackupProviderIoModule {
    @Binds
    fun bindBackupProviderIo(implementation: ContentResolverBackupProviderIo): BackupProviderIo
}

@Singleton
internal class ContentResolverBackupProviderIo internal constructor(
    private val endpoint: BackupProviderEndpoint,
    private val noProgressTimeoutMillis: Long,
    private val workerExecutor: ExecutorService = worker,
    private val watchdogExecutor: ScheduledExecutorService = watchdog,
    private val descriptorCloserExecutor: ExecutorService = descriptorCloser,
    private val transferAdmission: ProviderAdmission = backupTransfers,
) : BackupProviderIo {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context, useAssetForWrite = false)

    internal constructor(
        context: Context,
        useAssetForWrite: Boolean,
    ) : this(
        AndroidBackupProviderEndpoint(context.contentResolver, useAssetForWrite),
        NO_PROGRESS_TIMEOUT_MILLIS,
    )

    override suspend fun read(
        source: Uri,
        target: File,
        maxBytes: Long,
        check: () -> Unit,
    ) {
        readTo(
            source,
            maxBytes,
            { FileOutputStream(target) },
            check,
        ) { throw BackupException(BackupError.CORRUPT) }
    }

    internal suspend fun readTo(
        source: Uri,
        maxBytes: Long,
        openOutput: () -> OutputStream,
        check: () -> Unit,
        tooLarge: () -> Nothing,
    ) {
        transfer(source, "r", openOutput) { handle, deadline, output ->
            val input = deadline.call(onDiscard = InputStream::close) { handle.inputStream() }
            val bytesRead = copyFromProvider(input, output, maxBytes, deadline, check, tooLarge)
            val declaredLength = handle.declaredLength
            BackupFormat.requireValid(
                declaredLength == AssetFileDescriptor.UNKNOWN_LENGTH || bytesRead == declaredLength,
            )
            deadline.call { handle.checkError() }
            deadline.call { input.close() }
        }
    }

    override suspend fun write(
        source: File,
        destination: Uri,
        maxBytes: Long,
        check: () -> Unit,
        onFirstWrite: () -> Unit,
    ) {
        if (destination.scheme == "file" && destination.path?.let(::File)?.canonicalFile == source.canonicalFile) {
            throw IOException("Backup destination must not overwrite its source archive")
        }
        BackupFormat.requireValid(source.length() <= maxBytes)
        transfer(destination, "wt", { FileInputStream(source) }) { handle, deadline, input ->
            // Opening with wt may already have truncated an existing document.
            onFirstWrite()
            val output = deadline.call { handle.outputStream() }
            copyToProvider(input, output, maxBytes, deadline, check)
            deadline.call { output.flush() }
            deadline.call { handle.checkError() }
        }
    }

    private suspend fun <LocalStream : Closeable> transfer(
        uri: Uri,
        mode: String,
        openLocalStream: () -> LocalStream,
        block: (BackupProviderHandle, ProviderDeadline, LocalStream) -> Unit,
    ) {
        val caller = currentCoroutineContext()
        caller.ensureActive()
        val request = endpoint.request(uri, mode)
        val provider = uri.authority.orEmpty()
        transferAdmission.tryAcquire(provider)?.let { throw it }
        val completion = CompletableDeferred<Result<Unit>>()
        val deadline =
            ProviderDeadline(
                request::cancelOpen,
                noProgressTimeoutMillis,
                watchdogExecutor,
                descriptorCloserExecutor,
                onFinished = {
                    transferAdmission.release(provider)
                },
                closeDescriptor = request::closeDescriptor,
            ) { failure -> completion.complete(Result.failure(failure)) }
        val stream = runCatching(openLocalStream).onFailure { deadline.finish() }.getOrThrow()
        // The caller closes its local file before cleaning up the staging directory.
        stream.use {
            runCatching { caller.ensureActive() }.onFailure { deadline.finish() }.getOrThrow()
            executeTransfer(request, {
                caller.ensureActive()
            }, { handle, timer -> block(handle, timer, stream) }, deadline, completion)
            try {
                completion.await().getOrThrow()
            } catch (cancelled: CancellationException) {
                deadline.cancel(cancelled)
                throw cancelled
            }
        }
    }

    private fun executeTransfer(
        request: BackupProviderRequest,
        checkActive: () -> Unit,
        block: (BackupProviderHandle, ProviderDeadline) -> Unit,
        deadline: ProviderDeadline,
        completion: CompletableDeferred<Result<Unit>>,
    ) {
        try {
            workerExecutor.execute {
                var handle: BackupProviderHandle? = null
                var failure =
                    runCatching {
                        val openedHandle =
                            deadline.call {
                                checkActive()
                                request.open()
                            } ?: throw IOException("Provider returned no descriptor")
                        handle = openedHandle
                        block(openedHandle, deadline)
                    }.exceptionOrNull()?.let(deadline::classify)
                val closeFailure =
                    runCatching {
                        handle?.let {
                            deadline.call {
                                if (failure == null) it.close() else it.closeWithError()
                            }
                        }
                    }.exceptionOrNull()?.let(deadline::classify)
                if (closeFailure != null && closeFailure !== failure) {
                    failure?.addSuppressed(closeFailure) ?: run { failure = closeFailure }
                }
                deadline.finish()
                completion.complete(failure?.let { Result.failure(it) } ?: Result.success(Unit))
            }
        } catch (failure: RejectedExecutionException) {
            deadline.finish()
            throw failure
        }
    }

    private fun copyFromProvider(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long,
        deadline: ProviderDeadline,
        check: () -> Unit,
        tooLarge: () -> Nothing,
    ): Long {
        BackupFormat.requireValid(maxBytes >= 0L)
        var total = 0L
        var resetDeadline = true
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            check()
            val count = deadline.call(resetDeadline) { input.read(buffer) }
            if (count < 0) return total
            if (count == 0) {
                resetDeadline = false
                continue
            }
            resetDeadline = true
            if (total > maxBytes || count.toLong() > maxBytes - total) tooLarge()
            total += count
            output.write(buffer, 0, count)
        }
    }

    private fun copyToProvider(
        input: InputStream,
        output: OutputStream,
        maxBytes: Long,
        deadline: ProviderDeadline,
        check: () -> Unit,
    ) {
        BackupFormat.requireValid(maxBytes >= 0L)
        var total = 0L
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            check()
            val count = input.read(buffer)
            if (count < 0) return
            BackupFormat.requireValid(total <= maxBytes && count.toLong() <= maxBytes - total)
            deadline.call {
                output.write(buffer, 0, count)
            }
            total += count
        }
    }

    companion object {
        private const val NO_PROGRESS_TIMEOUT_MILLIS = 30_000L
        private const val COPY_BUFFER_SIZE = 64 * 1024
        private const val METADATA_TIMEOUT_MILLIS = 2_000L
        private val metadataActive = AtomicBoolean()
        private val cleanupActive = AtomicBoolean()
        private val backupTransfers = ProviderAdmission()
        private val documentTransfers = ProviderAdmission()
        private val documentMetadata = ProviderAdmission()
        private val threadNumber = AtomicInteger()
        private val threadFactory =
            ThreadFactory { task ->
                Thread(task, "backup-provider-${threadNumber.incrementAndGet()}").apply { isDaemon = true }
            }
        private val worker = Executors.newCachedThreadPool(threadFactory)
        private val descriptorCloser = Executors.newCachedThreadPool(threadFactory)
        private val watchdog =
            ScheduledThreadPoolExecutor(1, threadFactory).apply {
                removeOnCancelPolicy = true
            }

        internal suspend fun <T> readOptionalMetadata(
            cancelQuery: () -> Unit,
            lookup: () -> T?,
        ): T? = runBoundedProviderCall(metadataActive, cancelQuery, lookup)

        internal fun forDocumentImport(context: Context): ContentResolverBackupProviderIo =
            ContentResolverBackupProviderIo(
                AndroidBackupProviderEndpoint(context.contentResolver, useAssetForWrite = false),
                NO_PROGRESS_TIMEOUT_MILLIS,
                transferAdmission = documentTransfers,
            )

        internal suspend fun <T> readDocumentMetadata(
            uri: Uri,
            cancelQuery: () -> Unit,
            lookup: () -> T?,
        ): T? {
            currentCoroutineContext().ensureActive()
            val provider = uri.authority.orEmpty()
            if (documentMetadata.tryAcquire(provider) != null) return null
            return runBoundedProviderCall(cancelQuery, lookup) { documentMetadata.release(provider) }
        }

        internal suspend fun <T> runProviderCleanup(cleanup: () -> T): T? =
            runBoundedProviderCall(cleanupActive, {}, cleanup)

        private suspend fun <T> runBoundedProviderCall(
            active: AtomicBoolean,
            cancel: () -> Unit,
            operation: () -> T?,
        ): T? {
            currentCoroutineContext().ensureActive()
            if (!active.compareAndSet(false, true)) return null
            return runBoundedProviderCall(cancel, operation) { active.set(false) }
        }

        private suspend fun <T> runBoundedProviderCall(
            cancel: () -> Unit,
            operation: () -> T?,
            release: () -> Unit,
        ): T? {
            val caller = currentCoroutineContext()
            val completion = CompletableDeferred<Result<T?>>()
            val deadline =
                ProviderDeadline(
                    cancel,
                    METADATA_TIMEOUT_MILLIS,
                    watchdog,
                    descriptorCloser,
                    onFinished = release,
                ) { failure -> completion.complete(Result.failure(failure)) }
            try {
                worker.execute {
                    val result =
                        try {
                            runCatching {
                                deadline.call {
                                    caller.ensureActive()
                                    operation()
                                }
                            }
                        } finally {
                            deadline.finish()
                        }
                    completion.complete(result)
                }
            } catch (_: RejectedExecutionException) {
                deadline.finish()
                return null
            }
            return try {
                completion.await().getOrThrow()
            } catch (cancelled: CancellationException) {
                deadline.cancel(cancelled)
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
}

internal class ProviderAdmission {
    private val slots = Semaphore(2)
    private val active = ConcurrentHashMap.newKeySet<String>()

    fun tryAcquire(provider: String): IOException? {
        if (!slots.tryAcquire()) return IOException("Provider transfers are busy")
        if (active.add(provider)) return null
        slots.release()
        return IOException("A previous provider operation is still running")
    }

    fun release(provider: String) {
        active.remove(provider)
        slots.release()
    }
}

internal fun interface BackupProviderEndpoint {
    fun request(
        uri: Uri,
        mode: String,
    ): BackupProviderRequest
}

internal interface BackupProviderRequest {
    fun open(): BackupProviderHandle?

    fun cancelOpen()

    fun closeDescriptor()
}

internal interface BackupProviderHandle : Closeable {
    val declaredLength: Long get() = AssetFileDescriptor.UNKNOWN_LENGTH

    fun inputStream(): InputStream

    fun outputStream(): OutputStream

    fun checkError() = Unit

    fun closeWithError() = close()
}

private class AndroidBackupProviderEndpoint(
    private val resolver: ContentResolver,
    private val useAssetForWrite: Boolean,
) : BackupProviderEndpoint {
    override fun request(
        uri: Uri,
        mode: String,
    ): BackupProviderRequest = AndroidBackupProviderRequest(resolver, uri, mode, useAssetForWrite)
}

private class AndroidBackupProviderRequest(
    private val resolver: ContentResolver,
    private val uri: Uri,
    private val mode: String,
    private val useAssetForWrite: Boolean,
) : BackupProviderRequest {
    private val signal = CancellationSignal()
    private val cancelled = AtomicBoolean()
    private val descriptor = AtomicReference<ParcelFileDescriptor?>()

    override fun open(): BackupProviderHandle? {
        val asset =
            if (mode == "r" || useAssetForWrite) {
                resolver.openAssetFileDescriptor(uri, mode, signal) ?: return null
            } else {
                null
            }
        // Verify the opened backup itself without truncating it based on a previous metadata query.
        val newBackup = mode == "wt" && !useAssetForWrite && uri.scheme == ContentResolver.SCHEME_CONTENT
        val openMode = if (newBackup) "rw" else mode
        val opened = asset?.parcelFileDescriptor ?: resolver.openFileDescriptor(uri, openMode, signal) ?: return null
        descriptor.set(opened)
        if (cancelled.get()) {
            opened.closeWithError("Backup transfer cancelled")
            throw CancellationException("Provider operation was cancelled")
        }
        if (newBackup && opened.statSize != 0L) {
            opened.close()
            throw IOException("Cannot confirm an empty backup document")
        }
        return AndroidBackupProviderHandle(opened, asset)
    }

    override fun cancelOpen() {
        cancelled.set(true)
        signal.cancel()
    }

    override fun closeDescriptor() {
        cancelled.set(true)
        try {
            descriptor.get()?.closeWithError("Backup transfer stopped")
        } catch (_: IOException) {
            // Sulkemisen tarkoitus on vapauttaa blokkaava provider-kutsu; alkuperäinen virhe säilyy.
        }
    }
}

private class AndroidBackupProviderHandle(
    private val descriptor: ParcelFileDescriptor,
    private val asset: AssetFileDescriptor?,
) : BackupProviderHandle,
    Closeable by descriptor {
    override val declaredLength: Long get() = asset?.declaredLength ?: AssetFileDescriptor.UNKNOWN_LENGTH

    override fun inputStream(): InputStream = checkNotNull(asset).createInputStream()

    override fun outputStream(): OutputStream =
        asset?.createOutputStream() ?: ParcelFileDescriptor.AutoCloseOutputStream(descriptor)

    override fun checkError() = descriptor.checkError()

    override fun closeWithError() = descriptor.closeWithError("Backup transfer failed")
}

internal class ProviderNoProgressException(
    cause: Throwable? = null,
) : IOException("Provider made no progress", cause)

internal class ProviderDeadline(
    private val cancelOpen: () -> Unit,
    timeoutMillis: Long,
    private val scheduler: ScheduledExecutorService,
    private val descriptorCloser: ExecutorService,
    private val onFinished: () -> Unit,
    private val closeDescriptor: (() -> Unit)? = null,
    private val nanoTime: () -> Long = System::nanoTime,
    private val onStopped: (Throwable) -> Unit,
) {
    private val timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMillis)
    private var deadlineNanos = 0L
    private var scheduled: ScheduledFuture<*>? = null
    private var deadlineGeneration = 0L
    private var timedOut = false
    private var cancelled: CancellationException? = null
    private var finished = false
    private var abortStarted = false
    private var pendingAborts = 0

    fun <T> call(
        resetDeadline: Boolean = true,
        onDiscard: ((T) -> Unit)? = null,
        block: () -> T,
    ): T {
        arm(resetDeadline)
        val result = runCatching(block)
        pause()
        result.exceptionOrNull()?.let { throw classify(it) }
        val value = result.getOrThrow()
        stopFailure()?.let { failure ->
            runCatching { onDiscard?.invoke(value) }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        return value
    }

    @Synchronized
    fun classify(failure: Throwable): Throwable =
        when {
            cancelled != null -> checkNotNull(cancelled)
            timedOut -> ProviderNoProgressException(failure)
            else -> failure
        }

    fun cancel(cause: CancellationException) {
        val abort: Boolean
        synchronized(this) {
            if (finished || cancelled != null || timedOut) return
            cancelled = cause
            scheduled?.cancel(false)
            scheduled = null
            abort = reserveAbort()
        }
        if (abort) abortProvider()
        onStopped(cause)
    }

    @Synchronized
    fun finish() {
        finished = true
        scheduled?.cancel(false)
        scheduled = null
        if (pendingAborts == 0) onFinished()
    }

    @Synchronized
    private fun arm(resetDeadline: Boolean) {
        stopFailure()?.let { throw it }
        val now = nanoTime()
        if (resetDeadline || deadlineNanos == 0L) deadlineNanos = now + timeoutNanos
        scheduled?.cancel(false)
        val generation = ++deadlineGeneration
        val delay = deadlineNanos - now
        if (delay <= 0L) {
            expire(generation)
            stopFailure()?.let { throw it }
        }
        scheduled = scheduler.schedule({ expire(generation) }, delay, TimeUnit.NANOSECONDS)
    }

    private fun pause() {
        val expiredGeneration =
            synchronized(this) {
                if (scheduled == null) return
                if (deadlineNanos - nanoTime() > 0L) {
                    deadlineGeneration++
                    scheduled?.cancel(false)
                    scheduled = null
                    return
                }
                deadlineGeneration
            }
        expire(expiredGeneration)
    }

    private fun expire(generation: Long) {
        val abort: Boolean
        synchronized(this) {
            if (generation != deadlineGeneration || finished || timedOut || cancelled != null) return
            timedOut = true
            scheduled = null
            abort = reserveAbort()
        }
        if (abort) abortProvider()
        onStopped(ProviderNoProgressException())
    }

    private fun reserveAbort(): Boolean {
        if (abortStarted) return false
        abortStarted = true
        pendingAborts = if (closeDescriptor == null) 1 else 2
        return true
    }

    private fun abortProvider() {
        closeDescriptor?.let(::executeAbort)
        executeAbort(cancelOpen)
    }

    private fun executeAbort(block: () -> Unit) {
        try {
            descriptorCloser.execute {
                try {
                    block()
                } finally {
                    abortFinished()
                }
            }
        } catch (_: RejectedExecutionException) {
            abortFinished()
        }
    }

    @Synchronized
    private fun abortFinished() {
        pendingAborts--
        if (finished && pendingAborts == 0) onFinished()
    }

    @Synchronized
    private fun stopFailure(): Exception? = cancelled ?: if (timedOut) ProviderNoProgressException() else null
}
