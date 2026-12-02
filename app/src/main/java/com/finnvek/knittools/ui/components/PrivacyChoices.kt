package com.finnvek.knittools.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.platform.ExternalWebLinkOpenResult
import com.finnvek.knittools.ui.platform.openExternalWebLink
import com.finnvek.knittools.ui.theme.ComponentDimens

@Composable
internal fun PrivacyChoiceRow(
    label: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = ComponentDimens.StandardSpacing),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun PrivacyPolicyLink() {
    val context = LocalContext.current
    TextButton(
        onClick = {
            val error =
                when (openExternalWebLink(context, "https://finnvek.com/privacy#knittools")) {
                    ExternalWebLinkOpenResult.Opened -> null

                    ExternalWebLinkOpenResult.NoBrowser -> R.string.web_pattern_no_browser

                    ExternalWebLinkOpenResult.InvalidUrl,
                    ExternalWebLinkOpenResult.Failed,
                    -> R.string.web_pattern_open_failed
                }
            if (error != null) Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
        },
    ) {
        Text(
            stringResource(R.string.privacy_policy_link),
            color = MaterialTheme.colorScheme.onSurface,
            textDecoration = TextDecoration.Underline,
        )
    }
}
