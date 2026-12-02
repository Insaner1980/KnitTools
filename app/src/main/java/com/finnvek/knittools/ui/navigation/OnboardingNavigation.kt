package com.finnvek.knittools.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.finnvek.knittools.domain.model.OnboardingStep
import com.finnvek.knittools.ui.screens.onboarding.OnboardingUiState
import com.finnvek.knittools.ui.screens.onboarding.OnboardingViewModel
import kotlinx.coroutines.flow.first

internal fun OnboardingUiState.canShowOnRoute(route: String?): Boolean =
    required != false && (route == null || route == Screen.ProjectList.route)

internal fun OnboardingUiState.pendingCounterLaunch(
    externalEntry: Boolean,
    handledLaunchId: String?,
): CounterLaunchRequest? {
    val draft = draft ?: return null
    if (externalEntry || required != false || !draft.exitPending || handledLaunchId == draft.id) return null
    val projectId = draft.projectId ?: return null
    return CounterLaunchRequest(requestId = draft.id, projectId = projectId)
}

@Composable
internal fun OnboardingScreenViewEffect(
    step: OnboardingStep?,
    viewModel: OnboardingViewModel,
    onScreenViewed: (String?) -> Unit,
) {
    LaunchedEffect(step) {
        if (step == OnboardingStep.Welcome) {
            onScreenViewed(null)
            // Sample once per entry so a later Continue tap cannot create a Welcome impression.
            if (viewModel.welcomeUsageAllowed.first()) onScreenViewed("onboarding/Welcome")
        } else {
            onScreenViewed(step?.let { "onboarding/${it.name}" })
        }
    }
}
