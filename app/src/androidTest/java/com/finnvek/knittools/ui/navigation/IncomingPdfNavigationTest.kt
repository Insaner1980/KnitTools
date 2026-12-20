package com.finnvek.knittools.ui.navigation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class IncomingPdfNavigationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun savingAnAlreadyOpenLibraryPdfReturnsToItsExistingDetail() {
        lateinit var nav: NavHostController
        val projects = TopLevelDestination.Projects
        val library = TopLevelDestination.Library
        val savedPatternId = 7L
        val detail = Screen.SavedPatternDetail(savedPatternId).route
        val patternArgument = listOf(navArgument("savedPatternId") { type = NavType.LongType })
        composeRule.setContent {
            nav = rememberNavController()
            NavHost(nav, startDestination = projects.route) {
                navigation(startDestination = projects.startRoute, route = projects.route) {
                    composable(projects.startRoute) {}
                }
                navigation(startDestination = library.startRoute, route = library.route) {
                    composable(library.startRoute) {}
                    composable(Screen.SavedPatterns.route) {}
                    composable(Screen.SavedPatternDetail.ROUTE, arguments = patternArgument) {}
                    composable(Screen.LibraryPatternViewer.ROUTE, arguments = patternArgument) {}
                }
            }
        }
        lateinit var detailId: String
        composeRule.runOnIdle {
            nav.navigateToTopLevel(library)
            nav.navigate(Screen.SavedPatterns.route)
            nav.navigate(detail)
            detailId = checkNotNull(nav.currentBackStackEntry).id
            nav.navigate(Screen.LibraryPatternViewer(savedPatternId).route)
        }
        composeRule.runOnIdle {
            nav.openIncomingPdfOutcome(IncomingPdfOutcome.OpenSavedPattern(savedPatternId))
            assertEquals(detailId, nav.currentBackStackEntry?.id)
            assertEquals(Screen.SavedPatternDetail.ROUTE, nav.currentDestination?.route)
            assertEquals(library.route, nav.currentDestination?.parent?.route)
            nav.popBackStack()
            assertEquals(Screen.SavedPatterns.route, nav.currentDestination?.route)
        }
    }
}
