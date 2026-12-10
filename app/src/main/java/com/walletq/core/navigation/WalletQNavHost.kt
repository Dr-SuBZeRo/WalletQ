package com.walletq.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.walletq.core.designsystem.WalletQMotion
import com.walletq.core.designsystem.rememberReducedMotion
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import com.walletq.feature.accounts.AccountsScreen
import com.walletq.feature.activity.ActivityScreen
import com.walletq.feature.backup.BackupScreen
import com.walletq.feature.categories.CategoriesScreen
import com.walletq.feature.budgets.BudgetsScreen
import com.walletq.feature.currency.ExchangeRatesScreen
import com.walletq.feature.home.HomeScreen
import com.walletq.feature.more.MoreScreen
import com.walletq.feature.profiles.ProfilesScreen
import com.walletq.feature.reports.ReportsScreen

const val ROUTE_BUDGETS = "budgets"
const val ROUTE_CATEGORIES = "categories"
const val ROUTE_BACKUP = "backup"
const val ROUTE_EXCHANGE_RATES = "exchange_rates"
const val ROUTE_PROFILES = "profiles"
const val ROUTE_SETTINGS = "settings"

@Composable
fun WalletQNavHost(
    navController: NavHostController,
    userPreferences: UserPreferences,
    pendingActivityAction: String?,
    onActivityActionConsumed: () -> Unit,
    pendingTransactionId: String?,
    onTransactionConsumed: () -> Unit,
    pendingAddAccount: Boolean,
    onAddAccountConsumed: () -> Unit,
    onOpenDrawer: () -> Unit,
    onNavigateToDestination: (TopLevelDestination) -> Unit,
    onLaunchTransactionDetails: (String) -> Unit,
    onLaunchActivityAction: (String) -> Unit,
    onLaunchAddAccount: () -> Unit,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onDefaultCurrencyChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotion()
    NavHost(
        navController = navController,
        startDestination = TopLevelDestination.START_DESTINATION.route,
        enterTransition = { WalletQMotion.screenEnter(reducedMotion) },
        exitTransition = { WalletQMotion.screenExit(reducedMotion) },
        popEnterTransition = { WalletQMotion.screenEnter(reducedMotion) },
        popExitTransition = { WalletQMotion.screenExit(reducedMotion) },
        modifier = modifier
    ) {
        composable(TopLevelDestination.HOME.route) {
            HomeScreen(
                onOpenDrawer = onOpenDrawer,
                onNavigateToAccounts = { onNavigateToDestination(TopLevelDestination.ACCOUNTS) },
                onNavigateToActivity = { onNavigateToDestination(TopLevelDestination.ACTIVITY) },
                onOpenTransaction = onLaunchTransactionDetails,
                onNavigateToBudgets = { navController.navigate(ROUTE_BUDGETS) },
                onQuickExpense = { onLaunchActivityAction("EXPENSE") },
                onQuickIncome = { onLaunchActivityAction("INCOME") },
                onQuickTransfer = { onLaunchActivityAction("TRANSFER") },
                onQuickAddAccount = onLaunchAddAccount
            )
        }
        composable(TopLevelDestination.ACTIVITY.route) {
            ActivityScreen(
                initialAction = pendingActivityAction,
                initialTransactionId = pendingTransactionId,
                onInitialActionConsumed = onActivityActionConsumed,
                onInitialTransactionConsumed = onTransactionConsumed,
                onOpenDrawer = onOpenDrawer
            )
        }
        composable(TopLevelDestination.ACCOUNTS.route) {
            AccountsScreen(
                openAddOnStart = pendingAddAccount,
                onOpenAddConsumed = onAddAccountConsumed,
                onOpenDrawer = onOpenDrawer
            )
        }
        composable(TopLevelDestination.REPORTS.route) {
            ReportsScreen(
                onOpenDrawer = onOpenDrawer,
                onNavigateToExchangeRates = { navController.navigate(ROUTE_EXCHANGE_RATES) }
            )
        }
        composable(ROUTE_SETTINGS) {
            MoreScreen(
                userPreferences = userPreferences,
                onThemeModeChanged = onThemeModeChanged,
                onDynamicColorChanged = onDynamicColorChanged,
                onDefaultCurrencyChanged = onDefaultCurrencyChanged,
                onNavigateToBudgets = { navController.navigate(ROUTE_BUDGETS) },
                onNavigateToExchangeRates = { navController.navigate(ROUTE_EXCHANGE_RATES) },
                onNavigateToBackup = { navController.navigate(ROUTE_BACKUP) },
                onBackClick = { navController.popBackStack() }
            )
        }
        composable(ROUTE_BUDGETS) {
            BudgetsScreen(onBackClick = { navController.popBackStack() })
        }
        composable(ROUTE_CATEGORIES) {
            CategoriesScreen(onBackClick = { navController.popBackStack() })
        }
        composable(ROUTE_BACKUP) {
            BackupScreen(onBackClick = { navController.popBackStack() })
        }
        composable(ROUTE_EXCHANGE_RATES) {
            ExchangeRatesScreen(onBackClick = { navController.popBackStack() })
        }
        composable(ROUTE_PROFILES) {
            ProfilesScreen(onBackClick = { navController.popBackStack() })
        }
    }
}
