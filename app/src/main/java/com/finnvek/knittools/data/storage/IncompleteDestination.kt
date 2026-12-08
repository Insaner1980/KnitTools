package com.finnvek.knittools.data.storage

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Käyttäjän valitsema vientikohde (CreateDocument) luodaan tyhjänä ennen kirjoitusta. Jos vienti
 * epäonnistuu, tyhjänä luotu kohde poistetaan, jottei kansioon jää rikkinäistä tiedostoa.
 * Valmiiksi sisältöä sisältävään kohteeseen ei kosketa ennen kuin kirjoitus on alkanut.
 */
internal object IncompleteDestination {
    suspend fun writeWithCleanup(
        context: Context,
        destination: Uri,
        write: suspend () -> Unit,
    ) {
        val initiallyEmpty = isEmpty(context, destination)
        val result = runCatching { write() }
        val failure = result.exceptionOrNull()
        if (initiallyEmpty && failure is Exception) {
            val cleanupFailure =
                withContext(NonCancellable) {
                    runCatching { deleteBounded(context, destination) }.exceptionOrNull()
                }
            if (cleanupFailure != null && cleanupFailure !== failure) failure.addSuppressed(cleanupFailure)
        }
        result.getOrThrow()
    }

    suspend fun isEmpty(
        context: Context,
        destination: Uri,
    ): Boolean =
        when (destination.scheme) {
            "file" -> {
                destination.path?.let(::File)?.let { it.isFile && it.length() == 0L } == true
            }

            "content" -> {
                val signal = CancellationSignal()
                ContentResolverBackupProviderIo.readOptionalMetadata(signal::cancel) {
                    context.contentResolver
                        .query(destination, arrayOf(OpenableColumns.SIZE), null, null, null, signal)
                        ?.use { cursor ->
                            cursor.moveToFirst() &&
                                cursor.getType(0) == Cursor.FIELD_TYPE_INTEGER && cursor.getLong(0) == 0L
                        }
                } == true
            }

            else -> {
                false
            }
        }

    /** Heittää virheen, jos poisto epäonnistuu; kaikki palveluntarjoajat eivät salli poistoa. */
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

    suspend fun deleteQuietly(
        context: Context,
        destination: Uri,
    ) {
        runCatching { deleteBounded(context, destination) }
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
