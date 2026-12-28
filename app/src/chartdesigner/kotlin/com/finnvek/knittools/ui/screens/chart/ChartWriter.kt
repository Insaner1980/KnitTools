package com.finnvek.knittools.ui.screens.chart

import com.finnvek.knittools.data.local.ChartSummary
import com.finnvek.knittools.domain.calculator.Design
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class SaveStatus { Saved, Saving, Failed }

// Confined to the main dispatcher. The repository performs encoding and writes on IO.
internal class ChartWriter(
    private val scope: CoroutineScope,
    initial: ChartSummary,
    private val write: suspend (ChartSummary, Design) -> ChartSummary,
) {
    var record = initial
        private set
    private var sequence = 0L
    private var pending: Design? = null
    private val state = MutableStateFlow(SaveStatus.Saved)
    val status = state.asStateFlow()

    fun submit(design: Design) {
        sequence++
        pending = design
        if (state.value == SaveStatus.Saved) flush()
    }

    fun flush() {
        if (state.value == SaveStatus.Saving || pending == null) return
        state.value = SaveStatus.Saving
        scope.launch {
            try {
                while (true) {
                    val snapshot = pending ?: break
                    val writing = sequence
                    record = write(record, snapshot)
                    if (writing == sequence) pending = null
                }
                state.value = SaveStatus.Saved
            } catch (e: CancellationException) {
                state.value = SaveStatus.Failed
                throw e
            } catch (_: Exception) {
                state.value = SaveStatus.Failed
            }
        }
    }
}
