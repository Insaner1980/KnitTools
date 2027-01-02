package com.finnvek.knittools.ui.screens.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.domain.model.MeasurementCard
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.repository.MeasurementCardRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
internal class MeasurementCardsViewModel
    @Inject
    constructor(
        private val repository: MeasurementCardRepository,
        private val state: SavedStateHandle,
        pro: ProManager,
    ) : ViewModel() {
        val cards = repository.cards().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
        val proState = pro.proState
        val accessReady = pro.initialStateReady
        val controlsReady = pro.initialControlsReady
        val selected = state.getMutableStateFlow<Long?>("cardId", null)
        val inches = state.getMutableStateFlow("inches", false)
        var draft by mutableStateOf(state.get<String>("draft")?.let { Json.decodeFromString<MeasurementDraft>(it) })
            private set
        var saving by mutableStateOf(false)
            private set
        var failed by mutableStateOf(false)
            private set
        var limitReached by mutableStateOf(false)
            private set

        fun open(card: MeasurementCard?) {
            selected.value = card?.id
            inches.value = card?.data?.inches == true
            failed = false
        }

        fun edit(
            card: MeasurementCard?,
            locale: Locale,
        ) {
            change(MeasurementDraft(card?.data).display(inches.value, locale))
        }

        fun change(value: MeasurementDraft?) {
            if (saving) return
            draft = value
            state["draft"] = value?.let { Json.encodeToString(it) }
            failed = false
            limitReached = false
        }

        fun save() {
            val current = draft?.takeIf { it.complete } ?: return
            val original = current.original
            val id = selected.value
            write {
                val data = current.measurements()
                val savedId =
                    if (original == null) {
                        repository.create(data) ?: run {
                            limitReached = true
                            return@write
                        }
                    } else {
                        check(id != null && repository.update(MeasurementCard(id, original), data))
                        id
                    }
                draft = null
                state.remove<String>("draft")
                open(MeasurementCard(savedId, data))
            }
        }

        fun delete(card: MeasurementCard) {
            write {
                check(repository.delete(card))
                open(null)
            }
        }

        private fun write(block: suspend () -> Unit) {
            if (saving) return
            saving = true
            failed = false
            limitReached = false
            viewModelScope.launch {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                } finally {
                    saving = false
                }
            }
        }
    }
