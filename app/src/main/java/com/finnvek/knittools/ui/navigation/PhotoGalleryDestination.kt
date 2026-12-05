package com.finnvek.knittools.ui.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.ui.layout.LocalAdaptiveModalWindow
import com.finnvek.knittools.ui.screens.counter.CounterViewModel
import com.finnvek.knittools.ui.screens.counter.PhotoGalleryActions
import com.finnvek.knittools.ui.screens.counter.PhotoGalleryScreen

private const val GALLERY_ENTRY_PROJECT_ID = "gallery_entry_project_id"

private fun NavBackStackEntry.workspaceProjectId(): Long? =
    when (destination.route) {
        Screen.ProjectOverview.ROUTE -> arguments?.getLong("projectId")
        Screen.Counter.route -> savedStateHandle.get<Long>(COUNTER_ENTRY_PROJECT_ID)
        else -> null
    }?.toPositiveRouteIdOrNull()

internal fun NavHostController.openPhotoGallery(originEntryId: String?) {
    val origin = currentBackStackEntry?.takeIf { it.id == originEntryId } ?: return
    val projectId = origin.workspaceProjectId() ?: return
    navigateSingleTopTo(Screen.PhotoGallery.route)
    currentBackStackEntry?.savedStateHandle?.set(GALLERY_ENTRY_PROJECT_ID, projectId)
}

internal fun NavGraphBuilder.photoGalleryDestination(navController: NavHostController) {
    composable(Screen.PhotoGallery.route) { backStackEntry ->
        val currentEntry by navController.currentBackStackEntryAsState()
        val restoredProjectId = backStackEntry.savedStateHandle.get<Long>(GALLERY_ENTRY_PROJECT_ID)
        val projectId =
            restoredProjectId ?: run {
                if (currentEntry?.id != backStackEntry.id) return@composable
                navController.previousBackStackEntry?.workspaceProjectId()
            }
        if (projectId == null) {
            RouteArgumentFallback({ navController }, TopLevelDestination.Projects)
            return@composable
        }
        if (restoredProjectId == null) {
            SideEffect {
                backStackEntry.savedStateHandle[GALLERY_ENTRY_PROJECT_ID] = projectId
            }
        }
        val parentEntry =
            remember(backStackEntry) {
                navController.getBackStackEntry(TopLevelDestination.Projects.route)
            }
        val counterViewModel: CounterViewModel = hiltViewModel(parentEntry)
        if (!rememberRouteProjectReady(projectId, { counterViewModel }, { navController }, backStackEntry.id)) {
            return@composable
        }
        val allPhotos by counterViewModel.allPhotos.collectAsStateWithLifecycle()
        val state by counterViewModel.uiState.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalAdaptiveModalWindow provides true) {
            PhotoGalleryScreen(
                errorsProvider = { counterViewModel.photoErrors },
                photos =
                    remember(allPhotos, state.latestPhotos, projectId) {
                        allPhotos?.filter { it.projectId == projectId }
                            ?: state.latestPhotos.filter { it.projectId == projectId }.takeIf { it.isNotEmpty() }
                    },
                projectId = projectId,
                label = MainCounterLabelSlot(state.mainCounterLabelType, state.mainCounterCustomLabel),
                projectName = state.projectName.takeIf { state.projectId == projectId },
                canCreatePhoto = state.canUseProgressPhotos,
                proState = state.proState,
                proAccessReady = state.proAccessReady,
                onBack = { navController.popBackStack() },
                onSeePro = { navController.navigateSingleTopTo(Screen.ProUpgrade.route) },
                actions = photoGalleryActions(navController, backStackEntry.id, projectId, counterViewModel),
            )
        }
    }
}

private fun photoGalleryActions(
    navController: NavHostController,
    entryId: String,
    projectId: Long,
    counterViewModel: CounterViewModel,
): PhotoGalleryActions =
    PhotoGalleryActions(
        authorizePhotoCreation = counterViewModel::authorizeProgressPhotoCreation,
        cancelPhotoCreation = counterViewModel::cancelProgressPhotoCreation,
        createPhotoCaptureTarget = counterViewModel::createPhotoCaptureTarget,
        deletePendingPhotoFile = counterViewModel::deletePendingPhotoFile,
        savePhoto = counterViewModel::savePhoto,
        deletePhoto = { photo ->
            if (navController.currentBackStackEntry?.id == entryId &&
                counterViewModel.uiState.value.projectId == photo.projectId
            ) {
                counterViewModel.deletePhoto(photo)
            }
        },
        updateNote = { photoId, note ->
            if (navController.currentBackStackEntry?.id == entryId &&
                counterViewModel.uiState.value.projectId == projectId &&
                (counterViewModel.allPhotos.value ?: counterViewModel.uiState.value.latestPhotos)
                    .any { it.id == photoId && it.projectId == projectId }
            ) {
                counterViewModel.updatePhotoNote(photoId, note)
            }
        },
    )
