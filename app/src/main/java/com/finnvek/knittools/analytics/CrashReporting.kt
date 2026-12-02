package com.finnvek.knittools.analytics

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import com.finnvek.knittools.App
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

internal val processCrashReporting = CrashReporting()

internal class CrashReporting {
    @Volatile
    var captureGeneration: String? = null
        private set
    private var initializedGeneration: String? = null
    private var client: FirebaseCrashlytics? = null

    /** Called serially by the application IO collector. The SDK owns a process-lifetime handler. */
    @SuppressLint("UseKtx") // Initialization requires the result of the synchronous preferences commit.
    suspend fun applyConsent(
        app: App,
        generation: String?,
    ) {
        try {
            if (initializedGeneration != null) {
                if (generation != initializedGeneration && captureGeneration != null) {
                    captureGeneration = null
                    client?.setCrashlyticsCollectionEnabled(false)
                } else if (generation == initializedGeneration && captureGeneration == null && client != null) {
                    // A transient unreadable preference can recover to the same grant. A new grant always has a new ID.
                    client?.setCrashlyticsCollectionEnabled(true)
                    captureGeneration = generation
                }
                return
            }
            if (generation == null) return
            val marker = app.getSharedPreferences("crash_reporting_storage", Context.MODE_PRIVATE)
            if (marker.getString("prepared_generation", null) != generation) {
                clearPreviousSessions(app.filesDir.toPath())
                if (!marker.edit().putString("prepared_generation", generation).commit()) return
            }
            if (app.preferencesManager
                    .get()
                    .privacyChoices
                    .first()
                    ?.crashGeneration != generation
            ) {
                return
            }
            // Once initialization starts this process must never tag another generation's work.
            initializedGeneration = generation
            captureGeneration = generation
            checkNotNull(FirebaseApp.initializeApp(app))
            client = FirebaseCrashlytics.getInstance().also { it.setCrashlyticsCollectionEnabled(true) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            captureGeneration = null
            Log.w("CrashReporting", "Could not start crash reporting")
        }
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
}
