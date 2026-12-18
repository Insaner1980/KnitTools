package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.DocumentsContract
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentExportDestinationTest {
    @Test
    fun `a plain file is not a picker destination`() {
        val destination = mockk<Uri>()
        every { destination.scheme } returns ContentResolver.SCHEME_FILE

        assertFalse(destination.isWritableExportDocument(mockk()))
    }

    @Test
    fun `a document requires its own write grant`() {
        val context = mockk<Context>()
        val destination = mockk<Uri>()
        every { destination.scheme } returns ContentResolver.SCHEME_CONTENT
        mockkStatic(DocumentsContract::class, Process::class)
        try {
            every { DocumentsContract.isDocumentUri(context, destination) } returns false
            assertFalse(destination.isWritableExportDocument(context))

            every { DocumentsContract.isDocumentUri(context, destination) } returns true
            every { Process.myPid() } returns 123
            every { Process.myUid() } returns 10_123
            every {
                context.checkUriPermission(destination, 123, 10_123, Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } returns PackageManager.PERMISSION_DENIED andThen PackageManager.PERMISSION_GRANTED

            assertFalse(destination.isWritableExportDocument(context))
            assertTrue(destination.isWritableExportDocument(context))
        } finally {
            unmockkStatic(DocumentsContract::class, Process::class)
        }
    }
}
