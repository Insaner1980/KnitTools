package com.finnvek.knittools.ui.navigation

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.finnvek.knittools.R
import com.finnvek.knittools.ui.components.ConfirmationDialog
import com.finnvek.knittools.ui.components.ProjectPickerSheet
import com.finnvek.knittools.ui.screens.guide.GuideAction
import com.finnvek.knittools.ui.screens.guide.GuideProjectChoice
import com.finnvek.knittools.ui.screens.guide.GuideScreen
import com.finnvek.knittools.ui.screens.guide.GuideTopic
import com.finnvek.knittools.ui.screens.guide.GuideViewModel
import com.finnvek.knittools.ui.screens.guide.projectForGuide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

private const val GUIDE_PROJECT = "guide_project"

internal fun NavGraphBuilder.guideDestinations(
    navController: NavHostController,
    onLaunchCounter: (Long) -> Unit,
    content: @Composable (GuideTopic?, NavBackStackEntry) -> Unit = { topic, entry ->
        GuideRoute(topic, entry, navController, onLaunchCounter)
    },
) {
    composable(Screen.Guide.route) { content(null, it) }
    composable(
        Screen.GuideTopic.ROUTE,
        arguments = listOf(navArgument(Screen.GuideTopic.ARG_TOPIC) { type = NavType.StringType }),
    ) { entry ->
        val topic = GuideTopic.fromKey(entry.arguments?.getString(Screen.GuideTopic.ARG_TOPIC))
        if (topic == null) {
            LaunchedEffect(entry.id) {
                if (navController.currentBackStackEntry?.id == entry.id) {
                    navController.navigate(Screen.Guide.route) {
                        popUpTo(entry.destination.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        } else {
            content(topic, entry)
        }
    }
}

@Composable
private fun GuideRoute(
    topic: GuideTopic?,
    entry: NavBackStackEntry,
    navController: NavHostController,
    onLaunchCounter: (Long) -> Unit,
    viewModel: GuideViewModel = hiltViewModel(),
) {
    val proState by viewModel.proState.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    LaunchedEffect(viewModel) {
        if (topic == null) viewModel.onOpened()
    }
    val origin =
        remember(entry) {
            entry.savedStateHandle.get<Long>(GUIDE_PROJECT) ?: run {
                val previous = navController.previousBackStackEntry
                val id =
                    if (previous?.destination?.route == Screen.ProjectOverview.ROUTE) {
                        previous.arguments?.getLong("projectId")
                    } else {
                        previous?.savedStateHandle?.get<Long>(GUIDE_PROJECT)
                    }
                entry.savedStateHandle[GUIDE_PROJECT] = id ?: 0L
                id
            }
        }?.takeIf { it > 0 }
    val pending by viewModel.projectChoice.collectAsStateWithLifecycle()

    fun openAction(
        action: GuideAction,
        selection: Long? = null,
    ) {
        viewModel.projectChoice.value = null
        scope.launch {
            if (navController.currentBackStackEntry?.id != entry.id) return@launch
            try {
                var target = selection
                if (action == GuideAction.OpenCounter || action == GuideAction.OpenProject) {
                    val projects = viewModel.projectsForAction(action).await()
                    if (navController.currentBackStackEntry?.id != entry.id) return@launch
                    target = projectForGuide(projects, selection ?: origin)
                    if (target == null) {
                        viewModel.projectChoice.value = GuideProjectChoice(action, projects)
                        return@launch
                    }
                }
                navController.navigateFromGuide(action, entry.id, { target }, onLaunchCounter)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (navController.currentBackStackEntry?.id == entry.id) {
                    Toast
                        .makeText(
                            context,
                            resources.getString(R.string.generic_error_unknown),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
            }
        }
    }

    GuideScreen(
        topic = topic,
        proState = proState,
        onBack = { navController.popBackStack() },
        onTopicSelected = { navController.navigateSingleTopTo(Screen.GuideTopic(it.key).route) },
        onAction = { openAction(it) },
    )
    pending?.let { (action, choices) ->
        if (choices.isEmpty()) {
            ConfirmationDialog(
                title = stringResource(R.string.new_project),
                message = stringResource(R.string.manual_no_project),
                confirmText = stringResource(R.string.create_project),
                onConfirm = { openAction(GuideAction.OpenCreate) },
                onDismiss = { viewModel.projectChoice.value = null },
            )
        } else {
            ProjectPickerSheet(
                title = stringResource(R.string.select_project),
                projects = choices,
                onSelect = { openAction(action, it) },
                onDismiss = { viewModel.projectChoice.value = null },
            )
        }
    }
}

internal suspend fun NavHostController.navigateFromGuide(
    action: GuideAction,
    originEntryId: String,
    resolveProject: suspend (GuideAction) -> Long?,
    onLaunchCounter: (Long) -> Unit,
) {
    if (currentBackStackEntry?.id != originEntryId) return
    val projectId = resolveProject(action)
    if (currentBackStackEntry?.id != originEntryId) return
    when (action) {
        GuideAction.OpenCounter -> {
            if (projectId == null) {
                openGuideTopLevel(TopLevelDestination.Projects)
            } else {
                onLaunchCounter(projectId)
            }
        }

        GuideAction.OpenProject -> {
            if (projectId == null) {
                openGuideTopLevel(TopLevelDestination.Projects)
            } else {
                navigateSingleTopTo(Screen.ProjectOverview(projectId).route)
            }
        }

        GuideAction.OpenCreate -> {
            openGuideTopLevel(TopLevelDestination.Projects)
            currentBackStackEntry?.savedStateHandle?.set(TRIAL_CREATE_PROJECT_REQUEST, UUID.randomUUID().toString())
        }

        else -> {
            navigateSingleTopTo(guideRoutes.getValue(action))
        }
    }
}

private val guideRoutes =
    mapOf(
        GuideAction.OpenProjects to TopLevelDestination.Projects.startRoute,
        GuideAction.OpenSettings to TopLevelDestination.Settings.startRoute,
        GuideAction.OpenGauge to Screen.Gauge.route,
        GuideAction.OpenIncrease to Screen.IncreaseDecrease.route,
        GuideAction.OpenCast to Screen.CastOn.route,
        GuideAction.OpenYarn to Screen.Yarn.route,
        GuideAction.OpenPhotos to Screen.AllPhotos.route,
        GuideAction.OpenNeedles to Screen.Needles.route,
        GuideAction.OpenSizes to Screen.SizeCharts.route,
        GuideAction.OpenAbbreviations to Screen.Abbreviations.route,
        GuideAction.OpenSymbols to Screen.ChartSymbols.route,
        GuideAction.OpenPro to Screen.ProUpgrade.route,
        GuideAction.OpenTools to TopLevelDestination.Tools.startRoute,
        GuideAction.OpenLibrary to TopLevelDestination.Library.startRoute,
        GuideAction.OpenMyYarn to Screen.MyYarn.route,
        GuideAction.OpenSaved to Screen.SavedPatterns.route,
        GuideAction.OpenInsights to TopLevelDestination.Insights.startRoute,
        GuideAction.OpenBackup to Screen.Backup.route,
        GuideAction.OpenRavelry to Screen.RavelryBrowser.route,
    )

internal fun NavHostController.openCounterDestination(internalLaunch: Boolean) {
    val route = currentDestination?.route
    if (!internalLaunch || (route != Screen.Guide.route && route != Screen.GuideTopic.ROUTE)) {
        navigateToTopLevel(TopLevelDestination.Projects)
    }
    navigateSingleTopTo(Screen.Counter.route)
}

private fun NavHostController.openGuideTopLevel(destination: TopLevelDestination) {
    navigateSingleTopTo(destination.startRoute)
}
