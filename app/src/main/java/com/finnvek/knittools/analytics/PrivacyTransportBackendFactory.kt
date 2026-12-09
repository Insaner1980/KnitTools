package com.finnvek.knittools.analytics

import androidx.annotation.Keep
import com.finnvek.knittools.App
import com.finnvek.knittools.BuildConfig
import com.finnvek.knittools.data.datastore.crashTransportAdmission
import com.google.android.datatransport.cct.CctBackendFactory
import com.google.android.datatransport.runtime.EventInternal
import com.google.android.datatransport.runtime.backends.BackendFactory
import com.google.android.datatransport.runtime.backends.BackendRequest
import com.google.android.datatransport.runtime.backends.BackendResponse
import com.google.android.datatransport.runtime.backends.CreationContext
import com.google.android.datatransport.runtime.backends.TransportBackend
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import java.io.IOException

@Keep
class PrivacyTransportBackendFactory : BackendFactory {
    override fun create(context: CreationContext): TransportBackend =
        PrivacyTransportBackend(CctBackendFactory().create(context), { processCrashReporting.captureGeneration }) {
            // DataTransport calls send on its worker, including for jobs resumed before the first activity.
            if (BuildConfig.CRASH_REPORTING_ENABLED) {
                val app = context.applicationContext.applicationContext as App
                val choices =
                    app.preferencesManager
                        .get()
                        .privacyChoices
                        .first()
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
    private val committedGeneration: suspend () -> String?,
) : TransportBackend by delegate {
    override fun decorate(event: EventInternal): EventInternal {
        val decorated = delegate.decorate(event)
        if (event.transportName !in diagnosticSources) return decorated
        val generation = captureGeneration() ?: return decorated
        return decorated.toBuilder().addMetadata(GENERATION, generation).build()
    }

    override fun send(request: BackendRequest): BackendResponse {
        val candidates =
            request.events.mapNotNull { event ->
                when (event.transportName) {
                    TRANSPORT_METRICS -> {
                        null
                    }

                    in diagnosticSources -> {
                        val generation = event.get(GENERATION)
                        if (generation.isEmpty()) {
                            null
                        } else {
                            generation to
                                event.toBuilder().addMetadata(GENERATION, "").build()
                        }
                    }

                    else -> {
                        null to event
                    }
                }
            }
        val admitted =
            if (candidates.none { it.first != null }) {
                request.admit(candidates, granted = null)
            } else {
                try {
                    runBlocking {
                        crashTransportAdmission.withLock {
                            request.admit(candidates, committedGeneration())
                        }
                    }
                } catch (_: IOException) {
                    if (candidates.none { it.first == null }) return BackendResponse.transientError()
                    // DataTransport acknowledges the whole batch. Keep billing moving and drop diagnostics.
                    request.admit(candidates, granted = null)
                }
            }
        return admitted?.let(delegate::send) ?: BackendResponse.fatalError()
    }

    // Admission is ordered with the consent write; an admitted send may finish without holding the gate.
    private fun BackendRequest.admit(
        candidates: List<Pair<String?, EventInternal>>,
        granted: String?,
    ): BackendRequest? {
        val allowed =
            candidates.mapNotNull { (generation, event) ->
                event.takeIf { generation == null || generation == granted }
            }
        if (allowed.isEmpty()) return null
        return BackendRequest
            .builder()
            .setEvents(allowed)
            .setExtras(extras)
            .build()
    }

    private companion object {
        const val GENERATION = "knittools_crash_consent"
        const val TRANSPORT_METRICS = "GDT_CLIENT_METRICS"
        val diagnosticSources = setOf("FIREBASE_CRASHLYTICS_REPORT", "FIREBASE_APPQUALITY_SESSION")
    }
}
