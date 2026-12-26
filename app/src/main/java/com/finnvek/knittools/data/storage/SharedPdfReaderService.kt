package com.finnvek.knittools.data.storage

import android.app.Application
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.net.toUri
import androidx.core.os.BundleCompat
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException

private const val SOURCE = "source"
private const val OUTPUT = "output"
private const val LIMIT = "limit"
private const val COPIED = 1

// Vain oma sovellus voi sitoutua palveluun ja määrätä kohdetiedoston.
internal open class SharedPdfReaderService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reader = Messenger(Handler(Looper.getMainLooper()) { message -> receive(message) })
    private var busy = false
    private var interrupted = false

    override fun onBind(intent: Intent): IBinder = reader.binder

    private fun receive(message: Message): Boolean {
        val args = message.data
        val output = BundleCompat.getParcelable(args, OUTPUT, ParcelFileDescriptor::class.java) ?: return false
        val reply = message.replyTo
        val uri = args.getString(SOURCE)?.toUri()
        val limit = args.getLong(LIMIT)
        if (busy || reply == null || uri?.scheme != "content" || limit !in 1..PATTERN_PDF_IMPORT_MAX_BYTES) {
            output.close()
            runCatching { reply?.send(Message.obtain(null, 0)) }
            return true
        }
        busy = true
        scope.launch(Dispatchers.Main.immediate) {
            val copied = runCatching { copy(uri, output, limit) }.isSuccess
            interrupted = !copied
            busy = false
            runCatching { reply.send(Message.obtain(null, if (copied) COPIED else 0)) }
        }
        return true
    }

    private suspend fun copy(
        uri: Uri,
        output: ParcelFileDescriptor,
        limit: Long,
    ) {
        output.use {
            val caller = currentCoroutineContext()
            ContentResolverBackupProviderIo.forDocumentImport(this).readTo(
                uri,
                limit,
                { ParcelFileDescriptor.AutoCloseOutputStream(output) },
                { caller.ensureActive() },
            ) { throw IOException("Shared PDF exceeds size limit") }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
        // Tiedostontarjoaja voi jatkaa lukemista aikakatkaisun ja yhteyden purkamisen jälkeen.
        if ((busy || interrupted) && isPdfReaderProcess()) {
            Process.killProcess(Process.myPid())
        }
    }
}

internal class LegacyPdfReaderService : SharedPdfReaderService()

internal fun Context.isPdfReaderProcess(): Boolean =
    Application.getProcessName() in setOf("$packageName:shared_pdf", "$packageName:legacy_pdf")

private class ReaderConnection : ServiceConnection {
    val connected = CompletableDeferred<Messenger>()
    val result = CompletableDeferred<Boolean>()

    override fun onServiceConnected(
        name: ComponentName,
        service: IBinder,
    ) {
        connected.complete(Messenger(service))
    }

    override fun onServiceDisconnected(name: ComponentName) {
        connected.completeExceptionally(IOException("PDF reader disconnected"))
        result.complete(false)
    }

    override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)

    override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
}

private val legacyReaderMutex = Mutex()

internal suspend fun copySharedPdf(
    context: Context,
    uri: Uri,
    target: File,
    maxBytes: Long,
    legacy: Boolean = false,
) {
    if (legacy) {
        legacyReaderMutex.withLock {
            copyWithReader(context, uri, target, maxBytes, LegacyPdfReaderService::class.java)
        }
    } else {
        copyWithReader(context, uri, target, maxBytes, SharedPdfReaderService::class.java)
    }
}

private suspend fun copyWithReader(
    context: Context,
    uri: Uri,
    target: File,
    maxBytes: Long,
    service: Class<out SharedPdfReaderService>,
) {
    val app = context.applicationContext
    val connection = ReaderConnection()
    val intent = Intent(app, service)
    try {
        if (!app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) throw IOException("PDF reader unavailable")
        val copied =
            withTimeoutOrNull(PDF_COPY_TIMEOUT_MILLIS) {
                val reader = connection.connected.await()
                val request = Message.obtain()
                request.replyTo =
                    Messenger(
                        Handler(Looper.getMainLooper()) {
                            connection.result.complete(it.what == COPIED)
                            true
                        },
                    )
                ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_WRITE_ONLY).use {
                    request.data.putParcelable(OUTPUT, it)
                    request.data.putString(SOURCE, uri.toString())
                    request.data.putLong(LIMIT, maxBytes)
                    reader.send(request)
                }
                connection.result.await()
            }
        if (copied != true) throw IOException("Shared PDF could not be read")
    } finally {
        app.unbindService(connection)
    }
}
