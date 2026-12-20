package com.finnvek.knittools.ui.screens.pattern

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.screens.counter.PhotoViewportFrame
import com.finnvek.knittools.ui.screens.counter.PhotoViewportState
import com.finnvek.knittools.ui.screens.counter.rememberPhotoViewportState
import com.finnvek.knittools.ui.theme.knitToolsColors
import kotlinx.coroutines.launch
import java.io.File
import java.text.NumberFormat

private const val ZOOM_STEP = 0.25f

@Composable
internal fun PatternImagePreviewDialog(
    page: StagedPatternPage,
    number: Int,
    total: Int,
    onDismiss: () -> Unit,
    onApplyAdjustment: (suspend (StagedPatternPage, PatternImageAdjustment) -> Boolean)?,
) {
    val uri = remember(page.stagedPath) { File(page.stagedPath).toUri().toString() }
    val zoom = rememberPhotoViewportState(uri)
    var viewportSize by remember { mutableStateOf(Size.Zero) }
    val context = LocalPlatformContext.current
    val request =
        remember(context, uri) {
            ImageRequest
                .Builder(context)
                .data(uri)
                .size(1920)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build()
        }
    val image = rememberAsyncImagePainter(request)
    val loadState by image.state.collectAsState()
    val source = (loadState as? AsyncImagePainter.State.Success)?.painter
    val failed = loadState is AsyncImagePainter.State.Error
    var editing by rememberSaveable { mutableStateOf(false) }
    var quarterTurns by rememberSaveable { mutableIntStateOf(0) }
    var fineTenths by rememberSaveable { mutableIntStateOf(0) }
    var grid by rememberSaveable { mutableStateOf(true) }
    var applying by remember { mutableStateOf(false) }
    var applyFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val showEditor = editing && !failed && onApplyAdjustment != null
    val draft = PatternImageAdjustment(quarterTurns, fineTenths)
    val dismiss: () -> Unit = {
        if (!applying) {
            if (showEditor) editing = false else onDismiss()
        }
    }
    val applyDraft: () -> Unit = {
        if (!applying && onApplyAdjustment != null) {
            applyFailed = false
            applying = true
            scope.launch {
                try {
                    if (onApplyAdjustment(page, draft)) {
                        zoom.value = PhotoViewportState()
                        editing = false
                    } else {
                        applyFailed = true
                    }
                } finally {
                    applying = false
                }
            }
        }
    }
    val scheme = MaterialTheme.colorScheme
    val light = scheme.background.luminance() > 0.5f
    val chrome = if (light) scheme.background else scheme.surface
    val pageLabel = stringResource(R.string.pattern_page_indicator, number, total)

    Dialog(
        onDismissRequest = dismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnClickOutside = false,
            ),
    ) {
        AdaptiveModalWindow()
        PatternImagePreviewSystemBars(chrome, light)
        Column(
            Modifier
                .fillMaxSize()
                .background(chrome)
                .safeDrawingPadding()
                .testTag("pattern-image-viewer"),
        ) {
            PatternImagePreviewHeader(pageLabel, showEditor, dismiss)
            if (showEditor) {
                PatternImageStraighteningEditor(
                    painter = source?.withPatternAdjustment(draft),
                    draft = draft,
                    grid = grid,
                    onGridChange = { grid = it },
                    onAdjustmentChange = {
                        if (!applying) {
                            quarterTurns = it.quarterTurns
                            fineTenths = it.fineTenths
                        }
                    },
                    onCancel = dismiss,
                    onApply = applyDraft,
                    applying = applying,
                    canApply = source != null,
                    applyFailed = applyFailed,
                    modifier = Modifier.weight(1f),
                )
            } else {
                val painter = remember(source, page.adjustment) { source?.withPatternAdjustment(page.adjustment) }
                val imageSize = painter?.intrinsicSize ?: Size.Zero
                PatternPreviewViewport(
                    uri = uri,
                    pageLabel = pageLabel,
                    painter = painter,
                    failed = failed,
                    viewportState = zoom.value,
                    updateViewport = { transform -> zoom.value = transform(zoom.value) },
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(scheme.scrim)
                            .onSizeChanged { viewportSize = Size(it.width.toFloat(), it.height.toFloat()) },
                )
                if (!failed) {
                    val state = zoom.value
                    PatternImageZoomControls(
                        percent = state.zoomPercent,
                        enlarged = state.canZoomOut,
                        canZoomOut = painter != null && state.canZoomOut,
                        canZoomIn = painter != null && state.canZoomIn,
                        onZoomOut = { zoom.value = zoom.value.zoomBy(-ZOOM_STEP, viewportSize, imageSize) },
                        onZoomIn = { zoom.value = zoom.value.zoomBy(ZOOM_STEP, viewportSize, imageSize) },
                        onStraighten =
                            onApplyAdjustment?.let {
                                {
                                    quarterTurns = page.adjustment.quarterTurns
                                    fineTenths = page.adjustment.fineTenths
                                    grid = true
                                    applyFailed = false
                                    editing = true
                                }
                            },
                        canStraighten = painter != null,
                    )
                }
            }
        }
    }
}

@Composable
private fun PatternPreviewViewport(
    uri: String,
    pageLabel: String,
    painter: Painter?,
    failed: Boolean,
    viewportState: PhotoViewportState,
    updateViewport: ((PhotoViewportState) -> PhotoViewportState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (failed) {
            Text(
                text = stringResource(R.string.pattern_image_preview_unavailable),
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.knitToolsColors.onPhotoScrim,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        } else {
            PhotoViewportFrame(
                uri = uri,
                imageSize = painter?.intrinsicSize ?: Size.Zero,
                viewportState = viewportState,
                updateViewport = updateViewport,
                modifier = Modifier.fillMaxSize(),
            ) { imageModifier ->
                if (painter != null) {
                    Image(painter, pageLabel, imageModifier, contentScale = ContentScale.Fit)
                }
            }
            if (painter == null) {
                CircularProgressIndicator(color = MaterialTheme.knitToolsColors.onPhotoScrim)
            }
        }
    }
}

@Composable
private fun PatternImagePreviewHeader(
    pageLabel: String,
    editing: Boolean,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onDismiss) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription =
                    stringResource(
                        if (editing) R.string.pattern_image_straighten_close else R.string.pattern_image_preview_close,
                    ),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text =
                stringResource(
                    if (editing) R.string.pattern_image_straighten else R.string.pattern_image_preview_title,
                ),
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = pageLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun PatternImageZoomControls(
    percent: Int,
    enlarged: Boolean,
    canZoomOut: Boolean,
    canZoomIn: Boolean,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onStraighten: (() -> Unit)?,
    canStraighten: Boolean,
) {
    val height = LocalWindowInfo.current.containerSize.height
    val compact = height < with(LocalDensity.current) { 420.dp.toPx() }
    val locale = LocalResources.current.configuration.locales[0]
    val percentFormat = remember(locale) { NumberFormat.getPercentInstance(locale) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 4.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            PatternImageZoomInstruction(R.string.pattern_image_preview_pinch, visible = !enlarged)
            PatternImageZoomInstruction(R.string.pattern_image_preview_reset, visible = enlarged)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.Center,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(if (onStraighten == null) 8.dp else 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PatternImageOutlinedIconButton(
                    Icons.Default.Remove,
                    stringResource(R.string.pattern_image_preview_zoom_out),
                    canZoomOut,
                    onZoomOut,
                )
                Text(
                    text = percentFormat.format(percent / 100.0),
                    modifier =
                        Modifier
                            .widthIn(min = if (onStraighten == null) 72.dp else 52.dp)
                            .testTag("pattern-image-zoom-level"),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                PatternImageOutlinedIconButton(
                    Icons.Default.Add,
                    stringResource(R.string.pattern_image_preview_zoom_in),
                    canZoomIn,
                    onZoomIn,
                )
            }
            if (onStraighten != null) {
                val accent = MaterialTheme.knitToolsColors.primaryReadable
                OutlinedButton(
                    onClick = onStraighten,
                    enabled = canStraighten,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accent),
                    border =
                        if (canStraighten) {
                            BorderStroke(
                                1.dp,
                                accent,
                            )
                        } else {
                            ButtonDefaults.outlinedButtonBorder(false)
                        },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Outlined.Straighten, null, Modifier.size(20.dp).rotate(-24f))
                    Text(
                        text = stringResource(R.string.pattern_image_straighten),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PatternImageZoomInstruction(
    textRes: Int,
    visible: Boolean,
) {
    // Both translations take part in measurement so zooming never moves the viewport.
    Text(
        text = stringResource(textRes),
        modifier = if (visible) Modifier else Modifier.alpha(0f).clearAndSetSemantics {},
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
@Suppress("DEPRECATION")
private fun PatternImagePreviewSystemBars(
    chrome: Color,
    light: Boolean,
) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            window.statusBarColor = chrome.toArgb()
            window.navigationBarColor = chrome.toArgb()
        }
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }
}
