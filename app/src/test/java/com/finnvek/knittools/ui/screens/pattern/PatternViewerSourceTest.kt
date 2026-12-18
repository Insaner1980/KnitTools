package com.finnvek.knittools.ui.screens.pattern

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternViewerSourceTest {
    @Test
    fun `source blocks reject missing or out of order markers`() {
        listOf("body<end>", "<start>body", "<end>body<start>").forEach { source ->
            assertThrows(IllegalStateException::class.java) { source.blockBetween("<start>", "<end>") }
        }
    }

    @Test
    fun `page jump input is not reset when the reading line changes page`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)

        assertTrue(source.contains("var pageInput by rememberSaveableText((currentPage + 1).toString(), totalPages)"))
    }

    @Test
    fun `renderer errors are not displayed from raw exception messages`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)

        assertFalse(source.contains("rendererError = error.message"))
        assertTrue(source.contains("rendererError = patternOpenFailed"))
    }

    @Test
    fun `project pattern viewer uses persisted reading line state`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)

        assertTrue(source.contains("readingLineEnabled = selectedDocument?.readingLineEnabled == true"))
        assertTrue(source.contains("readingLineYFraction = readingLinePreviewYFraction"))
        assertTrue(source.contains("counterViewModel.setReadingLineEnabled(enabled, selectedDocument?.id)"))
        assertTrue(manualReadingLineCommit.containsMatchIn(source))
    }

    @Test
    fun `library pattern viewer keeps reading guides session local`() {
        val viewer =
            ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN).blockBetween(
                "fun LibraryPatternViewerScreen(",
                "@Composable\ninternal fun rememberPatternRenderState",
            )

        assertTrue(viewer.contains("var readingLineEnabled by rememberSaveable(patternUri)"))
        assertTrue(viewer.contains("var readingLineYFraction by rememberSaveable(patternUri)"))
        assertTrue(viewer.contains("readingLineYFraction = horizontalPreview ?: readingLineYFraction"))
        assertTrue(viewer.contains("onReadingLineDragCancel = { horizontalPreview = null }"))
        assertTrue(viewer.contains("var verticalReadingGuideEnabled by rememberSaveable(patternUri)"))
        assertTrue(viewer.contains("var verticalReadingGuideXFraction by rememberSaveable(patternUri)"))
    }

    @Test
    fun `library pattern viewer does not receive or write project state`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val libraryViewer =
            source.blockBetween(
                "fun LibraryPatternViewerScreen(",
                "@Composable\ninternal fun rememberPatternRenderState",
            )

        assertFalse(libraryViewer.contains("CounterViewModel"))
        assertFalse(libraryViewer.contains("counterViewModel"))
        assertFalse(libraryViewer.contains("projectId"))
        assertFalse(libraryViewer.contains("PatternAnnotationRepository"))
    }

    @Test
    fun `reading line is toggled from its reader menu and drawn in transformed pdf layer`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val viewport = ProjectSourceFiles.read(PATTERN_DOCUMENT_VIEWPORT)

        assertTrue(source.contains("R.string.pattern_show_reading_line"))
        assertTrue(source.contains("R.string.pattern_hide_reading_line"))
        assertTrue(
            viewport.contains(".transformable(state = transformableState, canPan = { viewportState.scale > 1f })"),
        )
        assertTrue(source.contains("ReadingLineOverlay("))
        val graphicsLayerIndex = viewport.indexOf(".graphicsLayer(")
        assertTrue(graphicsLayerIndex >= 0)
        assertTrue(graphicsLayerIndex < viewport.indexOf("overlay(layout)"))
        val handle = ProjectSourceFiles.read(PATTERN_READING_LINE_HANDLE)
        assertTrue(viewport.indexOf("PatternReadingLineViewport(") in 0 until graphicsLayerIndex)
        assertTrue(handle.indexOf("PatternReadingLineHandle(readingLine, position)") > handle.indexOf("content()"))
    }

    @Test
    fun `reading line drag has separate live update and drag end commit callbacks`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val handle = ProjectSourceFiles.read(PATTERN_READING_LINE_HANDLE)

        assertTrue(source.contains("val onReadingLineYFractionCommit: (Float) -> Unit"))
        assertTrue(source.contains("onYFractionChange = actions.onReadingLineYFractionChange"))
        assertTrue(source.contains("onYFractionCommit = actions.onReadingLineYFractionCommit"))
        assertTrue(handle.contains("line.actions.onYFractionCommit(releasedFraction)"))
        assertTrue(handle.contains("line.actions.onYFractionChange(next)"))
        assertTrue(handle.contains("initialLineY + (pointerY - down.position.y)"))
        assertTrue(handle.contains("transform.screenToPage("))
    }

    @Test
    fun `reading line label uses current count and localized theme styling`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val documentBlock =
            source.blockBetween(
                "PatternDocumentViewport(",
                "internal fun ReadingLineOverlay(",
            )
        val overlayBlock =
            source.blockBetween(
                "internal fun ReadingLineOverlay(",
                "private fun PatternViewerMessage(",
            )

        val viewport = ProjectSourceFiles.read(PATTERN_READING_LINE_HANDLE)
        assertTrue(documentBlock.contains("countSlot = state.countSlot"))
        assertTrue(viewport.contains("val countSlot: MainCounterCountSlot? = null"))
        assertTrue(viewport.contains("readingLine.countSlot?.let { countSlot ->"))
        assertTrue(viewport.contains("ReadingLineRowLabel(countSlot)"))
        assertTrue(overlayBlock.contains("mainCounterCountText(countSlot)"))
        assertFalse(overlayBlock.contains("R.string.current_row_short"))
        assertTrue(overlayBlock.contains("MaterialTheme.colorScheme.primaryContainer"))
        assertTrue(overlayBlock.contains("MaterialTheme.colorScheme.onPrimaryContainer"))
    }

    @Test
    fun `reading line label does not hardcode visible counter text`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val overlayBlock =
            source.blockBetween(
                "internal fun ReadingLineOverlay(",
                "private fun PatternViewerMessage(",
            )

        assertFalse(overlayBlock.contains("\"Row "))
        assertFalse(overlayBlock.contains("\"Kerros "))
        assertFalse(overlayBlock.contains("Text(\""))
        assertTrue(overlayBlock.contains("mainCounterCountText(countSlot)"))
    }

    // CPD-OFF: Testin skenaariokohtainen asetelma pidetaan paikallisena ja luettavana.
    @Test
    fun `project reading line drag commit pauses follow without creating a row marker`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        val libraryViewer =
            source.blockBetween(
                "fun LibraryPatternViewerScreen(",
                "@Composable\ninternal fun rememberPatternRenderState",
            )

        assertTrue(projectViewer.contains("onReadingLineYFractionCommit = { yFraction ->"))
        // CPD-ON
        assertTrue(projectViewer.contains("val sanitizedYFraction = sanitizeReadingLineYFraction(yFraction)"))
        assertTrue(manualReadingLineCommit.containsMatchIn(projectViewer))
        assertFalse(
            projectViewer
                .blockBetween(
                    "onReadingLineYFractionCommit = { yFraction ->",
                    "onReadingLineDragCancel = {",
                ).contains("upsertPatternRowMarker"),
        )
        assertFalse(libraryViewer.contains("upsertPatternRowMarker"))
    }

    @Test
    fun `project reading line drag live updates preview state without persistence write`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        val contentActions =
            projectViewer.blockBetween(
                "PatternViewerContentActions(",
                "modifier =",
            )

        assertTrue(projectViewer.contains("var readingLinePreviewYFraction by remember(selectedDocument?.id)"))
        assertTrue(projectViewer.contains("var isReadingLineDragging by remember(selectedDocument?.id)"))
        assertTrue(
            projectViewer.contains(
                "LaunchedEffect(selectedDocument?.id, selectedDocument?.readingLineYFraction)",
            ),
        )
        assertTrue(projectViewer.contains("if (!isReadingLineDragging)"))
        assertTrue(projectViewer.contains("selectedDocument?.readingLineYFraction ?: DEFAULT_READING_LINE_Y_FRACTION"))
        assertTrue(projectViewer.contains("readingLineYFraction = readingLinePreviewYFraction"))
        assertTrue(projectViewer.contains("onReadingLineYFractionChange = { yFraction ->"))
        assertTrue(projectViewer.contains("isReadingLineDragging = true"))
        assertTrue(projectViewer.contains("readingLinePreviewYFraction = sanitizeReadingLineYFraction(yFraction)"))
        assertFalse(
            contentActions.contains("onReadingLineYFractionChange = counterViewModel::updateReadingLineYFraction"),
        )
    }

    @Test
    fun `project reading line drag cancel restores committed preview without persistence write`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        assertTrue(projectViewer.contains("onReadingLineDragCancel = {"))
        val cancel = projectViewer.blockBetween("onReadingLineDragCancel = {", "onVerticalGuideDragStart =")
        assertTrue(cancel.contains("isReadingLineDragging = false"))
        assertTrue(cancel.contains("readingLinePreviewYFraction ="))
        assertTrue(cancel.contains("selectedDocument?.readingLineYFraction ?: DEFAULT_READING_LINE_Y_FRACTION"))
        assertFalse(cancel.contains("counterViewModel."))
        val handle = ProjectSourceFiles.read(PATTERN_READING_LINE_HANDLE)
        assertTrue(handle.contains("if (dragging && !committed) line.actions.onDragCancel()"))
    }

    @Test
    fun `reading line overlay exposes drag start and cancel callbacks`() {
        val handle = ProjectSourceFiles.read(PATTERN_READING_LINE_HANDLE)

        assertTrue(handle.contains("actions: ReadingLineOverlayActions"))
        assertTrue(handle.contains("val onDragStart: () -> Unit"))
        assertTrue(handle.contains("val onDragCancel: () -> Unit"))
        assertTrue(handle.contains("line.actions.onDragStart()"))
        assertTrue(handle.contains("line.actions.onDragCancel()"))
    }

    @Test
    fun `pattern row marker upsert replaces same row page pair`() {
        val source = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val upsertBlock =
            source.blockBetween(
                "fun upsertPatternRowMarker(",
                "fun mergePatternRowMarkers(",
            )

        assertTrue(upsertBlock.contains("markers.indexOfFirst { it.row == row && it.page == page }"))
        assertTrue(upsertBlock.contains("markers[index] = marker"))
        assertTrue(upsertBlock.contains("markers += marker"))
    }

    @Test
    fun `project pattern viewer observes repository-owned reading line location`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val repository = ProjectSourceFiles.read(COUNTER_REPOSITORY)

        assertFalse(viewer.contains("TrackReadingLineForCurrentRow("))
        assertTrue(viewer.contains("val currentPage = selectedDocument?.currentPage ?: 0"))
        assertTrue(repository.contains("resolveReadingLineLocation("))
        assertTrue(repository.contains("updateViewerStateInTransaction("))
    }

    @Test
    fun `external document add returns duplicate feedback to the documents sheet`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val picker = source.blockBetween("if (showDocumentPicker) {", "onImportFromRavelry = onImportFromRavelry")
        val externalImport = picker.substringAfter("onDocumentSelected =")

        assertTrue(externalImport.contains("result !is ProjectDocumentMutationResult.Added"))
        assertTrue(externalImport.contains("patternViewerViewModel.handleDocumentAddResult(result)"))
        assertTrue(externalImport.contains("showAddError()"))
        assertTrue(picker.contains("showDocumentSheet = true"))
    }

    @Test
    fun `repository parses row mapping before page-aware resolution`() {
        val repository = ProjectSourceFiles.read(COUNTER_REPOSITORY)
        val followBlock =
            repository.blockBetween(
                "private suspend fun applyReadingLineFollow(",
                "private suspend fun viewerDocument(",
            )

        assertTrue(followBlock.contains("parseMapping(document.rowMapping)"))
        assertTrue(followBlock.contains("resolveReadingLineLocation("))
    }

    // CPD-OFF: Lahdekooditesti toistaa tarkoituksella saman projektin ja kirjaston rajauksen.
    @Test
    fun `project pattern viewer exposes row marker controls with an open document`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        val libraryViewer =
            source.blockBetween(
                "fun LibraryPatternViewerScreen(",
                "@Composable\ninternal fun rememberPatternRenderState",
            )

        assertTrue(projectViewer.contains("currentRow = counterSlot.count.takeIf { patternUri != null }"))
        assertTrue(projectViewer.contains("onSaveReadingLineAsCurrentRow = {"))
        assertTrue(projectViewer.contains("counterViewModel.upsertPatternRowMarker("))
        assertTrue(projectViewer.contains("onClearReadingLineRowMarker = {"))
        assertTrue(projectViewer.contains("counterViewModel.removePatternRowMarker("))
        assertTrue(projectViewer.contains("row = counterState.counter.count"))
        assertTrue(projectViewer.contains("page = currentPage"))
        assertTrue(projectViewer.contains("onClearReadingLinePageMarkers = {"))
        assertTrue(projectViewer.contains("counterViewModel.removePatternRowMarkersForPage("))
        assertFalse(libraryViewer.contains("removePatternRowMarker"))
        assertFalse(libraryViewer.contains("removePatternRowMarkersForPage"))
        assertFalse(libraryViewer.contains("pattern_save_line_as_row"))
    }
    // CPD-ON

    @Test
    fun `project pattern viewer exposes two point calibration and merges accepted markers`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        val libraryViewer =
            source.blockBetween(
                "fun LibraryPatternViewerScreen(",
                "@Composable\ninternal fun rememberPatternRenderState",
            )

        assertTrue(projectViewer.contains("var rowCalibrationState by"))
        assertTrue(projectViewer.contains("rememberSaveable(stateSaver = RowCalibrationState.Saver)"))
        assertTrue(projectViewer.contains("selectedDocument.id == it.documentId"))
        assertTrue(projectViewer.contains("selectedDocument.rowMapping == it.expectedMapping"))
        assertTrue(projectViewer.contains("onStartRowCalibration = {"))
        assertTrue(projectViewer.contains("counterViewModel.setReadingLineEnabled(true, selectedDocument?.id)"))
        assertTrue(projectViewer.contains("RowCalibrationPanel("))
        assertTrue(projectViewer.contains("createCalibrationRowMarkers("))
        val saves = projectViewer.blockBetween("val calibrationActions =", "BackHandler(enabled =")
        assertTrue(saves.contains("val firstY = sanitizeReadingLineYFraction(readingLinePreviewYFraction)"))
        assertTrue(saves.contains("RowMarker(firstRow, currentPage, firstY)"))
        assertTrue(saves.contains("calibrationState.toCalibrationMarkers(currentPage, readingLinePreviewYFraction)"))
        assertFalse(saves.contains("selectedDocument?.readingLineYFraction"))
        assertTrue(projectViewer.contains("counterViewModel.mergePatternRowMarkers("))
        assertTrue(projectViewer.contains("expectedMapping = selectedDocument?.rowMapping"))
        assertTrue(projectViewer.contains("documentRowMapping = calibrationState.expectedMapping"))
        assertTrue(projectViewer.contains("rowCalibrationState = null"))
        assertFalse(libraryViewer.contains("RowCalibrationPanel("))
        assertFalse(libraryViewer.contains("mergePatternRowMarkers"))
    }

    @Test
    fun `row calibration keeps invalid input local and shows localized error`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val calibrationBlock =
            source.blockBetween(
                "internal data class RowCalibrationState(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )

        assertTrue(calibrationBlock.contains("showInvalidRowError: Boolean"))
        val rejectedSave =
            source.blockBetween("if (markers == null) {", "counterViewModel.mergePatternRowMarkers(")
        assertTrue(rejectedSave.contains("invalidRowInput = calibrationState.rowInput.takeUnless { positionError }"))
        assertTrue(rejectedSave.contains("showPositionError = positionError"))
        assertFalse(rejectedSave.contains("rowCalibrationState = null"))
        assertTrue(calibrationBlock.contains("pattern_calibration_invalid_row"))
        assertTrue(calibrationBlock.contains("rowInput.toIntOrNull()"))
        assertFalse(calibrationBlock.contains("mergePatternRowMarkers(markers) } ?:"))
    }

    @Test
    fun `pattern viewer top bar renders row marker menu items from string resources`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val guideMenu =
            source.blockBetween(
                "private fun PatternReadingOptionsMenu(",
                "@Composable\nprivate fun PatternPageJumpDialog",
            )

        assertTrue(guideMenu.contains("R.string.pattern_set_row_marker_here"))
        assertTrue(guideMenu.contains("R.string.pattern_clear_row_mark"))
        assertTrue(guideMenu.contains("R.string.pattern_clear_page_marks"))
        assertTrue(guideMenu.contains("state.countLabelType.calibrationTitleRes"))
        assertTrue(source.contains("MainCounterLabelType.ROWS -> R.string.pattern_calibrate_rows"))
        assertTrue(guideMenu.contains("val currentRow = state.currentRow ?: return"))
        assertTrue(guideMenu.contains("mainCounterCountTextInline(MainCounterCountSlot("))
        assertFalse(guideMenu.contains("R.string.pattern_annotation_export_pdf"))
        assertTrue(guideMenu.contains("actions.onSaveReadingLineAsCurrentRow()"))
        assertTrue(guideMenu.contains("actions.onClearReadingLineRowMarker()"))
        assertTrue(guideMenu.contains("actions.onClearReadingLinePageMarkers()"))
        assertTrue(guideMenu.contains("actions.onStartRowCalibration()"))
    }

    @Test
    fun `project pattern viewer guards row marker options when no pdf is attached`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val projectViewer =
            source.blockBetween(
                "fun PatternViewerScreen(",
                "@OptIn(ExperimentalMaterial3Api::class)\n@Composable\nfun LibraryPatternViewerScreen",
            )
        val overflowMenu =
            source.blockBetween(
                "private fun PatternReadingOptionsMenu(",
                "@Composable\nprivate fun PatternPageJumpDialog",
            )

        assertTrue(projectViewer.contains("val rowMarkers = remember(selectedDocument?.rowMapping)"))
        assertTrue(projectViewer.contains("currentRow = counterSlot.count.takeIf { patternUri != null }"))
        assertTrue(projectViewer.contains("hasCurrentRowMarker ="))
        assertTrue(projectViewer.contains("hasPageRowMarkers ="))
        assertTrue(overflowMenu.contains("if (state.hasCurrentRowMarker)"))
        assertTrue(overflowMenu.contains("if (state.hasPageRowMarkers)"))
    }

    @Test
    fun `counter view model can remove row markers by row page and by page`() {
        val source = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val currentMarkersBlock =
            source.blockBetween(
                "private fun currentPatternRowMarkers(",
                "private fun persistCount(",
            )
        val removeRowBlock =
            source.blockBetween(
                "fun removePatternRowMarker(",
                "fun removePatternRowMarkersForPage(",
            )
        val removePageBlock =
            source.blockBetween(
                "fun removePatternRowMarkersForPage(",
                "fun mergePatternRowMarkers(",
            )

        assertTrue(removeRowBlock.contains("currentPatternRowMarkers(documentId, documentRowMapping)"))
        assertTrue(removeRowBlock.contains("filterNot { it.row == row && it.page == page }"))
        assertTrue(removeRowBlock.contains("if (markers.size == currentMarkers.size) return"))
        assertTrue(
            removeRowBlock.contains(
                "updatePatternRowMapping(serializeMapping(markers), documentId, documentRowMapping)",
            ),
        )
        assertTrue(removePageBlock.contains("currentPatternRowMarkers(documentId, documentRowMapping)"))
        assertTrue(removePageBlock.contains("filterNot { it.page == page }"))
        assertTrue(removePageBlock.contains("if (markers.size == currentMarkers.size) return"))
        assertTrue(
            removePageBlock.contains(
                "updatePatternRowMapping(serializeMapping(markers), documentId, documentRowMapping)",
            ),
        )
        assertTrue(currentMarkersBlock.contains("return parseMapping(mapping)"))
    }

    @Test
    fun `counter view model skips row marker writes without pdf or matching markers`() {
        val source = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)
        val upsertBlock =
            source.blockBetween(
                "fun upsertPatternRowMarker(",
                "fun removePatternRowMarker(",
            )
        val removeRowBlock =
            source.blockBetween(
                "fun removePatternRowMarker(",
                "fun removePatternRowMarkersForPage(",
            )
        val removePageBlock =
            source.blockBetween(
                "fun removePatternRowMarkersForPage(",
                "fun mergePatternRowMarkers(",
            )
        val mergeBlock =
            source.blockBetween(
                "fun mergePatternRowMarkers(",
                "private fun persistCount(",
            )
        val currentMarkersBlock =
            source.blockBetween(
                "private fun currentPatternRowMarkers(",
                "private fun persistCount(",
            )

        listOf(upsertBlock, removeRowBlock, removePageBlock, mergeBlock).forEach { block ->
            assertTrue(block.contains("currentPatternRowMarkers(documentId, documentRowMapping)"))
        }
        assertTrue(currentMarkersBlock.contains("val state = _uiState.value"))
        assertTrue(currentMarkersBlock.contains("if (documentId == null && state.patternUri == null) return null"))
        assertTrue(
            currentMarkersBlock.contains(
                "val mapping = if (documentId == null) state.patternRowMapping else documentRowMapping",
            ),
        )
        assertTrue(removeRowBlock.contains("currentPatternRowMarkers(documentId, documentRowMapping)"))
        assertTrue(removeRowBlock.contains("if (markers.size == currentMarkers.size) return"))
        assertTrue(removePageBlock.contains("currentPatternRowMarkers(documentId, documentRowMapping)"))
        assertTrue(removePageBlock.contains("if (markers.size == currentMarkers.size) return"))
    }

    @Test
    fun `localized pattern viewer strings include row marker controls`() {
        ProjectSourceFiles.localizedStringFiles().forEach { stringsFile ->
            val strings = ProjectSourceFiles.read(stringsFile)

            listOf(
                "pattern_clear_row_mark",
                "pattern_clear_page_marks",
                "pattern_calibrate_rows",
                "pattern_calibration_first_row",
                "pattern_calibration_last_row",
                "pattern_calibration_invalid_row",
            ).forEach { key ->
                assertTrue("Missing $key in $stringsFile", strings.hasStringResource(key))
            }
        }
    }

    @Test
    fun `reading line controls stay out of counter screen`() {
        val counterScreen = ProjectSourceFiles.read(COUNTER_SCREEN)

        assertFalse(counterScreen.contains("pattern_show_reading_line"))
        assertFalse(counterScreen.contains("pattern_hide_reading_line"))
        assertFalse(counterScreen.contains("ReadingLineOverlay"))
    }

    @Test
    fun `pdf viewport owns zoom pan reset scroll and coordinate transform`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val viewport = ProjectSourceFiles.read(PATTERN_DOCUMENT_VIEWPORT)

        assertTrue(viewer.contains("PatternDocumentViewport("))
        assertFalse(viewer.contains("rememberTransformableState"))
        assertTrue(viewport.contains("rememberTransformableState"))
        assertTrue(viewport.contains("viewportState.reset()"))
        assertTrue(viewport.contains("val scrollState = rememberScrollState()"))
        assertTrue(viewport.contains(".verticalScroll(scrollState)"))
        assertTrue(viewport.contains("toPageCoordinateTransform(pageSize)"))
    }

    @Test
    fun `hidden editable annotation layer disables pointer input`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val interactionOverlay = viewer.blockBetween("interactionOverlay =", "PatternAnnotationInputOverlay(")
        val normalizedGuard = interactionOverlay.replace(Regex("\\s+"), "")

        assertTrue(
            normalizedGuard.contains(
                // Lukutilassa ei piirretä, vaikka edellinen työkalu olisi vielä valittuna.
                "if(state.annotationMode&&editableLayerVisible&&" +
                    "state.annotationState.editableLayerId!=null&&" +
                    "state.annotationState.activeTool!=PatternAnnotationTool.BROWSE)",
            ),
        )
    }

    @Test
    fun `page render clears the previous bitmap before rendering the next page`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val renderProducer = viewer.blockBetween("produceState<Bitmap?>(", "return PatternRenderState(")
        val resetIndex = renderProducer.indexOf("value = null")
        val rendererLookupIndex = renderProducer.indexOf("val activeRenderer")

        assertTrue(resetIndex >= 0)
        assertTrue(resetIndex < rendererLookupIndex)
    }

    @Test
    fun `annotated export filename comes from string resources`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)

        assertTrue(viewer.contains("R.string.pattern_annotation_export_default_name"))
        assertTrue(viewer.contains("R.string.pattern_annotation_export_filename"))
        assertFalse(viewer.contains("?: \"pattern\""))
        assertFalse(viewer.contains("-annotated.pdf"))
    }

    @Test
    fun `annotated export preflights before opening SAF destination`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val viewModel = ProjectSourceFiles.read(PATTERN_ANNOTATION_VIEW_MODEL)
        val request =
            viewModel.blockBetween(
                "fun requestAnnotatedPdfExport(context: PatternPdfExportContext)",
                "fun launchExportDestination(",
            )
        val preflightIndex = request.indexOf("exporter.preflight(")
        val destinationRequestIndex = request.indexOf("exportDestinationChannel.trySend(request.id)")

        assertTrue(preflightIndex >= 0)
        assertTrue(destinationRequestIndex > preflightIndex)
        assertTrue(request.contains("}.onSuccess {"))
        // Both viewers connect the menu action to the shared export preflight.
        assertEquals(
            2,
            Regex("\\.withAnnotations\\(annotationMode, annotationViewModel, exportContext\\)").findAll(viewer).count(),
        )
        val topBarActions =
            viewer.blockBetween(
                "private fun TopBarActions.withAnnotations(",
                "@OptIn(ExperimentalMaterial3Api::class)",
            )
        assertTrue(
            topBarActions.contains(
                "onExportAnnotations = { exportContext?.let(annotationViewModel::requestAnnotatedPdfExport) }",
            ),
        )
        assertTrue(viewer.contains("CollectWithLifecycleEffect({ exportRequests }) { requestId ->"))
        assertTrue(viewer.contains("annotationActions.onLaunchExportDestination(requestId, state.exportContext)"))
        assertTrue(viewer.contains("exportLauncher.launch(exportFilename)"))
        assertTrue(viewer.contains("pendingExportRequestId by rememberSaveable"))
    }

    @Test
    fun `shared SAF callback captures request registration identity and consumes nullable destination`() {
        val viewer = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val callback = viewer.blockBetween("key(requestId) {", "val viewportFocusRequester")
        assertTrue(callback.contains("rememberLauncherForActivityResult("))
        assertTrue(callback.contains("ActivityResultContracts.CreateDocument(\"application/pdf\")"))
        assertTrue(callback.contains("if (pendingExportRequestId == requestId) pendingExportRequestId = null"))
        assertTrue(callback.contains("destination == null || destination.isWritableExportDocument(context)"))
        assertTrue(callback.contains("annotationActions.onRejectExportDestination(requestId)"))
        assertTrue(
            callback.contains("annotationActions.onExport(requestId, state.exportContext, destination, exportStyle)"),
        )
        assertFalse(callback.contains("val requestId = pendingExportRequestId"))
        assertFalse(callback.contains("destination != null"))
        assertFalse(viewer.contains("pendingExportSource"))
        assertTrue(viewer.contains("SideEffect { annotationActions.onExportContextChanged(state.exportContext) }"))
        val disposal = viewer.blockBetween("DisposableEffect(exportRequests, activity)", "var pendingExportRequestId")
        assertTrue(disposal.contains("onDispose {"))
        assertTrue(
            disposal.contains(
                "if (activity?.isChangingConfigurations != true) annotationActions.onExportContextChanged(null)",
            ),
        )
        assertTrue(callback.contains("destinationLaunched by rememberSaveable"))
        assertTrue(callback.contains("if (requestId != null && !destinationLaunched)"))
        val launchedIndex = callback.indexOf("destinationLaunched = true")
        assertTrue(launchedIndex >= 0)
        assertTrue(callback.indexOf("exportLauncher.launch(exportFilename)") > launchedIndex)
        assertTrue(viewer.contains("owner = PatternAnnotationOwner.Project(document.projectId, document.documentKey)"))
        assertTrue(viewer.contains("projectDocumentId = document.id"))
        assertTrue(viewer.contains("PatternPdfExportContext(it.toUri(), annotationState.owner)"))
    }

    private companion object {
        val manualReadingLineCommit =
            Regex(
                """counterViewModel\.commitManualReadingLinePosition\(\s*""" +
                    """sanitizedYFraction,\s*selectedDocument\?\.id,\s*documentSelectionVersion,?\s*\)""",
            )
        const val PATTERN_ANNOTATION_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModel.kt"
        const val PATTERN_DOCUMENT_VIEWPORT =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternDocumentViewport.kt"
        const val PATTERN_READING_LINE_HANDLE =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternReadingLineHandle.kt"
        const val COUNTER_SCREEN =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt"
        const val COUNTER_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt"
        const val COUNTER_REPOSITORY =
            "app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt"
    }
}

class PatternViewerBookmarkSourceTest {
    @Test
    fun `bookmark jump focuses the persisted bookmark page`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val jumpBlock =
            source.blockBetween(
                "is PatternViewerEvent.BookmarkJumped -> {",
                "accessibilityAnnouncement =",
            )

        assertTrue(jumpBlock.contains("pageIndex = event.bookmark.pageIndex"))
    }

    @Test
    fun `bookmark jump entry points keep feedback sheet open until success`() {
        val source = ProjectSourceFiles.read(PATTERN_VIEWER_SCREEN)
        val sheet = source.blockBetween("if (showBookmarkSheet) {", "if (showDocumentSheet) {")
        val success = source.blockBetween("is PatternViewerEvent.BookmarkJumped -> {", "accessibilityAnnouncement =")

        assertTrue(sheet.contains("onJump = patternViewerViewModel::jumpToBookmark"))
        assertTrue(sheet.contains("onPrevious = patternViewerViewModel::jumpToPreviousBookmark"))
        assertTrue(sheet.contains("onNext = patternViewerViewModel::jumpToNextBookmark"))
        assertTrue(sheet.contains("onDismiss = { showBookmarkSheet = false }"))
        assertTrue(sheet.contains("onClearError = patternViewerViewModel::clearError"))
        assertFalse(sheet.substringAfter("onAdd =").contains("showBookmarkSheet = false"))
        assertTrue(success.contains("showBookmarkSheet = false"))
        assertTrue(success.contains("requestId = event.requestId"))
        assertTrue(success.contains("yFraction = event.bookmark.yFraction"))
        assertTrue(source.contains("if (viewportFocusRequest?.requestId == requestId)"))
        assertTrue(source.contains("viewportFocusRequest = null"))
    }

    @Test
    fun `bookmark failure surface localizes errors and retains jump retry and dismissal`() {
        val sheet =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternBookmarkSheet.kt",
            )

        assertTrue(sheet.contains("state.error?.let { stringResource(it.messageRes()) }"))
        assertTrue(sheet.contains("PatternBookmarkError.JUMP_FAILURE -> R.string.generic_error_unknown"))
        assertTrue(sheet.contains("PatternBookmarkError.STALE_DOCUMENT -> R.string.pattern_bookmark_stale_document"))
        assertTrue(sheet.contains("PatternBookmarkError.NOT_FOUND -> R.string.pattern_bookmark_not_found"))
        assertTrue(sheet.contains("onClick = actions.onClearError"))
        assertTrue(sheet.contains("onDismissRequest = actions.onDismiss"))
        assertTrue(sheet.contains("onJump = { actions.onJump(bookmark.id) }"))
        assertTrue(sheet.contains("enabled = state.canGoPrevious && !state.isMutating"))
        assertTrue(sheet.contains("enabled = state.canGoNext && !state.isMutating"))
    }
}

private const val PATTERN_VIEWER_SCREEN =
    "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerScreen.kt"

internal fun String.blockBetween(
    start: String,
    end: String,
): String {
    val startIndex = indexOf(start)
    check(startIndex >= 0) { "Missing start marker: $start" }
    val contentStart = startIndex + start.length
    val endIndex = indexOf(end, contentStart)
    check(endIndex >= contentStart) { "Missing following end marker: $end" }
    return substring(contentStart, endIndex)
}

private fun String.hasStringResource(key: String): Boolean =
    Regex("""<string\s+name="$key"(\s|>)""").containsMatchIn(this)
