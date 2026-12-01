package com.walletq.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.BudgetRepository
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.YearMonth
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val transactionRepository: TransactionRepository,
    private val budgetRepository: BudgetRepository,
    private val categoryRepository: CategoryRepository,
    private val profileDao: ProfileDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _selectedMonth = MutableStateFlow(YearMonth.now())
    private val _isAmountsHidden = MutableStateFlow(false)
    private val _streamError = MutableStateFlow<String?>(null)

    private val activeProfileFlow = combine(
        profileDao.getAllProfilesFlow(),
        preferencesRepository.userPreferencesFlow
    ) { profiles, prefs ->
        val active = profiles.find { it.id == prefs.activeProfileId }
            ?: profiles.find { it.isDefault }
            ?: profiles.firstOrNull()
        val id = active?.id ?: "default-personal"
        val name = active?.name ?: "Personal"
        id to name
    }

    private val accessibleBudgetsFlow: Flow<List<Budget>> =
        activeProfileFlow.flatMapLatest { (profileId, _) ->
            budgetRepository.observeAccessibleBudgets(profileId)
        }

    private data class CoreHomeData(
        val accounts: List<Account>,
        val transactions: List<Transaction>,
        val budgets: List<Budget>,
        val categories: List<Category>,
        val activeProfileId: String,
        val profileName: String,
        val defaultCurrencyCode: String
    )

    private val coreDataFlow: Flow<CoreHomeData> = combine(
        accountRepository.observeAllAccounts(),
        transactionRepository.getTransactions(),
        accessibleBudgetsFlow,
        categoryRepository.getCategories(),
        activeProfileFlow,
        preferencesRepository.userPreferencesFlow.map { it.defaultCurrencyCode }
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profilePair = values[4] as Pair<String, String>
        @Suppress("UNCHECKED_CAST")
        CoreHomeData(
            accounts = values[0] as List<Account>,
            transactions = values[1] as List<Transaction>,
            budgets = values[2] as List<Budget>,
            categories = values[3] as List<Category>,
            activeProfileId = profilePair.first,
            profileName = profilePair.second,
            defaultCurrencyCode = values[5] as String
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        coreDataFlow,
        _selectedMonth,
        _isAmountsHidden,
        _streamError
    ) { data, selectedMonth, isHidden, error ->
        val reportingCurrency = Currency.findByCode(data.defaultCurrencyCode)

        val profileVisibleAccounts = data.accounts.filter { it.profileId == data.activeProfileId }
        val profileVisibleTransactions = data.transactions.filter { it.ownerProfileId == data.activeProfileId }

        val scopedAccounts = profileVisibleAccounts.filter { !it.isArchived }
        val reportingAccounts = scopedAccounts.filter { it.currency.code == reportingCurrency.code }
        val otherCurrencyCount = scopedAccounts.count { it.currency.code != reportingCurrency.code }
        val netWorthMinor = reportingAccounts.fold(0L) { acc, account ->
            Math.addExact(acc, account.currentBalanceMinorUnits)
        }

        val (monthStartMs, monthEndMs) = BudgetCalculationEngine.monthBoundaries(selectedMonth)
        val reversalIds = profileVisibleTransactions.mapNotNull { it.reversalTransactionId }.toSet()

        val monthlyEligibleTxs = profileVisibleTransactions.filter { tx ->
            tx.status == TransactionStatus.POSTED &&
                tx.id !in reversalIds &&
                tx.amount.currency.code == reportingCurrency.code &&
                tx.transactionDateEpochMs in monthStartMs..monthEndMs
        }

        val monthlyIncome = monthlyEligibleTxs
            .asSequence()
            .filter { it.type == TransactionType.INCOME }
            .fold(0L) { acc, tx -> Math.addExact(acc, tx.amount.minorUnits) }

        val monthlyExpense = monthlyEligibleTxs
            .asSequence()
            .filter { it.type == TransactionType.EXPENSE }
            .fold(0L) { acc, tx -> Math.addExact(acc, tx.amount.minorUnits) }

        val netCashFlow = Math.subtractExact(monthlyIncome, monthlyExpense)

        val activeBudgets = data.budgets
            .filter { budget ->
                !budget.isArchived &&
                    budget.startDateEpochMs <= monthEndMs &&
                    budget.endDateEpochMs >= monthStartMs
            }
            .map { budget ->
                BudgetCalculationEngine.calculateBudgetSpending(budget, profileVisibleTransactions)
            }

        val recentTransactions = profileVisibleTransactions
            .sortedWith(
                compareByDescending<Transaction> { it.transactionDateEpochMs }
                    .thenByDescending { it.createdAtEpochMs }
            )
            .take(5)

        HomeUiState(
            isLoading = false,
            errorMessage = error,
            profileName = data.profileName,
            selectedMonth = selectedMonth,
            isAmountsHidden = isHidden,
            reportingCurrency = reportingCurrency,
            netWorthMinorUnits = netWorthMinor,
            otherCurrencyAccountCount = otherCurrencyCount,
            monthlyIncomeMinorUnits = monthlyIncome,
            monthlyExpenseMinorUnits = monthlyExpense,
            netCashFlowMinorUnits = netCashFlow,
            accounts = scopedAccounts,
            accountsById = profileVisibleAccounts.associateBy { it.id },
            categoriesById = data.categories.associateBy { it.id },
            activeBudgets = activeBudgets,
            recentTransactions = recentTransactions
        )
    }
        .catch { throwable ->
            _streamError.value = throwable.message ?: "Failed to load home dashboard."
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = HomeUiState(isLoading = true)
        )

    fun onPreviousMonth() {
        _selectedMonth.update { it.minusMonths(1) }
    }

    fun onNextMonth() {
        _selectedMonth.update { it.plusMonths(1) }
    }

    fun onToggleAmountVisibility() {
        _isAmountsHidden.update { !it }
    }
}
