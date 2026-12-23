package com.finnvek.knittools.ui.screens.pattern

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.MainActivity
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.PatternPdfDestination
import com.finnvek.knittools.di.AppDispatchers
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.SheetContentColumn
import com.finnvek.knittools.ui.components.SheetOptionRow
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PatternExportSheet(
    filename: String,
    onSelect: (PatternPdfDestination?) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val message = stringResource(R.string.pattern_annotation_export_saved)
    val onSaved: () -> Unit = {
        app.mainExecutor.execute { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
    }
    val volumes by
        produceState<Map<String, String>>(emptyMap(), context) {
            value =
                withContext(AppDispatchers.IO) {
                    runCatching { PatternPdfDestination.additionalVolumes(context) }.getOrDefault(emptyMap())
                }
        }
    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = { onSelect(null) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SheetContentColumn {
            SheetTitle(text = stringResource(R.string.pattern_annotation_export_pdf))
            val download = stringResource(R.string.pattern_annotation_export_download)
            SheetOptionRow(
                title = download,
                onClick = { onSelect(PatternPdfDestination(filename, share = false, onSaved = onSaved)) },
            )
            volumes.forEach { (volume, label) ->
                SheetOptionRow(
                    title = label,
                    body = download,
                    onClick = {
                        onSelect(PatternPdfDestination(filename, share = false, volume = volume, onSaved = onSaved))
                    },
                )
            }
            SheetOptionRow(
                title = stringResource(R.string.pattern_annotation_export_share),
                onClick = { onSelect(PatternPdfDestination(filename, share = true)) },
            )
            CancelButton(onClick = { onSelect(null) }, modifier = Modifier.align(Alignment.End))
        }
    }
}

internal fun patternPdfChooser(
    context: Context,
    uri: Uri,
): Intent {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    return Intent.createChooser(send, null).apply {
        putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
    }
}
