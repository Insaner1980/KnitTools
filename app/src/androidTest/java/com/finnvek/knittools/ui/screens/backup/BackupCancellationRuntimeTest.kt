package com.finnvek.knittools.ui.screens.backup

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.finnvek.knittools.R
import com.finnvek.knittools.data.backup.BackupError
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.repository.BackupRepository
import com.finnvek.knittools.repository.OnboardingStateRepository
import com.finnvek.knittools.repository.PatternFileReferenceCoordinator
import com.finnvek.knittools.repository.RoomCounterTestFixture
import com.finnvek.knittools.ui.theme.KnitToolsTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID

class BackupCancellationRuntimeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun cancelledPartialExportShowsGuidanceAndDeliberateRetryCanSucceed() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        check(app.packageName == "com.finnvek.knittools.activepolicytest")
        val root = File(app.cacheDir, "rw03b-backup-${UUID.randomUUID()}").apply { mkdirs() }
        val context = BackupTestContext(app, root)
        val db = Room.databaseBuilder(context, KnitToolsDatabase::class.java, File(root, "test.db").path).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val started = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        // Vienti hyväksyy vain tyhjän kohteen, joten uusi yritys valitsee oman tiedostonsa kuten järjestelmän valitsimessa.
        val partial = File(root, "destination.zip").apply { check(createNewFile()) }
        val retry = File(root, "destination-retry.zip").apply { check(createNewFile()) }
        var writes = 0
        var backs = 0
        val io =
            object : BackupProviderIo {
                override suspend fun read(
                    source: Uri,
                    target: File,
                    maxBytes: Long,
                    check: () -> Unit,
                ) = error("This test must never restore")

                override suspend fun write(
                    source: File,
                    destination: Uri,
                    maxBytes: Long,
                    check: () -> Unit,
                    onFirstWrite: () -> Unit,
                ) {
                    writes += 1
                    if (writes == 1) {
                        partial.writeBytes(
                            source.inputStream().use {
                                ByteArray(16).also { bytes ->
                                    java.io.DataInputStream(it).readFully(bytes)
                                }
                            },
                        )
                        started.complete(Unit)
                        try {
                            awaitCancellation()
                        } finally {
                            cancelled.complete(Unit)
                        }
                    } else {
                        source.copyTo(retry, overwrite = true)
                    }
                }
            }
        val repository =
            BackupRepository(
                context,
                db,
                PatternFileReferenceCoordinator(),
                RoomCounterTestFixture(db, context).yarnCardRepository,
                Dispatchers.IO,
                scope,
                io,
            )
        val onboardingStore =
            PreferenceDataStoreFactory.create(
                scope = scope,
            ) { File(root, "onboarding.preferences_pb") }
        val vm = BackupViewModel(repository, OnboardingStateRepository(onboardingStore))
        try {
            rule.setContent {
                val state by vm.state.collectAsState()
                KnitToolsTheme {
                    BackupContent(state, { backs += 1 }, { vm.export(Uri.fromFile(retry)) }, {}, {}, vm::cancel, {})
                }
            }
            rule.runOnUiThread { vm.export(Uri.fromFile(partial)) }
            runBlocking { withTimeout(10_000) { started.await() } }
            rule.onNodeWithContentDescription(app.getString(R.string.back)).performClick()
            rule.waitUntil(5_000) { vm.state.value.phase == BackupPhase.IDLE }
            rule.onNodeWithText(app.getString(R.string.backup_error_write)).assertIsDisplayed()
            assertEquals(BackupError.WRITE, vm.state.value.error)
            assertEquals(0, backs)
            runBlocking { withTimeout(5_000) { cancelled.await() } }
            assertEquals(16L, partial.length())
            rule.runOnUiThread { vm.cancel() }
            assertEquals(BackupError.WRITE, vm.state.value.error)
            rule.onNodeWithText(app.getString(R.string.backup_export)).performScrollTo().performClick()
            rule.waitUntil(10_000) { vm.state.value.phase == BackupPhase.EXPORTED }
            rule.onNodeWithText(app.getString(R.string.backup_error_write)).assertDoesNotExist()
            assertTrue(retry.length() > 16)
            assertEquals(2, writes)
        } finally {
            runBlocking {
                vm.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
                scope.coroutineContext[Job]?.cancelAndJoin()
            }
            db.close()
            check(root.canonicalPath.startsWith(app.cacheDir.canonicalPath + File.separator))
            root.deleteRecursively()
        }
    }
}
