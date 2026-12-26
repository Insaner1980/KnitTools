package com.finnvek.knittools.ui.screens.backup

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.data.backup.BackupError
import com.finnvek.knittools.data.backup.BackupFormat
import com.finnvek.knittools.data.storage.isWritableExportDocument
import com.finnvek.knittools.ui.components.CancelButton
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.components.rememberLocaleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.UUID

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onRestored: () -> Unit,
    onRetryOpen: (() -> Unit)? = null,
) {
    val viewModel: BackupViewModel = hiltViewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFormat.MIME)) { destination ->
            if (destination == null || destination.isWritableExportDocument(context)) {
                viewModel.export(destination)
            } else {
                viewModel.selectionFailed(BackupError.WRITE)
            }
        }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), viewModel::prepare)
    BackupContent(
        state = state,
        onRetryOpen = onRetryOpen,
        onBack = onBack,
        onExport = {
            if (viewModel.select()) {
                try {
                    export.launch("KnitTools-backup-${LocalDate.now()}.${BackupFormat.EXTENSION}")
                } catch (_: ActivityNotFoundException) {
                    viewModel.selectionFailed(BackupError.WRITE)
                } catch (_: SecurityException) {
                    viewModel.selectionFailed(BackupError.WRITE)
                }
            }
        },
        onSelectRestore = {
            if (viewModel.select()) {
                try {
                    restore.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    viewModel.selectionFailed(BackupError.READ)
                } catch (_: SecurityException) {
                    viewModel.selectionFailed(BackupError.READ)
                }
            }
        },
        onConfirm = viewModel::restore,
        onCancel = viewModel::cancel,
        onRestored = onRestored,
    )
}

@Composable
internal fun BackupContent(
    state: BackupUiState,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onSelectRestore: () -> Unit,
    onConfirm: (UUID) -> Unit,
    onCancel: () -> Unit,
    onRestored: () -> Unit,
    onRetryOpen: (() -> Unit)? = null,
) {
    val recovery = onRetryOpen != null
    var confirmationSelection by rememberSaveable { mutableStateOf<String?>(null) }
    val previewSelectionId = state.previewSelectionId
    BackHandler(state.busy || state.preview != null) { onCancel() }
    BackHandler(state.phase == BackupPhase.RESTORED) { onRestored() }
    ToolScreenScaffold(
        title = stringResource(R.string.backup_title),
        onBack = {
            when {
                state.phase == BackupPhase.RESTORED -> {
                    onRestored()
                }

                state.busy -> {
                    onCancel()
                }

                else -> {
                    onCancel()
                    onBack()
                }
            }
        },
        wrapTitle = true,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(if (recovery) R.string.backup_recovery else R.string.backup_description))
            if (!recovery) Text(stringResource(R.string.backup_privacy), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.backup_exclusions), style = MaterialTheme.typography.bodyLarge)
            val enabled =
                !state.busy &&
                    state.phase != BackupPhase.SELECTING &&
                    state.preview == null &&
                    state.phase != BackupPhase.RESTORED
            if (!recovery) {
                Button(onExport, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) {
                    Text(stringResource(R.string.backup_export))
                }
            }
            OutlinedButton(onSelectRestore, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = enabled) {
                Text(stringResource(R.string.backup_restore))
            }
            if (onRetryOpen != null && enabled) {
                OutlinedButton(onRetryOpen, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.retry))
                }
            }
            if (state.busy) {
                BackupProgress(state.phase, onCancel)
            }
            state.error?.let { error ->
                Text(stringResource(errorMessage(error)), Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
            }
            state.preview?.let { preview ->
                val requester = remember { BringIntoViewRequester() }
                LaunchedEffect(previewSelectionId) { requester.bringIntoView() }
                Column(
                    modifier = Modifier.bringIntoViewRequester(requester),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.backup_preview_date,
                            rememberLocaleDateFormat("yMMMd", includeTime = true).format(Date(preview.createdAt)),
                        ),
                    )
                    Text(stringResource(R.string.backup_preview_version, preview.versionName))
                    Text(stringResource(R.string.backup_preview_projects, preview.projects))
                    Text(stringResource(R.string.backup_preview_patterns, preview.patterns))
                    Text(stringResource(R.string.backup_preview_yarn, preview.yarnCards))
                    Text(stringResource(R.string.backup_preview_files, preview.files))
                    Button(
                        { confirmationSelection = previewSelectionId?.toString() },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = previewSelectionId != null,
                    ) {
                        Text(stringResource(R.string.backup_restore))
                    }
                    CancelButton(onCancel, Modifier.heightIn(min = 48.dp))
                }
            }
            if (state.phase == BackupPhase.EXPORTED || state.phase == BackupPhase.RESTORED) {
                Text(
                    stringResource(phaseMessage(state.phase)),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (state.phase == BackupPhase.RESTORED) {
                    Button(
                        onRestored,
                        Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text(stringResource(R.string.backup_continue)) }
                }
            }
        }
    }
    if (state.preview != null && previewSelectionId != null && confirmationSelection == previewSelectionId.toString()) {
        // Palautus korvaa nykyiset tiedot, joten vahvistus on punainen kuten muut tuhoavat toiminnot.
        ConfirmationDialog(
            title = stringResource(R.string.backup_confirm_title),
            message = stringResource(if (recovery) R.string.backup_recovery else R.string.backup_confirm_message),
            confirmText = stringResource(R.string.backup_replace),
            isDestructive = true,
            onConfirm = {
                confirmationSelection = null
                onConfirm(previewSelectionId)
            },
            onDismiss = { confirmationSelection = null },
        )
    }
}

@Composable
private fun BackupProgress(
    phase: BackupPhase,
    onCancel: () -> Unit,
) {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(
        stringResource(phaseMessage(phase)),
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (phase != BackupPhase.RESTORING) {
        CancelButton(onCancel, Modifier.heightIn(min = 48.dp))
    }
}

private fun phaseMessage(phase: BackupPhase): Int =
    when (phase) {
        BackupPhase.EXPORTING -> R.string.backup_exporting
        BackupPhase.VALIDATING -> R.string.backup_validating
        BackupPhase.RESTORING -> R.string.backup_restoring
        BackupPhase.RESTORED -> R.string.backup_restored
        else -> R.string.backup_exported
    }

private fun errorMessage(error: BackupError): Int =
    when (error) {
        BackupError.UNSUPPORTED -> R.string.backup_error_unsupported
        BackupError.INVALID -> R.string.backup_error_invalid
        BackupError.CORRUPT, BackupError.VALIDATION -> R.string.backup_error_corrupt
        BackupError.SPACE -> R.string.backup_error_space
        BackupError.READ -> R.string.backup_error_read
        BackupError.WRITE -> R.string.backup_error_write
        BackupError.RESTORE -> R.string.backup_error_restore
    }
