package com.finnvek.knittools.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import com.finnvek.knittools.ui.layout.AdaptiveModalWindow
import com.finnvek.knittools.ui.layout.dialogWidth
import com.finnvek.knittools.ui.theme.ComponentDimens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScrollableFormDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    text: @Composable () -> Unit = {},
    dismissButton: @Composable () -> Unit = {},
    // Pitkässä lomakkeessa painikkeet pysyvät näkyvissä ja vain niiden yläpuolinen sisältö vierii.
    pinActions: Boolean = false,
) {
    val scroll = rememberScrollState()
    BasicAlertDialog(
        onDismissRequest = onDismissRequest,
        // Let Android fit the floating window around the IME. Applying IME padding to the
        // wrap-content window itself can make its height oscillate as the insets change.
        modifier = modifier.dialogWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AdaptiveModalWindow()
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            contentColor = AlertDialogDefaults.textContentColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            // Alareunassa pienempi pehmuste: painikkeilla ja sirujen kosketusalueilla on jo oma sisäinen tilansa,
            // ja 24 dp kaikkialla jätti viimeisen sirun ja painikkeiden ympärille näkyvän tyhjän kaistan.
            Column(
                (if (pinActions) Modifier else Modifier.verticalScroll(scroll))
                    .padding(
                        start = ComponentDimens.LargeContentPadding,
                        end = ComponentDimens.LargeContentPadding,
                        bottom = ComponentDimens.ContentSpacing,
                    ),
            ) {
                Column(
                    (if (pinActions) Modifier.weight(1f, fill = false).verticalScroll(scroll) else Modifier)
                        .padding(top = ComponentDimens.LargeContentPadding),
                ) {
                    ProvideTextStyle(
                        MaterialTheme.typography.headlineSmall.copy(color = AlertDialogDefaults.titleContentColor),
                    ) {
                        title()
                    }
                    Spacer(Modifier.height(ComponentDimens.ContentPadding))
                    ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() }
                }
                Spacer(Modifier.height(ComponentDimens.ContentSpacing))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(ComponentDimens.ContentSpacing),
                ) {
                    dismissButton()
                    confirmButton()
                }
            }
        }
    }
}
