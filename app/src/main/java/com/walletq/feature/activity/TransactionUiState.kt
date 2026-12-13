package com.walletq.feature.activity

import com.walletq.core.model.Account
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.LedgerEntry
import com.walletq.core.model.Money
import com.walletq.core.model.TagMatchMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionType

enum class DateRangeFilter(val label: String) {
    ALL("All Time"),
    TODAY("Today"),
    LAST_7_DAYS("7 Days"),
    THIS_MONTH("This Month")
}

enum class ActiveActivitySheet {
    NONE,
    ADD_TRANSACTION,
    TRANSFER,
    DETAILS
}

data class TransactionFilterState(
    val searchQuery: String = "",
    val selectedType: TransactionType? = null,
    val selectedAccountId: String? = null,
    val selectedCategoryId: String? = null,
    val dateRangeFilter: DateRangeFilter = DateRangeFilter.ALL,
    val selectedTagIds: Set<String> = emptySet(),
    val tagMatchMode: TagMatchMode = TagMatchMode.ANY
) {
    val activeFilterCount: Int
        get() = listOfNotNull(
            if (selectedType != null) 1 else null,
            if (selectedAccountId != null) 1 else null,
            if (selectedCategoryId != null) 1 else null,
            if (dateRangeFilter != DateRangeFilter.ALL) 1 else null,
            if (selectedTagIds.isNotEmpty()) 1 else null
        ).size
}

data class ActivityMonthlySummary(
    val currency: Currency,
    val incomeMinorUnits: Long,
    val expenseMinorUnits: Long,
    val netCashFlowMinorUnits: Long
)

data class TransactionDateGroup(
    val epochDay: Long,
    val dateLabel: String,
    val transactions: List<Transaction>
)

data class TransactionFormState(
    val editingTransactionId: String? = null,
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val amountInput: String = "",
    val selectedAccountId: String? = null,
    val selectedCategoryId: String? = null,
    val dateEpochMs: Long = System.currentTimeMillis(),
    val description: String = "",
    val notes: String = "",
    val selectedTagIds: List<String> = emptyList(),
    val validationError: String? = null,
    val isSubmitting: Boolean = false
)

data class TransferFormState(
    val editingTransactionId: String? = null,
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null,
    val sourceAmountInput: String = "",
    val exchangeRateInput: String = "",
    val exchangeRateReferenceId: String? = null,
    val dateEpochMs: Long = System.currentTimeMillis(),
    val notes: String = "",
    val isCrossCurrency: Boolean = false,
    val destinationPreview: Money? = null,
    val selectedTagIds: List<String> = emptyList(),
    val validationError: String? = null,
    val isSubmitting: Boolean = false
)

data class ActivityUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val transactions: List<Transaction> = emptyList(),
    val groupedTransactions: List<TransactionDateGroup> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val accountsById: Map<String, Account> = emptyMap(),
    val categories: List<Category> = emptyList(),
    val categoriesById: Map<String, Category> = emptyMap(),
    val tags: List<TransactionTag> = emptyList(),
    val activeTags: List<TransactionTag> = emptyList(),
    val tagsByTransactionId: Map<String, List<TransactionTag>> = emptyMap(),
    val activeProfileId: String = "default-personal",
    val filterState: TransactionFilterState = TransactionFilterState(),
    val monthlySummary: ActivityMonthlySummary? = null,
    val selectedTransaction: Transaction? = null,
    val selectedTransactionTags: List<TransactionTag> = emptyList(),
    val selectedTransactionLedgerEntries: List<LedgerEntry> = emptyList(),
    val isReversing: Boolean = false,
    val activeSheet: ActiveActivitySheet = ActiveActivitySheet.NONE,
    val snackbarMessage: String? = null
)
