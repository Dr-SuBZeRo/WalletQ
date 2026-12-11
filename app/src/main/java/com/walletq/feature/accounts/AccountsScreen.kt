package com.walletq.feature.accounts

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQMonetaryTypography
import com.walletq.core.designsystem.WalletQMotion
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.WalletQVibrantPalette
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQLoadingState
import com.walletq.core.designsystem.component.WalletQTextField
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.designsystem.rememberReducedMotion
import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Money
import com.walletq.feature.accounts.components.AccountDetailsSheet
import com.walletq.feature.accounts.components.AccountVisuals
import com.walletq.feature.accounts.components.AddEditAccountSheet
import com.walletq.feature.accounts.components.AdjustBalanceSheet
import com.walletq.feature.activity.components.TransactionDetailsSheet
import com.walletq.feature.activity.TransactionViewModel
import com.walletq.feature.activity.ActiveActivitySheet
import com.walletq.feature.activity.components.AddTransactionSheet
import com.walletq.feature.activity.components.TransferSheet

@Composable
fun AccountsScreen(
    modifier: Modifier = Modifier,
    openAddOnStart: Boolean = false,
    onOpenAddConsumed: () -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onOpenAccountDetails: ((String) -> Unit)? = null,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val accountFormState by viewModel.accountFormState.collectAsStateWithLifecycle()
    val balanceAdjustmentState by viewModel.balanceAdjustmentState.collectAsStateWithLifecycle()
    val transactionViewModel: TransactionViewModel = hiltViewModel()
    val transactionUi by transactionViewModel.uiState.collectAsStateWithLifecycle()
    val transactionForm by transactionViewModel.transactionFormState.collectAsStateWithLifecycle()
    val transferForm by transactionViewModel.transferFormState.collectAsStateWithLifecycle()

    LaunchedEffect(openAddOnStart) {
        if (openAddOnStart) {
            viewModel.openAddAccountSheet()
            onOpenAddConsumed()
        }
    }

    AccountsScreenContent(
        uiState = uiState,
        accountFormState = accountFormState,
        balanceAdjustmentState = balanceAdjustmentState,
        onOpenDrawer = onOpenDrawer,
        onSearchQueryChanged = viewModel::onSearchQueryChanged,
        onAccountTypeFilterSelected = viewModel::onAccountTypeFilterSelected,
        onShowArchivedToggled = viewModel::onShowArchivedToggled,
        onSortOrderSelected = viewModel::onSortOrderSelected,
        onClearFilters = viewModel::clearFilters,
        onAddAccountClick = viewModel::openAddAccountSheet,
        onAccountClick = { accountId ->
            if (onOpenAccountDetails != null) {
                onOpenAccountDetails(accountId)
            } else {
                viewModel.openAccountDetails(accountId)
            }
        },
        onTransactionClick = viewModel::openTransactionDetails,
        onEditTransaction = transactionViewModel::openEditTransaction,
        onEditAccountClick = viewModel::openEditAccountSheet,
        onAdjustBalanceClick = viewModel::openAdjustBalanceSheet,
        onArchiveConfirm = viewModel::archiveAccount,
        onUnarchiveClick = viewModel::unarchiveAccount,
        onDeleteAccountClick = viewModel::deleteAccount,
        onMoveAccount = viewModel::moveAccount,
        onReverseSelectedTransaction = viewModel::reverseSelectedTransaction,
        onDeleteSelectedTransaction = viewModel::deleteSelectedTransaction,
        onReconcileBalance = viewModel::reconcileSelectedAccountBalance,
        onNameChanged = viewModel::onAccountNameChanged,
        onTypeChanged = viewModel::onAccountTypeChanged,
        onCurrencyChanged = viewModel::onAccountCurrencyChanged,
        onOpeningBalanceChanged = viewModel::onOpeningBalanceChanged,
        onOpeningBalanceDateChanged = viewModel::onOpeningBalanceDateChanged,
        onDescriptionChanged = viewModel::onAccountDescriptionChanged,
        onColorSelected = viewModel::onAccountColorSelected,
        onIconSelected = viewModel::onAccountIconSelected,
        onSubmitAccountForm = viewModel::submitAccountForm,
        onTargetBalanceChanged = viewModel::onTargetBalanceChanged,
        onAdjustmentReasonChanged = viewModel::onAdjustmentReasonChanged,
        onSubmitBalanceAdjustment = viewModel::submitBalanceAdjustment,
        onDismissSheet = viewModel::dismissSheet,
        onSnackbarConsumed = viewModel::consumeSnackbar,
        modifier = modifier
    )

    if (transactionUi.activeSheet == ActiveActivitySheet.ADD_TRANSACTION) {
        val selectedAccount = transactionForm.selectedAccountId?.let { transactionUi.accountsById[it] }
        AddTransactionSheet(
            formState = transactionForm,
            accounts = transactionUi.accounts,
            filteredCategories = transactionUi.categories.filter {
                it.transactionType == transactionForm.transactionType && transactionViewModel.isCategoryValidForAccount(it, selectedAccount)
            },
            onDismiss = transactionViewModel::dismissSheet,
            onTypeChanged = transactionViewModel::onFormTypeChanged,
            onAccountSelected = transactionViewModel::onFormAccountSelected,
            onAmountChanged = transactionViewModel::onFormAmountChanged,
            onCategorySelected = transactionViewModel::onFormCategorySelected,
            onDateSelected = transactionViewModel::onFormDateSelected,
            onDescriptionChanged = transactionViewModel::onFormDescriptionChanged,
            onNotesChanged = transactionViewModel::onFormNotesChanged,
            onSubmit = transactionViewModel::submitIncomeOrExpense
        )
    }
    if (transactionUi.activeSheet == ActiveActivitySheet.TRANSFER) {
        TransferSheet(
            formState = transferForm,
            accounts = transactionUi.accounts,
            onDismiss = transactionViewModel::dismissSheet,
            onSourceAccountSelected = transactionViewModel::onTransferSourceAccountSelected,
            onDestinationAccountSelected = transactionViewModel::onTransferDestinationAccountSelected,
            onAmountChanged = transactionViewModel::onTransferAmountChanged,
            onExchangeRateChanged = transactionViewModel::onTransferExchangeRateChanged,
            onDateSelected = transactionViewModel::onTransferDateSelected,
            onNotesChanged = transactionViewModel::onTransferNotesChanged,
            onSubmit = transactionViewModel::submitTransfer
        )
    }
}

@Composable
fun AccountsScreenContent(
    uiState: AccountsUiState,
    accountFormState: AccountFormState,
    balanceAdjustmentState: BalanceAdjustmentFormState,
    onSearchQueryChanged: (String) -> Unit,
    onAccountTypeFilterSelected: (AccountType?) -> Unit,
    onShowArchivedToggled: (Boolean) -> Unit,
    onClearFilters: () -> Unit,
    onAddAccountClick: () -> Unit,
    onAccountClick: (String) -> Unit,
    onTransactionClick: (String) -> Unit = {},
    onEditTransaction: (com.walletq.core.model.Transaction) -> Unit = {},
    onEditAccountClick: (Account) -> Unit,
    onAdjustBalanceClick: (Account) -> Unit,
    onArchiveConfirm: (String) -> Unit,
    onUnarchiveClick: (String) -> Unit,
    onDeleteAccountClick: (String) -> Unit = {},
    onNameChanged: (String) -> Unit,
    onTypeChanged: (AccountType) -> Unit,
    onCurrencyChanged: (String) -> Unit,
    onOpeningBalanceChanged: (String) -> Unit,
    onOpeningBalanceDateChanged: (Long) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onColorSelected: (String) -> Unit,
    onIconSelected: (String) -> Unit,
    onSubmitAccountForm: () -> Unit,
    onTargetBalanceChanged: (String) -> Unit,
    onAdjustmentReasonChanged: (String) -> Unit,
    onSubmitBalanceAdjustment: () -> Unit,
    onDismissSheet: () -> Unit,
    onSnackbarConsumed: () -> Unit,
    modifier: Modifier = Modifier,
    onSortOrderSelected: (AccountSortOrder) -> Unit = {},
    onOpenDrawer: () -> Unit = {},
    onMoveAccount: (String, Int) -> Unit = { _, _ -> },
    onReverseSelectedTransaction: (String) -> Unit = {},
    onDeleteSelectedTransaction: () -> Unit = {},
    onReconcileBalance: (String) -> Unit = {}
) {
    val tokens = WalletQThemeTokens.colors
    val reducedMotion = rememberReducedMotion()
    val snackbarHostState = remember { SnackbarHostState() }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var activeExpanded by rememberSaveable { mutableStateOf(true) }
    var archivedExpanded by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onSnackbarConsumed()
        }
    }

    val hasActiveFilters = uiState.filterState.searchQuery.isNotBlank() ||
        uiState.filterState.selectedType != null ||
        uiState.filterState.showArchived ||
        uiState.filterState.sortOrder != AccountSortOrder.DEFAULT

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            WalletQTopBar(
                title = "Accounts & Wallets",
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "Open navigation menu"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showFilters = !showFilters }) {
                        Icon(
                            imageVector = Icons.Outlined.FilterList,
                            contentDescription = "Sort and filter accounts",
                            tint = if (hasActiveFilters) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                tokens.secondaryText
                            }
                        )
                    }
                    IconButton(onClick = onAddAccountClick) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add Account",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                WalletQLoadingState(
                    message = "Loading accounts...",
                    modifier = Modifier.padding(innerPadding)
                )
            }

            uiState.errorMessage != null -> {
                WalletQEmptyState(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "Unable to Load Accounts",
                    message = uiState.errorMessage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    ProfileContextBar(
                        profileName = uiState.activeProfileName,
                        sortOrder = uiState.filterState.sortOrder
                    )

                    AnimatedVisibility(
                        visible = showFilters,
                        enter = WalletQMotion.contentEnter(reducedMotion),
                        exit = WalletQMotion.contentExit(reducedMotion)
                    ) {
                        AccountFilterPanel(
                            filterState = uiState.filterState,
                            onSearchQueryChanged = onSearchQueryChanged,
                            onAccountTypeFilterSelected = onAccountTypeFilterSelected,
                            onShowArchivedToggled = onShowArchivedToggled,
                            onSortOrderSelected = onSortOrderSelected,
                            onClearFilters = onClearFilters
                        )
                    }

                    if (uiState.accounts.isEmpty()) {
                        WalletQEmptyState(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            title = if (hasActiveFilters) "No Matching Accounts" else "No Accounts Added",
                            message = if (hasActiveFilters) {
                                "No accounts match your current search or filter criteria."
                            } else {
                                "Add your cash wallets, bank accounts, savings, or credit cards to start tracking balances."
                            },
                            actionButton = {
                                if (hasActiveFilters) {
                                    TextButton(onClick = onClearFilters) {
                                        Text("Clear Filters")
                                    }
                                } else {
                                    Button(onClick = onAddAccountClick) {
                                        Icon(
                                            imageVector = Icons.Filled.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(Dimensions.spaceSmall))
                                        Text("Add Account")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("accounts_list"),
                            contentPadding = PaddingValues(
                                start = Dimensions.screenHorizontalPadding,
                                end = Dimensions.screenHorizontalPadding,
                                top = Dimensions.spaceSmall,
                                bottom = Dimensions.spaceLarge
                            ),
                            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                        ) {
                            if (uiState.currencySummaries.isNotEmpty()) {
                                item(key = "currency_summaries") {
                                    CurrencySummaryRow(
                                        summaries = uiState.currencySummaries,
                                        reducedMotion = reducedMotion
                                    )
                                }
                            }

                            if (uiState.activeAccounts.isNotEmpty()) {
                                item(key = "active_header") {
                                    CollapsibleAccountSectionHeader(
                                        title = "Accounts",
                                        count = uiState.activeAccounts.size,
                                        expanded = activeExpanded,
                                        reducedMotion = reducedMotion,
                                        onToggle = { activeExpanded = !activeExpanded }
                                    )
                                }
                                item(key = "active_list") {
                                    AnimatedVisibility(
                                        visible = activeExpanded,
                                        enter = WalletQMotion.contentEnter(reducedMotion),
                                        exit = WalletQMotion.contentExit(reducedMotion)
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                                        ) {
                                            uiState.activeAccounts.forEach { account ->
                                                VibrantAccountCard(
                                                    account = account,
                                                    monthlySummary = uiState.monthlySummariesByAccountId[account.id],
                                                    reducedMotion = reducedMotion,
                                                    onClick = { onAccountClick(account.id) },
                                                    showReorderControls = uiState.filterState.sortOrder == AccountSortOrder.CUSTOM,
                                                    canMoveUp = account.sortOrder > 0,
                                                    canMoveDown = account.sortOrder < uiState.activeAccountCount - 1,
                                                    onMoveUp = { onMoveAccount(account.id, -1) },
                                                    onMoveDown = { onMoveAccount(account.id, 1) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (uiState.archivedAccounts.isNotEmpty()) {
                                item(key = "archived_header") {
                                    CollapsibleAccountSectionHeader(
                                        title = "Archived Accounts",
                                        count = uiState.archivedAccounts.size,
                                        expanded = archivedExpanded,
                                        reducedMotion = reducedMotion,
                                        onToggle = { archivedExpanded = !archivedExpanded }
                                    )
                                }
                                item(key = "archived_list") {
                                    AnimatedVisibility(
                                        visible = archivedExpanded,
                                        enter = WalletQMotion.contentEnter(reducedMotion),
                                        exit = WalletQMotion.contentExit(reducedMotion)
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                                        ) {
                                            uiState.archivedAccounts.forEach { account ->
                                                VibrantAccountCard(
                                                    account = account,
                                                    monthlySummary = uiState.monthlySummariesByAccountId[account.id],
                                                    reducedMotion = reducedMotion,
                                                    onClick = { onAccountClick(account.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    when (uiState.activeSheet) {
        ActiveAccountSheet.ADD_OR_EDIT -> {
            AddEditAccountSheet(
                formState = accountFormState,
                onNameChanged = onNameChanged,
                onTypeChanged = onTypeChanged,
                onCurrencyChanged = onCurrencyChanged,
                onOpeningBalanceChanged = onOpeningBalanceChanged,
                onOpeningBalanceDateChanged = onOpeningBalanceDateChanged,
                onDescriptionChanged = onDescriptionChanged,
                onColorSelected = onColorSelected,
                onIconSelected = onIconSelected,
                onSubmit = onSubmitAccountForm,
                onDismiss = onDismissSheet
            )
        }

        ActiveAccountSheet.DETAILS -> {
            val selected = uiState.selectedAccount
            if (selected != null) {
                AccountDetailsSheet(
                    account = selected,
                    monthlySummary = uiState.monthlySummariesByAccountId[selected.id],
                    ledgerDerivedBalanceMinorUnits = uiState.selectedAccountLedgerBalanceMinorUnits,
                    reconciliationReport = uiState.selectedAccountReconciliation,
                    transactions = uiState.selectedAccountTransactions,
                    onEditClick = { onEditAccountClick(selected) },
                    onAdjustBalanceClick = { onAdjustBalanceClick(selected) },
                    onArchiveConfirm = { onArchiveConfirm(selected.id) },
                    onUnarchiveClick = { onUnarchiveClick(selected.id) },
                    onDeleteClick = { onDeleteAccountClick(selected.id) },
                    onTransactionClick = onTransactionClick,
                    onReconcileBalance = onReconcileBalance,
                    onDismiss = onDismissSheet
                )
            }
        }

        ActiveAccountSheet.TRANSACTION_DETAILS -> {
            val transaction = uiState.selectedTransaction
            if (transaction != null) {
                val parent = transaction.originalTransactionId?.let { uiState.transactionsById[it] }
                TransactionDetailsSheet(
                    transaction = transaction,
                    accountsById = uiState.accountsById,
                    categoriesById = uiState.categoriesById,
                    ledgerEntries = uiState.selectedTransactionLedgerEntries,
                    isCompensatingReversal = parent?.reversalTransactionId == transaction.id,
                    isReversing = false,
                    onDismiss = onDismissSheet,
                    onConfirmReversal = { reason -> onReverseSelectedTransaction(reason) },
                    onConfirmDelete = onDeleteSelectedTransaction,
                    onEditClick = { onEditTransaction(transaction) }
                )
            }
        }

        ActiveAccountSheet.ADJUST_BALANCE -> {
            AdjustBalanceSheet(
                state = balanceAdjustmentState,
                onTargetBalanceChanged = onTargetBalanceChanged,
                onReasonChanged = onAdjustmentReasonChanged,
                onSubmit = onSubmitBalanceAdjustment,
                onDismiss = onDismissSheet
            )
        }

        ActiveAccountSheet.NONE -> Unit
    }
}

@Composable
private fun ProfileContextBar(
    profileName: String,
    sortOrder: AccountSortOrder
) {
    val tokens = WalletQThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimensions.screenHorizontalPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = tokens.elevatedSurface,
            border = BorderStroke(1.dp, tokens.subtleBorder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = profileName,
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (sortOrder != AccountSortOrder.DEFAULT) {
            Text(
                text = "Sorted: ${sortOrder.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun CollapsibleAccountSectionHeader(
    title: String,
    count: Int,
    expanded: Boolean,
    reducedMotion: Boolean,
    onToggle: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 0f else -90f,
        animationSpec = WalletQMotion.fastSpec(reducedMotion),
        label = "section_chevron_$title"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("section_header_${title.lowercase().replace(" ", "_")}")
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.primaryText
            )
            Surface(
                shape = CircleShape,
                color = tokens.elevatedSurface
            ) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondaryText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
        Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = tokens.secondaryText,
            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation }
        )
    }
}

@Composable
private fun CurrencySummaryRow(
    summaries: List<CurrencyBalanceSummary>,
    reducedMotion: Boolean
) {
    val tokens = WalletQThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
        Text(
            text = "Total Balances by Currency",
            style = MaterialTheme.typography.labelLarge,
            color = tokens.secondaryText
        )
        LazyRow(
            modifier = Modifier.testTag("currency_summaries_row"),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            items(summaries, key = { it.currency.code }) { summary ->
                val money = Money(summary.totalMinorUnits, summary.currency)
                val formattedBalance = money.format()
                val accountLabel = if (summary.accountCount == 1) "1 account" else "${summary.accountCount} accounts"
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = Color.Transparent,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.large)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    WalletQVibrantPalette.netWorthGradientStart,
                                    WalletQVibrantPalette.netWorthGradientEnd
                                )
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = Dimensions.spaceMedium,
                            vertical = Dimensions.spaceMediumSmall
                        )
                    ) {
                        Text(
                            text = "${summary.currency.code} • $accountLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFB7C5E3)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        AnimatedContent(
                            targetState = formattedBalance,
                            transitionSpec = WalletQMotion.discreteValueTransition(reducedMotion),
                            label = "currency_summary_${summary.currency.code}"
                        ) { value ->
                            Text(
                                text = value,
                                style = WalletQMonetaryTypography.large,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VibrantAccountCard(
    account: Account,
    monthlySummary: AccountMonthlySummary?,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    showReorderControls: Boolean = false,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: () -> Unit = {},
    onMoveDown: () -> Unit = {}
) {
    val theme = AccountVisuals.resolveThemeForAccount(
        type = account.type,
        colorIdentifier = account.colorIdentifier,
        fallbackKey = account.id
    )
    val balance = Money(account.currentBalanceMinorUnits, account.currency)
    val formattedBalance = balance.format()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.985f else 1f,
        animationSpec = WalletQMotion.fastSpec(reducedMotion),
        label = "account_card_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("account_card_${account.id}")
            .alpha(if (account.isArchived) 0.65f else 1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(MaterialTheme.shapes.large)
            .background(
                Brush.linearGradient(
                    colors = listOf(theme.startColor, theme.endColor)
                )
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier.padding(Dimensions.cardPadding),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMediumSmall)
                ) {
                    Box(
                        modifier = Modifier
                            .size(Dimensions.iconBadgeContainer)
                            .clip(CircleShape)
                            .background(theme.contentColor.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AccountVisuals.resolveIcon(account.type, account.iconIdentifier),
                            contentDescription = null,
                            tint = theme.contentColor,
                            modifier = Modifier.size(Dimensions.iconMedium)
                        )
                    }
                    Column {
                        Text(
                            text = account.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = theme.contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = account.type.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.contentColor.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (showReorderControls && !account.isArchived) {
                    var dragDistance by remember(account.id) { mutableStateOf(0f) }
                    Icon(
                        Icons.Outlined.DragHandle,
                        contentDescription = "Drag to reorder ${account.name}",
                        tint = theme.contentColor,
                        modifier = Modifier.pointerInput(account.id, canMoveUp, canMoveDown) {
                            detectDragGestures(
                                onDragEnd = { dragDistance = 0f },
                                onDragCancel = { dragDistance = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragDistance += amount.y
                                    if (dragDistance > 48f && canMoveDown) { onMoveDown(); dragDistance = 0f }
                                    if (dragDistance < -48f && canMoveUp) { onMoveUp(); dragDistance = 0f }
                                }
                            )
                        }
                    )
                }

                Spacer(modifier = Modifier.width(Dimensions.spaceSmall))

                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = theme.contentColor.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = if (account.isArchived) "Archived • ${account.currency.code}" else account.currency.code,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.contentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            AnimatedContent(
                targetState = formattedBalance,
                transitionSpec = WalletQMotion.discreteValueTransition(reducedMotion),
                label = "account_balance_${account.id}"
            ) { value ->
                Text(
                    text = value,
                    style = WalletQMonetaryTypography.large,
                    color = theme.contentColor
                )
            }

            // Credit Card Liability Presentation: never present liabilities as positive available assets.
            if (account.type == AccountType.CREDIT_CARD) {
                val liabilityText = when {
                    balance.isNegative() -> "Outstanding Liability: ${(-balance).format()}"
                    balance.isPositive() -> "Credit Surplus: ${balance.format()}"
                    else -> "Settled • No Outstanding Liability"
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = theme.contentColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = liabilityText,
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.contentColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            // Monthly Income & Expense summaries per account when real data exists
            if (monthlySummary != null &&
                (monthlySummary.incomeMinorUnits > 0L || monthlySummary.expenseMinorUnits > 0L)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    if (monthlySummary.incomeMinorUnits > 0L) {
                        val inc = Money(monthlySummary.incomeMinorUnits, account.currency).format()
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = theme.contentColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "In +$inc",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.contentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (monthlySummary.expenseMinorUnits > 0L) {
                        val exp = Money(monthlySummary.expenseMinorUnits, account.currency).format()
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = theme.contentColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "Out -$exp",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.contentColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountFilterPanel(
    filterState: AccountFilterState,
    onSearchQueryChanged: (String) -> Unit,
    onAccountTypeFilterSelected: (AccountType?) -> Unit,
    onShowArchivedToggled: (Boolean) -> Unit,
    onSortOrderSelected: (AccountSortOrder) -> Unit,
    onClearFilters: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimensions.screenHorizontalPadding, vertical = Dimensions.spaceSmall),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
    ) {
        WalletQTextField(
            value = filterState.searchQuery,
            onValueChange = onSearchQueryChanged,
            label = "Search",
            placeholder = "Search accounts, currency, type...",
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (filterState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChanged("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                    }
                }
            }
        )

        Text(
            text = "Sort",
            style = MaterialTheme.typography.labelMedium,
            color = tokens.secondaryText
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            AccountSortOrder.entries.forEach { order ->
                WalletQFilterChip(
                    selected = filterState.sortOrder == order,
                    label = order.label,
                    onClick = { onSortOrderSelected(order) }
                )
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            WalletQFilterChip(
                selected = filterState.showArchived,
                label = "Show Archived",
                onClick = { onShowArchivedToggled(!filterState.showArchived) }
            )
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            WalletQFilterChip(
                selected = filterState.selectedType == null,
                label = "All Types",
                onClick = { onAccountTypeFilterSelected(null) }
            )
            AccountVisuals.selectableAccountTypes.forEach { type ->
                WalletQFilterChip(
                    selected = filterState.selectedType == type,
                    label = type.displayName,
                    onClick = {
                        onAccountTypeFilterSelected(
                            if (filterState.selectedType == type) null else type
                        )
                    }
                )
            }
        }

        if (filterState.searchQuery.isNotBlank() ||
            filterState.selectedType != null ||
            filterState.showArchived ||
            filterState.sortOrder != AccountSortOrder.DEFAULT
        ) {
            TextButton(onClick = onClearFilters) {
                Text("Reset Filters")
            }
        }
    }
}
