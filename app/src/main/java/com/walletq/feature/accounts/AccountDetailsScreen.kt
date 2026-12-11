package com.walletq.feature.accounts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQLoadingState
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.feature.accounts.components.AccountDetailsContent
import com.walletq.feature.accounts.components.AddEditAccountSheet
import com.walletq.feature.accounts.components.AdjustBalanceSheet

@Composable
fun AccountDetailsScreen(
    accountId: String,
    onBackClick: () -> Unit,
    onOpenTransaction: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AccountViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val accountFormState by viewModel.accountFormState.collectAsStateWithLifecycle()
    val balanceAdjustmentState by viewModel.balanceAdjustmentState.collectAsStateWithLifecycle()
    val tokens = WalletQThemeTokens.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteRequested by remember(accountId) { mutableStateOf(false) }

    LaunchedEffect(accountId) {
        viewModel.openAccountDetails(accountId)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    val selectedAccount = uiState.selectedAccount?.takeIf { it.id == accountId }
        ?: uiState.accountsById[accountId]

    LaunchedEffect(deleteRequested, selectedAccount) {
        if (deleteRequested && selectedAccount == null && !uiState.isLoading) {
            onBackClick()
        }
    }

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            WalletQTopBar(
                title = selectedAccount?.name ?: "Account Details",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            when {
                uiState.isLoading && selectedAccount == null -> {
                    WalletQLoadingState(message = "Loading account details…")
                }
                selectedAccount == null -> {
                    WalletQEmptyState(
                        icon = Icons.Outlined.AccountBalanceWallet,
                        title = "Account Unavailable",
                        message = "This account is no longer available in the active profile."
                    )
                }
                else -> {
                    AccountDetailsContent(
                        account = selectedAccount,
                        monthlySummary = uiState.monthlySummariesByAccountId[selectedAccount.id],
                        ledgerDerivedBalanceMinorUnits = uiState.selectedAccountLedgerBalanceMinorUnits,
                        reconciliationReport = uiState.selectedAccountReconciliation,
                        transactions = uiState.selectedAccountTransactions,
                        onEditClick = { viewModel.openEditAccountSheet(selectedAccount) },
                        onAdjustBalanceClick = { viewModel.openAdjustBalanceSheet(selectedAccount) },
                        onArchiveConfirm = { viewModel.archiveAccount(selectedAccount.id) },
                        onUnarchiveClick = { viewModel.unarchiveAccount(selectedAccount.id) },
                        onDeleteClick = {
                            deleteRequested = true
                            viewModel.deleteAccount(selectedAccount.id)
                        },
                        onTransactionClick = onOpenTransaction,
                        onReconcileBalance = viewModel::reconcileSelectedAccountBalance,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (uiState.activeSheet == ActiveAccountSheet.ADD_OR_EDIT) {
        AddEditAccountSheet(
            formState = accountFormState,
            onNameChanged = viewModel::onAccountNameChanged,
            onTypeChanged = viewModel::onAccountTypeChanged,
            onCurrencyChanged = viewModel::onAccountCurrencyChanged,
            onOpeningBalanceChanged = viewModel::onOpeningBalanceChanged,
            onOpeningBalanceDateChanged = viewModel::onOpeningBalanceDateChanged,
            onDescriptionChanged = viewModel::onAccountDescriptionChanged,
            onColorSelected = viewModel::onAccountColorSelected,
            onIconSelected = viewModel::onAccountIconSelected,
            onSubmit = viewModel::submitAccountForm,
            onDismiss = viewModel::dismissSheet
        )
    }

    if (uiState.activeSheet == ActiveAccountSheet.ADJUST_BALANCE) {
        AdjustBalanceSheet(
            state = balanceAdjustmentState,
            onTargetBalanceChanged = viewModel::onTargetBalanceChanged,
            onReasonChanged = viewModel::onAdjustmentReasonChanged,
            onSubmit = viewModel::submitBalanceAdjustment,
            onDismiss = viewModel::dismissSheet
        )
    }
}
