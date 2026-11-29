package com.walletq.core.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.walletq.core.designsystem.WalletQTheme
import com.walletq.navigateTopLevel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class BottomBarNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var navController: NavHostController

    private fun setNavigationContent() {
        composeRule.setContent {
            WalletQTheme {
                val controller = rememberNavController()
                navController = controller
                val navBackStackEntry by controller.currentBackStackEntryAsState()
                val currentRoute = navBackStackEntry?.destination?.route
                val onNavigateTopLevel: (TopLevelDestination) -> Unit = remember(controller) {
                    { destination -> navigateTopLevel(controller, destination) }
                }

                Scaffold(
                    bottomBar = {
                        WalletQBottomBar(
                            currentRoute = currentRoute,
                            onNavigate = onNavigateTopLevel,
                            onAddClick = {}
                        )
                    }
                ) { innerPadding ->
                    NavHost(
                        navController = controller,
                        startDestination = TopLevelDestination.START_DESTINATION.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        composable(TopLevelDestination.HOME.route) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: home") }
                        }
                        composable(TopLevelDestination.ACTIVITY.route) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: activity") }
                        }
                        composable(TopLevelDestination.ACCOUNTS.route) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: accounts") }
                        }
                        composable(TopLevelDestination.REPORTS.route) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: reports") }
                        }
                        composable(ROUTE_SETTINGS) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: settings") }
                        }
                        composable(ROUTE_BUDGETS) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: budgets") }
                        }
                        composable(ROUTE_PROFILES) {
                            Box(Modifier.fillMaxSize()) { Text("Screen: profiles") }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun activityThenHome_returnsToHomeWithoutDuplicates() {
        setNavigationContent()

        composeRule.onNodeWithText("Screen: home").assertIsDisplayed()

        composeRule.onNodeWithText("Activity").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: activity").assertIsDisplayed()
        assertEquals("activity", navController.currentDestination?.route)

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: home").assertIsDisplayed()
        assertEquals("home", navController.currentDestination?.route)
        @Suppress("RestrictedApi")
        val homeCount = navController.currentBackStack.value.count { it.destination.route == "home" }
        assertEquals(1, homeCount)
    }

    @Test
    fun accountsAndReportsThenHome_returnsToHome() {
        setNavigationContent()

        composeRule.onNodeWithText("Accounts").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: accounts").assertIsDisplayed()

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: home").assertIsDisplayed()

        composeRule.onNodeWithText("Reports").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: reports").assertIsDisplayed()

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: home").assertIsDisplayed()
        assertEquals("home", navController.currentDestination?.route)
    }

    @Test
    fun secondaryDestinationThenHome_returnsToHome() {
        setNavigationContent()

        composeRule.runOnUiThread {
            navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: settings").assertIsDisplayed()

        composeRule.onNodeWithText("Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Screen: home").assertIsDisplayed()
        assertEquals("home", navController.currentDestination?.route)
    }

    @Test
    fun repeatedHomeTaps_doNotDuplicateHomeInBackStack() {
        setNavigationContent()

        repeat(3) {
            composeRule.onNodeWithText("Home").performClick()
            composeRule.waitForIdle()
        }

        assertEquals("home", navController.currentDestination?.route)
        @Suppress("RestrictedApi")
        val homeCount = navController.currentBackStack.value.count { it.destination.route == "home" }
        assertEquals(1, homeCount)
    }
}
