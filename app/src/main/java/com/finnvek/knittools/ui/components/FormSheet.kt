package com.finnvek.knittools.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.layout.ContentWidthPolicy
import com.finnvek.knittools.ui.theme.ComponentDimens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberExpandedModalSheetState(confirmValueChange: (SheetValue) -> Boolean = { true }): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = confirmValueChange,
    )

/** Lomakesheetin vahvistus: teksti, käytettävyys ja tallennuksen aikainen latausilmaisin. */
data class FormSheetConfirm(
    val text: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val busy: Boolean = false,
)

/**
 * Kaikkien lisäysten ja muokkausten yhteinen sheet: uusi projekti, lanka ja verkkokaava.
 * Aiemmin ne olivat dialogi, sheet ja koko näytön lomake omilla kenttä- ja painiketyyleillään.
 * Otsikko, kentät ja painikerivi (neutraali Cancel, täytetty päätoiminto) ovat aina samat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String,
    confirm: FormSheetConfirm,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    cancelEnabled: Boolean = true,
    afterActions: (@Composable () -> Unit)? = null,
    compactActionGap: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val canDismiss by rememberUpdatedState(cancelEnabled)
    ModalBottomSheet(
        onDismissRequest = { if (canDismiss) onDismiss() },
        sheetState =
            rememberExpandedModalSheetState(
                confirmValueChange = { canDismiss || it != SheetValue.Hidden },
            ),
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = ContentWidthPolicy.Form.maxWidth,
        dragHandle = { if (!isCompactFormInput()) BottomSheetDefaults.DragHandle() },
        modifier = modifier,
    ) {
        val compactInput = isCompactFormInput()
        BackHandler(enabled = !cancelEnabled) {}
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = ComponentDimens.FormSheetHorizontalPadding)
                    .padding(bottom = if (compactInput) compactActionGap else ComponentDimens.FormSheetBottomPadding),
            verticalArrangement =
                Arrangement.spacedBy(
                    if (compactInput) compactActionGap else ComponentDimens.FormSheetItemSpacing,
                ),
        ) {
            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
            ) {
                SheetTitle(text = title)
                description?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content()
            }
            if (compactInput && afterActions != null) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(top = ComponentDimens.StandardSpacing, bottom = ComponentDimens.CompactSpacing),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FormSheetActions(
                        confirm = confirm,
                        onCancel = onDismiss,
                        cancelEnabled = cancelEnabled,
                        modifier = Modifier.weight(1f),
                    )
                    Box(Modifier.weight(1f)) { afterActions() }
                }
            } else {
                FormSheetActions(confirm = confirm, onCancel = onDismiss, cancelEnabled = cancelEnabled)
                afterActions?.invoke()
            }
        }
    }
}

// The keyboard insets belong to the sheet's window, including when a navigation dialog hosts it.
@Composable
private fun isCompactFormInput(): Boolean {
    val density = LocalDensity.current
    val height = LocalWindowInfo.current.containerSize.height
    return height < with(density) { 480.dp.toPx() } && WindowInsets.ime.getBottom(density) > 0
}

@Composable
internal fun FormSheetContentColumn(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = ComponentDimens.FormSheetHorizontalPadding)
                .padding(bottom = ComponentDimens.FormSheetBottomPadding),
        verticalArrangement = Arrangement.spacedBy(ComponentDimens.FormSheetItemSpacing),
        content = content,
    )
}

/** Sheetin otsikko: sama taso kuin dialogien otsikoissa kaikissa sheeteissä. */
@Composable
fun SheetTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    AdaptiveModalWindow()
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * Lomakkeen painikerivi: neutraali Cancel ja täytetty päätoiminto oikeassa reunassa. Jaettu myös
 * sheeteille, jotka tarvitsevat oman runkonsa (esim. langan käytön editori), jotta painikkeet ovat
 * kaikkialla samassa järjestyksessä eivätkä allekkain.
 */
@Composable
internal fun FormSheetActions(
    confirm: FormSheetConfirm,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelEnabled: Boolean = true,
    confirmModifier: Modifier = Modifier,
    cancelModifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing, Alignment.End),
        itemVerticalAlignment = Alignment.CenterVertically,
        verticalArrangement = Arrangement.spacedBy(ComponentDimens.CompactSpacing),
    ) {
        CancelButton(onClick = onCancel, enabled = cancelEnabled, modifier = cancelModifier)
        Button(
            onClick = confirm.onClick,
            enabled = confirm.enabled && !confirm.busy,
            modifier = confirmModifier.heightIn(min = ComponentDimens.FormSheetActionMinHeight),
        ) {
            if (confirm.busy) {
                CircularProgressIndicator(
                    modifier =
                        Modifier.size(ComponentDimens.InfoIconSize).semantics {
                            contentDescription = confirm.text
                        },
                )
            } else {
                Text(confirm.text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/**
 * Navigaation dialogikohde, jonka ainoa sisältö on [FormSheet]: sheet piirtää oman ikkunansa ja
 * himmennyksensä, joten tyhjän isäntäikkunan oma himmennys poistetaan, ettei tausta tummu kahdesti.
 */
@Composable
fun FormSheetDialogHost() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0f) }
}
