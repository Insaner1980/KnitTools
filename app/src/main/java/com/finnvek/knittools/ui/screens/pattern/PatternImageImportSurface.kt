package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.theme.FontScaleThresholds
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.io.File

@Composable
@Suppress("kotlin:S107") // Tuontipinta pitää jokaisen sivutoiminnon erillisenä callbackina.
internal fun PatternImageImportSurface(
    state: PatternImageImportUiState,
    onAddMore: () -> Unit,
    onMoveEarlier: (String) -> Unit,
    onMoveLater: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
    onPreviewFailed: (String) -> Unit,
    onApplyAdjustment: (suspend (StagedPatternPage, PatternImageAdjustment) -> Boolean)? = null,
) {
    val pageCount = state.selection.pages.size
    val busy = state.isBusy
    val canEditPages = !busy && !state.attachmentPending
    val canPreview = state.canPreview
    val showPreviewHint =
        canPreview && onApplyAdjustment != null && state.selection.pages.any { it.id !in state.invalidPageIds }
    var previewKey by key(state.projectId, state.sessionId) {
        rememberSaveable { mutableStateOf<String?>(null) }
    }
    val previewIndex =
        state.selection.pages.indexOfFirst { it.previewKey() == previewKey && it.id !in state.invalidPageIds }
    // A restored draft may briefly publish an empty selection while validating its private files.
    val restoringPages = state.phase == PatternImageImportPhase.STAGING && pageCount == 0
    LaunchedEffect(canPreview, previewIndex, restoringPages) {
        if (!restoringPages && (!canPreview || previewIndex < 0)) previewKey = null
    }
    if (canPreview && previewIndex >= 0) {
        val page = state.selection.pages[previewIndex]
        key(page.id, page.stagedPath) {
            PatternImagePreviewDialog(
                page,
                previewIndex + 1,
                pageCount,
                onDismiss = { previewKey = null },
                onApplyAdjustment = onApplyAdjustment,
            )
        }
    }
    val cameraRetake =
        state.origin == PatternImageImportOrigin.CAMERA &&
            canEditPages &&
            (state.phase == PatternImageImportPhase.IDLE || state.phase == PatternImageImportPhase.ERROR) &&
            state.selection.pages.isEmpty() &&
            !state.cameraCapturePending
    val footerScrollState = rememberScrollState()
    LaunchedEffect(state.error) {
        if (state.error != null) footerScrollState.scrollTo(0)
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(bottom = 24.dp),
    ) {
        val compactFooter =
            maxWidth >= 480.dp && maxHeight < 360.dp &&
                LocalDensity.current.fontScale < FontScaleThresholds.LARGE
        val footerHeight = minOf(240.dp, maxHeight / 3)
        val cancelText = stringResource(if (busy) R.string.pattern_image_cancel_conversion else R.string.cancel)
        Column(verticalArrangement = Arrangement.spacedBy(if (compactFooter) 8.dp else 12.dp)) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.pattern_image_import_title),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            maxItemsInEachRow = if (compactFooter) 2 else 1,
                        ) {
                            Text(
                                text =
                                    pluralStringResource(
                                        if (pageCount > 1) {
                                            R.plurals.pattern_images_selected_reorder
                                        } else {
                                            R.plurals.pattern_images_selected
                                        },
                                        pageCount,
                                        pageCount,
                                    ),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                            if (showPreviewHint) {
                                Text(
                                    text = stringResource(R.string.pattern_image_preview_hint),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }

                        if (state.duplicatesIgnored > 0) {
                            Text(
                                text =
                                    pluralStringResource(
                                        R.plurals.pattern_image_duplicates_ignored,
                                        state.duplicatesIgnored,
                                        state.duplicatesIgnored,
                                    ),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                    }
                }
                itemsIndexed(
                    items = state.selection.pages,
                    key = { _, page -> page.id },
                ) { index, page ->
                    PatternImagePageRow(
                        page = page,
                        index = index,
                        totalPages = pageCount,
                        enabled = canEditPages,
                        invalid = page.id in state.invalidPageIds,
                        onMoveEarlier = { onMoveEarlier(page.id) },
                        onMoveLater = { onMoveLater(page.id) },
                        onRemove = { onRemove(page.id) },
                        onOpenPreview =
                            if (canPreview && page.id !in state.invalidPageIds) {
                                { if (previewKey == null) previewKey = page.previewKey() }
                            } else {
                                null
                            },
                        onPreviewFailed = { onPreviewFailed(page.id) },
                    )
                }
            }

            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = footerHeight)
                        .verticalScroll(footerScrollState),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.error?.let { error ->
                    Text(
                        text = stringResource(error.messageResource()),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                }

                PatternImageProgress(state)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = onAddMore,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        enabled =
                            cameraRetake ||
                                (
                                    canEditPages &&
                                        state.origin == PatternImageImportOrigin.GALLERY &&
                                        pageCount < PatternImageImportLimits.MAX_PAGES
                                ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(
                            stringResource(
                                if (cameraRetake) {
                                    R.string.pattern_picker_camera_scan
                                } else {
                                    R.string.pattern_image_add_more
                                },
                            ),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Button(
                        onClick = onCreate,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        enabled =
                            !busy &&
                                (
                                    state.attachmentPending ||
                                        (state.selection.pages.isNotEmpty() && state.invalidPageIds.isEmpty())
                                ),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.pattern_image_create_pdf), textAlign = TextAlign.Center)
                    }
                    if (compactFooter) {
                        CancelButton(
                            onClick = onCancel,
                            modifier = Modifier.heightIn(min = 48.dp),
                            text = cancelText,
                        )
                    }
                }
                if (!compactFooter) {
                    CancelButton(
                        onClick = onCancel,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        text = cancelText,
                    )
                }
            }
        }
    }
}

@Composable
@Suppress("kotlin:S107") // Sivurivi välittää järjestys- ja poistotoiminnot eksplisiittisesti.
private fun PatternImagePageRow(
    page: StagedPatternPage,
    index: Int,
    totalPages: Int,
    enabled: Boolean,
    invalid: Boolean,
    onMoveEarlier: () -> Unit,
    onMoveLater: () -> Unit,
    onRemove: () -> Unit,
    onOpenPreview: (() -> Unit)?,
    onPreviewFailed: () -> Unit,
) {
    val pageLabel = stringResource(R.string.pattern_page_indicator, index + 1, totalPages)
    val openLabel = stringResource(R.string.pattern_image_preview_open, pageLabel)
    val previewInteraction =
        Modifier
            .semantics { contentDescription = openLabel }
            .clickable(enabled = onOpenPreview != null, role = Role.Button) { onOpenPreview?.invoke() }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.knitToolsColors.cardContainer, MaterialTheme.shapes.medium)
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val showOrder = totalPages > 1
            val compact = maxWidth < 286.dp || LocalDensity.current.fontScale >= FontScaleThresholds.LARGE
            val gap = 6.dp
            // Equal space either side of the arrow column keeps it centered independently of page content.
            val previewWidth =
                when {
                    compact -> maxWidth / 3
                    showOrder -> (maxWidth - 48.dp - gap * 2) / 2
                    else -> (maxWidth - gap) / 2
                }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                PatternImageThumbnail(
                    page = page,
                    onPreviewFailed = onPreviewFailed,
                    modifier =
                        Modifier
                            .width(previewWidth)
                            .height(138.dp)
                            .testTag("pattern-image-preview-${page.id}")
                            .then(previewInteraction),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (showOrder) 14.dp else 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        if (showOrder) {
                            PatternImageOutlinedIconButton(
                                icon = Icons.Default.ArrowUpward,
                                description = stringResource(R.string.pattern_image_move_earlier, index + 1),
                                enabled = enabled && index > 0,
                                onClick = onMoveEarlier,
                            )
                        }
                        Text(
                            text = pageLabel,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        if (showOrder) {
                            PatternImageOutlinedIconButton(
                                icon = Icons.Default.ArrowDownward,
                                description = stringResource(R.string.pattern_image_move_later, index + 1),
                                enabled = enabled && index < totalPages - 1,
                                onClick = onMoveLater,
                            )
                        }
                        PatternImageRemoveButton(
                            pageNumber = index + 1,
                            enabled = enabled,
                            onClick = onRemove,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (invalid) {
            val message = stringResource(R.string.pattern_image_error_unsupported)
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { error(message) },
            )
        }
    }
}

private fun StagedPatternPage.previewKey(): String = "$id:$stagedPath"

@Composable
private fun PatternImageThumbnail(
    page: StagedPatternPage,
    onPreviewFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalPlatformContext.current
    val resolver = rememberConstraintsSizeResolver()
    val request =
        remember(context, page.stagedPath, resolver) {
            ImageRequest
                .Builder(context)
                .data(File(page.stagedPath))
                .size(resolver)
                .build()
        }
    val image =
        rememberAsyncImagePainter(model = request, contentScale = ContentScale.Fit, onError = { onPreviewFailed() })
    val state by image.state.collectAsState()
    val source = (state as? AsyncImagePainter.State.Success)?.painter
    val painter = remember(source, page.adjustment) { source?.withPatternAdjustment(page.adjustment) }
    Image(
        painter = painter ?: image,
        contentDescription = null,
        alignment = Alignment.CenterStart,
        contentScale = ContentScale.Fit,
        modifier = modifier.then(resolver),
    )
}

@Composable
internal fun PatternImageOutlinedIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    OutlinedIconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = accent),
        border = if (enabled) BorderStroke(1.dp, accent) else IconButtonDefaults.outlinedIconButtonBorder(false),
    ) {
        Icon(imageVector = icon, contentDescription = description)
    }
}

@Composable
private fun PatternImageRemoveButton(
    pageNumber: Int,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.pattern_image_remove_page, pageNumber)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { contentDescription = description },
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = if (enabled) BorderStroke(1.dp, color) else ButtonDefaults.outlinedButtonBorder(false),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(
            text = stringResource(R.string.pattern_image_remove_page_label),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun PatternImageProgress(state: PatternImageImportUiState) {
    when (state.phase) {
        PatternImageImportPhase.CONVERTING -> {
            val progress = state.progress
            LinearProgressIndicator(
                progress = {
                    if (progress == null || progress.totalPages == 0) {
                        0f
                    } else {
                        progress.currentPage.toFloat() / progress.totalPages
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (progress != null) {
                Text(
                    text =
                        stringResource(
                            R.string.pattern_image_conversion_progress,
                            progress.currentPage,
                            progress.totalPages,
                        ),
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }

        PatternImageImportPhase.ATTACHING -> {
            Text(
                text = stringResource(R.string.pattern_image_attaching),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }

        else -> {
            Unit
        }
    }
}

private fun PatternImageImportError.messageResource(): Int =
    when (this) {
        PatternImageImportError.PAGE_LIMIT -> R.string.pattern_image_error_max_count
        PatternImageImportError.IMAGE_TOO_LARGE -> R.string.pattern_image_error_image_too_large
        PatternImageImportError.TOTAL_TOO_LARGE -> R.string.pattern_image_error_total_too_large
        PatternImageImportError.UNSUPPORTED -> R.string.pattern_image_error_unsupported
        PatternImageImportError.UNREADABLE -> R.string.pattern_image_error_unreadable
        PatternImageImportError.ANIMATED -> R.string.pattern_image_error_animated
        PatternImageImportError.LOW_STORAGE -> R.string.pattern_image_error_low_storage
        PatternImageImportError.STAGING -> R.string.pattern_image_error_staging
        PatternImageImportError.CONVERSION -> R.string.pattern_image_error_conversion
        PatternImageImportError.ATTACHMENT -> R.string.pattern_image_error_attachment
    }
