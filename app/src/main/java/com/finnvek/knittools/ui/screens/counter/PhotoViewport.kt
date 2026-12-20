package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlin.math.roundToInt

private const val PHOTO_VIEWPORT_DECODE_SIZE = 1920
private const val FIT_SCALE = 1f
private const val MAX_SCALE = 5f

internal data class PhotoViewportState(
    val scale: Float = FIT_SCALE,
    val panX: Float = 0f,
    val panY: Float = 0f,
) {
    val canZoomOut: Boolean get() = scale > FIT_SCALE
    val canZoomIn: Boolean get() = scale < MAX_SCALE
    val zoomPercent: Int
        get() =
            when {
                !canZoomOut -> 100
                !canZoomIn -> 500
                else -> (scale * 100).roundToInt().coerceIn(101, 499)
            }

    fun offset(
        viewport: Size,
        image: Size,
    ): Offset {
        if (image.width <= 0f || image.height <= 0f) return Offset.Zero
        val fit = minOf(viewport.width / image.width, viewport.height / image.height)
        val maxX = ((image.width * fit * scale - viewport.width) / 2f).coerceAtLeast(0f)
        val maxY = ((image.height * fit * scale - viewport.height) / 2f).coerceAtLeast(0f)
        return Offset((panX * viewport.width).coerceIn(-maxX, maxX), (panY * viewport.height).coerceIn(-maxY, maxY))
    }

    fun transform(
        zoom: Float,
        pan: Offset,
        viewport: Size,
        image: Size,
        centroid: Offset = Offset.Unspecified,
    ): PhotoViewportState {
        if (!zoom.isFinite() || !pan.x.isFinite() || !pan.y.isFinite()) return this
        val nextScale = (scale * zoom).coerceIn(FIT_SCALE, MAX_SCALE)
        val current = offset(viewport, image)
        val center = Offset(viewport.width / 2f, viewport.height / 2f)
        val pivot = if (centroid.isSpecified) centroid - center else Offset.Zero
        val translated = current + pan + (pivot - current) * (1f - nextScale / scale)
        return withTransform(nextScale, translated, viewport, image)
    }

    fun zoomBy(
        step: Float,
        viewport: Size,
        image: Size,
    ): PhotoViewportState {
        val nextScale = (scale + step).coerceIn(FIT_SCALE, MAX_SCALE)
        val centeredOffset = offset(viewport, image) * (nextScale / scale)
        return withTransform(nextScale, centeredOffset, viewport, image)
    }

    private fun withTransform(
        nextScale: Float,
        moved: Offset,
        viewport: Size,
        image: Size,
    ): PhotoViewportState {
        if (nextScale == FIT_SCALE || viewport.width <= 0f || viewport.height <= 0f) return PhotoViewportState()
        val next = PhotoViewportState(nextScale, moved.x / viewport.width, moved.y / viewport.height)
        val bounded = next.offset(viewport, image)
        return next.copy(panX = bounded.x / viewport.width, panY = bounded.y / viewport.height)
    }

    companion object {
        val Saver =
            listSaver<PhotoViewportState, Float>(
                save = { listOf(it.scale, it.panX, it.panY) },
                restore = { PhotoViewportState(it[0], it[1], it[2]) },
            )
    }
}

@Composable
internal fun rememberPhotoViewportState(uri: String): MutableState<PhotoViewportState> =
    rememberSaveable(uri, stateSaver = PhotoViewportState.Saver) { mutableStateOf(PhotoViewportState()) }

@Composable
internal fun PhotoViewport(
    uri: String,
    description: String,
    modifier: Modifier = Modifier,
    onLoadError: () -> Unit = {},
) {
    val state = rememberPhotoViewportState(uri)
    PhotoViewportContent(
        uri = uri,
        description = description,
        viewportState = state.value,
        updateViewport = { transform -> state.value = transform(state.value) },
        modifier = modifier,
        onLoadError = onLoadError,
    )
}

@Composable
internal fun PhotoViewportContent(
    uri: String,
    description: String,
    viewportState: PhotoViewportState,
    updateViewport: ((PhotoViewportState) -> PhotoViewportState) -> Unit,
    modifier: Modifier = Modifier,
    memoryCachePolicy: CachePolicy = CachePolicy.ENABLED,
    onLoadSuccess: (Size) -> Unit = {},
    onLoadError: () -> Unit = {},
) {
    var imageSize by remember(uri) { mutableStateOf(Size.Zero) }
    val context = LocalPlatformContext.current
    val imageRequest =
        remember(context, uri, memoryCachePolicy) {
            ImageRequest
                .Builder(context)
                .data(uri)
                .size(PHOTO_VIEWPORT_DECODE_SIZE)
                .memoryCachePolicy(memoryCachePolicy)
                .build()
        }
    PhotoViewportFrame(uri, viewportState, imageSize, updateViewport, modifier) { imageModifier ->
        AsyncImage(
            model = imageRequest,
            contentDescription = description,
            onSuccess = {
                imageSize = it.painter.intrinsicSize
                onLoadSuccess(imageSize)
            },
            onError = { onLoadError() },
            contentScale = ContentScale.Fit,
            modifier = imageModifier,
        )
    }
}

@Composable
internal fun PhotoViewportFrame(
    uri: String,
    viewportState: PhotoViewportState,
    imageSize: Size,
    updateViewport: ((PhotoViewportState) -> PhotoViewportState) -> Unit,
    modifier: Modifier = Modifier,
    image: @Composable (Modifier) -> Unit,
) {
    val updateState by rememberUpdatedState(updateViewport)
    BoxWithConstraints(modifier.clipToBounds().testTag("photo-viewport")) {
        val viewport = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val offset = viewportState.offset(viewport, imageSize)
        val gestures =
            rememberTransformableState { centroid, zoom, pan, _ ->
                updateState { it.transform(zoom, pan, viewport, imageSize, centroid) }
            }
        image(
            Modifier
                .fillMaxSize()
                .pointerInput(uri) {
                    detectTapGestures(onDoubleTap = { updateState { PhotoViewportState() } })
                }.transformable(gestures, canPan = { viewportState.canZoomOut })
                .graphicsLayer {
                    scaleX = viewportState.scale
                    scaleY = viewportState.scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
