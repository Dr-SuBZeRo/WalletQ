package com.walletq.feature.budgets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.repository.BudgetRepository
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.BudgetCategoryAllocation
import com.walletq.core.model.BudgetInsightsEngine
import com.walletq.core.model.BudgetPeriod
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionType
import com.walletq.feature.activity.MoneyInputParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class BudgetViewModel @Inject constructor(
    private val budgetRepository: BudgetRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
    private val profileDao: ProfileDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _filterState = MutableStateFlow(BudgetFilterState())
    private val _isFormSheetOpen = MutableStateFlow(false)
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    private val _streamError = MutableStateFlow<String?>(null)
    private val _selectedComparisonCurrencyCode = MutableStateFlow<String?>(null)
    private val _selectedDrillDownKey = MutableStateFlow<Pair<String, String>?>(null)
    private val _isThresholdSheetOpen = MutableStateFlow(false)

    private val _formState = MutableStateFlow(BudgetFormState())
    val formState: StateFlow<BudgetFormState> = _formState.asStateFlow()

    private val _thresholdFormState = MutableStateFlow(BudgetThresholdFormState())
    val thresholdFormState: StateFlow<BudgetThresholdFormState> = _thresholdFormState.asStateFlow()

    private val activeProfileIdFlow: Flow<String> = combine(
        profileDao.getAllProfilesFlow(),
        preferencesRepository.userPreferencesFlow
    ) { profiles, prefs ->
        val active = profiles.find { it.id == prefs.activeProfileId }
            ?: profiles.find { it.isDefault }
            ?: profiles.firstOrNull()
        active?.id ?: "default-personal"
    }.distinctUntilChanged()

    init {
        viewModelScope.launch {
            activeProfileIdFlow.drop(1).collect {
                _isFormSheetOpen.value = false
                _formState.value = BudgetFormState()
                _selectedDrillDownKey.value = null
                _isThresholdSheetOpen.value = false
                _selectedComparisonCurrencyCode.value = null
            }
        }
    }

    private val accessibleBudgetsFlow: Flow<List<Budget>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            budgetRepository.observeAccessibleBudgets(profileId)
        }

    private data class CoreBudgetData(
        val budgets: List<Budget>,
        val transactions: List<Transaction>,
        val categories: List<Category>,
        val activeProfileId: String,
        val defaultCurrencyCode: String,
        val alertConfig: BudgetAlertConfig
    )

    private val coreDataFlow: Flow<CoreBudgetData> = combine(
        accessibleBudgetsFlow,
        transactionRepository.getTransactions(),
        categoryRepository.getCategories(),
        activeProfileIdFlow,
        preferencesRepository.userPreferencesFlow
    ) { budgets, transactions, categories, activeProfileId, prefs ->
        CoreBudgetData(
            budgets = budgets,
            transactions = transactions,
            categories = categories,
            activeProfileId = activeProfileId,
            defaultCurrencyCode = prefs.defaultCurrencyCode,
            alertConfig = prefs.budgetAlertConfig
        )
    }

    private data class UiOverlayState(
        val filter: BudgetFilterState,
        val isSheetOpen: Boolean,
        val snackbar: String?,
        val streamError: String?,
        val selectedCurrencyCode: String?,
        val drillDownKey: Pair<String, String>?,
        val isThresholdSheetOpen: Boolean
    )

    private val overlayFlow: Flow<UiOverlayState> = combine(
        _filterState,
        _isFormSheetOpen,
        _snackbarMessage,
        _streamError,
        _selectedComparisonCurrencyCode,
        _selectedDrillDownKey,
        _isThresholdSheetOpen
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        UiOverlayState(
            filter = values[0] as BudgetFilterState,
            isSheetOpen = values[1] as Boolean,
            snackbar = values[2] as String?,
            streamError = values[3] as String?,
            selectedCurrencyCode = values[4] as String?,
            drillDownKey = values[5] as Pair<String, String>?,
            isThresholdSheetOpen = values[6] as Boolean
        )
    }

    val uiState: StateFlow<BudgetsUiState> = combine(
        coreDataFlow,
        overlayFlow
    ) { data, overlay ->
        val profileBudgets = data.budgets.filter { it.profileId == data.activeProfileId }
        val filteredBudgets = profileBudgets.filter { budget ->
            overlay.filter.showArchived || !budget.isArchived
        }

        val scopedTransactions = data.transactions.filter { tx ->
            tx.ownerProfileId == data.activeProfileId
        }

        val summaries = filteredBudgets.map { budget ->
            BudgetCalculationEngine.calculateBudgetSpending(budget, scopedTransactions)
        }

        val scopedCategories = data.categories.filter {
            !it.isSystemCategory && it.profileId == data.activeProfileId
        }
        val categoriesById = scopedCategories.associateBy { it.id }

        val expenseCategories = scopedCategories.filter {
            it.transactionType == TransactionType.EXPENSE && !it.isArchived
        }

        val activeAlerts = BudgetInsightsEngine.evaluateAlerts(
            summaries = summaries,
            activeProfileId = data.activeProfileId,
            config = data.alertConfig
        )

        val availableCurrencies = profileBudgets
            .filter { !it.isArchived }
            .map { it.currency }
            .distinctBy { it.code }
            .ifEmpty { listOf(Currency.findByCode(data.defaultCurrencyCode)) }

        val selectedCurrency = availableCurrencies.find { it.code == overlay.selectedCurrencyCode }
            ?: availableCurrencies.find { it.code == data.defaultCurrencyCode }
            ?: availableCurrencies.first()

        val multiMonthComparison = BudgetInsightsEngine.buildMultiMonthComparison(
            budgets = profileBudgets,
            transactions = scopedTransactions,
            profileId = data.activeProfileId,
            currency = selectedCurrency
        )

        val drillDown = overlay.drillDownKey?.let { (budgetId, categoryId) ->
            profileBudgets.find { it.id == budgetId }?.let { targetBudget ->
                BudgetInsightsEngine.buildCategoryDrillDown(
                    budget = targetBudget,
                    categoryId = categoryId,
                    categoriesById = categoriesById,
                    transactions = scopedTransactions,
                    activeProfileId = data.activeProfileId
                )
            }
        }

        BudgetsUiState(
            isLoading = false,
            errorMessage = overlay.streamError,
            budgetSummaries = summaries,
            expenseCategories = expenseCategories,
            categoriesById = categoriesById,
            activeProfileId = data.activeProfileId,
            defaultCurrencyCode = data.defaultCurrencyCode,
            filterState = overlay.filter,
            isFormSheetOpen = overlay.isSheetOpen,
            snackbarMessage = overlay.snackbar,
            alertConfig = data.alertConfig,
            activeAlerts = activeAlerts,
            availableComparisonCurrencies = availableCurrencies,
            selectedComparisonCurrency = selectedCurrency,
            multiMonthComparison = multiMonthComparison,
            categoryDrillDown = drillDown,
            isThresholdSheetOpen = overlay.isThresholdSheetOpen
        )
    }
        .catch { throwable ->
            _streamError.value = throwable.message ?: "Failed to load budgets."
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = BudgetsUiState(isLoading = true)
        )

    fun onShowArchivedToggled(show: Boolean) {
        _filterState.update { it.copy(showArchived = show) }
    }

    fun onComparisonCurrencySelected(currencyCode: String) {
        _selectedComparisonCurrencyCode.value = currencyCode
    }

    fun openCategoryDrillDown(budgetId: String, categoryId: String) {
        val state = uiState.value
        val budget = state.budgetSummaries.find { it.budget.id == budgetId }?.budget
        if (budget == null || budget.profileId != state.activeProfileId) {
            _snackbarMessage.value = "Category details are unavailable for this profile."
            return
        }
        _selectedDrillDownKey.value = budgetId to categoryId
    }

    fun dismissCategoryDrillDown() {
        _selectedDrillDownKey.value = null
    }

    fun openThresholdSheet() {
        val current = uiState.value.alertConfig
        _thresholdFormState.value = BudgetThresholdFormState(
            infoInput = current.infoThresholdPercent.toString(),
            warningInput = current.warningThresholdPercent.toString(),
            highWarningInput = current.highWarningThresholdPercent.toString(),
            exhaustedInput = current.exhaustedThresholdPercent.toString(),
            validationError = null
        )
        _isThresholdSheetOpen.value = true
    }

    fun dismissThresholdSheet() {
        _isThresholdSheetOpen.value = false
    }

    fun onThresholdInputsChanged(
        info: String = _thresholdFormState.value.infoInput,
        warning: String = _thresholdFormState.value.warningInput,
        highWarning: String = _thresholdFormState.value.highWarningInput,
        exhausted: String = _thresholdFormState.value.exhaustedInput
    ) {
        _thresholdFormState.value = BudgetThresholdFormState(
            infoInput = info.filter { it.isDigit() }.take(3),
            warningInput = warning.filter { it.isDigit() }.take(3),
            highWarningInput = highWarning.filter { it.isDigit() }.take(3),
            exhaustedInput = exhausted.filter { it.isDigit() }.take(3),
            validationError = null
        )
    }

    fun saveThresholdConfig() {
        val form = _thresholdFormState.value
        val info = form.infoInput.toIntOrNull()
        val warning = form.warningInput.toIntOrNull()
        val high = form.highWarningInput.toIntOrNull()
        val exhausted = form.exhaustedInput.toIntOrNull()
        if (info == null || warning == null || high == null || exhausted == null) {
            _thresholdFormState.update { it.copy(validationError = "Enter valid whole-number percentages.") }
            return
        }
        val config = BudgetAlertConfig(
            infoThresholdPercent = info,
            warningThresholdPercent = warning,
            highWarningThresholdPercent = high,
            exhaustedThresholdPercent = exhausted
        )
        if (!config.isValid()) {
            _thresholdFormState.update {
                it.copy(validationError = "Thresholds must increase strictly (e.g., 50 < 75 < 90 < 100).")
            }
            return
        }
        viewModelScope.launch {
            preferencesRepository.setBudgetAlertConfig(config)
            _isThresholdSheetOpen.value = false
            _snackbarMessage.value = "Budget alert thresholds updated."
        }
    }

    fun resetThresholdDefaults() {
        val defaults = BudgetAlertConfig()
        _thresholdFormState.value = BudgetThresholdFormState(
            infoInput = defaults.infoThresholdPercent.toString(),
            warningInput = defaults.warningThresholdPercent.toString(),
            highWarningInput = defaults.highWarningThresholdPercent.toString(),
            exhaustedInput = defaults.exhaustedThresholdPercent.toString(),
            validationError = null
        )
        viewModelScope.launch {
            preferencesRepository.setBudgetAlertConfig(defaults)
            _isThresholdSheetOpen.value = false
            _snackbarMessage.value = "Default thresholds restored."
        }
    }

    fun openCreateBudgetSheet() {
        val state = uiState.value
        _formState.value = BudgetFormState(
            editingBudgetId = null,
            name = "",
            yearMonth = YearMonth.now(),
            currencyCode = state.defaultCurrencyCode,
            allocatedAmountInput = "",
            categoryAllocations = emptyList()
        )
        _isFormSheetOpen.value = true
    }

    fun openEditBudgetSheet(budget: Budget) {
        if (budget.profileId != uiState.value.activeProfileId) {
            _snackbarMessage.value = "Cannot edit a budget from another profile."
            return
        }
        val ym = Instant.ofEpochMilli(budget.startDateEpochMs)
            .atZone(ZoneId.systemDefault())
            .let { YearMonth.of(it.year, it.month) }
        val amountStr = Money(budget.allocatedAmountMinorUnits, budget.currency)
            .toBigDecimal()
            .toPlainString()
        val draftAllocations = budget.categoryAllocations.map { alloc ->
            CategoryAllocationDraft(
                id = alloc.id,
                categoryId = alloc.categoryId,
                amountInput = Money(alloc.allocatedAmountMinorUnits, budget.currency)
                    .toBigDecimal()
                    .toPlainString()
            )
        }
        _formState.value = BudgetFormState(
            editingBudgetId = budget.id,
            name = budget.name,
            yearMonth = ym,
            currencyCode = budget.currency.code,
            allocatedAmountInput = amountStr,
            categoryAllocations = draftAllocations
        )
        _isFormSheetOpen.value = true
    }

    fun dismissFormSheet() {
        _isFormSheetOpen.value = false
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun onNameChanged(name: String) {
        _formState.update { it.copy(name = name, validationError = null) }
    }

    fun onYearMonthChanged(yearMonth: YearMonth) {
        _formState.update { it.copy(yearMonth = yearMonth, validationError = null) }
    }

    fun onCurrencyChanged(currencyCode: String) {
        _formState.update { it.copy(currencyCode = currencyCode, validationError = null) }
    }

    fun onAllocatedAmountChanged(input: String) {
        _formState.update { it.copy(allocatedAmountInput = input, validationError = null) }
    }

    fun addCategoryAllocation(categoryId: String) {
        val allowedCategory = uiState.value.expenseCategories.find { it.id == categoryId }
        if (allowedCategory == null) {
            _formState.update {
                it.copy(validationError = "Selected category is unavailable for the active profile.")
            }
            return
        }
        _formState.update { current ->
            if (current.categoryAllocations.any { it.categoryId == categoryId }) {
                return@update current.copy(validationError = "Category is already allocated in this budget.")
            }
            current.copy(
                categoryAllocations = current.categoryAllocations + CategoryAllocationDraft(
                    id = UUID.randomUUID().toString(),
                    categoryId = categoryId,
                    amountInput = ""
                ),
                validationError = null
            )
        }
    }

    fun updateCategoryAllocationAmount(allocationId: String, amountInput: String) {
        _formState.update { current ->
            current.copy(
                categoryAllocations = current.categoryAllocations.map {
                    if (it.id == allocationId) it.copy(amountInput = amountInput) else it
                },
                validationError = null
            )
        }
    }

    fun removeCategoryAllocation(allocationId: String) {
        _formState.update { current ->
            current.copy(
                categoryAllocations = current.categoryAllocations.filterNot { it.id == allocationId },
                validationError = null
            )
        }
    }

    fun submitBudgetForm() {
        val form = _formState.value
        if (form.isSubmitting) return

        val trimmedName = form.name.trim()
        if (trimmedName.isEmpty()) {
            _formState.update { it.copy(validationError = "Budget name is required.") }
            return
        }

        val currency = Currency.SUPPORTED_CURRENCIES.find { it.code == form.currencyCode }
        if (currency == null) {
            _formState.update { it.copy(validationError = "Select a valid currency.") }
            return
        }

        val amountResult = MoneyInputParser.parseAmount(form.allocatedAmountInput, currency)
        val totalMoney = when (amountResult) {
            is MoneyInputParser.ParseResult.Success -> amountResult.value
            is MoneyInputParser.ParseResult.Error -> {
                _formState.update { it.copy(validationError = amountResult.message) }
                return
            }
        }

        val budgetId = form.editingBudgetId ?: UUID.randomUUID().toString()
        val parsedAllocations = mutableListOf<BudgetCategoryAllocation>()
        val seenCategories = mutableSetOf<String>()

        for (draft in form.categoryAllocations) {
            if (!seenCategories.add(draft.categoryId)) {
                _formState.update { it.copy(validationError = "Duplicate category allocation is not allowed.") }
                return
            }
            val allocResult = MoneyInputParser.parseAmount(draft.amountInput, currency)
            val allocMoney = when (allocResult) {
                is MoneyInputParser.ParseResult.Success -> allocResult.value
                is MoneyInputParser.ParseResult.Error -> {
                    val catName = uiState.value.categoriesById[draft.categoryId]?.name ?: "Category"
                    _formState.update { it.copy(validationError = "$catName: ${allocResult.message}") }
                    return
                }
            }
            parsedAllocations.add(
                BudgetCategoryAllocation(
                    id = draft.id,
                    budgetId = budgetId,
                    categoryId = draft.categoryId,
                    allocatedAmountMinorUnits = allocMoney.minorUnits
                )
            )
        }

        val (startMs, endMs) = BudgetCalculationEngine.monthBoundaries(form.yearMonth)
        _formState.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            val profileId = activeProfileIdFlow.first()
            val now = System.currentTimeMillis()
            val budget = Budget(
                id = budgetId,
                name = trimmedName,
                period = BudgetPeriod.MONTHLY,
                startDateEpochMs = startMs,
                endDateEpochMs = endMs,
                currency = currency,
                allocatedAmountMinorUnits = totalMoney.minorUnits,
                profileId = profileId,
                isArchived = false,
                createdAtEpochMs = now,
                updatedAtEpochMs = now,
                categoryAllocations = parsedAllocations
            )
            val result = if (form.isEditing) {
                budgetRepository.updateBudget(budget, profileId)
            } else {
                budgetRepository.createBudget(budget, profileId)
            }
            result.onSuccess {
                _formState.update { it.copy(isSubmitting = false) }
                _isFormSheetOpen.value = false
                _snackbarMessage.value = if (form.isEditing) "Budget updated." else "Budget created."
            }.onFailure { error ->
                _formState.update {
                    it.copy(
                        isSubmitting = false,
                        validationError = error.message ?: "Failed to save budget."
                    )
                }
            }
        }
    }

    fun archiveBudget(budgetId: String) {
        viewModelScope.launch {
            val profileId = activeProfileIdFlow.first()
            budgetRepository.archiveBudget(budgetId, profileId)
                .onSuccess { _snackbarMessage.value = "Budget archived." }
                .onFailure { _snackbarMessage.value = it.message ?: "Failed to archive budget." }
        }
    }

    fun unarchiveBudget(budgetId: String) {
        viewModelScope.launch {
            val profileId = activeProfileIdFlow.first()
            budgetRepository.unarchiveBudget(budgetId, profileId)
                .onSuccess { _snackbarMessage.value = "Budget restored." }
                .onFailure { _snackbarMessage.value = it.message ?: "Failed to restore budget." }
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            val profileId = activeProfileIdFlow.first()
            budgetRepository.deleteBudget(budgetId, profileId)
                .onSuccess { _snackbarMessage.value = "Budget deleted." }
                .onFailure { _snackbarMessage.value = it.message ?: "Failed to delete budget." }
        }
    }
}
