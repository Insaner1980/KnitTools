package com.finnvek.knittools.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import com.finnvek.knittools.ui.components.LocalUse24HourTime
import com.finnvek.knittools.ui.components.observeUse24HourTime

internal enum class TitleAccent {
    Primary,
    Secondary,
    Tertiary,
    Rose,
    Teal,
}

@Immutable
data class TitleAccentColors(
    val primary: Color = Color.Unspecified,
    val secondary: Color = Color.Unspecified,
    val tertiary: Color = Color.Unspecified,
    val rose: Color = Color.Unspecified,
    val teal: Color = Color.Unspecified,
)

@Immutable
data class KnitToolsExtendedColors(
    val onPhotoScrim: Color = TextPrimary,
    val surfaceTint: Color,
    val secondaryOutline: Color,
    val onSurfaceMuted: Color,
    val brandWine: Color,
    val tealAccent: Color,
    val inactiveContent: Color,
    val navBarContainer: Color,
    val navBarIndicator: Color,
    /**
     * --- Käyttötarkoituksen mukaiset pinnat: näkymät käyttävät näitä, eivät colorScheme.surface*-rooleja suoraan ---
     * Kaikkien sisältökorttien, listarivien ja toimintopalkkien pohja (Libraryn kortin väri).
     */
    val cardContainer: Color,
    /** Monivalinnassa valitun kortin pohja. */
    val selectedCardContainer: Color,
    /** Päätoiminnon pohja: jatka-kortti, uusi projekti ja laskurin valikon projektilinkki. */
    val actionContainer: Color,
    /** Pienet versaaliosio-otsikot kaikissa näkymissä. */
    val sectionLabel: Color,
    /** Taulukoiden otsikkorivi, joka erottuu kortin pohjasta. */
    val tableHeaderContainer: Color,
    /** Syötekentän pohja kortissa, dialogissa ja sheetissä (`NumberInputField`, `cardTextFieldColors`). */
    val inputFieldContainer: Color,
    val segmentedTrackOnDialog: Color,
    val onSegmentedTrackOnDialog: Color,
    val sliderInactiveTrack: Color,
    /** Tekstikenttä suoraan näkymän taustalla (hakukentät): vaaleassa teemassa kortin sävy, ei raskas khaki. */
    val screenFieldContainer: Color,
    /** Tyhjän tilan teksti näkymän taustalla, selvästi himmeämpi kuin sisältö. */
    val emptyStateText: Color,
    /** Esimerkkiarvo syötekentässä: luettava kentän pohjalla mutta selvästi oikeaa arvoa haaleampi. */
    val fieldPlaceholderText: Color,
    val paperSurface: Color,
    val paperInk: Color,
    /** Luettava teksti paperipinnalla (onboardingin ohjedemo); paperi on vaalea molemmissa teemoissa. */
    val paperText: Color,
    val primaryReadable: Color,
    val proMarkerContainer: Color,
    val proMarkerContent: Color,
    val proMarkerStitch: Color,
    val yarnSwatchNeutral: Color,
    val activityCellEmpty: Color,
    val transparentIndicator: Color,
    val activityRamp: List<Color>,
    val yarnPalette: List<Color>,
    val titleAccentColors: TitleAccentColors = TitleAccentColors(),
    val yarnActionContainer: Color = Color.Transparent,
) {
    internal fun titleAccent(role: TitleAccent): Color =
        when (role) {
            TitleAccent.Primary -> titleAccentColors.primary
            TitleAccent.Secondary -> titleAccentColors.secondary
            TitleAccent.Tertiary -> titleAccentColors.tertiary
            TitleAccent.Rose -> titleAccentColors.rose
            TitleAccent.Teal -> titleAccentColors.teal
        }
}

val LocalKnitToolsColors =
    staticCompositionLocalOf {
        KnitToolsExtendedColors(
            surfaceTint = Color.Unspecified,
            secondaryOutline = Color.Unspecified,
            onSurfaceMuted = Color.Unspecified,
            brandWine = Color.Unspecified,
            tealAccent = Color.Unspecified,
            inactiveContent = Color.Unspecified,
            navBarContainer = Color.Unspecified,
            navBarIndicator = Color.Unspecified,
            cardContainer = Color.Unspecified,
            selectedCardContainer = Color.Unspecified,
            actionContainer = Color.Unspecified,
            sectionLabel = Color.Unspecified,
            tableHeaderContainer = Color.Unspecified,
            inputFieldContainer = Color.Unspecified,
            segmentedTrackOnDialog = Color.Unspecified,
            onSegmentedTrackOnDialog = Color.Unspecified,
            sliderInactiveTrack = Color.Unspecified,
            screenFieldContainer = Color.Unspecified,
            emptyStateText = Color.Unspecified,
            fieldPlaceholderText = Color.Unspecified,
            paperSurface = Color.Unspecified,
            paperInk = Color.Unspecified,
            paperText = Color.Unspecified,
            primaryReadable = Color.Unspecified,
            proMarkerContainer = Color.Unspecified,
            proMarkerContent = Color.Unspecified,
            proMarkerStitch = Color.Unspecified,
            yarnSwatchNeutral = Color.Unspecified,
            activityCellEmpty = Color.Unspecified,
            transparentIndicator = Color.Transparent,
            activityRamp = emptyList(),
            yarnPalette = YarnColors,
        )
    }

val MaterialTheme.knitToolsColors: KnitToolsExtendedColors
    @Composable
    get() = LocalKnitToolsColors.current

// === Dark color scheme ===

internal val KnitToolsDarkColorScheme =
    darkColorScheme(
        primary = Primary,
        onPrimary = OnPrimary,
        primaryContainer = PrimaryContainer,
        onPrimaryContainer = OnAccent,
        secondary = Secondary,
        onSecondary = OnAccent,
        secondaryContainer = SecondaryContainer,
        onSecondaryContainer = TextPrimary,
        tertiary = Tertiary,
        onTertiary = OnAccent,
        tertiaryContainer = TertiaryContainer,
        onTertiaryContainer = TextPrimary,
        surface = Surface,
        surfaceVariant = SurfaceHigh,
        surfaceContainerLowest = Background,
        surfaceContainerLow = Surface,
        surfaceContainer = SurfaceHigh,
        surfaceContainerHigh = SurfaceHighest,
        surfaceContainerHighest = SurfaceHighest,
        onSurface = TextPrimary,
        onSurfaceVariant = TextSecondary,
        background = Background,
        onBackground = TextPrimary,
        error = DarkError,
        onError = OnAccent,
        errorContainer = ErrorContainer,
        onErrorContainer = TextPrimary,
        outline = TextMuted,
        outlineVariant = Divider,
    )

internal val DarkExtendedColors =
    KnitToolsExtendedColors(
        surfaceTint = SurfaceHighest,
        secondaryOutline = Divider,
        onSurfaceMuted = TextMuted,
        brandWine = DustyRose,
        tealAccent = RavelryTeal,
        inactiveContent = NavText,
        navBarContainer = NavBackground,
        navBarIndicator = NavActiveBg,
        cardContainer = SurfaceHigh,
        titleAccentColors =
            TitleAccentColors(
                primary = DarkPrimaryTitle,
                secondary = Secondary,
                tertiary = Tertiary,
                rose = DarkRoseTitle,
                teal = DarkTealTitle,
            ),
        selectedCardContainer = Primary.copy(alpha = SELECTED_CARD_ALPHA),
        actionContainer = ActionContainer,
        sectionLabel = DarkRoseTitle,
        tableHeaderContainer = SurfaceHighest,
        inputFieldContainer = SurfaceHighest,
        segmentedTrackOnDialog = DarkSurfaceDialogTrack,
        onSegmentedTrackOnDialog = TextPrimary,
        sliderInactiveTrack = DarkSliderInactiveTrack,
        screenFieldContainer = SurfaceHighest,
        emptyStateText = TextMuted,
        // TextMuted jäi SurfaceHighest-kentässä 3,9:1:een, joten tummassa teemassa toissijainen teksti.
        fieldPlaceholderText = TextSecondary,
        paperSurface = PaperSurface,
        paperInk = PaperInk,
        paperText = PaperText,
        primaryReadable = PrimaryReadable,
        proMarkerContainer = ProMarkerContainer,
        proMarkerContent = ProMarkerContent,
        proMarkerStitch = ProMarkerStitch,
        yarnSwatchNeutral = YarnSwatchNeutral,
        activityCellEmpty = ActivityCellEmpty,
        transparentIndicator = Color.Transparent,
        activityRamp = listOf(SecondaryMuted, Secondary, Tertiary, PrimaryContainer),
        yarnPalette = YarnColors,
    )

// Valitun kortin oranssi sävy taustan päällä; sama kaikissa monivalintalistoissa.
private const val SELECTED_CARD_ALPHA = 0.07f

// === Light color scheme ===

internal val KnitToolsLightColorScheme =
    lightColorScheme(
        primary = Primary,
        onPrimary = OnPrimary,
        primaryContainer = PrimaryContainer,
        onPrimaryContainer = OnAccent,
        secondary = LightSecondary,
        onSecondary = OnPrimary,
        secondaryContainer = LightSecondaryContainer,
        onSecondaryContainer = LightTextPrimary,
        tertiary = LightTertiary,
        onTertiary = OnAccent,
        tertiaryContainer = LightTertiaryContainer,
        onTertiaryContainer = LightTextPrimary,
        surface = LightSurface,
        surfaceVariant = LightSurfaceHigh,
        surfaceContainerLowest = LightBackground,
        surfaceContainerLow = LightSurface,
        surfaceContainer = LightSurfaceMediumHigh,
        surfaceContainerHigh = LightSurfaceHigh,
        surfaceContainerHighest = LightSurfaceHighest,
        onSurface = LightTextPrimary,
        onSurfaceVariant = LightTextSecondary,
        background = LightBackground,
        onBackground = LightTextPrimary,
        error = LightError,
        onError = OnPrimary,
        errorContainer = LightErrorContainer,
        onErrorContainer = LightTextPrimary,
        outline = LightTextMuted,
        outlineVariant = LightDivider,
    )

internal val LightExtendedColors =
    KnitToolsExtendedColors(
        surfaceTint = LightSurfaceHighest,
        secondaryOutline = LightDivider,
        onSurfaceMuted = LightTextMuted,
        brandWine = LightDustyRose,
        tealAccent = LightRavelryTeal,
        inactiveContent = LightNavText,
        navBarContainer = LightNavBackground,
        navBarIndicator = LightNavActiveBg,
        cardContainer = LightCardContainer,
        titleAccentColors =
            TitleAccentColors(
                primary = LightPrimaryTitle,
                secondary = LightSecondary,
                tertiary = LightTertiaryTitle,
                rose = LightRoseTitle,
                teal = LightTealTitle,
            ),
        selectedCardContainer = Primary.copy(alpha = SELECTED_CARD_ALPHA),
        actionContainer = LightActionContainer,
        sectionLabel = LightSectionLabel,
        // Kortin sävy: tumma khakikaista oli vanhan paletin jäänne taulukoiden yläpuolella.
        tableHeaderContainer = LightCardContainer,
        inputFieldContainer = LightInputField,
        segmentedTrackOnDialog = LightSurfaceHighest,
        onSegmentedTrackOnDialog = LightTextPrimary,
        sliderInactiveTrack = LightSliderInactiveTrack,
        screenFieldContainer = LightCardContainer,
        emptyStateText = LightEmptyStateText,
        fieldPlaceholderText = LightEmptyStateText,
        paperSurface = LightPaperSurface,
        paperInk = PaperInk,
        paperText = PaperText,
        primaryReadable = LightPrimaryReadable,
        yarnActionContainer = LightBackground,
        proMarkerContainer = LightProMarkerContainer,
        proMarkerContent = LightProMarkerContent,
        proMarkerStitch = LightProMarkerStitch,
        yarnSwatchNeutral = LightYarnSwatchNeutral,
        activityCellEmpty = LightActivityCellEmpty,
        transparentIndicator = Color.Transparent,
        activityRamp = listOf(LightActivityLow, Secondary, Tertiary, Primary),
        yarnPalette = LightYarnColors,
    )

@Composable
fun KnitToolsTheme(
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (isDarkTheme) KnitToolsDarkColorScheme else KnitToolsLightColorScheme
    val extendedColors = if (isDarkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(
        LocalKnitToolsColors provides extendedColors,
        LocalUse24HourTime provides observeUse24HourTime(),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography =
                when (LocalConfiguration.current.locales[0].language) {
                    "ja", "ko" -> PhraseTypography
                    else -> AppTypography
                },
            shapes = AppShapes,
            content = content,
        )
    }
}

@Composable
internal fun actionTextButtonColors() =
    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.knitToolsColors.primaryReadable)
