package com.finnvek.knittools.data.remote

import android.content.Context
import com.finnvek.knittools.data.storage.PatternImageStagingFiles
import com.finnvek.knittools.data.storage.WEB_PDF_CACHE
import com.finnvek.knittools.di.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.ProxySelector
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException
import kotlin.coroutines.coroutineContext

/** Sovelluksen oman Ravelry-selaimen lataus: osoite, selaimen tunniste ja evästeet osoitekohtaisesti. */
data class WebPdfDownload(
    val url: String,
    val userAgent: String,
    val contentDisposition: String?,
    val mimeType: String?,
    /** Evästeet juuri tälle osoitteelle; uudelleenohjauksessa toinen palvelin ei saa Ravelryn evästeitä. */
    val cookieFor: (String) -> String?,
)

/**
 * Lataa selaimesta napautetun PDF:n väliaikaiseen tiedostoon. Vain HTTPS, uudelleenohjaukset
 * seurataan itse (evästeet osoitteen mukaan), ja koko on rajattu.
 */
@Singleton
class WebPdfDownloader
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) {
        private val active = AtomicBoolean()

        suspend fun download(download: WebPdfDownload): File? {
            if (!active.compareAndSet(false, true)) return null
            val completedDownload = AtomicReference<File?>()
            var delivered = false
            try {
                return withTimeoutOrNull(TOTAL_TIMEOUT_MILLIS) {
                    withContext(ioDispatcher) {
                        val current = AtomicReference<HttpURLConnection?>()
                        val closer =
                            launch(start = CoroutineStart.UNDISPATCHED) {
                                try {
                                    awaitCancellation()
                                } finally {
                                    current.getAndSet(null)?.disconnect()
                                }
                            }
                        try {
                            transfer(download, current, completedDownload)
                        } finally {
                            closer.cancel()
                        }
                    }
                }.also { delivered = it != null }
            } finally {
                active.set(false)
                val file = completedDownload.get()
                if (!delivered && file != null) {
                    withContext(NonCancellable + ioDispatcher) {
                        if (file.exists() && !file.delete()) file.deleteOnExit()
                    }
                }
            }
        }

        private suspend fun transfer(
            download: WebPdfDownload,
            current: AtomicReference<HttpURLConnection?>,
            completed: AtomicReference<File?>,
        ): File? {
            var url = download.url
            repeat(MAX_REDIRECTS + 1) {
                coroutineContext.ensureActive()
                if (!url.startsWith("https://", ignoreCase = true) || !URL(url).isPdfDownloadOrigin()) return null
                val target = URL(url)
                val routes = ProxySelector.getDefault()?.select(target.toURI()) ?: listOf(Proxy.NO_PROXY)
                Closeable { current.getAndSet(null)?.disconnect() }.use {
                    val connection = connectPdfRoute(routes, current) { proxy -> open(url, download, proxy) }
                    coroutineContext.ensureActive()
                    when (connection.responseCode) {
                        in HttpURLConnection.HTTP_MULT_CHOICE..HTTP_LAST_REDIRECT -> {
                            val location = connection.getHeaderField("Location") ?: return null
                            url = URL(target, location).toString()
                        }

                        in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE -> {
                            return writeToTempFile(connection).also(completed::set)
                        }

                        else -> {
                            return null
                        }
                    }
                }
            }
            return null
        }

        private fun open(
            url: String,
            download: WebPdfDownload,
            proxy: Proxy,
        ): HttpURLConnection =
            URL(url).openPdfConnection(proxy).apply {
                instanceFollowRedirects = false
                connectTimeout = TIMEOUT_MILLIS
                readTimeout = TIMEOUT_MILLIS
                setRequestProperty("User-Agent", download.userAgent)
                if (this.url.host.lowercase() in setOf("ravelry.com", "www.ravelry.com")) {
                    download.cookieFor(url)?.takeIf(String::isNotBlank)?.let { setRequestProperty("Cookie", it) }
                }
            }

        private suspend fun writeToTempFile(connection: HttpURLConnection): File {
            val directory = File(context.cacheDir, WEB_PDF_CACHE).apply { mkdirs() }
            val target = File.createTempFile("pattern-", ".pdf", directory)
            var completed = false
            try {
                connection.inputStream.use { input ->
                    PatternImageStagingFiles.openSpaceCheckedOutput(target).use { output ->
                        val buffer = ByteArray(BUFFER_BYTES)
                        var total = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_DOWNLOAD_BYTES) throw IOException("PDF is too large")
                            output.write(buffer, 0, read)
                        }
                    }
                }
                completed = true
                return target
            } finally {
                // Keskeytynyt tai liian suuri lataus ei jätä puolikasta tiedostoa välimuistiin.
                if (!completed && target.exists() && !target.delete()) target.deleteOnExit()
            }
        }

        private companion object {
            const val MAX_REDIRECTS = 5
            const val HTTP_LAST_REDIRECT = 399
            const val TOTAL_TIMEOUT_MILLIS = 120_000L
            const val TIMEOUT_MILLIS = 30_000
            const val BUFFER_BYTES = 64 * 1024

            // Neuleohjeet ovat muutamia megatavuja; raja estää selaimen kautta tulevan jättitiedoston.
            const val MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024
        }
    }

internal suspend fun connectPdfRoute(
    routes: List<Proxy>,
    current: AtomicReference<HttpURLConnection?>,
    open: (Proxy) -> HttpURLConnection,
): HttpURLConnection {
    var failure: IOException? = null
    for (route in routes) {
        coroutineContext.ensureActive()
        try {
            val connection = open(route)
            current.set(connection)
            coroutineContext.ensureActive()
            connection.connect()
            return connection
        } catch (error: IOException) {
            runCatching { current.getAndSet(null)?.disconnect() }
            coroutineContext.ensureActive()
            if (error is SSLException) throw error
            failure = error
        }
    }
    throw failure ?: IOException("No configured route for PDF download")
}
