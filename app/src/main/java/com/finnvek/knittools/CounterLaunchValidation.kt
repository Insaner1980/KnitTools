package com.finnvek.knittools

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.finnvek.knittools.data.storage.CounterLaunchTokenStore
import com.finnvek.knittools.ui.navigation.CounterLaunchIntentData
import com.finnvek.knittools.ui.navigation.CounterLaunchRequest
import com.finnvek.knittools.ui.navigation.withValidatedCounterLaunchTrust
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.util.UUID

internal const val EXTRA_OPEN_COUNTER = "com.finnvek.knittools.extra.OPEN_COUNTER"
internal const val EXTRA_PROJECT_ID = "com.finnvek.knittools.extra.PROJECT_ID"
internal const val EXTRA_COUNTER_LAUNCH_ID = "com.finnvek.knittools.extra.COUNTER_LAUNCH_ID"

internal class CounterLaunchValidation : ViewModel() {
    private var pending: Pair<CounterLaunchIntentData, Deferred<CounterLaunchIntentData>>? = null
    var activityAttempt: String? = null

    fun requestFrom(
        intent: Intent?,
        applicationContext: Context,
        dispatcher: CoroutineDispatcher,
        consumedRequestId: String?,
    ): Deferred<CounterLaunchRequest?> {
        val launchId = intent?.getStringExtra(EXTRA_COUNTER_LAUNCH_ID)
        if (intent?.getBooleanExtra(EXTRA_OPEN_COUNTER, false) != true || launchId.isNullOrBlank()) {
            clear()
            return CompletableDeferred(value = null)
        }
        if (launchId == consumedRequestId) return CompletableDeferred(value = null)
        val projectId = intent.getLongExtra(EXTRA_PROJECT_ID, 0L).takeIf { it > 0L }
        val attempt = activityAttempt ?: UUID.randomUUID().toString().also { activityAttempt = it }
        val receipt = "$attempt:$projectId"
        val data = CounterLaunchIntentData(shouldOpenCounter = true, projectId = projectId, launchId = launchId)
        val validation =
            validateAsync(data, dispatcher) { candidateLaunchId ->
                CounterLaunchTokenStore.consumeLaunchId(applicationContext, candidateLaunchId, receipt)
            }
        return viewModelScope.async {
            CounterLaunchRequest.fromIntentData(validation.await(), consumedRequestId)
        }
    }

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
        activityAttempt = null
    }
}
