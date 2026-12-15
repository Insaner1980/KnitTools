package com.finnvek.knittools.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** PDF-lukijan palkit. Matalassa ikkunassa (vaakapuhelin) palkit tiivistyvät, jotta ohjetta näkyy enemmän. */
object PatternViewerDimens {
    const val HIGHLIGHTER_PALETTE_WINDOW_FRACTION = 0.4f
    val CompactTopBarHeight = 48.dp
    val BottomBarHorizontalPadding = 16.dp
    val BottomBarVerticalPadding = 10.dp
    val BottomBarButtonSize = 48.dp
    val BottomBarRowSpacing = 4.dp
    val BottomBarCountSpacing = 8.dp
    val LibraryBottomBarHorizontalPadding = 8.dp
    val LibraryBottomBarVerticalPadding = 6.dp
    val ReadingToolbarIconSize = 28.dp
    val ReadingToolbarCheckSize = 12.dp
    val ReadingMenuMinWidth = 240.dp
    val ReadingMenuMaxWidth = 288.dp
    val ReadingMenuGap = 8.dp
    val ReadingLineLabelGap = 4.dp
    val ReadingLineThickness = 2.dp
    val ReadingLineHandleSize = 48.dp
    val ReadingLineHandleRadius = 6.dp
    const val READING_LINE_BAND_HEIGHT_FRACTION = 0.045f
    val ReadingLineMinimumBandHeight = 24.dp
    val DocumentStatusGap = 8.dp
    val DocumentInfoLineSpacing = 2.dp
    val DocumentWebsiteGap = 12.dp
    val CalibrationPanelElevation = 2.dp
    val CalibrationInstructionGap = 4.dp
    val CalibrationFieldGap = 12.dp
    val CalibrationActionGap = 8.dp
    val CalibrationStepGap = 16.dp
    val CalibrationToolbarPadding = 12.dp
    val CalibrationToolbarInlineWidth = 540.dp
    val CalibrationNumberWidth = 100.dp
    val CalibrationNumberMinHeight = 48.dp
    val CalibrationNumberInset = 4.dp
    val CalibrationNumberContentPadding = 10.dp

    /** Matalassa ikkunassa painikkeiden 48 dp:n kosketusalue riittää palkin korkeudeksi. */
    fun bottomBarVerticalPadding(
        compactHeight: Boolean,
        library: Boolean,
    ): Dp =
        when {
            compactHeight -> 0.dp
            library -> LibraryBottomBarVerticalPadding
            else -> BottomBarVerticalPadding
        }
}
