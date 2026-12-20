package com.finnvek.knittools.ui.screens.backup

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.analytics.UsageAnalytics
import com.finnvek.knittools.analytics.UsageDetail
import com.finnvek.knittools.analytics.UsageEvent
import com.finnvek.knittools.data.backup.BackupError
import com.finnvek.knittools.data.backup.BackupException
import com.finnvek.knittools.data.backup.BackupPreview
import com.finnvek.knittools.repository.BackupRepository
import com.finnvek.knittools.repository.OnboardingStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

enum class BackupPhase { IDLE, SELECTING, EXPORTING, VALIDATING, PREVIEW, RESTORING, EXPORTED, RESTORED }

@Immutable
data class BackupUiState(
    val phase: BackupPhase = BackupPhase.IDLE,
    val preview: BackupPreview? = null,
    val error: BackupError? = null,
    val previewSelectionId: UUID? = null,
) {
    val busy: Boolean get() = phase in setOf(BackupPhase.EXPORTING, BackupPhase.VALIDATING, BackupPhase.RESTORING)
}

@HiltViewModel
class BackupViewModel
    @Inject
    constructor(
        private val repository: BackupRepository,
        private val onboardingStateRepository: OnboardingStateRepository,
        private val analytics: UsageAnalytics = UsageAnalytics.NONE,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(BackupUiState())
        val state = mutableState.asStateFlow()
        private var job: Job? = null
        private var cancelling = false
        private var selectionId: UUID? = null

        override fun onCleared() {
            repository.releasePreview(selectionId)
        }

        fun select(): Boolean {
            if (cancelling ||
                state.value.busy ||
                state.value.phase == BackupPhase.SELECTING ||
                state.value.preview != null
            ) {
                return false
            }
            mutableState.value = BackupUiState(BackupPhase.SELECTING)
            return true
        }

        fun selectionFailed(error: BackupError) {
            if (state.value.phase == BackupPhase.SELECTING) {
                analytics.track(
                    if (error ==
                        BackupError.WRITE
                    ) {
                        UsageEvent.BACKUP_EXPORT_FAILED
                    } else {
                        UsageEvent.BACKUP_RESTORE_FAILED
                    },
                    backupErrorDetail(error),
                )
                mutableState.value = BackupUiState(error = error)
            }
        }

        @Volatile private var exportWritten = false

        fun export(uri: Uri?) {
            if (cancelling || state.value.busy) return
            if (uri == null) {
                analytics.track(UsageEvent.BACKUP_EXPORT_CANCELLED)
                mutableState.value = BackupUiState()
                return
            }
            exportWritten = false
            analytics.track(UsageEvent.BACKUP_EXPORT_STARTED)
            run(BackupPhase.EXPORTING) {
                repository.export(uri) { exportWritten = true }
                BackupUiState(BackupPhase.EXPORTED)
            }
        }

        fun prepare(uri: Uri?) {
            if (cancelling || state.value.busy) return
            if (uri == null) {
                analytics.track(UsageEvent.BACKUP_RESTORE_CANCELLED)
                mutableState.value = BackupUiState()
                return
            }
            val selected = UUID.randomUUID()
            selectionId = selected
            analytics.track(UsageEvent.BACKUP_RESTORE_STARTED)
            run(BackupPhase.VALIDATING) {
                BackupUiState(BackupPhase.PREVIEW, repository.prepare(uri, selected), previewSelectionId = selected)
            }
        }

        fun restore(confirmedSelectionId: UUID) {
            if (state.value.phase != BackupPhase.PREVIEW ||
                state.value.previewSelectionId != confirmedSelectionId
            ) {
                return
            }
            run(BackupPhase.RESTORING) {
                repository.restore(confirmedSelectionId)
                BackupUiState(BackupPhase.RESTORED)
            }
        }

        private suspend fun recordBackupCreated() =
            withContext(NonCancellable) {
                try {
                    onboardingStateRepository.markBackupCreated()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    // Opastuksen tallennusvirhe ei muuta jo valmistunutta varmuuskopiota epäonnistuneeksi.
                }
            }

        fun cancel() {
            val phase = state.value.phase
            if (cancelling ||
                phase !in
                setOf(
                    BackupPhase.SELECTING,
                    BackupPhase.EXPORTING,
                    BackupPhase.VALIDATING,
                    BackupPhase.PREVIEW,
                )
            ) {
                return
            }
            if (phase != BackupPhase.SELECTING && phase != BackupPhase.EXPORTING) {
                analytics.track(UsageEvent.BACKUP_RESTORE_CANCELLED)
            }
            cancelling = true
            val cancelledSelection = selectionId
            val cancelledJob = job
            cancelledJob?.cancel()
            job =
                viewModelScope.launch {
                    try {
                        if (phase == BackupPhase.VALIDATING || phase == BackupPhase.EXPORTING) cancelledJob?.join()
                        if (phase == BackupPhase.EXPORTING) {
                            if (exportWritten) {
                                mutableState.value = BackupUiState(BackupPhase.EXPORTED)
                                recordSuccess(BackupPhase.EXPORTED)
                                return@launch
                            }
                            analytics.track(UsageEvent.BACKUP_EXPORT_CANCELLED)
                        }
                        repository.cancelPreview(cancelledSelection)
                        mutableState.value =
                            BackupUiState(error = if (phase == BackupPhase.EXPORTING) BackupError.WRITE else null)
                    } finally {
                        cancelling = false
                    }
                }
        }

        private fun run(
            phase: BackupPhase,
            block: suspend () -> BackupUiState,
        ) {
            if (cancelling || state.value.busy) return
            mutableState.value = BackupUiState(phase)
            job =
                viewModelScope.launch {
                    try {
                        val result = block()
                        if (result.phase != BackupPhase.RESTORED) currentCoroutineContext().ensureActive()
                        mutableState.value = result
                        recordSuccess(result.phase)
                    } catch (failure: CancellationException) {
                        if (phase != BackupPhase.VALIDATING || !currentCoroutineContext().isActive) throw failure
                        selectionId = null
                        mutableState.value = BackupUiState()
                    } catch (failure: BackupException) {
                        currentCoroutineContext().ensureActive()
                        analytics.track(
                            if (phase ==
                                BackupPhase.EXPORTING
                            ) {
                                UsageEvent.BACKUP_EXPORT_FAILED
                            } else {
                                UsageEvent.BACKUP_RESTORE_FAILED
                            },
                            backupErrorDetail(failure.error),
                        )
                        mutableState.value = BackupUiState(error = failure.error)
                    }
                }
        }

        private suspend fun recordSuccess(phase: BackupPhase) {
            when (phase) {
                BackupPhase.EXPORTED -> {
                    analytics.track(UsageEvent.BACKUP_EXPORT_SUCCEEDED)
                    recordBackupCreated()
                }

                BackupPhase.RESTORED -> {
                    analytics.track(UsageEvent.BACKUP_RESTORE_SUCCEEDED)
                }

                else -> {}
            }
        }
    }

private fun backupErrorDetail(error: BackupError): UsageDetail =
    when (error) {
        BackupError.READ -> UsageDetail.ERROR_READ
        BackupError.WRITE, BackupError.RESTORE -> UsageDetail.ERROR_WRITE
        BackupError.SPACE -> UsageDetail.ERROR_TOO_LARGE
        BackupError.UNSUPPORTED -> UsageDetail.ERROR_UNAVAILABLE
        BackupError.INVALID, BackupError.CORRUPT, BackupError.VALIDATION -> UsageDetail.ERROR_INVALID
    }
