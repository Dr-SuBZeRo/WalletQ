package com.walletq.core.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.walletq.core.designsystem.WalletQMotion
import com.walletq.core.designsystem.rememberReducedMotion
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences
import com.walletq.feature.accounts.AccountDetailsScreen
import com.walletq.feature.accounts.AccountsScreen
import com.walletq.feature.activity.ActivityScreen
import com.walletq.feature.activity.TransactionDetailsScreen
import com.walletq.feature.backup.BackupScreen
import com.walletq.feature.categories.CategoriesScreen
import com.walletq.feature.budgets.BudgetsScreen
import com.walletq.feature.currency.ExchangeRatesScreen
import com.walletq.feature.goals.SavingsGoalsScreen
import com.walletq.feature.home.HomeScreen
import com.walletq.feature.more.MoreScreen
import com.walletq.feature.planned.PlannedPaymentsScreen
import com.walletq.feature.profiles.ProfilesScreen
import com.walletq.feature.reports.ReportsScreen
import com.walletq.feature.tags.TagsScreen

const val ROUTE_BUDGETS = "budgets"
const val ROUTE_CATEGORIES = "categories"
const val ROUTE_TAGS = "tags"
const val ROUTE_PLANNED_PAYMENTS = "planned_payments"
const val ROUTE_SAVINGS_GOALS = "savings_goals"
const val ROUTE_BACKUP = "backup"
const val ROUTE_EXCHANGE_RATES = "exchange_rates"
const val ROUTE_PROFILES = "profiles"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_ACCOUNT_DETAILS = "account_details/{accountId}"
const val ROUTE_TRANSACTION_DETAILS = "transaction_details/{transactionId}"

fun accountDetailsRoute(accountId: String): String = "account_details/${Uri.encode(accountId)}"
fun transactionDetailsRoute(transactionId: String): String = "transaction_details/${Uri.encode(transactionId)}"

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
                onOpenDrawer = onOpenDrawer,
                onNavigateToTransactionDetails = onLaunchTransactionDetails
            )
        }
        composable(TopLevelDestination.ACCOUNTS.route) {
            AccountsScreen(
                openAddOnStart = pendingAddAccount,
                onOpenAddConsumed = onAddAccountConsumed,
                onOpenDrawer = onOpenDrawer,
                onOpenAccountDetails = { accountId ->
                    navController.navigate(accountDetailsRoute(accountId)) { launchSingleTop = true }
                }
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
        composable(ROUTE_TAGS) {
            TagsScreen(onBackClick = { navController.popBackStack() })
        }
        composable(ROUTE_PLANNED_PAYMENTS) {
            PlannedPaymentsScreen(
                onBackClick = { navController.popBackStack() },
                onOpenTransactionDetails = onLaunchTransactionDetails
            )
        }
        composable(ROUTE_SAVINGS_GOALS) {
            SavingsGoalsScreen(onBackClick = { navController.popBackStack() })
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
        composable(
            route = ROUTE_ACCOUNT_DETAILS,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
        ) { backStackEntry ->
            val accountId = Uri.decode(backStackEntry.arguments?.getString("accountId").orEmpty())
            AccountDetailsScreen(
                accountId = accountId,
                onBackClick = { navController.popBackStack() },
                onOpenTransaction = onLaunchTransactionDetails
            )
        }
        composable(
            route = ROUTE_TRANSACTION_DETAILS,
            arguments = listOf(navArgument("transactionId") { type = NavType.StringType })
        ) { backStackEntry ->
            val transactionId = Uri.decode(backStackEntry.arguments?.getString("transactionId").orEmpty())
            TransactionDetailsScreen(
                transactionId = transactionId,
                onBackClick = { navController.popBackStack() }
            )
        }
    }
}
