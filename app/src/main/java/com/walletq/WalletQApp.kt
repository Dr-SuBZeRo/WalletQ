package com.walletq

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.VibrantCoral
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantEmerald
import com.walletq.core.designsystem.VibrantPurple
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQBottomSheet
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQLoadingState
import com.walletq.core.model.UserPreferences
import com.walletq.core.navigation.ROUTE_BUDGETS
import com.walletq.core.navigation.ROUTE_CATEGORIES
import com.walletq.core.navigation.ROUTE_PLANNED_PAYMENTS
import com.walletq.core.navigation.ROUTE_PROFILES
import com.walletq.core.navigation.ROUTE_SAVINGS_GOALS
import com.walletq.core.navigation.ROUTE_SETTINGS
import com.walletq.core.navigation.ROUTE_TAGS
import com.walletq.core.navigation.TopLevelDestination
import com.walletq.core.navigation.WalletQBottomBar
import com.walletq.core.navigation.WalletQDrawerContent
import com.walletq.core.navigation.WalletQNavHost
import com.walletq.core.navigation.transactionDetailsRoute
import com.walletq.feature.onboarding.OnboardingScreen
import kotlinx.coroutines.launch

@Composable
fun WalletQApp(
    userPreferences: UserPreferences,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    initialPlannedOccurrenceId: String? = null
) {
    val appState by viewModel.appState.collectAsStateWithLifecycle()

    when {
        appState.isLoading -> {
            WalletQLoadingState(modifier = modifier.fillMaxSize())
        }

        appState.requiresOnboarding -> {
            OnboardingScreen(
                onOnboardingCompleted = { /* appState automatically transitions to Main */ },
                modifier = modifier
            )
        }

        else -> {
            WalletQMainShell(
                appState = appState,
                viewModel = viewModel,
                initialPlannedOccurrenceId = initialPlannedOccurrenceId,
                modifier = modifier
            )
        }
    }
}

@Composable
private fun WalletQMainShell(
    appState: MainAppState,
    viewModel: MainViewModel,
    initialPlannedOccurrenceId: String? = null,
    modifier: Modifier = Modifier
) {
    val navController = rememberNavController()
    var handledPlannedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(initialPlannedOccurrenceId) {
        if (initialPlannedOccurrenceId != null && handledPlannedId != initialPlannedOccurrenceId) {
            handledPlannedId = initialPlannedOccurrenceId
            navController.navigate(ROUTE_PLANNED_PAYMENTS) { launchSingleTop = true }
        }
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val showBottomBar = TopLevelDestination.entries.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }
    val tokens = WalletQThemeTokens.colors
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showQuickAddSheet by remember { mutableStateOf(false) }
    var pendingActivityAction by remember { mutableStateOf<String?>(null) }
    var pendingTransactionId by remember { mutableStateOf<String?>(null) }
    var pendingAddAccount by remember { mutableStateOf(false) }

    val onNavigateTopLevel: (TopLevelDestination) -> Unit = remember(navController) {
        { destination -> navigateTopLevel(navController, destination) }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = showBottomBar,
        drawerContent = {
            WalletQDrawerContent(
                currentRoute = currentRoute,
                activeProfile = appState.activeProfile,
                profiles = appState.profiles,
                onSwitchProfile = { profileId ->
                    viewModel.switchActiveProfile(profileId)
                    scope.launch { drawerState.close() }
                },
                onNavigateToBudgets = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_BUDGETS) { launchSingleTop = true }
                },
                onNavigateToCategories = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_CATEGORIES) { launchSingleTop = true }
                },
                onNavigateToTags = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_TAGS) { launchSingleTop = true }
                },
                onNavigateToPlannedPayments = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_PLANNED_PAYMENTS) { launchSingleTop = true }
                },
                onNavigateToSavingsGoals = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_SAVINGS_GOALS) { launchSingleTop = true }
                },
                onNavigateToReports = {
                    scope.launch { drawerState.close() }
                    onNavigateTopLevel(TopLevelDestination.REPORTS)
                },
                onNavigateToProfiles = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_PROFILES) { launchSingleTop = true }
                },
                onNavigateToSettings = {
                    scope.launch { drawerState.close() }
                    navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
                }
            )
        },
        modifier = modifier
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = tokens.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBottomBar) {
                    WalletQBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = onNavigateTopLevel,
                        onAddClick = { showQuickAddSheet = true }
                    )
                }
            }
        ) { innerPadding ->
            WalletQNavHost(
                navController = navController,
                userPreferences = appState.userPreferences,
                pendingActivityAction = pendingActivityAction,
                onActivityActionConsumed = { pendingActivityAction = null },
                pendingTransactionId = pendingTransactionId,
                onTransactionConsumed = { pendingTransactionId = null },
                pendingAddAccount = pendingAddAccount,
                onAddAccountConsumed = { pendingAddAccount = false },
                onOpenDrawer = { scope.launch { drawerState.open() } },
                onNavigateToDestination = onNavigateTopLevel,
                onLaunchTransactionDetails = { transactionId ->
                    navController.navigate(transactionDetailsRoute(transactionId)) {
                        launchSingleTop = true
                    }
                },
                onLaunchActivityAction = { action ->
                    pendingActivityAction = action
                    onNavigateTopLevel(TopLevelDestination.ACTIVITY)
                },
                onLaunchAddAccount = {
                    pendingAddAccount = true
                    onNavigateTopLevel(TopLevelDestination.ACCOUNTS)
                },
                onThemeModeChanged = viewModel::setThemeMode,
                onDynamicColorChanged = viewModel::setDynamicColor,
                onDefaultCurrencyChanged = viewModel::setDefaultCurrency,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }

    if (showQuickAddSheet) {
        WalletQBottomSheet(
            title = "Quick Action",
            onDismiss = { showQuickAddSheet = false }
        ) {
            QuickAddActionOption(
                title = "Add Expense",
                subtitle = "Record a purchase or outgoing payment",
                icon = Icons.AutoMirrored.Outlined.TrendingDown,
                accentColor = VibrantCoral,
                onClick = {
                    showQuickAddSheet = false
                    pendingActivityAction = "EXPENSE"
                    onNavigateTopLevel(TopLevelDestination.ACTIVITY)
                }
            )
            QuickAddActionOption(
                title = "Add Income",
                subtitle = "Record salary, deposit, or inflow",
                icon = Icons.AutoMirrored.Outlined.TrendingUp,
                accentColor = VibrantEmerald,
                onClick = {
                    showQuickAddSheet = false
                    pendingActivityAction = "INCOME"
                    onNavigateTopLevel(TopLevelDestination.ACTIVITY)
                }
            )
            QuickAddActionOption(
                title = "Transfer Funds",
                subtitle = "Move money between accounts",
                icon = Icons.Outlined.SwapHoriz,
                accentColor = VibrantElectricBlue,
                onClick = {
                    showQuickAddSheet = false
                    pendingActivityAction = "TRANSFER"
                    onNavigateTopLevel(TopLevelDestination.ACTIVITY)
                }
            )
            QuickAddActionOption(
                title = "New Account",
                subtitle = "Create a cash, bank, or credit card account",
                icon = Icons.Outlined.AccountBalanceWallet,
                accentColor = VibrantPurple,
                onClick = {
                    showQuickAddSheet = false
                    pendingAddAccount = true
                    onNavigateTopLevel(TopLevelDestination.ACCOUNTS)
                }
            )
        }
    }
}

@Composable
private fun QuickAddActionOption(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Box(
                modifier = Modifier
                    .size(Dimensions.iconBadgeContainer)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(Dimensions.iconMedium)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = tokens.primaryText
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }
        }
    }
}

/**
 * Navigates to a top-level destination using the live [NavHostController.currentDestination]
 * instead of a Composable-captured destination snapshot, preventing stale lambda closures
 * from ignoring taps back to Home.
 */
internal fun navigateTopLevel(
    navController: NavHostController,
    destination: TopLevelDestination
) {
    val liveDestination = navController.currentDestination
    val alreadyHere = liveDestination?.hierarchy?.any { it.route == destination.route } == true
    if (alreadyHere) return

    if (destination == TopLevelDestination.HOME) {
        val popped = navController.popBackStack(TopLevelDestination.HOME.route, inclusive = false)
        if (!popped) {
            navController.navigate(TopLevelDestination.HOME.route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    inclusive = false
                }
                launchSingleTop = true
            }
        }
    } else {
        navController.navigate(destination.route) {
            popUpTo(TopLevelDestination.HOME.route) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }
}
