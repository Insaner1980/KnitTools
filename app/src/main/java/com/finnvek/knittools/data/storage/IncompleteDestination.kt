package com.finnvek.knittools.data.storage

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.finnvek.knittools.data.backup.BackupProviderIo
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import com.finnvek.knittools.data.backup.ProviderNoProgressException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

internal object IncompleteDestination {
    class Transfer(
        private val context: Context,
        private val destination: Uri,
        private val requireNewDocument: Boolean,
    ) {
        var initiallyEmpty: Boolean? = null
            private set

        @Volatile
        var writingEmptyDestination: Boolean? = null
            private set

        suspend fun prepare() {
            initiallyEmpty =
                when (destination.scheme) {
                    "content" -> providerSize(context, destination)?.let { it == 0L }
                    else -> isEmpty(context, destination)
                }
        }

        private suspend fun verifyEmptyBeforeWrite(): Boolean {
            val empty =
                if (destination.scheme == "content") {
                    val size =
                        providerSize(context, destination) ?: throw IOException("Cannot verify export destination")
                    size == 0L && initiallyEmpty != false
                } else {
                    initiallyEmpty == true && isEmpty(context, destination)
                }
            if (!empty && (requireNewDocument || initiallyEmpty == true)) {
                throw IOException("Export destination changed or is not empty")
            }
            return empty
        }

        suspend fun copy(
            provider: BackupProviderIo,
            source: File,
            maxBytes: Long,
            check: () -> Unit = {},
        ) {
            val empty = verifyEmptyBeforeWrite()
            try {
                provider.write(source, destination, maxBytes, check) {
                    writingEmptyDestination = empty
                }
            } catch (failure: ProviderNoProgressException) {
                // A stalled "wt" open can truncate an existing document before returning a descriptor.
                if (!empty) writingEmptyDestination = false
                throw failure
            }
        }
    }

    suspend fun writeWithCleanup(
        context: Context,
        destination: Uri,
        requireNewDocument: Boolean = false,
        write: suspend (Transfer) -> Unit,
    ) {
        val transfer = Transfer(context, destination, requireNewDocument)
        val failure =
            runCatching {
                transfer.prepare()
                write(transfer)
            }.exceptionOrNull() ?: return
        if (transfer.writingEmptyDestination == false) {
            failure.addSuppressed(IOException("Incomplete export may remain at the selected destination"))
        }
        if (transfer.initiallyEmpty != false && failure is Exception) {
            val cleanupFailure =
                withContext(NonCancellable) {
                    runCatching {
                        // Tiedoston käyttöoikeus ei anna yksinoikeutta keskeneräiseen varmuuskopioon.
                        val sharedBackup = requireNewDocument && destination.scheme == "content"
                        if (transfer.writingEmptyDestination == true && !sharedBackup) {
                            deleteBounded(context, destination)
                        } else {
                            deleteUnwritten(context, destination)
                        }
                    }.exceptionOrNull()
                }
            if (cleanupFailure != null && cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
        throw failure
    }

    suspend fun isEmpty(
        context: Context,
        destination: Uri,
    ): Boolean =
        when (destination.scheme) {
            "file" -> destination.path?.let(::File)?.let { it.isFile && it.length() == 0L } == true
            "content" -> providerSize(context, destination) == 0L
            else -> false
        }

    private suspend fun providerSize(
        context: Context,
        destination: Uri,
    ): Long? {
        val signal = CancellationSignal()
        val resolver = context.contentResolver
        val size =
            ContentResolverBackupProviderIo.readOptionalMetadata(signal::cancel) {
                resolver.query(destination, arrayOf(OpenableColumns.SIZE), null, null, null, signal)?.use { cursor ->
                    if (cursor.moveToFirst() &&
                        cursor.getType(0) == Cursor.FIELD_TYPE_INTEGER
                    ) {
                        cursor.getLong(0)
                    } else {
                        null
                    }
                }
            }
        if (size != null && size >= 0L) return size
        val statSignal = CancellationSignal()
        return ContentResolverBackupProviderIo.readDocumentMetadata(destination, statSignal::cancel) {
            resolver.openFileDescriptor(destination, "r", statSignal)?.use { it.statSize.takeIf { size -> size >= 0L } }
        }
    }

    private fun delete(
        context: Context,
        destination: Uri,
    ) {
        val resolver = context.contentResolver
        val failureMessage =
            when {
                destination.scheme == "file" -> {
                    val partialFile = destination.path?.let(::File) ?: return
                    if (partialFile.delete() || !partialFile.exists()) {
                        null
                    } else {
                        "Could not remove incomplete destination"
                    }
                }

                DocumentsContract.isDocumentUri(context, destination) -> {
                    if (DocumentsContract.deleteDocument(resolver, destination)) {
                        null
                    } else {
                        "Document provider did not remove the incomplete destination"
                    }
                }

                else -> {
                    if (resolver.delete(destination, null, null) != 0) {
                        null
                    } else {
                        "Content provider did not remove the incomplete destination"
                    }
                }
            }
        if (failureMessage != null) throw IOException(failureMessage)
    }

    suspend fun deleteUnwritten(
        context: Context,
        destination: Uri,
    ) {
        if (destination.scheme == "file") {
            if (isEmpty(context, destination)) deleteBounded(context, destination)
            return
        }
        // A document grant alone is not proof of ownership. Never use an unconditional provider delete here.
        val removed =
            ContentResolverBackupProviderIo.runProviderCleanup {
                val media =
                    if (destination.authority == MediaStore.AUTHORITY) {
                        destination
                    } else {
                        MediaStore.getMediaUri(context, destination)
                    }
                media != null && deleteOwnedEmptyMedia(context, media)
            }
        if (removed != true) throw IOException("Could not confirm removal of empty export destination")
    }

    private fun deleteOwnedEmptyMedia(
        context: Context,
        media: Uri,
    ): Boolean {
        val id = media.lastPathSegment?.toLongOrNull() ?: return false
        if (media.authority != MediaStore.AUTHORITY || id <= 0L) return false
        val resolver = context.contentResolver
        if (resolver.openFileDescriptor(media, "r")?.use { it.statSize } != 0L) return false
        val condition =
            "${MediaStore.MediaColumns._ID} = ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ? " +
                "AND ${MediaStore.MediaColumns.SIZE} = 0"
        return resolver.delete(media, condition, arrayOf(id.toString(), context.packageName)) == 1
    }

    private suspend fun deleteBounded(
        context: Context,
        destination: Uri,
    ) {
        if (destination.scheme == "file") {
            delete(context, destination)
        } else {
            val result =
                ContentResolverBackupProviderIo.runProviderCleanup {
                    runCatching { delete(context, destination) }
                } ?: throw IOException("Could not confirm removal of incomplete destination")
            result.getOrThrow()
        }
    }
}
