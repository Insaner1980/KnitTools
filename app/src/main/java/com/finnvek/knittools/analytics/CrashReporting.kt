package com.finnvek.knittools.analytics

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.finnvek.knittools.App
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

internal val processCrashReporting = CrashReporting()

internal class CrashReporting {
    @Volatile
    var captureGeneration: String? = null
        private set

    @Volatile
    internal var appliedConsentGeneration: String? = null
        private set
    private var initializedGeneration: String? = null
    private var preparedGenerationAwaitingCommit: String? = null
    private var client: FirebaseCrashlytics? = null
    private var collectionMayBeEnabled = false

    suspend fun observeConsent(app: App) =
        withContext(app.ioDispatcher) {
            app.preferencesManager
                .get()
                .privacyChoices
                .map { it?.crashGeneration }
                .distinctUntilChanged()
                .collectLatest { generation ->
                    applyConsent(app, generation)
                    appliedConsentGeneration = generation
                }
        }

    /** Called serially by the application IO collector. The SDK owns a process-lifetime handler. */
    suspend fun applyConsent(
        app: App,
        generation: String?,
    ) {
        if (initializedGeneration != null && initializedGeneration != generation) {
            disableCollection()
            return
        }
        if (generation == null || captureGeneration == generation) return

        repeat(SETUP_ATTEMPTS) { attempt ->
            try {
                enableIfGranted(app, generation)
                return
            } catch (cancelled: CancellationException) {
                captureGeneration = null
                throw cancelled
            } catch (_: Exception) {
                captureGeneration = null
                if (attempt + 1 == SETUP_ATTEMPTS) {
                    Log.w("CrashReporting", "Could not start crash reporting")
                } else {
                    delay(100L shl attempt)
                }
            }
        }
    }

    private suspend fun enableIfGranted(
        app: App,
        generation: String,
    ) {
        if (committedGeneration(app) != generation) return
        if (initializedGeneration == null) {
            prepareStorage(app, generation)
            if (committedGeneration(app) != generation) return
            // Once initialization starts this process must never tag another generation's work.
            initializedGeneration = generation
        }
        captureGeneration = generation
        val sdk = client ?: initializeClient(app)
        collectionMayBeEnabled = true
        sdk.setCrashlyticsCollectionEnabled(true)
        try {
            val exit = previousCameraExit(app, generation) ?: return
            if (committedGeneration(app) == generation) sdk.recordException(exit)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // Optional exit history must not affect regular crash collection.
        }
    }

    @SuppressLint("UseKtx") // Initialization requires the result of the synchronous preferences commit.
    private fun prepareStorage(
        app: App,
        generation: String,
    ) {
        val marker = app.getSharedPreferences("crash_reporting_storage", Context.MODE_PRIVATE)
        if (preparedGenerationAwaitingCommit != generation) {
            if (marker.getString("prepared_generation", null) == generation) return
            clearPreviousSessions(app.filesDir.toPath())
            preparedGenerationAwaitingCommit = generation
        }
        if (!marker.edit().putString("prepared_generation", generation).commit()) {
            throw IOException("Could not save crash storage preparation")
        }
        preparedGenerationAwaitingCommit = null
    }

    private suspend fun committedGeneration(app: App): String? =
        app.preferencesManager
            .get()
            .privacyChoices
            .first()
            ?.crashGeneration

    private suspend fun disableCollection() {
        captureGeneration = null
        var retryDelay = INITIAL_DISABLE_RETRY_MS
        while (collectionMayBeEnabled) {
            try {
                checkNotNull(client).setCrashlyticsCollectionEnabled(false)
                collectionMayBeEnabled = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (retryDelay == INITIAL_DISABLE_RETRY_MS) {
                    Log.w("CrashReporting", "Could not disable crash reporting, will retry")
                }
                delay(retryDelay)
                retryDelay = (retryDelay * 2).coerceAtMost(MAX_DISABLE_RETRY_MS)
            }
        }
    }

    private fun initializeClient(app: App): FirebaseCrashlytics {
        checkNotNull(FirebaseApp.initializeApp(app))
        return FirebaseCrashlytics.getInstance().also { client = it }
    }

    // Crashlytics 21.1.0 and Sessions 4.0.2 can finalize previous runs at initialization.
    // Clear only their private session stores, before Firebase has ever run in this process.
    internal fun clearPreviousSessions(files: Path) {
        val dataStore = files.resolve("datastore")
        if (Files.isSymbolicLink(dataStore)) throw IOException("Invalid private storage")
        for (path in listOf(
            files.resolve(".crashlytics.v3"),
            files.resolve(".com.google.firebase.crashlytics.files.v1"),
            dataStore.resolve("firebaseSessions"),
        )) {
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) continue
            Files.walk(path).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    private companion object {
        const val SETUP_ATTEMPTS = 3
        const val INITIAL_DISABLE_RETRY_MS = 100L
        const val MAX_DISABLE_RETRY_MS = 60_000L
    }
}
