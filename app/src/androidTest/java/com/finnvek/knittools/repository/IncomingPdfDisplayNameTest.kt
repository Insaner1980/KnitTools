package com.finnvek.knittools.repository

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.finnvek.knittools.App
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.remote.WebPdfDownloader
import com.finnvek.knittools.data.storage.writeTestPdf
import com.finnvek.knittools.ui.navigation.IncomingPdfOutcome
import com.finnvek.knittools.ui.navigation.IncomingPdfViewModel
import com.finnvek.knittools.ui.navigation.receiveFromIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IncomingPdfDisplayNameTest {
    @Test
    fun sharedProviderPdfSavesEditableDisplayNameInLibrary() =
        runBlocking {
            val app = ApplicationProvider.getApplicationContext<App>()
            check(app.packageName.endsWith(".activepolicytest"))
            val database = Room.inMemoryDatabaseBuilder(app, KnitToolsDatabase::class.java).build()
            val fixture = RoomCounterTestFixture(database, app)
            val source = File.createTempFile("qa-shared-pdf-", ".pdf", app.cacheDir)
            val store = ViewModelStore()
            val name = "QA-Alpha2-A13-annotated"
            val resolver = app.contentResolver
            var sharedUri: Uri? = null
            var pendingCopy: String? = null
            try {
                writeTestPdf(source, 100, 100, color = null)
                val values =
                    ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, "$name.pdf")
                        put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                val downloads = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val uri = checkNotNull(resolver.insert(downloads, values))
                sharedUri = uri
                checkNotNull(resolver.openOutputStream(uri)).use { output ->
                    source.inputStream().use { it.copyTo(output) }
                }
                val intent =
                    Intent(Intent.ACTION_SEND)
                        .setType("application/pdf")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val model =
                    withContext(Dispatchers.Main) {
                        IncomingPdfViewModel(
                            SavedStateHandle(),
                            app.patternDocumentStorage.get(),
                            fixture.counterRepository(),
                            fixture.savedPatternRepository,
                            app.proManager.get(),
                            WebPdfDownloader(app, Dispatchers.IO),
                            app,
                            Dispatchers.IO,
                            app.applicationScope,
                        ).also { store.put("incoming", it) }
                    }
                withContext(Dispatchers.Main) {
                    assertTrue(model.receiveFromIntent(intent, resolver, Dispatchers.IO))
                }
                val pdf = withTimeout(10_000) { model.pending.filterNotNull().first() }
                pendingCopy = pdf.localUri
                assertEquals(name, pdf.suggestedName)
                val editedName = "$name edited"
                withContext(Dispatchers.Main) { model.saveToLibrary(editedName) }
                val outcome = withTimeout(10_000) { model.outcomes.first() }
                val saved = database.savedPatternDao().getAllOnce().single()
                assertEquals(IncomingPdfOutcome.OpenSavedPattern(saved.id), outcome)
                assertEquals(editedName, saved.name)
                assertEquals(pdf.localUri, saved.localPdfUri)
            } finally {
                withContext(NonCancellable) {
                    try {
                        withContext(Dispatchers.Main) { store.clear() }
                        try {
                            val savedIds = database.savedPatternDao().getAllOnce().map { it.id }
                            fixture.savedPatternRepository.deleteByIds(savedIds)
                        } finally {
                            pendingCopy?.let { fixture.savedPatternRepository.deleteLocalPatternFileIfUnused(it) }
                        }
                    } finally {
                        try {
                            database.close()
                        } finally {
                            try {
                                sharedUri?.let { resolver.delete(it, null, null) }
                            } finally {
                                source.delete()
                            }
                        }
                    }
                }
            }
        }
}
