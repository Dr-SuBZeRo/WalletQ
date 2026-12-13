package com.walletq.feature.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.repository.AccountRepository
import com.walletq.core.database.repository.BudgetRepository
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.TagRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.Budget
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.TagMatchMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.report.FinancialReportEngine
import com.walletq.core.model.report.ReportingDateRange
import com.walletq.core.model.report.ReportingPeriodPreset
import com.walletq.core.model.report.TransactionCsvExporter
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
        val selectedCurrencyCode: String? = null,
        val selectedTagIds: Set<String> = emptySet(),
        val tagMatchMode: TagMatchMode = TagMatchMode.ANY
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

    fun toggleTag(tagId: String) {
        _selection.update { current ->
            val updated = if (tagId in current.selectedTagIds) {
                current.selectedTagIds - tagId
            } else {
                current.selectedTagIds + tagId
            }
            current.copy(selectedTagIds = updated)
        }
    }

    fun selectTagMatchMode(mode: TagMatchMode) {
        _selection.update { it.copy(tagMatchMode = mode) }
    }

    fun clearTags() {
        _selection.update { it.copy(selectedTagIds = emptySet()) }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val transactionRepository: TransactionRepository,
    private val accountRepository: AccountRepository,
    private val categoryRepository: CategoryRepository,
    private val budgetRepository: BudgetRepository,
    private val tagRepository: TagRepository,
    private val profileDao: ProfileDao,
    private val exchangeRateDao: ExchangeRateDao,
    private val preferencesRepository: PreferencesRepository,
    private val filterHolder: ReportsFilterStateHolder
) : ViewModel() {

    private val _validationMessage = MutableStateFlow<String?>(null)
    private val _streamError = MutableStateFlow<String?>(null)

    private val activeProfileIdFlow: Flow<String> = combine(
        profileDao.getAllProfilesFlow(),
        preferencesRepository.userPreferencesFlow
    ) { profiles, prefs ->
        val active = profiles.find { it.id == prefs.activeProfileId }
            ?: profiles.find { it.isDefault }
            ?: profiles.firstOrNull()
        active?.id ?: "default-personal"
    }

    private val activeProfileNameFlow: Flow<String> = combine(
        activeProfileIdFlow,
        profileDao.getAllProfilesFlow()
    ) { profileId, profiles ->
        profiles.find { it.id == profileId }?.name ?: "Personal"
    }

    private val accessibleBudgetsFlow: Flow<List<Budget>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            budgetRepository.observeAccessibleBudgets(profileId)
        }

    private val profileTagsFlow: Flow<List<TransactionTag>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            tagRepository.observeTagsForProfile(profileId)
        }

    private val profileTagsByTxFlow: Flow<Map<String, List<TransactionTag>>> =
        activeProfileIdFlow.flatMapLatest { profileId ->
            tagRepository.observeTagsByTransactionForProfile(profileId)
        }

    private data class CoreFinancialData(
        val transactions: List<Transaction>,
        val accounts: List<Account>,
        val categories: List<Category>,
        val budgets: List<Budget>,
        val exchangeRates: List<ExchangeRate>,
        val tags: List<TransactionTag>,
        val tagsByTransactionId: Map<String, List<TransactionTag>>,
        val activeProfileName: String,
        val defaultCurrencyCode: String
    )

    private var latestScopedData: CoreFinancialData? = null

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
        profileTagsFlow,
        profileTagsByTxFlow,
        activeProfileIdFlow,
        activeProfileNameFlow,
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
        @Suppress("UNCHECKED_CAST")
        val tags = values[5] as List<TransactionTag>
        @Suppress("UNCHECKED_CAST")
        val tagsByTx = values[6] as Map<String, List<TransactionTag>>
        val profileId = values[7] as String
        val profileName = values[8] as String
        val defaultCurrencyCode = values[9] as String

        val scopedAccounts = allAccounts.filter { it.profileId == profileId }
        val scopedTransactions = allTransactions.filter { it.ownerProfileId == profileId }
        val scopedCategories = allCategories.filter { !it.isSystemCategory && it.profileId == profileId }

        CoreFinancialData(
            transactions = scopedTransactions,
            accounts = scopedAccounts,
            categories = scopedCategories,
            budgets = budgets,
            exchangeRates = rates,
            tags = tags,
            tagsByTransactionId = tagsByTx,
            activeProfileName = profileName,
            defaultCurrencyCode = defaultCurrencyCode
        ).also { latestScopedData = it }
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
        val availableTagIds = data.tags.map { it.id }.toSet()
        val effectiveTagIds = selection.selectedTagIds.intersect(availableTagIds)
        val filteredTransactions = filterTransactionsByTags(
            transactions = data.transactions,
            selectedTagIds = effectiveTagIds,
            tagMatchMode = selection.tagMatchMode,
            tagsByTransactionId = data.tagsByTransactionId
        )
        val reportingCurrency = Currency.findByCode(data.defaultCurrencyCode)
        val report = FinancialReportEngine.buildReport(
            preset = selection.preset,
            dateRange = dateRange,
            transactions = filteredTransactions,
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
            availableTags = data.tags,
            selectedTagIds = effectiveTagIds,
            tagMatchMode = selection.tagMatchMode,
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

    fun toggleTagFilter(tagId: String) {
        filterHolder.toggleTag(tagId)
    }

    fun selectTagMatchMode(mode: TagMatchMode) {
        filterHolder.selectTagMatchMode(mode)
    }

    fun clearTagFilters() {
        filterHolder.clearTags()
    }

    fun buildCsvExportContent(): String {
        val data = latestScopedData ?: return ""
        val selection = filterHolder.selection.value
        val dateRange = ReportingDateRange.forPreset(
            preset = selection.preset,
            customStartEpochMs = selection.customStartEpochMs,
            customEndEpochMs = selection.customEndEpochMs
        )
        val availableTagIds = data.tags.map { it.id }.toSet()
        val effectiveTagIds = selection.selectedTagIds.intersect(availableTagIds)
        val filteredByTags = filterTransactionsByTags(
            transactions = data.transactions,
            selectedTagIds = effectiveTagIds,
            tagMatchMode = selection.tagMatchMode,
            tagsByTransactionId = data.tagsByTransactionId
        ).filter { it.transactionDateEpochMs in dateRange.startEpochMs..dateRange.endEpochMs }

        return TransactionCsvExporter.exportToCsv(
            transactions = filteredByTags,
            accountsById = data.accounts.associateBy { it.id },
            categoriesById = data.categories.associateBy { it.id },
            tagsByTransactionId = data.tagsByTransactionId
        )
    }

    fun notifyExportStatus(message: String) {
        _validationMessage.value = message
    }

    fun clearValidationMessage() {
        _validationMessage.value = null
    }

    private fun filterTransactionsByTags(
        transactions: List<Transaction>,
        selectedTagIds: Set<String>,
        tagMatchMode: TagMatchMode,
        tagsByTransactionId: Map<String, List<TransactionTag>>
    ): List<Transaction> {
        if (selectedTagIds.isEmpty()) return transactions
        return transactions.filter { tx ->
            val txTagIds = tagsByTransactionId[tx.id]?.map { it.id }?.toSet().orEmpty()
            when (tagMatchMode) {
                TagMatchMode.ANY -> selectedTagIds.any { it in txTagIds }
                TagMatchMode.ALL -> selectedTagIds.all { it in txTagIds }
            }
        }
    }
}
