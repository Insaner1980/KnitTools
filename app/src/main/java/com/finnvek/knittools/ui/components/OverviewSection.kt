package com.finnvek.knittools.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.theme.CrossStitchDimens
import com.finnvek.knittools.ui.theme.ProjectOverviewDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

/*
 * Projektinäkymän ja langan sivun yhteinen rakenne: hiusviivalla erotetut osiot, joiden otsikko
 * on SectionLabel ja toiminto oikeassa reunassa. Kortteja ei käytetä osioiden ympärillä.
 */

@Composable
internal fun OverviewSectionHeader(
    title: Int,
    action: Int? = null,
    onAction: () -> Unit = {},
    trailingContent: @Composable () -> Unit = {},
) {
    Column(Modifier.padding(top = ProjectOverviewDimens.SectionTopGap)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        FlowRow(
            Modifier.fillMaxWidth().heightIn(min = ProjectOverviewDimens.RowMinHeight),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel(
                text = stringResource(title),
                modifier = Modifier.padding(vertical = ProjectOverviewDimens.ContentGap),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                action?.let { OverviewTextAction(stringResource(it), onAction) }
                trailingContent()
            }
        }
    }
}

/**
 * Osion tekstitoiminto, jonka teksti päättyy samaan oikeaan reunaan kuin jakoviivat ja nuolet.
 * TextButtonin sisäpehmuste siirsi tekstin noin 12 dp sisemmäs. Kosketusalue pysyy 48 dp:nä.
 */
@Composable
internal fun OverviewTextAction(
    label: String,
    onClick: () -> Unit,
    trailingIcon: ImageVector? = null,
    enabled: Boolean = true,
    trailingContent: (@Composable () -> Unit)? = null,
    // Vasempaan reunaan tasattu toiminto (esim. projektisivun lopun opaslinkki) laajentaa kosketusaluetta
    // oikealle, jotta teksti on samassa linjassa osioiden kanssa.
    startAligned: Boolean = false,
) {
    Row(
        modifier =
            Modifier
                .heightIn(min = ProjectOverviewDimens.ActionTouchSize)
                .widthIn(min = ProjectOverviewDimens.ActionTouchSize)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(
                    start = if (startAligned) 0.dp else ProjectOverviewDimens.ContentGap,
                    end = if (startAligned) ProjectOverviewDimens.ContentGap else 0.dp,
                ),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.knitToolsColors.primaryReadable,
        )
        trailingIcon?.let { Icon(it, null, tint = MaterialTheme.knitToolsColors.primaryReadable) }
        trailingContent?.let { content ->
            Row(Modifier.padding(start = ProjectOverviewDimens.ContentGap)) { content() }
        }
    }
}

@Composable
internal fun OverviewEmptyText(resource: Int) {
    Text(
        stringResource(resource),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.knitToolsColors.emptyStateText,
    )
}

@Composable
internal fun OverviewLinkRow(
    title: String,
    subtitle: String?,
    glyph: CrossStitchGlyph?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    done: Boolean = false,
    enabled: Boolean = true,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
) {
    val completed = stringResource(R.string.section_completed)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(
                min = ProjectOverviewDimens.RowMinHeight,
            ).then(
                if (done) {
                    Modifier.semantics(mergeDescendants = true) { stateDescription = completed }
                } else {
                    Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ProjectOverviewDimens.ContentGap),
    ) {
        // Sama ristipistokuvake ja korostusväri kuin laskurin sisältölaatassa.
        glyph?.let { CrossStitchIcon(it, Modifier.size(CrossStitchDimens.RowGlyphSize)) }
        Column(Modifier.weight(1f).padding(vertical = ProjectOverviewDimens.ContentGap)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            subtitle?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            if (done) Icons.Default.Check else trailingIcon,
            null,
            tint = if (done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Näkymän yläreunan kuva; napautus avaa kuvat tai vaihtaa kuvan ([onClickLabel] kertoo kumpi). */
@Composable
internal fun OverviewHeroPhoto(
    model: String,
    onClickLabel: String,
    onClick: () -> Unit,
    onError: (() -> Unit)? = null,
) {
    AsyncImage(
        model = model,
        contentDescription = onClickLabel,
        contentScale = ContentScale.Crop,
        onError = { onError?.invoke() },
        modifier =
            Modifier
                .fillMaxWidth()
                .height(ProjectOverviewDimens.HeroPhotoHeight)
                .clip(RoundedCornerShape(ProjectOverviewDimens.HeroPhotoCornerRadius))
                .background(MaterialTheme.knitToolsColors.cardContainer)
                .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick),
    )
}

/**
 * Kuvan paikka ennen ensimmäistä kuvaa: haalea neulepintatilkku ja sen päällä lisäyspilleri.
 * Sama paikkamerkki projektissa ja langassa. Yleistä kameraikonia ei käytetä, ja täytetty
 * khakilaatikko luki raskaana, kun se ei kertonut tyhjästä paikasta mitään.
 */
@Composable
internal fun FabricPhotoPlaceholder(
    kind: FabricKind,
    color: Color,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(ProjectOverviewDimens.NoPhotoHeight)
                .clip(RoundedCornerShape(ProjectOverviewDimens.HeroPhotoCornerRadius))
                .background(MaterialTheme.knitToolsColors.cardContainer)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FabricSwatch(
            kind = kind,
            color = color,
            modifier =
                Modifier.matchParentSize().alpha(
                    if (kind == FabricKind.YARN) {
                        ProjectOverviewDimens.PLACEHOLDER_YARN_FABRIC_ALPHA
                    } else {
                        ProjectOverviewDimens.PLACEHOLDER_FABRIC_ALPHA
                    },
                ),
        )
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.knitToolsColors.primaryReadable,
            modifier =
                Modifier
                    .background(MaterialTheme.colorScheme.background, CircleShape)
                    .padding(
                        horizontal = ProjectOverviewDimens.PillHorizontalPadding,
                        vertical = ProjectOverviewDimens.ContentGap,
                    ),
        )
    }
}
