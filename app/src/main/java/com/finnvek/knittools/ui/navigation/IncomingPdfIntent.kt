package com.finnvek.knittools.ui.navigation

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import androidx.core.content.IntentCompat
import com.finnvek.knittools.data.backup.ContentResolverBackupProviderIo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

private const val MIME_TYPE_PDF = "application/pdf"

/**
 * Ladattu PDF-ohje avattiin tai jaettiin KnitToolsiin (esim. Ravelryn lataus). Palauttaa true,
 * kun intent oli PDF; intent tyhjennetään, jottei sama PDF tule uudelleen näkymän uudelleenluonnissa.
 */
suspend fun IncomingPdfViewModel.receiveFromIntent(
    intent: Intent?,
    contentResolver: ContentResolver,
    ioDispatcher: CoroutineDispatcher,
    isNewIntent: Boolean = false,
): Boolean {
    val uri = intent?.sharedPdfCandidateUri() ?: return false
    if (isNewIntent) pdfIntentConsumed = false
    if (intent.action == Intent.ACTION_VIEW && intent.type == null) {
        val resolvedType =
            withContext(ioDispatcher) {
                ContentResolverBackupProviderIo.readDocumentMetadata(uri, cancelQuery = {}) {
                    contentResolver.getType(uri)
                }
            }
        if (resolvedType != null && resolvedType != MIME_TYPE_PDF) return false
    }
    consumePdfIntent(uri, intent)
    return true
}

internal fun IncomingPdfViewModel.restoreInterruptedReceive(intent: Intent?): Boolean {
    val uri = interruptedSourceUri?.takeIf(Uri::isSharedContentUri) ?: return false
    pdfIntentConsumed = receiving.value
    if (interruptedFromPicker) {
        if (!receiving.value) receive(uri, fromPicker = true)
        return true
    }
    consumePdfIntent(uri, intent?.takeIf { it.sharedPdfCandidateUri() == uri })
    return true
}

private fun Intent.sharedPdfCandidateUri(): Uri? =
    when (action) {
        Intent.ACTION_VIEW -> {
            data?.takeIf { it.isSharedContentUri() && (type == null || type == MIME_TYPE_PDF) }
        }

        Intent.ACTION_SEND -> {
            if (type == MIME_TYPE_PDF) {
                try {
                    IntentCompat
                        .getParcelableExtra(
                            this,
                            Intent.EXTRA_STREAM,
                            Uri::class.java,
                        )?.takeIf(Uri::isSharedContentUri)
                } catch (_: BadParcelableException) {
                    null
                }
            } else {
                null
            }
        }

        else -> {
            null
        }
    }

private fun Uri.isSharedContentUri(): Boolean = scheme == ContentResolver.SCHEME_CONTENT && !authority.isNullOrBlank()

private fun IncomingPdfViewModel.consumePdfIntent(
    uri: Uri,
    intent: Intent?,
) {
    if (!pdfIntentConsumed) {
        pdfIntentConsumed = true
        receive(uri)
    }
    intent?.apply {
        action = Intent.ACTION_MAIN
        data = null
        type = null
        removeExtra(Intent.EXTRA_STREAM)
    }
}
