package com.finnvek.knittools

import android.content.Context
import android.content.Intent
import android.os.BadParcelableException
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
        val data =
            try {
                intent?.counterLaunchData()
            } catch (_: BadParcelableException) {
                null
            }
        if (data == null) {
            clear()
            return CompletableDeferred(value = null)
        }
        if (data.launchId == consumedRequestId) return CompletableDeferred(value = null)
        val attempt = activityAttempt ?: UUID.randomUUID().toString().also { activityAttempt = it }
        val receipt = "$attempt:${data.projectId}"
        val validation =
            validateAsync(data, dispatcher) { candidateLaunchId ->
                CounterLaunchTokenStore.consumeLaunchId(applicationContext, candidateLaunchId, receipt)
            }
        return viewModelScope.async {
            CounterLaunchRequest.fromIntentData(validation.await(), consumedRequestId)
        }
    }

    private fun Intent.counterLaunchData(): CounterLaunchIntentData? {
        if (!getBooleanExtra(EXTRA_OPEN_COUNTER, false)) return null
        val launchId = getStringExtra(EXTRA_COUNTER_LAUNCH_ID)
        if (launchId.isNullOrBlank()) return null
        val projectId = getLongExtra(EXTRA_PROJECT_ID, 0L).takeIf { it > 0L }
        return CounterLaunchIntentData(shouldOpenCounter = true, projectId = projectId, launchId = launchId)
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
