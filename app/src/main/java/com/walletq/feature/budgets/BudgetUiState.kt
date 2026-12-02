package com.walletq.feature.budgets

import com.walletq.core.model.BudgetAlert
import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.BudgetSpendingSummary
import com.walletq.core.model.Category
import com.walletq.core.model.CategoryDrillDownData
import com.walletq.core.model.Currency
import com.walletq.core.model.MultiMonthBudgetComparison
import java.time.YearMonth

data class CategoryAllocationDraft(
    val id: String,
    val categoryId: String,
    val amountInput: String
)

data class BudgetFilterState(
    val showArchived: Boolean = false
)

data class BudgetFormState(
    val editingBudgetId: String? = null,
    val name: String = "",
    val yearMonth: YearMonth = YearMonth.now(),
    val currencyCode: String = Currency.DEFAULT_REPORTING_CURRENCY.code,
    val allocatedAmountInput: String = "",
    val categoryAllocations: List<CategoryAllocationDraft> = emptyList(),
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingBudgetId != null
}

data class BudgetThresholdFormState(
    val infoInput: String = "50",
    val warningInput: String = "75",
    val highWarningInput: String = "90",
    val exhaustedInput: String = "100",
    val validationError: String? = null
)

data class BudgetsUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val budgetSummaries: List<BudgetSpendingSummary> = emptyList(),
    val expenseCategories: List<Category> = emptyList(),
    val categoriesById: Map<String, Category> = emptyMap(),
    val activeProfileId: String = "default-personal",
    val defaultCurrencyCode: String = Currency.DEFAULT_REPORTING_CURRENCY.code,
    val filterState: BudgetFilterState = BudgetFilterState(),
    val isFormSheetOpen: Boolean = false,
    val snackbarMessage: String? = null,
    val alertConfig: BudgetAlertConfig = BudgetAlertConfig(),
    val activeAlerts: List<BudgetAlert> = emptyList(),
    val availableComparisonCurrencies: List<Currency> = emptyList(),
    val selectedComparisonCurrency: Currency = Currency.DEFAULT_REPORTING_CURRENCY,
    val multiMonthComparison: MultiMonthBudgetComparison? = null,
    val categoryDrillDown: CategoryDrillDownData? = null,
    val isThresholdSheetOpen: Boolean = false
)
