package com.finnvek.knittools.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.finnvek.knittools.R

/*
 * Barlow Semi Condensed (SIL OFL, lisenssi assets/licenses-kansiossa): kapea mutta selkeä, joten projektin
 * nimet mahtuvat riville. Leveä geometrinen Outfit katkaisi nimiä otsikoissa ja korteissa.
 */
private val KnitToolsFontFiles =
    listOf(
        FontWeight.Normal to R.font.barlow_semi_condensed_regular,
        FontWeight.Medium to R.font.barlow_semi_condensed_medium,
        FontWeight.SemiBold to R.font.barlow_semi_condensed_semibold,
        FontWeight.Bold to R.font.barlow_semi_condensed_bold,
        FontWeight.ExtraBold to R.font.barlow_semi_condensed_extrabold,
    )

val KnitToolsFontFamily =
    FontFamily(
        KnitToolsFontFiles.flatMap { (weight, resId) ->
            listOf(
                Font(resId = resId, weight = weight, loadingStrategy = FontLoadingStrategy.OptionalLocal),
                Font(DeviceFontFamilyName("sans-serif"), weight = weight),
            )
        },
    )

val AppTypography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 57.sp,
                letterSpacing = (-0.25).sp,
            ),
        displayMedium =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 45.sp,
            ),
        displaySmall =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
            ),
        headlineLarge =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                letterSpacing = 0.15.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                letterSpacing = 0.1.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                letterSpacing = 0.5.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
                letterSpacing = 0.25.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                letterSpacing = 0.4.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                letterSpacing = 0.1.sp,
            ),
        labelMedium =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
            ),
        // All-caps labelit (CURRENT ROW, nav-labelit)
        labelSmall =
            TextStyle(
                fontFamily = KnitToolsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 1.5.sp,
            ),
    )

private val phraseBreak = LineBreak.Simple.copy(wordBreak = LineBreak.WordBreak.Phrase)

internal val PhraseTypography =
    AppTypography.copy(
        bodyLarge = AppTypography.bodyLarge.copy(lineBreak = phraseBreak),
        bodyMedium = AppTypography.bodyMedium.copy(lineBreak = phraseBreak),
    )

val Typography.counterExtraName: TextStyle
    get() = titleMedium.copy(fontSize = 17.sp)

val Typography.counterExtraValue: TextStyle
    get() = headlineMedium.copy(fontWeight = FontWeight.Bold)

val Typography.insightsKicker: TextStyle
    get() = labelMedium.copy(fontSize = InsightsDimens.KickerFontSize, fontWeight = FontWeight.Medium)

val Typography.insightsHeroLead: TextStyle
    get() = titleMedium.copy(fontSize = InsightsDimens.HeroLeadFontSize, fontWeight = FontWeight.Medium)

val Typography.insightsTrend: TextStyle
    get() = bodySmall.copy(fontSize = InsightsDimens.TrendFontSize, fontWeight = FontWeight.Medium)

val Typography.insightsStatValue: TextStyle
    get() =
        titleLarge.copy(
            fontSize = InsightsDimens.StatValueFontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = InsightsDimens.StatValueLetterSpacing,
        )

val Typography.insightsProjectName: TextStyle
    get() = titleMedium.copy(fontSize = InsightsDimens.ProjectNameFontSize)

val Typography.insightsProjectSub: TextStyle
    get() = bodySmall.copy(fontSize = InsightsDimens.ProjectSubFontSize, fontWeight = FontWeight.Medium)

val Typography.insightsProjectDuration: TextStyle
    get() = titleMedium.copy(fontSize = InsightsDimens.ProjectDurationFontSize, fontWeight = FontWeight.Bold)

val Typography.insightsEmptyTitle: TextStyle
    get() = headlineMedium.copy(fontSize = InsightsDimens.EmptyTitleFontSize)

val Typography.insightsEmptyBody: TextStyle
    get() = bodyLarge.copy(fontSize = InsightsDimens.EmptyBodyFontSize)

val Typography.insightsEmptyRangeTitle: TextStyle
    get() = headlineSmall.copy(fontSize = InsightsDimens.EmptyRangeTitleFontSize)

val Typography.insightsProCardTitle: TextStyle
    get() = titleMedium.copy(fontSize = InsightsDimens.ProCardTitleFontSize)

val Typography.insightsProCardBody: TextStyle
    get() = bodyMedium.copy(fontSize = InsightsDimens.ProCardBodyFontSize)

val Typography.insightsChartAxis: TextStyle
    get() = labelMedium.copy(fontSize = InsightsDimens.ChartAxisLabelFontSize)

val Typography.insightsHeroPrimaryNumber: TextStyle
    get() =
        displayLarge.copy(
            fontSize = InsightsDimens.HeroPrimaryNumberFontSize,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = InsightsDimens.HeroNumberLetterSpacing,
        )

val Typography.insightsHeroSecondaryNumber: TextStyle
    get() =
        displayMedium.copy(
            fontSize = InsightsDimens.HeroSecondaryNumberFontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = InsightsDimens.HeroNumberLetterSpacing,
        )

val Typography.insightsHeroPrimaryUnit: TextStyle
    get() = headlineMedium.copy(fontSize = InsightsDimens.HeroPrimaryUnitFontSize)

val Typography.insightsHeroSecondaryUnit: TextStyle
    get() = titleLarge.copy(fontSize = InsightsDimens.HeroSecondaryUnitFontSize)

val Typography.projectCardName: TextStyle
    get() = titleLarge.copy(fontSize = 18.sp)

val Typography.yarnItemName: TextStyle
    get() = titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium)

val Typography.sectionHeading: TextStyle
    get() = labelMedium.copy(fontSize = 14.sp, letterSpacing = 1.sp)

val Typography.referenceTerm: TextStyle
    get() = titleMedium.copy(fontSize = 18.sp)

val Typography.navigationLabel: TextStyle
    get() = labelSmall.copy(fontSize = 13.sp, letterSpacing = 0.sp)

val Typography.proMarkerLabel: TextStyle
    get() = labelSmall.copy(fontSize = 12.sp)

// Jatka-kortin iso laskurilukema (hero ja projektinäkymä) on lihavoitu ja vähintään 22 sp, joten se lasketaan
// suureksi tekstiksi ja voi käyttää samaa primary-oranssia kuin palkki ja painike (3:1 riittää).
val Typography.projectHeroCount: TextStyle
    get() = titleLarge.copy(fontWeight = FontWeight.Bold)

val Typography.emphasizedBody: TextStyle
    get() = bodyLarge.copy(fontWeight = FontWeight.Medium)

val Typography.photoCount: TextStyle
    get() = bodyLarge.copy(fontWeight = FontWeight.SemiBold)

val Typography.selectedMenuLabel: TextStyle
    get() = bodyMedium.copy(fontWeight = FontWeight.Bold)

val Typography.counterTileLabel: TextStyle
    get() = labelLarge.copy(fontWeight = FontWeight.SemiBold, lineHeight = TextUnit.Unspecified)

fun TextStyle.scaledHeroRun(scale: Float): TextStyle = copy(fontSize = (fontSize.value * scale).sp)
