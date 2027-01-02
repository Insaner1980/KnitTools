package com.finnvek.knittools.repository

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.Process
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.ProgressPhotoEntity
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.data.storage.ProgressPhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class AuditPart16ShareTest {
    @Test
    fun grantedReaderSurvivesUnlinkButNewReaderFailsAndSiblingRemainsPrivate() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            check(context.packageName.endsWith(".activepolicytest"))
            val testPackage = InstrumentationRegistry.getInstrumentation().context.packageName
            val database = Room.inMemoryDatabaseBuilder(context, KnitToolsDatabase::class.java).build()
            val root = File(context.filesDir, "progress_photos/16076").apply { mkdirs() }
            val outsideShareRoots = File.createTempFile("private-share-test-", ".pdf", context.filesDir)
            val replies = LinkedBlockingQueue<Intent>()
            val replyAction = context.packageName + ".AUDIT16." + UUID.randomUUID()
            val receiver =
                object : BroadcastReceiver() {
                    override fun onReceive(
                        context: Context,
                        intent: Intent,
                    ) {
                        replies.add(intent)
                    }
                }
            context.registerReceiver(receiver, IntentFilter(replyAction), Context.RECEIVER_EXPORTED)
            try {
                database.counterProjectDao().insert(CounterProjectEntity(id = 16076, name = "Synthetic share"))
                val source = File(root, "shared.jpg").apply { writeBytes(byteArrayOf(1, 3, 5, 7)) }
                val sibling = File(root, "private.jpg").apply { writeBytes(byteArrayOf(2, 4, 6, 8)) }
                val bytes = source.readBytes()
                database.progressPhotoDao().insert(
                    ProgressPhotoEntity(projectId = 16076, photoUri = source.toUri().toString(), rowNumber = 1),
                )
                val repository =
                    ProgressPhotoRepository(
                        database.progressPhotoDao(),
                        ProgressPhotoStorage(),
                        context,
                        Dispatchers.IO,
                        transactionRunner = RoomDatabaseTransactionRunner(database),
                    )
                val photo = repository.getPhotosForProject(16076).first().single()
                val uri = requireNotNull(AppFileStorage.shareUriForAppOwnedFile(context, source.toUri()))
                val other = AppFileStorage.fileProviderUri(context, sibling)
                assertThrows(IllegalArgumentException::class.java) {
                    AppFileStorage.shareUriForAppOwnedFile(context, outsideShareRoots.toUri())
                }

                fun launch(
                    hold: Boolean,
                    invalidStream: Bundle? = null,
                ): Intent {
                    context.startActivity(
                        Intent(Intent.ACTION_SEND).apply {
                            component =
                                ComponentName(testPackage, "com.finnvek.knittools.audit.AuditPart16ShareReceiver")
                            type = "image/jpeg"
                            if (invalidStream == null) {
                                putExtra(Intent.EXTRA_STREAM, uri)
                                assertEquals(uri, streamUri())
                            } else {
                                putExtras(invalidStream)
                            }
                            clipData = ClipData.newRawUri("Synthetic photo", uri)
                            // Start a fresh receiver even if the previous one replied before finishing.
                            flags =
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            putExtra("hold", hold)
                            putExtra("other", other.toString())
                            putExtra("replyAction", replyAction)
                            putExtra("owner", context.packageName)
                        },
                    )
                    return requireNotNull(replies.poll(15, TimeUnit.SECONDS))
                }
                // Keep the shared file readable so a missing file cannot mask an invalid stream.
                val invalidStreams =
                    listOf(
                        Bundle(),
                        Bundle().apply { putString(Intent.EXTRA_STREAM, "wrong") },
                        Bundle().apply { putParcelable(Intent.EXTRA_STREAM, other) },
                    )
                for (stream in invalidStreams) {
                    val invalid = launch(false, stream)
                    assertEquals("failed", invalid.getStringExtra("stage"))
                    assertNotEquals(uri, invalid.streamUri())
                    assertEquals("IllegalArgumentException", invalid.getStringExtra("failure"))
                }

                val opened = launch(true)
                assertEquals("opened", opened.getStringExtra("stage"))
                assertEquals(uri, opened.streamUri())
                val readerUid = opened.getIntExtra("uid", -1)
                assertTrue("Reader must provide its UID", readerUid >= 0)
                assertNotEquals(Process.myUid(), readerUid)
                repository.deletePhoto(photo)
                assertFalse(source.exists())
                context.sendBroadcast(Intent(testPackage + ".CONTINUE").setPackage(testPackage))
                val read = requireNotNull(replies.poll(15, TimeUnit.SECONDS))
                assertEquals("read", read.getStringExtra("stage"))
                assertArrayEquals(bytes, read.getByteArrayExtra("bytes"))
                assertTrue(read.getBooleanExtra("otherDenied", false))
                assertTrue(read.getBooleanExtra("writeDenied", false))
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                val missing = launch(false)
                assertEquals(uri, missing.streamUri())
                assertEquals("failed", missing.getStringExtra("stage"))
                assertEquals("FileNotFoundException", missing.getStringExtra("failure"))
                assertTrue(database.progressPhotoDao().getAllPhotosOnce().isEmpty())
                assertArrayEquals(byteArrayOf(2, 4, 6, 8), sibling.readBytes())
            } finally {
                context.unregisterReceiver(receiver)
                database.close()
                root.deleteRecursively()
                outsideShareRoots.delete()
            }
        }

    private fun Intent.streamUri(): Uri? = IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
}
