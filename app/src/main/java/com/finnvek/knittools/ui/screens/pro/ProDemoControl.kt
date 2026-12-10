package com.finnvek.knittools.ui.screens.pro

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.finnvek.knittools.R
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.LabeledTextField
import com.finnvek.knittools.ui.components.ScrollableFormDialog
import kotlinx.coroutines.launch

@Composable
internal fun ProDemoControl(
    status: ProStatus,
    activate: suspend (String) -> Boolean,
    deactivate: suspend () -> Boolean,
) {
    if (status == ProStatus.PRO_PURCHASED) return
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val active = status == ProStatus.DEMO
    val action = stringResource(if (active) R.string.pro_demo_exit else R.string.pro_demo_code)
    TextButton(onClick = {
        failed = false
        if (active) scope.launch { failed = !deactivate() } else open = true
    }) { Text(action) }
    if (active && failed) Text(stringResource(R.string.generic_error_unknown))
    if (open) {
        var code by remember { mutableStateOf("") }
        ScrollableFormDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.knittools_pro)) },
            text = {
                LabeledTextField(
                    label = action,
                    value = code,
                    onValueChange = {
                        code = it
                        failed = false
                    },
                    errorMessage = if (failed) stringResource(R.string.pro_demo_failed) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                )
            },
            confirmButton = {
                TextButton(enabled = code.isNotBlank(), onClick = {
                    scope.launch {
                        failed = !activate(code)
                        if (!failed) open = false
                    }
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                CancelButton(onClick = { open = false })
            },
        )
    }
}
