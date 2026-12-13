package com.walletq.feature.activity

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.ReceiptLong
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
import com.walletq.feature.activity.components.AddTransactionSheet
import com.walletq.feature.activity.components.TransactionDetailsContent
import com.walletq.feature.activity.components.TransferSheet

@Composable
fun TransactionDetailsScreen(
    transactionId: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TransactionViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val transactionFormState by viewModel.transactionFormState.collectAsStateWithLifecycle()
    val transferFormState by viewModel.transferFormState.collectAsStateWithLifecycle()
    val tokens = WalletQThemeTokens.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteRequested by remember(transactionId) { mutableStateOf(false) }

    LaunchedEffect(transactionId) {
        viewModel.openTransactionDetails(transactionId)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearSnackbarMessage()
    }

    val selectedTx = uiState.selectedTransaction?.takeIf { it.id == transactionId }
        ?: uiState.transactions.firstOrNull { it.id == transactionId }

    LaunchedEffect(deleteRequested, selectedTx, uiState.isReversing) {
        if (deleteRequested && !uiState.isReversing && selectedTx == null && !uiState.isLoading) {
            onBackClick()
        }
    }

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            WalletQTopBar(
                title = "Transaction Details",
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
                uiState.isLoading && selectedTx == null -> {
                    WalletQLoadingState(message = "Loading transaction…")
                }
                selectedTx == null -> {
                    WalletQEmptyState(
                        icon = Icons.Outlined.ReceiptLong,
                        title = "Transaction Unavailable",
                        message = "This transaction was deleted or is no longer available."
                    )
                }
                else -> {
                    val parent = selectedTx.originalTransactionId?.let { origId ->
                        uiState.transactions.firstOrNull { it.id == origId }
                    }
                    val isCompensatingReversal = parent?.reversalTransactionId == selectedTx.id
                    TransactionDetailsContent(
                        transaction = selectedTx,
                        accountsById = uiState.accountsById,
                        categoriesById = uiState.categoriesById,
                        ledgerEntries = uiState.selectedTransactionLedgerEntries,
                        isCompensatingReversal = isCompensatingReversal,
                        isReversing = uiState.isReversing,
                        onConfirmReversal = viewModel::reverseSelectedTransaction,
                        onConfirmDelete = {
                            deleteRequested = true
                            viewModel.deleteSelectedTransaction()
                        },
                        onEditClick = { viewModel.openEditTransaction(selectedTx) },
                        assignedTags = uiState.tagsByTransactionId[selectedTx.id].orEmpty(),
                        availableTags = uiState.activeTags,
                        onSaveTags = { tagIds -> viewModel.updateTransactionTags(selectedTx.id, tagIds) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (uiState.activeSheet == ActiveActivitySheet.ADD_TRANSACTION) {
        val selectedAccount = transactionFormState.selectedAccountId?.let { uiState.accountsById[it] }
        val filteredCategories = uiState.categories.filter { category ->
            category.transactionType == transactionFormState.transactionType &&
                viewModel.isCategoryValidForAccount(category, selectedAccount)
        }
        val existingAssigned = transactionFormState.editingTransactionId
            ?.let { uiState.tagsByTransactionId[it].orEmpty() }
            .orEmpty()
        AddTransactionSheet(
            formState = transactionFormState,
            accounts = uiState.accounts,
            filteredCategories = filteredCategories,
            onDismiss = viewModel::dismissSheet,
            onTypeChanged = viewModel::onFormTypeChanged,
            onAccountSelected = viewModel::onFormAccountSelected,
            onAmountChanged = viewModel::onFormAmountChanged,
            onCategorySelected = viewModel::onFormCategorySelected,
            onDateSelected = viewModel::onFormDateSelected,
            onDescriptionChanged = viewModel::onFormDescriptionChanged,
            onNotesChanged = viewModel::onFormNotesChanged,
            onSubmit = viewModel::submitIncomeOrExpense,
            availableTags = (uiState.activeTags + existingAssigned).distinctBy { it.id },
            onTagToggled = viewModel::onFormTagToggled
        )
    }

    if (uiState.activeSheet == ActiveActivitySheet.TRANSFER) {
        val existingAssigned = transferFormState.editingTransactionId
            ?.let { uiState.tagsByTransactionId[it].orEmpty() }
            .orEmpty()
        TransferSheet(
            formState = transferFormState,
            accounts = uiState.accounts,
            onDismiss = viewModel::dismissSheet,
            onSourceAccountSelected = viewModel::onTransferSourceAccountSelected,
            onDestinationAccountSelected = viewModel::onTransferDestinationAccountSelected,
            onAmountChanged = viewModel::onTransferAmountChanged,
            onExchangeRateChanged = viewModel::onTransferExchangeRateChanged,
            onDateSelected = viewModel::onTransferDateSelected,
            onNotesChanged = viewModel::onTransferNotesChanged,
            onSubmit = viewModel::submitTransfer,
            availableTags = (uiState.activeTags + existingAssigned).distinctBy { it.id },
            onTagToggled = viewModel::onTransferTagToggled
        )
    }
}
