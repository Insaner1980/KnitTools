package com.finnvek.knittools.ui.navigation

import com.finnvek.knittools.pro.TrialJourneyAction
import java.util.UUID

data class CounterLaunchRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val projectId: Long? = null,
    val journeyAction: TrialJourneyAction? = null,
) {
    companion object {
        fun fromIntentData(
            intentData: CounterLaunchIntentData,
            consumedRequestId: String?,
        ): CounterLaunchRequest? {
            if (!intentData.shouldOpenCounter) return null
            if (!intentData.isTrustedCounterLaunch) return null
            val requestId = intentData.launchId ?: legacyRequestId(intentData.projectId)
            if (requestId == consumedRequestId) return null
            return CounterLaunchRequest(
                requestId = requestId,
                projectId = intentData.projectId,
                journeyAction = null,
            )
        }

        private fun legacyRequestId(projectId: Long?): String = "legacy-counter:${projectId ?: 0L}"
    }
}

// The counter consumes its trial action only after the destination is ready.
internal fun CounterLaunchRequest?.blocksEntryActionsOn(route: String?): Boolean =
    this != null && (journeyAction == null || route != Screen.Counter.route)

data class CounterLaunchIntentData(
    val shouldOpenCounter: Boolean,
    val projectId: Long?,
    val launchId: String?,
    val isTrustedCounterLaunch: Boolean = false,
)

internal fun CounterLaunchIntentData.withValidatedCounterLaunchTrust(
    consumeLaunchId: (String?) -> Boolean,
): CounterLaunchIntentData = copy(isTrustedCounterLaunch = shouldOpenCounter && consumeLaunchId(launchId))
