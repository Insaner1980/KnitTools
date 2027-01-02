package com.finnvek.knittools.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.finnvek.knittools.ui.theme.ComponentDimens

@Composable
fun SearchTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    clearLabel: String? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = if (clearLabel == null) ({ Text(label, style = MaterialTheme.typography.bodyLarge) }) else null,
        placeholder = if (clearLabel != null) ({ Text(label, style = MaterialTheme.typography.bodyLarge) }) else null,
        leadingIcon = if (clearLabel != null) ({ Icon(Icons.Default.Search, null) }) else null,
        trailingIcon =
            if (clearLabel != null && value.isNotEmpty()) {
                {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Default.Close, clearLabel)
                    }
                }
            } else {
                null
            },
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { if (clearLabel != null && value.isNotEmpty()) contentDescription = label }
                .padding(vertical = ComponentDimens.StandardSpacing),
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = highContainerTextFieldColors(),
    )
}
