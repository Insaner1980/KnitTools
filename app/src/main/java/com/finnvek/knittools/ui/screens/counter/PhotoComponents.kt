package com.finnvek.knittools.ui.screens.counter

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import com.finnvek.knittools.R
import com.finnvek.knittools.data.storage.AppFileStorage
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.rememberCurrentLocale
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.text.NumberFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
internal fun progressPhotoCaption(photo: ProgressPhoto): String? = photo.caption ?: progressPhotoRecordedCount(photo)

internal val ProgressPhoto.caption: String?
    get() = note?.takeIf { it.isNotBlank() }

@Composable
internal fun progressPhotoRecordedCount(photo: ProgressPhoto): String? {
    val recordedCount = photo.recordedCount ?: return null
    val locale = rememberCurrentLocale()
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    return stringResource(R.string.photo_count_label_format, numbers.format(recordedCount))
}

internal fun photoCaptionPreview(
    caption: String,
    visibleEnd: Int,
): String {
    if (visibleEnd >= caption.length) return caption
    val visible = caption.take(visibleEnd)
    val words = if (caption[visibleEnd].isWhitespace()) visible else visible.dropLastWhile { !it.isWhitespace() }
    // Keep native ellipsis for a single word wider than the entire preview.
    return if (words.isBlank()) caption else words.trimEnd() + "…"
}

@Composable
internal fun ProgressPhotoCardDetails(
    photo: ProgressPhoto,
    projectName: String?,
    headerHeight: Dp,
    stack: Boolean,
) {
    val dateFormat = rememberLocaleDateFormat("MMMd")

    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Column(Modifier.heightIn(min = headerHeight)) {
            if (projectName != null) {
                Text(
                    text = projectName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.knitToolsColors.primaryReadable,
                )
            }
            photo.caption?.let { caption ->
                BoxWithConstraints {
                    val style = MaterialTheme.typography.bodyLarge
                    val layout =
                        rememberTextMeasurer().measure(
                            text = caption,
                            style = style,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            constraints = constraints,
                        )
                    val lastLine = layout.lineCount - 1
                    val preview =
                        if (layout.isLineEllipsized(lastLine)) {
                            photoCaptionPreview(caption, layout.getLineEnd(lastLine, visibleEnd = true))
                        } else {
                            caption
                        }
                    Text(
                        text = preview,
                        modifier = Modifier.semantics { text = AnnotatedString(caption) },
                        style = style,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        ProgressPhotoReadingAndDate(
            count = progressPhotoRecordedCount(photo),
            date = dateFormat.format(Date(photo.createdAt)),
            countColor = MaterialTheme.colorScheme.onSurface,
            dateColor = MaterialTheme.colorScheme.onSurfaceVariant,
            stack = stack,
        )
    }
}

@Composable
internal fun readingFits(
    measurer: TextMeasurer,
    count: String,
    date: String,
    width: Int,
): Boolean {
    val body = MaterialTheme.typography.bodyLarge
    val countStyle = body.copy(fontWeight = FontWeight.SemiBold)
    val gap = with(LocalDensity.current) { ComponentDimens.CompactSpacing.roundToPx() }
    return measurer.measure(count, countStyle, softWrap = false).size.width +
        measurer.measure("·", body).size.width +
        measurer.measure(date, body, softWrap = false).size.width +
        gap * 2 <= width
}

@Composable
private fun ProgressPhotoReadingAndDate(
    count: String?,
    date: String,
    countColor: Color,
    dateColor: Color,
    centered: Boolean = false,
    stack: Boolean = false,
) {
    val dateStyle = MaterialTheme.typography.bodyLarge
    val countStyle = dateStyle.copy(fontWeight = FontWeight.SemiBold)
    val alignment = if (centered) TextAlign.Center else TextAlign.Start
    val separator = "·"
    val gap = ComponentDimens.CompactSpacing

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        if (count != null && !stack && readingFits(measurer, count, date, constraints.maxWidth)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement =
                    Arrangement.spacedBy(gap, if (centered) Alignment.CenterHorizontally else Alignment.Start),
            ) {
                Text(
                    text = count,
                    modifier = Modifier.alignByBaseline(),
                    color = countColor,
                    style = countStyle,
                    softWrap = false,
                )
                Text(
                    separator,
                    Modifier.alignByBaseline().clearAndSetSemantics {},
                    color = dateColor,
                    style = dateStyle,
                )
                Text(date, Modifier.alignByBaseline(), color = dateColor, style = dateStyle, softWrap = false)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                if (count != null) {
                    Text(count, color = countColor, style = countStyle, textAlign = alignment)
                } else if (stack) {
                    val lineHeight = measurer.measure(date, dateStyle, softWrap = false).size.height
                    Spacer(Modifier.height(with(LocalDensity.current) { lineHeight.toDp() }))
                }
                Text(date, color = dateColor, style = dateStyle, textAlign = alignment)
            }
        }
    }
}

@Composable
internal fun ProgressPhotoBrowseHint() {
    Text(
        text = stringResource(R.string.progress_photo_browse_hint),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

@Composable
fun PhotoViewer(
    photo: ProgressPhoto,
    onDismiss: () -> Unit,
    onDelete: ((ProgressPhoto) -> Unit)? = null,
) {
    var pendingDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    val dateFormat = rememberLocaleDateFormat("yMMMd", includeTime = true)
    val recordedCount = progressPhotoRecordedCount(photo)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        AdaptiveModalWindow()
        val scrim = MaterialTheme.colorScheme.scrim
        PhotoViewerSystemBars(scrim)
        PhotoViewerContent(
            photo = photo,
            recordedCount = recordedCount,
            date = dateFormat.format(Date(photo.createdAt)),
            onDismiss = onDismiss,
            onRequestDelete = onDelete?.let { { pendingDeleteId = photo.id } },
            modifier = Modifier.fillMaxSize().background(scrim).safeDrawingPadding(),
        )
    }

    if (onDelete != null && pendingDeleteId == photo.id) {
        ConfirmationDialog(
            title = stringResource(R.string.delete_photo_title),
            message = stringResource(R.string.delete_photo_confirm),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                if (pendingDeleteId == photo.id) {
                    pendingDeleteId = null
                    onDelete(photo)
                    onDismiss()
                }
            },
            onDismiss = { pendingDeleteId = null },
        )
    }
}

@Composable
private fun PhotoViewerContent(
    photo: ProgressPhoto,
    recordedCount: String?,
    date: String,
    onDismiss: () -> Unit,
    onRequestDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val readOnly = onRequestDelete == null
    val viewportState = rememberPhotoViewportState(photo.photoUri)
    var unavailable by remember(photo.photoUri) { mutableStateOf(false) }
    val photoViewport: @Composable (Modifier) -> Unit = { viewportModifier ->
        if (unavailable) {
            Box(viewportModifier, contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.count_recovery_image_unavailable),
                    Modifier.padding(16.dp),
                    color = MaterialTheme.knitToolsColors.onPhotoScrim,
                )
            }
        } else {
            PhotoViewportContent(
                uri = photo.photoUri,
                description = stringResource(R.string.progress_photos),
                viewportState = viewportState.value,
                updateViewport = { transform -> viewportState.value = transform(viewportState.value) },
                modifier = viewportModifier,
                onLoadError = { unavailable = true },
            )
        }
    }
    val close: @Composable () -> Unit = {
        IconButton(onClick = onDismiss, modifier = Modifier.padding(start = 4.dp)) {
            Icon(
                Icons.Filled.Close,
                contentDescription =
                    stringResource(
                        if (readOnly) R.string.count_recovery_close_photo else R.string.cancel,
                    ),
                tint = MaterialTheme.knitToolsColors.onPhotoScrim,
            )
        }
    }

    BoxWithConstraints(modifier) {
        val captionMaxHeight = maxHeight * 0.36f
        val detailsMaxHeight = (maxHeight - 48.dp).coerceAtLeast(0.dp) * 0.6f
        val details: @Composable (Modifier) -> Unit = { detailsModifier ->
            PhotoViewerDetails(
                photo = photo,
                recordedCount = recordedCount,
                date = date,
                captionMaxHeight = captionMaxHeight,
                onDelete = onRequestDelete,
                modifier = detailsModifier,
            )
        }
        if (maxWidth >= 600.dp && maxHeight < 400.dp) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.align(Alignment.Top)) { close() }
                photoViewport(Modifier.weight(1f).fillMaxHeight())
                details(Modifier.width(336.dp).verticalScroll(rememberScrollState()))
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth()) { close() }
                photoViewport(Modifier.weight(1f).fillMaxWidth())
                details(
                    Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .heightIn(max = detailsMaxHeight)
                        .verticalScroll(rememberScrollState()),
                )
            }
        }
    }
}

@Composable
private fun ViewerCaption(
    caption: String,
    maxCaptionHeight: Dp,
    color: Color,
) {
    val style = MaterialTheme.typography.titleMedium
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val limits = Constraints(maxWidth = constraints.maxWidth)
        val layout = rememberTextMeasurer().measure(caption, style, constraints = limits)
        val limit = with(LocalDensity.current) { maxCaptionHeight.roundToPx() }
        val last = layout.getLineForVerticalPosition(limit.toFloat())
        val lines = if (layout.getLineBottom(last) <= limit) last + 1 else last.coerceAtLeast(1)
        val height = with(LocalDensity.current) { layout.getLineBottom(lines - 1).roundToInt().toDp() }
        Text(
            text = caption,
            style = style,
            color = color,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().heightIn(max = height).verticalScroll(rememberScrollState()),
        )
    }
}

@Composable
private fun PhotoViewerDetails(
    photo: ProgressPhoto,
    recordedCount: String?,
    date: String,
    captionMaxHeight: Dp,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val foreground = MaterialTheme.knitToolsColors.onPhotoScrim
    Column(
        modifier = modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        photo.caption?.let { caption ->
            ViewerCaption(caption, captionMaxHeight, foreground)
            Spacer(modifier = Modifier.height(4.dp))
        }
        ProgressPhotoReadingAndDate(
            count = recordedCount,
            date = date,
            countColor = foreground,
            dateColor = foreground,
            centered = true,
        )
        if (onDelete != null) {
            val context = LocalContext.current
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PhotoViewerAction(
                    icon = Icons.Filled.Share,
                    label = stringResource(R.string.share_photo),
                    onClick = { shareProgressPhoto(context, photo) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                PhotoViewerAction(
                    icon = Icons.Filled.Delete,
                    label = stringResource(R.string.delete_photo),
                    onClick = onDelete,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun PhotoViewerAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val foreground = MaterialTheme.knitToolsColors.onPhotoScrim
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        border = BorderStroke(1.dp, foreground),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = foreground),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

private fun shareProgressPhoto(
    context: Context,
    photo: ProgressPhoto,
) {
    val contentUri = AppFileStorage.shareUriForAppOwnedFile(context, photo.photoUri.toUri())
    if (contentUri == null) {
        Toast.makeText(context, R.string.photo_share_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val shareIntent =
        Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            clipData = ClipData.newUri(context.contentResolver, "photo", contentUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(shareIntent, null))
}

@Composable
@Suppress("DEPRECATION")
private fun PhotoViewerSystemBars(scrim: Color) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.statusBarColor = scrim.toArgb()
            window.navigationBarColor = scrim.toArgb()
        }
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
}
