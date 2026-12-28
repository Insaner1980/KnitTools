package com.finnvek.knittools.ui.screens.chart

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.calculator.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
internal fun ChartFitting(
    kind: Construction, parts: List<PatternPanel>, counts: Map<Dimension, Int>,
    higher: HigherShoulder, ease: String, measure: (Double) -> String,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    Option(R.string.chart_fitting, visible) { visible = !visible }
    if (!visible) return
    val gauge = parts.first().design.gauge
    val chest = requireNotNull(gauge.widthMm(counts.getValue(Dimension.Chest)))
    val unit = if (gauge.inches) 25.4 else 10.0
    val allowance = (ease.replace(',', '.').toDoubleOrNull() ?: 0.0) * unit
    // Keep an explicitly chosen wearer fixed when the displayed grade changes.
    var wearer by rememberSaveable { mutableStateOf<Double?>(null) }
    val body = wearer ?: (chest - allowance).takeIf { it > 0.0 } ?: chest
    val difference = chest - body
    Text(stringResource(R.string.chart_body_chest) + " · " + measure(body))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton({ wearer = body - unit }, enabled = body > unit) { Text("− " + measure(unit)) }
        TextButton({ wearer = null }, enabled = wearer != null) { Text(stringResource(R.string.reset)) }
        TextButton({ wearer = body + unit }, enabled = body < 4000) { Text("+ " + measure(unit)) }
    }
    Text(stringResource(R.string.chart_fit_result, measure(chest), measure(difference)))
    if (difference < 0) Text(stringResource(R.string.chart_stretch, kotlin.math.ceil(-difference * 100 / chest).toInt()))
    var rotation by rememberSaveable { mutableFloatStateOf(0f) }
    val image by key(parts, body, counts, higher) {
        produceState<Pair<Int, ImageBitmap>?>(null) {
            val model = withContext(Dispatchers.Default) { GarmentView(kind, parts, counts, higher, body) }
            snapshotFlow { rotation.roundToInt() }.conflate().collect { angle ->
                value = withContext(Dispatchers.Default) {
                    val view = model.render(angle) { ensureActive() }
                    angle to Bitmap.createBitmap(view.pixels, view.width, view.height, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).pointerInput(Unit) {
        detectHorizontalDragGestures { change, dx ->
            change.consume()
            rotation = (rotation + dx * 270f / size.width).mod(360f)
        }
    }, contentAlignment = Alignment.Center) {
        val picture = image
        if (picture == null) CircularProgressIndicator()
        else Image(picture.second, stringResource(R.string.chart_fitting) + " " + picture.first + "°",
            Modifier.fillMaxSize())
    }
    FlowRow {
        for ((degrees, name) in listOf(0 to R.string.chart_front_panel, 90 to R.string.chart_side_right,
            180 to R.string.chart_back_panel, 270 to R.string.chart_side_left)) {
            TextButton({ rotation = degrees.toFloat() }) { Text(stringResource(name)) }
        }
    }
    Text(stringResource(R.string.chart_fit_note), style = MaterialTheme.typography.bodySmall)
}
