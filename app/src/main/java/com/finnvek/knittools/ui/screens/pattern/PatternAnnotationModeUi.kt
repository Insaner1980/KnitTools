package com.finnvek.knittools.ui.screens.pattern

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.SheetTitle
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.ComponentDimens

/**
 * Lukijan merkintätila. Lukutilassa ohje täyttää näytön; työkalut tulevat esiin vasta
 * Merkitse-toiminnosta. Aina näkyvät tasot ja työkalurivi veivät 40 % näytöstä.
 */
internal data class AnnotationModeControls(
    val active: Boolean,
    val toggle: () -> Unit,
    val showLayers: Boolean,
    val openLayers: () -> Unit,
    val closeLayers: () -> Unit,
)

@Composable
internal fun rememberAnnotationModeControls(
    patternUri: String?,
    activeTool: PatternAnnotationTool,
    onToolSelected: (PatternAnnotationTool) -> Unit,
): AnnotationModeControls {
    var active by rememberSaveable(patternUri) { mutableStateOf(false) }
    var showLayers by rememberSaveable(patternUri) { mutableStateOf(false) }
    val documentLoaded = patternUri != null
    val annotationActive = documentLoaded && active
    BackHandler(enabled = annotationActive) { active = false }
    // Lukutilassa kosketus selaa: edellisellä kerralla valittu kynä ei saa jäädä piirtämään.
    LaunchedEffect(annotationActive, activeTool) {
        if (!annotationActive &&
            activeTool != PatternAnnotationTool.BROWSE
        ) {
            onToolSelected(PatternAnnotationTool.BROWSE)
        }
    }
    return AnnotationModeControls(
        active = annotationActive,
        toggle = {
            if (documentLoaded) {
                active = !active
                if (active && activeTool == PatternAnnotationTool.BROWSE) onToolSelected(PatternAnnotationTool.PEN)
            }
        },
        showLayers = documentLoaded && showLayers,
        openLayers = { if (documentLoaded) showLayers = true },
        closeLayers = { showLayers = false },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PatternAnnotationLayersSheet(
    state: PatternAnnotationUiState,
    onMasterVisibilityChange: (Boolean) -> Unit,
    onProjectVisibilityChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        AdaptiveModalWindow()
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ComponentDimens.FormSheetHorizontalPadding)
                    .padding(bottom = ComponentDimens.LargeContentPadding),
            verticalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
        ) {
            SheetTitle(text = stringResource(R.string.pattern_annotations_layers))
            PatternAnnotationLayerPanel(
                state = state,
                onMasterVisibilityChange = onMasterVisibilityChange,
                onProjectVisibilityChange = onProjectVisibilityChange,
                showTitle = false,
            )
        }
    }
}
