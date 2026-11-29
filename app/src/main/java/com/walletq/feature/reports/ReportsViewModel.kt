package com.walletq.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.HouseholdDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.BudgetRepository
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.Budget
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Household
import com.walletq.core.model.OwnershipType
import com.walletq.core.model.Transaction
import com.walletq.core.model.report.FinancialReportEngine
import com.walletq.core.model.report.ReportingDateRange
import com.walletq.core.model.report.ReportingPeriodPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Preserves the user's selected reporting period and currency across screen navigation.
 */
@Singleton
class ReportsFilterStateHolder @Inject constructor() {
    data class FilterSelection(
        val preset: ReportingPeriodPreset = ReportingPeriodPreset.THIS_MONTH,
        val customStartEpochMs: Long? = null,
        val customEndEpochMs: Long? = null,
        val selectedCurrencyCode: String? = null
    )

    private val _selection = MutableStateFlow(FilterSelection())
    val selection: StateFlow<FilterSelection> = _selection.asStateFlow()

    fun selectPreset(preset: ReportingPeriodPreset) {
        _selection.update { it.copy(preset = preset) }
    }

    fun selectCustomRange(startEpochMs: Long, endEpochMs: Long) {
        _selection.update {
            it.copy(
                preset = ReportingPeriodPreset.CUSTOM,
                customStartEpochMs = startEpochMs,
                customEndEpochMs = endEpochMs
            )
        }
    }

    fun selectCurrency(currencyCode: String?) {
        _selection.update { it.copy(selectedCurrencyCode = currencyCode) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetRepository: BudgetRepository,
    private val profileDao: ProfileDao,
    private val householdDao: HouseholdDao,
    private val exchangeRateDao: ExchangeRateDao,
    private val preferencesRepository: PreferencesRepository,
    private val filterHolder: ReportsFilterStateHolder
) : ViewModel() {

    private val _validationMessage = MutableStateFlow<String?>(null)
    private val _streamError = MutableStateFlow<String?>(null)

    private val activeProfileIdFlow: Flow<String> = combine(
        profileDao.getDefaultProfileFlow(),
        preferencesRepository.userPreferencesFlow
    ) { defaultProfile, prefs ->
        prefs.activeProfileId ?: defaultProfile?.id ?: "default-personal"
    }

    private val activeProfileNameFlow: Flow<String> = combine(
        activeProfileIdFlow,
        profileDao.getAllProfilesFlow()
    ) { profileId, profiles ->
        profiles.find { it.id == profileId }?.name ?: "Personal"
    }

    private val memberHouseholdsFlow: Flow<List<Household>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            householdDao.getHouseholdsForProfileFlow(profileId).map { list -> list.map { it.toDomain() } }
        }

    private val accessibleBudgetsFlow: Flow<List<Budget>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            budgetRepository.observeAccessibleBudgets(profileId)
        }

    private data class CoreFinancialData(
        val transactions: List<Transaction>,
        val accounts: List<Account>,
        val categories: List<Category>,
        val budgets: List<Budget>,
        val exchangeRates: List<ExchangeRate>,
        val activeProfileName: String,
        val defaultCurrencyCode: String
    )

    private val scopedDataFlow: Flow<CoreFinancialData> = combine(
        transactionRepository.getTransactions(),
        accountRepository.observeAllAccounts(),
        categoryRepository.getCategories(),
        accessibleBudgetsFlow,
        exchangeRateDao.getAllRatesFlow().map { list ->
            list.map {
                ExchangeRate(
                    id = it.id,
                    baseCurrencyCode = it.baseCurrencyCode,
                    targetCurrencyCode = it.targetCurrencyCode,
                    rate = BigDecimal(it.rate),
                    timestampEpochMs = it.timestampEpochMs
                )
            }
        },
        activeProfileIdFlow,
        activeProfileNameFlow,
        memberHouseholdsFlow,
        preferencesRepository.userPreferencesFlow.map { it.defaultCurrencyCode }
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val allTransactions = values[0] as List<Transaction>
        @Suppress("UNCHECKED_CAST")
        val allAccounts = values[1] as List<Account>
        @Suppress("UNCHECKED_CAST")
        val allCategories = values[2] as List<Category>
        @Suppress("UNCHECKED_CAST")
        val budgets = values[3] as List<Budget>
        @Suppress("UNCHECKED_CAST")
        val rates = values[4] as List<ExchangeRate>
        val profileId = values[5] as String
        val profileName = values[6] as String
        @Suppress("UNCHECKED_CAST")
        val households = values[7] as List<Household>
        val defaultCurrencyCode = values[8] as String

        val memberHouseholdIds = households.map { it.id }.toSet()
        val scopedAccounts = allAccounts.filter { account ->
            when (account.ownershipType) {
                OwnershipType.PERSONAL -> account.profileId == profileId
                OwnershipType.HOUSEHOLD -> account.householdId != null && account.householdId in memberHouseholdIds
            }
        }
        val scopedTransactions = allTransactions.filter { tx ->
            when (tx.ownershipType) {
                OwnershipType.PERSONAL -> tx.ownerProfileId == profileId
                OwnershipType.HOUSEHOLD -> tx.householdId != null && tx.householdId in memberHouseholdIds
            }
        }

        CoreFinancialData(
            transactions = scopedTransactions,
            accounts = scopedAccounts,
            categories = allCategories,
            budgets = budgets,
            exchangeRates = rates,
            activeProfileName = profileName,
            defaultCurrencyCode = defaultCurrencyCode
        )
    }

    val uiState: StateFlow<ReportsUiState> = combine(
        scopedDataFlow,
        filterHolder.selection,
        _validationMessage,
        _streamError
    ) { data, selection, validationMsg, streamErr ->
        val dateRange = ReportingDateRange.forPreset(
            preset = selection.preset,
            customStartEpochMs = selection.customStartEpochMs,
            customEndEpochMs = selection.customEndEpochMs
        )
        val reportingCurrency = Currency.findByCode(data.defaultCurrencyCode)
        val report = FinancialReportEngine.buildReport(
            preset = selection.preset,
            dateRange = dateRange,
            transactions = data.transactions,
            accounts = data.accounts,
            categories = data.categories,
            budgets = data.budgets,
            exchangeRates = data.exchangeRates,
            reportingCurrency = reportingCurrency
        )

        val availableCurrencies = (
            report.currencySummaries.map { it.currency.code } +
                report.accountDistributions.map { it.account.currency.code }
            ).distinct()
        val resolvedSelectedCurrency = selection.selectedCurrencyCode?.takeIf { it in availableCurrencies }
            ?: if (data.defaultCurrencyCode in availableCurrencies) data.defaultCurrencyCode else availableCurrencies.firstOrNull()

        ReportsUiState(
            isLoading = false,
            selectedPreset = selection.preset,
            customStartEpochMs = selection.customStartEpochMs,
            customEndEpochMs = selection.customEndEpochMs,
            selectedCurrencyCode = resolvedSelectedCurrency,
            activeProfileName = data.activeProfileName,
            report = report,
            errorMessage = streamErr,
            validationMessage = validationMsg
        )
    }
        .catch { throwable ->
            _streamError.value = throwable.message ?: "Failed to load financial reports."
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ReportsUiState(isLoading = true)
        )

    fun selectPreset(preset: ReportingPeriodPreset) {
        _validationMessage.value = null
        filterHolder.selectPreset(preset)
    }

    fun selectCustomRange(startEpochMs: Long, endEpochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()) {
        val startDate = Instant.ofEpochMilli(startEpochMs).atZone(zoneId).toLocalDate()
        val endDate = Instant.ofEpochMilli(endEpochMs).atZone(zoneId).toLocalDate()
        if (startDate.isAfter(endDate)) {
            _validationMessage.value = "Start date cannot be after end date."
            return
        }
        _validationMessage.value = null
        filterHolder.selectCustomRange(
            startEpochMs = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli(),
            endEpochMs = endDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
        )
    }

    fun selectCurrency(currencyCode: String) {
        filterHolder.selectCurrency(currencyCode)
    }

    fun clearValidationMessage() {
        _validationMessage.value = null
    }
}
