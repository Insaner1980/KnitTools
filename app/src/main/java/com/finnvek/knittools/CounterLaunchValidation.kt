package com.finnvek.knittools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.ui.navigation.CounterLaunchIntentData
import com.finnvek.knittools.ui.navigation.withValidatedCounterLaunchTrust
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

internal class CounterLaunchValidation : ViewModel() {
    private var pending: Pair<CounterLaunchIntentData, Deferred<CounterLaunchIntentData>>? = null

    fun validateAsync(
        data: CounterLaunchIntentData,
        dispatcher: CoroutineDispatcher,
        consume: (String?) -> Boolean,
    ): Deferred<CounterLaunchIntentData> {
        if (!data.shouldOpenCounter || data.launchId.isNullOrBlank()) {
            clear()
            return CompletableDeferred(data)
        }
        val current = pending
        if (current != null && current.first.launchId == data.launchId) {
            return if (current.first == data) current.second else CompletableDeferred(data)
        }
        val validation = viewModelScope.async(dispatcher) { data.withValidatedCounterLaunchTrust(consume) }
        pending = data to validation
        return validation
    }

    fun clear() {
        pending = null
    }
}
