package com.finnvek.knittools.ui.screens.counterhistory

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.CountCorrectionSource
import com.finnvek.knittools.domain.model.CounterHistory
import com.finnvek.knittools.domain.model.CounterHistoryAction
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.ui.navigation.toPositiveRouteIdOrNull
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.text.NumberFormat
import java.time.Instant
import javax.inject.Inject

internal sealed interface CountRecoveryUiState {
    data object Loading : CountRecoveryUiState

    data object ProjectMissing : CountRecoveryUiState

    data class Ready(
        val projectName: String,
        val currentCount: String,
        val recordedIncrease: String?,
        val latestPhoto: ProgressPhoto?,
        val openedPhoto: ProgressPhoto?,
        val days: List<CounterHistoryDay>,
        val showDates: Boolean,
        val comparisonCraft: CraftType?,
        val correctionSource: CountCorrectionSource? = null,
        val undoCorrectionId: Long? = null,
    ) : CountRecoveryUiState
}

internal fun presentCountRecovery(
    project: CounterProject,
    events: List<CounterHistory>,
    availablePhotos: List<ProgressPhoto>,
    openedPhotoId: Long?,
    format: CounterHistoryFormat,
): CountRecoveryUiState.Ready {
    val photos = availablePhotos.filter { it.projectId == project.id }
    val latest = photos.firstOrNull()
    val laterEvents =
        if (latest == null) {
            emptyList()
        } else if (latest.historyIdAtCapture != null) {
            events.filter { it.id > latest.historyIdAtCapture }.sortedBy { it.id }
        } else {
            events
                .filter { it.timestamp > latest.createdAt }
                .sortedWith(compareBy(CounterHistory::timestamp, CounterHistory::id))
        }
    val days = presentCounterHistory(laterEvents, format)
    val photoDay = latest?.let { Instant.ofEpochMilli(it.createdAt).atZone(format.zone).toLocalDate() }
    val numbers = NumberFormat.getIntegerInstance(format.locale)
    val recordedIncrease = latest?.let { continuousIncrease(it.rowNumber, project.count, laterEvents) }
    return CountRecoveryUiState.Ready(
        projectName = project.name,
        currentCount = numbers.format(project.count),
        recordedIncrease = recordedIncrease?.let(numbers::format),
        latestPhoto = latest,
        openedPhoto = photos.firstOrNull { it.id == openedPhotoId },
        days = days,
        showDates = days.any { it.key != photoDay.toString() },
        comparisonCraft =
            project.craftType.takeIf {
                recordedIncrease != null &&
                    project.mainCounterLabelType != MainCounterLabelType.CUSTOM
            },
    )
}

private fun continuousIncrease(
    recorded: Int,
    current: Int,
    events: List<CounterHistory>,
): Long? {
    if (recorded == 0 || current <= recorded) return null
    var previous = recorded
    for (event in events) {
        if (event.action != CounterHistoryAction.INCREASE || event.previousValue != previous ||
            event.newValue <= previous
        ) {
            return null
        }
        previous = event.newValue
    }
    return (current.toLong() - recorded).takeIf { previous == current }
}

@HiltViewModel
internal class CountRecoveryViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        private val counterRepository: CounterRepository,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private val projectId = (savedStateHandle.get<Any>("projectId") as? Long)?.toPositiveRouteIdOrNull()
        private val format = MutableStateFlow<CounterHistoryFormat?>(null)
        private val openedPhotoId = savedStateHandle.getStateFlow<Long?>("openedPhotoId", null)

        val editorSource = savedStateHandle.getStateFlow<String?>("correctionSource", null)
        private val _busy = MutableStateFlow(false)
        val busy = _busy.asStateFlow()
        private val _feedback = MutableStateFlow<CorrectionFeedback?>(null)
        val feedback = _feedback.asStateFlow()

        val uiState =
            if (projectId == null) {
                flowOf(CountRecoveryUiState.ProjectMissing)
            } else {
                combine(
                    counterRepository.observeCountRecovery(projectId),
                    openedPhotoId,
                    format,
                ) { snapshot, photoId, currentFormat ->
                    when {
                        snapshot == null -> {
                            CountRecoveryUiState.ProjectMissing
                        }

                        currentFormat == null -> {
                            CountRecoveryUiState.Loading
                        }

                        else -> {
                            presentCountRecovery(
                                snapshot.project,
                                snapshot.history,
                                snapshot.photos,
                                photoId,
                                currentFormat,
                            ).copy(
                                correctionSource = snapshot.correctionSource,
                                undoCorrectionId = snapshot.undoCorrectionId,
                            )
                        }
                    }
                }.flowOn(ioDispatcher)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CountRecoveryUiState.Loading)

        fun setFormat(value: CounterHistoryFormat) {
            format.value = value
        }

        fun selectPhoto(id: Long?) {
            savedStateHandle["openedPhotoId"] = id
        }

        fun openCorrection(source: CountCorrectionSource) {
            if (editorSource.value != null || busy.value || source.projectId != projectId) return
            _feedback.value = null
            savedStateHandle["correctionSource"] = source.editorKey()
        }

        fun dismissCorrection() {
            if (!busy.value) {
                savedStateHandle["correctionSource"] = null
                _feedback.value = null
            }
        }

        fun discardStaleDraft(expected: String) {
            if (busy.value || editorSource.value != expected) return
            savedStateHandle["correctionSource"] = null
            _feedback.value = CorrectionFeedback.Changed
        }

        fun saveCorrection(
            source: CountCorrectionSource,
            target: Int,
        ) {
            if (source.projectId != projectId || source.editorKey() != editorSource.value || target == source.count) {
                return
            }
            submitCorrection(CorrectionFeedback.SaveFailed) {
                counterRepository.correctMainCounter(source, target)
            }
        }

        fun undoCorrection(
            source: CountCorrectionSource,
            historyId: Long,
        ) {
            if (source.projectId != projectId) return
            submitCorrection(CorrectionFeedback.UndoFailed) {
                counterRepository.undoCountCorrection(
                    source.projectId,
                    source.photoId,
                    historyId,
                    source.count,
                    confirmedStitches = source.stitchToReset,
                )
            }
        }

        private fun submitCorrection(
            failure: CorrectionFeedback,
            write: suspend () -> Boolean,
        ) {
            if (busy.value) return
            _busy.value = true
            _feedback.value = null
            viewModelScope.launch {
                try {
                    val applied = write()
                    savedStateHandle["correctionSource"] = null
                    if (!applied) _feedback.value = CorrectionFeedback.Changed
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    _feedback.value = failure
                } finally {
                    _busy.value = false
                }
            }
        }
    }

internal enum class CorrectionFeedback { Changed, SaveFailed, UndoFailed }

internal fun CountCorrectionSource.editorKey(): String = Json.encodeToString(this)
