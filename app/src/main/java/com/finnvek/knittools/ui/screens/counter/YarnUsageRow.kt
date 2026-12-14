package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.ProjectYarnUsageItem
import com.finnvek.knittools.domain.model.YarnUsageSourceStatus
import com.finnvek.knittools.domain.model.YarnUsageUnit
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

@Composable
@Suppress("kotlin:S3776") // Käyttörivi näyttää null- ja yksikkökohtaiset arvot ilman erillistä välitilamallia.
internal fun YarnUsageRow(
    item: ProjectYarnUsageItem,
    onUsage: (YarnUsageOpenRequest) -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = false,
    // Langan kortin sisällä toiminto on nimen alla vasemmassa reunassa: korttien väliin
    // irrallisena se ei kertonut, kumpaa lankaa se koskee.
    inCard: Boolean = false,
    detailsIndent: Dp = 0.dp,
) {
    val actionAlignment = if (inCard) Alignment.Start else Alignment.End
    val actionPadding = if (inCard) ComponentDimens.FlushTextButtonPadding else ButtonDefaults.TextButtonContentPadding
    val name =
        item.name.ifBlank {
            stringResource(
                R.string.yarn_card_number_fallback,
                item.source.yarnCardId ?: item.usage?.id ?: 0,
            )
        }
    val focus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var focusHandled by remember(item.key, requestFocus) { mutableStateOf(false) }
    LaunchedEffect(item.key, requestFocus, windowFocused) {
        if (requestFocus && windowFocused && !focusHandled) {
            bring.bringIntoView()
            focus.requestFocus()
            focusHandled = true
        }
    }
    Column(modifier = modifier.fillMaxWidth().testTag("yarn_usage_row_${item.key}")) {
        if (item.status != YarnUsageSourceStatus.AVAILABLE) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    if (item.status == YarnUsageSourceStatus.UNLINKED) {
                        R.string.yarn_usage_unlinked
                    } else {
                        R.string.yarn_usage_unavailable
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item.usage?.amounts?.let { amounts ->
            Column(Modifier.padding(start = detailsIndent)) {
                amounts.usedMeters?.let { used ->
                    yarnUsageAmount(used, YarnUsageUnit.METERS, amounts)?.let { value ->
                        Text(
                            stringResource(R.string.yarn_usage_used_format, value),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
                Text(yarnUsageRemaining(amounts, YarnUsageUnit.METERS), style = MaterialTheme.typography.bodyLarge)
            }
        }
        val action = if (item.usage == null) R.string.yarn_usage_track else R.string.yarn_usage_edit
        val description =
            stringResource(
                if (item.usage == null) {
                    R.string.yarn_usage_track_named
                } else {
                    R.string.yarn_usage_edit_named
                },
                name,
            )
        val actionModifier =
            Modifier
                .align(actionAlignment)
                .bringIntoViewRequester(bring)
                .focusRequester(focus)
                .focusProperties { canFocus = true }
                .semantics { contentDescription = description }
        val openUsage = { onUsage(YarnUsageOpenRequest(item, name)) }
        if (inCard) {
            YarnCardAction(
                label = stringResource(action),
                icon = if (item.usage == null) Icons.Outlined.Straighten else Icons.Outlined.Edit,
                onClick = openUsage,
                modifier = actionModifier,
            )
        } else {
            TextButton(
                onClick = openUsage,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.knitToolsColors.primaryReadable),
                contentPadding = actionPadding,
                modifier = actionModifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(action))
            }
        }
        if (item.status != YarnUsageSourceStatus.AVAILABLE && item.usage != null) {
            val deleteLabel = stringResource(R.string.yarn_usage_delete_named, name)
            TextButton(
                onClick = { onUsage(YarnUsageOpenRequest(item, name, delete = true)) },
                contentPadding = actionPadding,
                modifier =
                    Modifier
                        .align(actionAlignment)
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = deleteLabel },
            ) {
                Text(stringResource(R.string.yarn_usage_delete))
            }
        }
    }
}
