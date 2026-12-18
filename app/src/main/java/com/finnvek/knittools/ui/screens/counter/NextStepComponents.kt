package com.finnvek.knittools.ui.screens.counter

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.FormSheet
import com.finnvek.knittools.ui.components.FormSheetConfirm
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.NextStepPreview
import com.finnvek.knittools.ui.components.StatusMessage
import com.finnvek.knittools.ui.components.StatusMessageType
import com.finnvek.knittools.ui.theme.ComponentDimens
import com.finnvek.knittools.ui.theme.knitToolsColors

internal data class NextStepEditorState(
    val projectId: Long,
    val original: String?,
    val draft: String = original.orEmpty(),
    val busy: Boolean = false,
    val error: Int? = null,
)

@Composable
internal fun CounterNextStep(
    text: String?,
    onEdit: () -> Unit,
) {
    if (text == null) {
        NextStepOutlinedAction(
            label = stringResource(R.string.next_step_add),
            icon = Icons.Outlined.Add,
            onClick = onEdit,
        )
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
        ) {
            HorizontalDivider()
            Row(
                horizontalArrangement = Arrangement.spacedBy(ComponentDimens.StandardSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    NextStepPreview(text, inCounter = true)
                }
                val accent = MaterialTheme.knitToolsColors.primaryReadable
                OutlinedIconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(ComponentDimens.FormSheetActionMinHeight),
                    border = BorderStroke(DividerDefaults.Thickness, accent),
                    colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = accent),
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.next_step_edit))
                }
            }
        }
    }
}

@Composable
internal fun NextStepSheet(
    editor: NextStepEditorState,
    onDraftChange: (String) -> Unit,
    onSave: () -> Unit,
    onComplete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val placeholder = stringResource(R.string.next_step_placeholder)
    FormSheet(
        title = stringResource(R.string.next_step_title),
        description = stringResource(R.string.next_step_description),
        confirm =
            FormSheetConfirm(
                text = stringResource(R.string.save),
                onClick = onSave,
                enabled = editor.draft.isNotBlank(),
                busy = editor.busy,
            ),
        onDismiss = onDismiss,
        cancelEnabled = !editor.busy,
        afterActions =
            if (editor.original == null) {
                null
            } else {
                {
                    NextStepOutlinedAction(
                        label = stringResource(R.string.next_step_complete),
                        icon = Icons.Outlined.Check,
                        onClick = onComplete,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !editor.busy,
                        containerColor = MaterialTheme.knitToolsColors.yarnActionContainer,
                    )
                }
            },
    ) {
        LabeledTextField(
            value = editor.draft,
            onValueChange = onDraftChange,
            label = placeholder,
            showLabel = false,
            placeholder = placeholder,
            readOnly = editor.busy,
            singleLine = false,
            minLines = 3,
            maxLines = 6,
        )
        editor.error?.let { StatusMessage(stringResource(it), type = StatusMessageType.Error) }
    }
}

@Composable
private fun NextStepOutlinedAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = Color.Transparent,
) {
    val accent = MaterialTheme.knitToolsColors.primaryReadable
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = ComponentDimens.FormSheetActionMinHeight),
        enabled = enabled,
        border =
            if (enabled) {
                BorderStroke(DividerDefaults.Thickness, accent)
            } else {
                ButtonDefaults.outlinedButtonBorder(false)
            },
        colors = ButtonDefaults.outlinedButtonColors(contentColor = accent, containerColor = containerColor),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ComponentDimens.StandardIconSize))
        Spacer(Modifier.width(ComponentDimens.StandardSpacing))
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}
