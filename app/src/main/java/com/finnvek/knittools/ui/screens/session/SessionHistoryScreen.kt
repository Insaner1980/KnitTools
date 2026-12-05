package com.finnvek.knittools.ui.screens.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.CollectWithLifecycleEffect
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.ProjectNameLabel
import com.finnvek.knittools.ui.components.SessionItem
import com.finnvek.knittools.ui.components.ToolScreenScaffold
import com.finnvek.knittools.ui.layout.ContentWidthPolicy

@Composable
fun SessionHistoryScreen(
    onBack: () -> Unit,
    isCurrentEntry: Boolean,
) {
    val viewModel: SessionHistoryViewModel = hiltViewModel()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val projectMissing by viewModel.projectMissing.collectAsStateWithLifecycle()
    val projectName by viewModel.projectName.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var pendingDeleteSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val deleteErrorMessage = stringResource(R.string.generic_error_unknown)

    CollectWithLifecycleEffect({ viewModel.deleteErrors }) {
        snackbarHostState.showSnackbar(deleteErrorMessage)
    }

    LaunchedEffect(projectMissing, isCurrentEntry) {
        if (projectMissing && isCurrentEntry) {
            onBack()
        }
    }

    pendingDeleteSessionId?.let { sessionId ->
        ConfirmationDialog(
            title = stringResource(R.string.delete_session_title),
            message = stringResource(R.string.delete_session_message),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                viewModel.deleteSession(sessionId)
                pendingDeleteSessionId = null
            },
            onDismiss = { pendingDeleteSessionId = null },
        )
    }

    ToolScreenScaffold(
        contentWidthPolicy = ContentWidthPolicy.ListDetail,
        title = stringResource(R.string.session_history_title),
        onBack = onBack,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) {
            if (sessions.isEmpty()) {
                projectName?.let { name ->
                    ProjectNameLabel(
                        name = name,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_sessions),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    // Insightsista tullessa otsikko on pelkkä "History", joten projekti
                    // pitää lukea ruudulta. Sama osiomerkki kuin Libraryssa.
                    projectName?.let { name ->
                        item {
                            ProjectNameLabel(
                                name = name,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                    items(sessions, key = { it.id }) { session ->
                        SessionItem(
                            startedAt = session.startedAt,
                            durationMinutes = session.durationMinutes,
                            startRow = session.startRow,
                            counterUnit = session.counterUnit,
                            endRow = session.endRow,
                            onDelete = { pendingDeleteSessionId = session.id },
                            zoneId = session.zoneId,
                        )
                    }
                }
            }
        }
    }
}
