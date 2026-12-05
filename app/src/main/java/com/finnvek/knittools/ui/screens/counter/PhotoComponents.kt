package com.finnvek.knittools.ui.screens.counter

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.domain.calculator.MainCounterCountSlot
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.mainCounterCountText
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.util.Date

@Composable
internal fun progressPhotoCaption(
    photo: ProgressPhoto,
    label: MainCounterLabelSlot?,
): String? =
    photo.note?.takeIf { it.isNotBlank() }
        ?: label?.takeIf { photo.rowNumber != 0 }?.let {
            mainCounterCountText(MainCounterCountSlot(photo.rowNumber, it.labelType, it.customLabel))
        }

@Composable
fun PhotoViewer(
    photo: ProgressPhoto,
    onDismiss: () -> Unit,
    onDelete: (ProgressPhoto) -> Unit,
    label: MainCounterLabelSlot?,
) {
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val dateFormat = rememberLocaleDateFormat("yMMMd", includeTime = true)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AdaptiveModalWindow()
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    // Täysin peittävä: 90 %:n peitolla alla näkyivät otsikko, alanavigaatio ja Ota kuva -pilleri.
                    .background(MaterialTheme.colorScheme.scrim)
                    .safeDrawingPadding(),
        ) {
            PhotoViewport(
                uri = photo.photoUri,
                description = stringResource(R.string.progress_photos),
                modifier = Modifier.fillMaxSize(),
            )

            // Yläpalkki: sulje + jakaa + poista
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .align(Alignment.TopStart),
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cancel),
                        tint = MaterialTheme.knitToolsColors.onPhotoScrim,
                    )
                }
                Row(modifier = Modifier.align(Alignment.TopEnd)) {
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.delete_photo),
                            tint = MaterialTheme.knitToolsColors.onPhotoScrim,
                        )
                    }
                    IconButton(
                        onClick = {
                            val contentUri = AppFileStorage.shareUriForAppOwnedFile(context, photo.photoUri.toUri())
                            if (contentUri == null) {
                                Toast.makeText(context, R.string.photo_share_failed, Toast.LENGTH_SHORT).show()
                                return@IconButton
                            }
                            val shareIntent =
                                Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, contentUri)
                                    clipData = ClipData.newUri(context.contentResolver, "photo", contentUri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            context.startActivity(Intent.createChooser(shareIntent, null))
                        },
                    ) {
                        Icon(
                            Icons.Filled.Share,
                            contentDescription = stringResource(R.string.share_photo),
                            tint = MaterialTheme.knitToolsColors.onPhotoScrim,
                        )
                    }
                }
            }

            // Alaosa: rivinumero + päivämäärä
            Column(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                progressPhotoCaption(photo, label)?.let { caption ->
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.knitToolsColors.onPhotoScrim,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = dateFormat.format(Date(photo.createdAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.knitToolsColors.onPhotoScrim.copy(alpha = 0.7f),
                )
            }
        }
    }

    if (showDeleteConfirm) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_photo_title),
            message = stringResource(R.string.delete_photo_confirm),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                onDelete(photo)
                showDeleteConfirm = false
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}
