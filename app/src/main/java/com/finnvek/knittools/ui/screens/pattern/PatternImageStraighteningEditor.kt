package com.finnvek.knittools.ui.screens.pattern

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.PatternImageAdjustment
import com.finnvek.knittools.domain.model.PatternImageAdjustment.Companion.MAX_FINE
import com.finnvek.knittools.domain.model.PatternImageAdjustment.Companion.MIN_FINE
import com.finnvek.knittools.ui.theme.knitToolsColors
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
@Suppress("kotlin:S107") // The preview owns the draft and the dialog lifecycle.
internal fun PatternImageStraighteningEditor(
    painter: Painter?,
    draft: PatternImageAdjustment,
    grid: Boolean,
    onGridChange: (Boolean) -> Unit,
    onAdjustmentChange: (PatternImageAdjustment) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    applying: Boolean,
    canApply: Boolean,
    applyFailed: Boolean,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val height = maxHeight
        val controls: @Composable (Modifier) -> Unit = { panel ->
            Column(
                modifier =
                    panel
                        .verticalScroll(scroll)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("pattern-straighten-controls"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PatternFineRotation(draft, grid, onGridChange, enabled = !applying) {
                    onAdjustmentChange(draft.copy(fineTenths = it))
                }
                PatternStraighteningActions(draft, onAdjustmentChange, onCancel, onApply, canApply, applying)
                if (applyFailed) {
                    Text(
                        stringResource(R.string.pattern_image_preview_unavailable),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        if (maxWidth >= 540.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                PatternAlignmentViewport(painter, grid, Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.width(326.dp).heightIn(max = height))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                PatternAlignmentViewport(painter, grid, Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth().heightIn(max = height * 0.65f))
            }
        }
    }
}

@Composable
private fun PatternAlignmentViewport(
    painter: Painter?,
    grid: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(modifier.background(MaterialTheme.colorScheme.scrim).testTag("pattern-straighten-viewport")) {
        if (painter != null) {
            Image(painter, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        if (grid) {
            PatternAlignmentGrid()
        }
    }
}

@Composable
private fun PatternAlignmentGrid() {
    val guide = MaterialTheme.knitToolsColors.onPhotoScrim.copy(alpha = 0.36f)
    val shadow = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)
    val marker = MaterialTheme.colorScheme.primaryContainer
    Canvas(Modifier.fillMaxSize().testTag("pattern-straighten-grid")) {
        val spacing = size.minDimension / 5.65f
        if (spacing <= 0f) return@Canvas
        val columns = (center.x / spacing).toInt()
        val rows = (center.y / spacing).toInt()
        for (column in -columns..columns) {
            val x = center.x + column * spacing
            drawLine(shadow, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            drawLine(guide, Offset(x, 0f), Offset(x, size.height), 0.6.dp.toPx())
        }
        for (row in -rows..rows) {
            val y = center.y + row * spacing
            drawLine(shadow, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx())
            drawLine(guide, Offset(0f, y), Offset(size.width, y), 0.6.dp.toPx())
        }
        val inset = 6.dp.toPx()
        val tip = 20.dp.toPx()
        val stroke = 2.dp.toPx()
        drawLine(marker, Offset(inset, center.y), Offset(tip, center.y), stroke, StrokeCap.Round)
        drawLine(
            marker,
            Offset(size.width - tip, center.y),
            Offset(size.width - inset, center.y),
            stroke,
            StrokeCap.Round,
        )
        drawLine(marker, Offset(center.x, inset), Offset(center.x, tip), stroke, StrokeCap.Round)
        drawLine(
            marker,
            Offset(center.x, size.height - tip),
            Offset(center.x, size.height - inset),
            stroke,
            StrokeCap.Round,
        )
    }
}

@Composable
private fun PatternFineRotation(
    draft: PatternImageAdjustment,
    grid: Boolean,
    onGridChange: (Boolean) -> Unit,
    enabled: Boolean,
    onFineChange: (Int) -> Unit,
) {
    val fine = draft.fineTenths
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    val label = stringResource(R.string.pattern_image_fine_rotation)
    val locale = LocalResources.current.configuration.locales[0]
    val format =
        remember(locale) {
            NumberFormat.getNumberInstance(locale).apply {
                minimumFractionDigits = 1
                maximumFractionDigits = 1
            }
        }
    val sign =
        when {
            fine < 0 -> "−"
            fine > 0 -> "+"
            else -> ""
        }
    val angle = "$sign${format.format(abs(fine) / 10.0)}°"
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
            Text(
                angle,
                Modifier.testTag("pattern-straighten-angle"),
                color = accent,
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Row(
            Modifier.heightIn(min = 48.dp).toggleable(grid, role = Role.Checkbox, onValueChange = onGridChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val colors = MaterialTheme.colorScheme
            val checkmark = if (colors.background.luminance() > 0.5f) colors.onPrimary else colors.surface
            Checkbox(grid, null, colors = CheckboxDefaults.colors(checkedColor = accent, checkmarkColor = checkmark))
            Text(stringResource(R.string.pattern_image_grid), style = MaterialTheme.typography.titleMedium)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PatternImageOutlinedIconButton(
            Icons.Default.Remove,
            stringResource(R.string.pattern_image_angle_decrease),
            enabled && fine > MIN_FINE,
            { onFineChange((fine - 1).coerceAtLeast(MIN_FINE)) },
        )
        PatternRotationSlider(
            fine,
            label,
            angle,
            onFineChange,
            enabled,
            Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        PatternImageOutlinedIconButton(
            Icons.Default.Add,
            stringResource(R.string.pattern_image_angle_increase),
            enabled && fine < MAX_FINE,
            { onFineChange((fine + 1).coerceAtMost(MAX_FINE)) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PatternRotationSlider(
    fine: Int,
    label: String,
    angle: String,
    onFineChange: (Int) -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    val outline = MaterialTheme.colorScheme.outline
    val sliderState =
        remember {
            SliderState(
                value = fine.toFloat(),
                trackRange = MIN_FINE.toFloat()..MAX_FINE.toFloat(),
                steps = MAX_FINE - MIN_FINE - 1,
            )
        }
    SideEffect { sliderState.value = fine.toFloat() }
    Slider(
        state = sliderState,
        enabled = enabled,
        onValueChange = { onFineChange(it.roundToInt().coerceIn(MIN_FINE, MAX_FINE)) },
        modifier =
            modifier.testTag("pattern-straighten-slider").semantics {
                contentDescription = label
                stateDescription = angle
            },
        thumb = { Box(Modifier.size(18.dp).background(accent, MaterialTheme.shapes.extraLarge)) },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(22.dp)) {
                val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
                val thumb = center.x * (1f + direction * state.value / MAX_FINE)
                val stroke = 3.dp.toPx()
                val trackColor = outline.copy(alpha = 0.65f)
                drawLine(trackColor, Offset(0f, center.y), Offset(size.width, center.y), stroke, StrokeCap.Round)
                if (thumb != center.x) {
                    drawLine(accent, center, Offset(thumb, center.y), stroke, StrokeCap.Round)
                }
                for (tick in 0..6) {
                    val x = tick * size.width / 6f
                    val length = (if (tick == 3) 9.dp else 7.dp).toPx()
                    val color = if (tick == 3) outline else outline.copy(alpha = 0.55f)
                    drawLine(color, Offset(x, center.y - length), Offset(x, center.y + length), 1.dp.toPx())
                }
            }
        },
    )
}

@Composable
private fun PatternStraighteningActions(
    draft: PatternImageAdjustment,
    onAdjustmentChange: (PatternImageAdjustment) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    canApply: Boolean,
    applying: Boolean,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PatternStraighteningOutline(
            R.string.pattern_image_rotate_left,
            { onAdjustmentChange(draft.rotateLeft()) },
            accent,
            Modifier.weight(1f),
            icon = Icons.AutoMirrored.Filled.RotateLeft,
            enabled = !applying,
        )
        PatternStraighteningOutline(
            R.string.pattern_image_restore_original,
            { onAdjustmentChange(PatternImageAdjustment()) },
            secondary,
            Modifier.weight(1.25f),
            enabled = !applying && draft != PatternImageAdjustment(),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PatternStraighteningOutline(R.string.cancel, onCancel, secondary, Modifier.weight(1f), enabled = !applying)
        Button(
            onClick = onApply,
            enabled = canApply && !applying,
            modifier = Modifier.weight(1.25f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Icon(Icons.Default.Check, null, Modifier.size(20.dp))
            Text(
                stringResource(R.string.pattern_image_apply_adjustment),
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PatternStraighteningOutline(
    label: Int,
    onClick: () -> Unit,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = if (enabled) BorderStroke(1.dp, color) else ButtonDefaults.outlinedButtonBorder(false),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (icon != null) {
            // Rotation direction is absolute, even when the device uses a right-to-left locale.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Icon(icon, null, Modifier.padding(end = 4.dp).size(20.dp))
            }
        }
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}
