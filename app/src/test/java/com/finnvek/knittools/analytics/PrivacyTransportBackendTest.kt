package com.finnvek.knittools.analytics

import com.finnvek.knittools.data.datastore.crashTransportAdmission
import com.google.android.datatransport.Encoding
import com.google.android.datatransport.runtime.EncodedPayload
import com.google.android.datatransport.runtime.EventInternal
import com.google.android.datatransport.runtime.backends.BackendRequest
import com.google.android.datatransport.runtime.backends.BackendResponse
import com.google.android.datatransport.runtime.backends.TransportBackend
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PrivacyTransportBackendTest {
    private val delegate = mockk<TransportBackend>()
    private var captured: String? = null
    private var granted: String? = null
    private val backend = PrivacyTransportBackend(delegate, { captured }) { granted }

    private fun request(vararg sources: String): BackendRequest {
        val events =
            sources.map {
                EventInternal
                    .builder()
                    .setTransportName(it)
                    .setEncodedPayload(EncodedPayload(Encoding.of("proto"), byteArrayOf(1)))
                    .setEventMillis(1L)
                    .setUptimeMillis(1L)
                    .build()
            }
        return BackendRequest
            .builder()
            .setEvents(events)
            .setExtras(byteArrayOf(7))
            .build()
    }

    @Test fun `old diagnostics and transport health records never reach the sender`() {
        val result =
            backend.send(
                request("FIREBASE_CRASHLYTICS_REPORT", "FIREBASE_APPQUALITY_SESSION", "GDT_CLIENT_METRICS"),
            )
        assertEquals(BackendResponse.Status.FATAL_ERROR, result.status)
        verify(exactly = 0) { delegate.send(any()) }
    }

    @Test fun `a mixed restored batch retains the billing event and destination`() {
        val sent = slot<BackendRequest>()
        every { delegate.send(capture(sent)) } returns BackendResponse.transientError()
        val mixed = request("FIREBASE_APPQUALITY_SESSION", "PLAY_BILLING_LIBRARY", "GDT_CLIENT_METRICS")
        assertEquals(BackendResponse.Status.TRANSIENT_ERROR, backend.send(mixed).status)
        assertArrayEquals(mixed.extras, sent.captured.extras)
        assertEquals(listOf("PLAY_BILLING_LIBRARY"), sent.captured.events.map { it.transportName })
    }

    @Test fun `an unreadable consent record retains stamped reports for a retry`() {
        every { delegate.decorate(any()) } answers { firstArg() }
        var readable = false
        val unavailable =
            PrivacyTransportBackend(delegate, { "original" }) {
                if (readable) "original" else throw java.io.IOException()
            }
        val batch = request("FIREBASE_CRASHLYTICS_REPORT")
        val stamped = BackendRequest.builder().setEvents(batch.events.map(unavailable::decorate)).build()
        assertEquals(BackendResponse.Status.TRANSIENT_ERROR, unavailable.send(stamped).status)
        verify(exactly = 0) { delegate.send(any()) }
        readable = true
        every { delegate.send(any()) } returns BackendResponse.ok(0L, null)
        assertEquals(BackendResponse.Status.OK, unavailable.send(stamped).status)
        verify(exactly = 1) { delegate.send(any()) }
    }

    @Test fun unreadableConsentDropsDiagnosticsFromAMixedBatchAndDeliversBillingOnce() {
        every { delegate.decorate(any()) } answers { firstArg() }
        val unavailable = PrivacyTransportBackend(delegate, { "original" }) { throw java.io.IOException() }
        val sent = slot<BackendRequest>()
        every { delegate.send(capture(sent)) } returns BackendResponse.ok(0L, null)
        val mixed = request("FIREBASE_CRASHLYTICS_REPORT", "PLAY_BILLING_LIBRARY")
        val stamped =
            BackendRequest
                .builder()
                .setEvents(mixed.events.map(unavailable::decorate))
                .setExtras(mixed.extras)
                .build()

        assertEquals(BackendResponse.Status.OK, unavailable.send(stamped).status)
        assertEquals(listOf("PLAY_BILLING_LIBRARY"), sent.captured.events.map { it.transportName })
        verify(exactly = 1) { delegate.send(any()) }
    }

    @Test fun revocationWhilePreparingEventsDropsDiagnosticsAndKeepsBilling() {
        every { delegate.decorate(any()) } answers { firstArg() }
        captured = "first"
        granted = "first"
        val events = request("FIREBASE_CRASHLYTICS_REPORT", "PLAY_BILLING_LIBRARY").events.map(backend::decorate)
        val pending =
            BackendRequest
                .builder()
                .setEvents(
                    sequence {
                        yieldAll(events)
                        granted = null
                    }.asIterable(),
                ).build()
        val sent = slot<BackendRequest>()
        every { delegate.send(capture(sent)) } returns BackendResponse.ok(0L, null)
        assertEquals(BackendResponse.Status.OK, backend.send(pending).status)
        assertEquals(listOf("PLAY_BILLING_LIBRARY"), sent.captured.events.map { it.transportName })
    }

    @Test fun currentConsentIsRequiredAtAdmissionWithoutBlockingBilling() =
        runBlocking {
            every { delegate.decorate(any()) } answers { firstArg() }
            every { delegate.send(any()) } returns BackendResponse.ok(0L, null)
            captured = "first"
            granted = "first"
            val candidatesPrepared = CompletableDeferred<Unit>()
            val stamped = request("FIREBASE_CRASHLYTICS_REPORT").events.map(backend::decorate)
            val diagnostics =
                BackendRequest
                    .builder()
                    .setEvents(
                        sequence {
                            yieldAll(stamped)
                            candidatesPrepared.complete(Unit)
                        }.asIterable(),
                    ).build()

            val pending =
                crashTransportAdmission.withLock {
                    val awaitingAdmission = async(Dispatchers.IO) { backend.send(diagnostics) }
                    val billing = async(Dispatchers.IO) { backend.send(request("PLAY_BILLING_LIBRARY")) }
                    withTimeout(5_000) {
                        candidatesPrepared.await()
                        assertEquals(BackendResponse.Status.OK, billing.await().status)
                    }
                    assertFalse(awaitingAdmission.isCompleted)
                    granted = null
                    awaitingAdmission
                }

            assertEquals(BackendResponse.Status.FATAL_ERROR, withTimeout(5_000) { pending.await() }.status)
            verify(exactly = 1) { delegate.send(any()) }
        }

    @Test fun `only diagnostic events decorated during the current grant reach the receiver`() {
        every { delegate.decorate(any()) } answers { firstArg() }
        val sent = slot<BackendRequest>()
        every { delegate.send(capture(sent)) } returns BackendResponse.ok(0, null)
        val original = request("FIREBASE_CRASHLYTICS_REPORT", "FIREBASE_APPQUALITY_SESSION")
        captured = "first"
        val pending = BackendRequest.builder().setEvents(original.events.map(backend::decorate)).build()
        granted = "first"
        assertEquals(BackendResponse.Status.OK, backend.send(pending).status)
        assertEquals(original.events.map { it.transportName }, sent.captured.events.map { it.transportName })
        org.junit.Assert.assertTrue(sent.captured.events.none { "first" in it.metadata.values })
        granted = null
        assertEquals(BackendResponse.Status.FATAL_ERROR, backend.send(pending).status)
        granted = "second"
        assertEquals(BackendResponse.Status.FATAL_ERROR, backend.send(pending).status)
        assertEquals(BackendResponse.Status.FATAL_ERROR, backend.send(original).status)
        verify(exactly = 1) { delegate.send(any()) }
    }
}
