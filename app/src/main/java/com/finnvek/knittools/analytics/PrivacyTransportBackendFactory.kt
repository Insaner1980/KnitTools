package com.finnvek.knittools.analytics

import androidx.annotation.Keep
import com.finnvek.knittools.App
import com.finnvek.knittools.BuildConfig
import com.google.android.datatransport.cct.CctBackendFactory
import com.google.android.datatransport.runtime.EventInternal
import com.google.android.datatransport.runtime.backends.BackendFactory
import com.google.android.datatransport.runtime.backends.BackendRequest
import com.google.android.datatransport.runtime.backends.BackendResponse
import com.google.android.datatransport.runtime.backends.CreationContext
import com.google.android.datatransport.runtime.backends.TransportBackend
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.IOException

@Keep
class PrivacyTransportBackendFactory : BackendFactory {
    override fun create(context: CreationContext): TransportBackend =
        PrivacyTransportBackend(CctBackendFactory().create(context), { processCrashReporting.captureGeneration }) {
            // DataTransport calls send on its worker, including for jobs resumed before the first activity.
            if (BuildConfig.CRASH_REPORTING_ENABLED) {
                val app = context.applicationContext.applicationContext as App
                val choices =
                    runBlocking {
                        app.preferencesManager
                            .get()
                            .privacyChoices
                            .first()
                    }
                if (choices == null) throw IOException("Crash consent is temporarily unreadable")
                choices.crashGeneration
            } else {
                null
            }
        }
}

internal class PrivacyTransportBackend(
    private val delegate: TransportBackend,
    private val captureGeneration: () -> String?,
    private val committedGeneration: () -> String?,
) : TransportBackend by delegate {
    override fun decorate(event: EventInternal): EventInternal {
        val decorated = delegate.decorate(event)
        if (event.transportName !in diagnosticSources) return decorated
        val generation = captureGeneration() ?: return decorated
        return decorated.toBuilder().addMetadata(GENERATION, generation).build()
    }

    override fun send(request: BackendRequest): BackendResponse {
        val events = request.events
        if (events.none { it.transportName in diagnosticSources || it.transportName == TRANSPORT_METRICS }) {
            return delegate.send(request)
        }
        val granted =
            try {
                if (events.any { it.transportName in diagnosticSources && it.get(GENERATION).isNotEmpty() }) {
                    committedGeneration()
                } else {
                    null
                }
            } catch (_: IOException) {
                return BackendResponse.transientError()
            }
        val allowed =
            events.mapNotNull { event ->
                when (event.transportName) {
                    TRANSPORT_METRICS -> {
                        null
                    }

                    in diagnosticSources -> {
                        if (granted != null && granted == event.get(GENERATION)) {
                            event.toBuilder().addMetadata(GENERATION, "").build()
                        } else {
                            null
                        }
                    }

                    else -> {
                        event
                    }
                }
            }
        if (allowed.isEmpty()) return BackendResponse.fatalError()
        return delegate.send(
            BackendRequest
                .builder()
                .setEvents(allowed)
                .setExtras(request.extras)
                .build(),
        )
    }

    private companion object {
        const val GENERATION = "knittools_crash_consent"
        const val TRANSPORT_METRICS = "GDT_CLIENT_METRICS"
        val diagnosticSources = setOf("FIREBASE_CRASHLYTICS_REPORT", "FIREBASE_APPQUALITY_SESSION")
    }
}
