@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.finnvek.knittools.analytics

import androidx.lifecycle.LifecycleOwner
import com.posthog.PostHogInterface
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PostHogAnalyticsConcurrencyTest {
    @get:Rule val temporary = TemporaryFolder()

    private val owner = mockk<LifecycleOwner>()
    private val scope = CoroutineScope(Dispatchers.IO)

    @Test
    fun `slow initialization does not block lifecycle and navigation callbacks`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val creations = AtomicInteger()
        val client = mockk<PostHogConsentClient>(relaxed = true)
        val analytics =
            analyticsWithBlockedInitialization(entered, release) {
                creations.incrementAndGet()
                client
            }
        val workers = Executors.newFixedThreadPool(2)
        try {
            val initializing = workers.submit { analytics.setEnabled(true) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            workers.submit { updateForegroundScreen(analytics) }.get(5, TimeUnit.SECONDS)
            workers.submit { analytics.setEnabled(true) }.get(5, TimeUnit.SECONDS)
            verify(exactly = 0) { client.capture(any(), any()) }
            release.countDown()
            initializing.get(5, TimeUnit.SECONDS)
            assertEquals(1, creations.get())
            verify(exactly = 1) { client.capture("app opened", any()) }
            verify(exactly = 1) {
                client.capture("\$screen", mapOf("\$screen_name" to "gauge", "\$geoip_disable" to true))
            }
            verify(exactly = 0) { client.capture("screen exited", any()) }
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun `slow SDK shutdown does not block callbacks and delivery is already retired`() {
        checkSlowRetirement(blockShutdown = true)
    }

    @Test
    fun `slow storage cleanup does not block callbacks and delivery is already retired`() {
        checkSlowRetirement(blockShutdown = false)
    }

    @Test
    fun `revocation during initialization returns promptly and rejects the unfinished client`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sdk = mockk<PostHogInterface>(relaxed = true)
        lateinit var gate: AnalyticsDeliveryGate
        val analytics =
            analyticsWithBlockedInitialization(entered, release) { deliveryGate ->
                gate = deliveryGate
                PostHogConsentClient(sdk, gate) {}
            }
        val workers = Executors.newFixedThreadPool(2)
        try {
            val initializing = workers.submit { analytics.setEnabled(true) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            workers.submit { analytics.setEnabled(false) }.get(5, TimeUnit.SECONDS)
            updateForegroundScreen(analytics)
            release.countDown()
            initializing.get(5, TimeUnit.SECONDS)
            assertTrue(gate.isRetired)
            verify(exactly = 1) { sdk.close() }
            verify(exactly = 0) { sdk.capture(any(), properties = any()) }
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun `new consent generation supersedes initialization and closes it before creating a fresh client`() {
        checkSupersededInitialization(revokeFirst = false, failFirst = false)
    }

    @Test
    fun `stored consent collector can revoke consent while the first client is starting`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val sdk = mockk<PostHogInterface>(relaxed = true)
        every { sdk.close() } answers { closed.countDown() }
        lateinit var gate: AnalyticsDeliveryGate
        val analytics =
            analyticsWithBlockedInitialization(entered, release) { deliveryGate ->
                gate = deliveryGate
                PostHogConsentClient(sdk, gate) {}
            }

        try {
            analytics.applyStoredConsent(true, "first")
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            analytics.applyStoredConsent(false, "second")
            updateForegroundScreen(analytics)
            release.countDown()
            assertTrue(closed.await(5, TimeUnit.SECONDS))
            assertTrue(gate.isRetired)
            verify(exactly = 0) { sdk.capture(any(), properties = any()) }
        } finally {
            release.countDown()
        }
    }

    @Test
    fun `revoking consent blocks SDK transport before initialization returns`() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val startupAttempts = AtomicInteger()
        val transported = AtomicInteger()
        val transport =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    transported.incrementAndGet()
                    Response
                        .Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("Recording transport")
                        .body("{}".toResponseBody())
                        .build()
                }.build()
        val factory =
            postHogClientFactory("test-token", AnalyticsQueueStorage(temporary.root), transport) { config ->
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                startupAttempts.incrementAndGet()
                val startupRequest = Request.Builder().url("https://analytics.invalid/config").build()
                requireNotNull(config.httpClient).newCall(startupRequest).execute().close()
                mockk<PostHogInterface>(relaxed = true)
            }
        val analytics = PostHogAnalytics(factory, scope, Dispatchers.IO)
        val workers = Executors.newFixedThreadPool(2)
        try {
            val initializing = workers.submit { analytics.setEnabled(true) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val revoking = workers.submit { analytics.setEnabled(false) }
            revoking.get(5, TimeUnit.SECONDS)
            release.countDown()
            initializing.get(5, TimeUnit.SECONDS)
            assertEquals(1, startupAttempts.get())
            assertEquals(0, transported.get())
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun `off-on with the same generation cannot publish the old initialization`() {
        checkSupersededInitialization(revokeFirst = true, failFirst = false)
    }

    @Test
    fun `superseded initialization failure cannot disable newer consent`() {
        checkSupersededInitialization(revokeFirst = true, failFirst = true)
    }

    private fun analyticsWithBlockedInitialization(
        entered: CountDownLatch,
        release: CountDownLatch,
        createClient: (AnalyticsDeliveryGate) -> PostHogConsentClient,
    ): PostHogAnalytics =
        PostHogAnalytics(
            PostHogClientFactory { gate ->
                val client = createClient(gate)
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                client
            },
            scope,
            Dispatchers.IO,
        )

    private fun checkSupersededInitialization(
        revokeFirst: Boolean,
        failFirst: Boolean,
    ) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val creations = AtomicInteger()
        val oldSdk = mockk<PostHogInterface>(relaxed = true)
        lateinit var oldGate: AnalyticsDeliveryGate
        val fresh = mockk<PostHogConsentClient>(relaxed = true)
        val analytics =
            PostHogAnalytics(
                PostHogClientFactory { gate ->
                    if (creations.incrementAndGet() == 1) {
                        oldGate = gate
                        entered.countDown()
                        check(release.await(10, TimeUnit.SECONDS))
                        if (failFirst) throw IllegalStateException("Synthetic initialization failure")
                        PostHogConsentClient(oldSdk, gate) {}
                    } else {
                        if (!failFirst) {
                            assertTrue(oldGate.isRetired)
                            verify(exactly = 1) { oldSdk.close() }
                        }
                        fresh
                    }
                },
                scope,
                Dispatchers.IO,
            )
        val workers = Executors.newFixedThreadPool(3)
        try {
            val initializing = workers.submit { analytics.setEnabled(true, "first") }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            if (revokeFirst) workers.submit { analytics.setEnabled(false, "first") }.get(5, TimeUnit.SECONDS)
            val oldRevision = analytics.consentRevision
            val enabling =
                workers.submit {
                    analytics.setEnabled(true, if (revokeFirst) "first" else "second")
                }
            awaitNewConsent(analytics, oldRevision)
            // The newer request is waiting for serialized SDK work, without owning the state monitor.
            workers.submit { updateForegroundScreen(analytics) }.get(2, TimeUnit.SECONDS)
            release.countDown()
            initializing.get(5, TimeUnit.SECONDS)
            enabling.get(5, TimeUnit.SECONDS)
            analytics.track(UsageEvent.PROJECT_CREATED)
            assertEquals(2, creations.get())
            verify(exactly = 0) { oldSdk.capture(any(), properties = any()) }
            verify(exactly = 1) { fresh.capture("app opened", any()) }
            verify(exactly = 1) { fresh.capture("project created", any()) }
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    private fun awaitNewConsent(
        analytics: PostHogAnalytics,
        oldRevision: Long,
    ) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (analytics.consentRevision == oldRevision && System.nanoTime() < deadline) {
            Thread.sleep(1)
        }
        assertEquals(oldRevision + 1L, analytics.consentRevision)
    }

    private fun checkSlowRetirement(blockShutdown: Boolean) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val sdk = mockk<PostHogInterface>(relaxed = true)
        lateinit var gate: AnalyticsDeliveryGate
        val block = {
            assertTrue(gate.isRetired)
            entered.countDown()
            check(release.await(10, TimeUnit.SECONDS))
        }
        if (blockShutdown) every { sdk.close() } answers { block() }
        val analytics =
            PostHogAnalytics(
                PostHogClientFactory { deliveryGate ->
                    gate = deliveryGate
                    PostHogConsentClient(sdk, gate) { if (!blockShutdown) block() }
                },
                scope,
                Dispatchers.IO,
            )
        val workers = Executors.newFixedThreadPool(2)
        try {
            analytics.setEnabled(true)
            assertFalse(gate.isRetired)
            val retiring = workers.submit { analytics.setEnabled(false) }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            workers.submit { updateForegroundScreen(analytics) }.get(5, TimeUnit.SECONDS)
            verify(exactly = 0) { sdk.capture(any(), properties = any()) }
            release.countDown()
            retiring.get(5, TimeUnit.SECONDS)
        } finally {
            release.countDown()
            workers.shutdownNow()
            assertTrue(workers.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    private fun updateForegroundScreen(analytics: PostHogAnalytics) {
        analytics.onStart(owner)
        analytics.screenViewed("counter")
        analytics.track(UsageEvent.PROJECT_CREATED)
        analytics.onStop(owner)
        analytics.screenViewed("gauge")
        analytics.onStart(owner)
    }
}
