package com.finnvek.knittools.ui.screens.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.finnvek.knittools.repository.SavedPatternMetadataMutationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class SavedPatternAttachmentState(
    val projectId: Long? = null,
    val inFlight: Boolean = false,
    val result: SavedPatternMetadataMutationResult? = null,
)

internal class SavedPatternAttachmentViewModel(
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val _state =
        MutableStateFlow(SavedPatternAttachmentState(projectId = savedStateHandle["attachmentProjectId"]))
    val state = _state.asStateFlow()

    fun attach(
        projectId: Long,
        expectedExistingId: Long?,
        startAttachment: (Long?, (SavedPatternMetadataMutationResult) -> Unit) -> Unit,
    ) {
        if (_state.value.inFlight || _state.value.result != null) return
        savedStateHandle["attachmentProjectId"] = projectId
        _state.value = SavedPatternAttachmentState(projectId = projectId, inFlight = true)
        var started = false
        try {
            startAttachment(expectedExistingId) { result ->
                _state.value = SavedPatternAttachmentState(projectId = projectId, result = result)
            }
            started = true
        } finally {
            if (!started) _state.value = SavedPatternAttachmentState(projectId = projectId)
        }
    }

    fun consumeResult() {
        _state.value = _state.value.copy(result = null)
    }
}
