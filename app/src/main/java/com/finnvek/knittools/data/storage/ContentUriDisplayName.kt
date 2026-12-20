package com.finnvek.knittools.data.storage

import android.content.ContentResolver
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException

/** Tiedoston näyttönimi content URI:sta, esim. "STEP_BY_STEP_SWEATER_V3.pdf"; null jos sitä ei ole. */
internal fun ContentResolver.displayNameOrNull(
    uri: Uri,
    cancellationSignal: CancellationSignal? = null,
): String? =
    try {
        val columns = arrayOf(OpenableColumns.DISPLAY_NAME)
        val result =
            if (cancellationSignal == null) {
                query(uri, columns, null, null, null)
            } else {
                query(uri, columns, null, null, null, cancellationSignal)
            }
        result?.use { cursor ->
            val columnIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (columnIndex >= 0 && cursor.moveToFirst()) {
                cursor.getString(columnIndex)?.takeIf(String::isNotBlank)
            } else {
                null
            }
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (cancelled: OperationCanceledException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
