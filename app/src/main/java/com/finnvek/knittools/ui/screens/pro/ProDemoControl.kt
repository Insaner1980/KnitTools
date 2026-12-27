package com.finnvek.knittools.ui.screens.pro

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.finnvek.knittools.R
import com.finnvek.knittools.pro.ProStatus
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.LabeledSecureTextField
import com.finnvek.knittools.ui.components.ScrollableFormDialog
import com.finnvek.knittools.ui.theme.actionTextButtonColors
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch

@Composable
internal fun ProDemoControl(
    status: ProStatus,
    activate: (String) -> Deferred<Boolean>,
    deactivate: () -> Deferred<Boolean>,
) {
    if (status == ProStatus.PRO_PURCHASED) return
    val scope = rememberCoroutineScope()
    val active = status == ProStatus.DEMO
    var open by remember(active) { mutableStateOf(false) }
    var failed by remember(active) { mutableStateOf(false) }
    val action = stringResource(if (active) R.string.pro_demo_exit else R.string.pro_demo_code)
    TextButton(colors = actionTextButtonColors(), onClick = {
        failed = false
        if (active) scope.launch { failed = !deactivate().await() } else open = true
    }) { Text(action) }
    if (active && failed) Text(stringResource(R.string.generic_error_unknown))
    if (open) {
        val dialogScope = rememberCoroutineScope()
        var pending by remember { mutableStateOf(false) }
        val code = remember { TextFieldState() }
        LaunchedEffect(code.text) { failed = false }
        ScrollableFormDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.knittools_pro)) },
            text = {
                LabeledSecureTextField(
                    state = code,
                    label = action,
                    errorMessage = if (failed) stringResource(R.string.pro_demo_failed) else null,
                )
            },
            confirmButton = {
                TextButton(colors = actionTextButtonColors(), enabled = !pending && code.text.isNotBlank(), onClick = {
                    val submittedCode = code.text.toString()
                    pending = true
                    dialogScope.launch {
                        try {
                            val accepted = activate(submittedCode).await()
                            if (accepted) {
                                open = false
                            } else if (open && code.text.toString() == submittedCode) {
                                failed = true
                            }
                        } finally {
                            pending = false
                        }
                    }
                }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = {
                CancelButton(onClick = { open = false })
            },
        )
    }
}
