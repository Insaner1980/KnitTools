package com.finnvek.knittools.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.net.toUri
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import com.finnvek.knittools.ui.theme.ProjectListDimens

@Composable
internal fun rememberContinuePhoto(
    projectId: Long,
    uri: String?,
): Painter? {
    if (uri == null) return null
    return key(projectId, uri) {
        val context = LocalContext.current
        val pixels = with(LocalDensity.current) { ProjectListDimens.HeroThumbnailSize.roundToPx() }
        val request =
            remember(context, uri, pixels) {
                ImageRequest
                    .Builder(context)
                    .data(uri.toUri())
                    .size(pixels, pixels)
                    .build()
            }
        val painter = rememberAsyncImagePainter(request, contentScale = ContentScale.Crop)
        val state by painter.state.collectAsState()
        (state as? AsyncImagePainter.State.Success)?.painter
    }
}
