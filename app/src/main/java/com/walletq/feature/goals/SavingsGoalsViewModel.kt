package com.walletq.feature.goals

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.SavingsGoalRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.SavingsGoal
import com.walletq.core.model.SavingsGoalEngine
import com.walletq.core.model.SavingsGoalEntry
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalProgress
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.feature.activity.MoneyInputParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import javax.inject.Inject

data class GoalFormState(
    val editingGoalId: String? = null,
    val name: String = "",
    val targetAmountInput: String = "",
    val currencyCode: String = "INR",
    val targetLocalDate: LocalDate? = null,
    val description: String = "",
    val linkedAccountId: String? = null,
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingGoalId != null
}

enum class GoalEntryFundingMode(val label: String) {
    EARMARK_ONLY("Earmark Only (no balance change)"),
    CREATE_TRANSFER("Record Transfer Between Accounts"),
    LINK_TRANSACTION("Link Existing Transaction")
}

data class GoalEntryFormState(
    val goal: SavingsGoal,
    val entryType: SavingsGoalEntryType,
    val amountInput: String = "",
    val entryDateEpochMs: Long = System.currentTimeMillis(),
    val description: String = "",
    val notes: String = "",
    val fundingMode: GoalEntryFundingMode = GoalEntryFundingMode.EARMARK_ONLY,
    val fromAccountId: String? = null,
    val toAccountId: String? = null,
    val selectedTransactionId: String? = null,
    val exchangeRateInput: String = "",
    val validationError: String? = null,
    val isSubmitting: Boolean = false
)

data class SavingsGoalsUiState(
    val isLoading: Boolean = true,
    val profileId: String = "",
    val profileName: String = "",
    val goalProgressList: List<SavingsGoalProgress> = emptyList(),
    val entriesByGoalId: Map<String, List<SavingsGoalEntry>> = emptyMap(),
    val accounts: List<Account> = emptyList(),
    val accountsById: Map<String, Account> = emptyMap(),
    val eligibleTransactions: List<Transaction> = emptyList(),
    val showArchived: Boolean = false,
    val isGoalFormOpen: Boolean = false,
    val goalForm: GoalFormState = GoalFormState(),
    val entryForm: GoalEntryFormState? = null,
    val selectedHistoryGoalId: String? = null,
    val snackbarMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SavingsGoalsViewModel @Inject constructor(
    private val savingsGoalRepository: SavingsGoalRepository,
    private val transactionRepository: TransactionRepository,
    private val accountDao: AccountDao,
    private val profileDao: ProfileDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val activeProfileFlow = combine(
        profileDao.getAllProfilesFlow(),
        preferencesRepository.userPreferencesFlow.map { it.activeProfileId }
    ) { profiles, preferredId ->
        profiles.find { it.id == preferredId }
            ?: profiles.firstOrNull { it.isDefault }
            ?: profiles.firstOrNull()
    }

    private val showArchived = MutableStateFlow(false)
    private val isGoalFormOpen = MutableStateFlow(false)
    private val goalFormState = MutableStateFlow(GoalFormState())
    private val entryFormState = MutableStateFlow<GoalEntryFormState?>(null)
    private val selectedHistoryGoalId = MutableStateFlow<String?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val goalsFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else savingsGoalRepository.observeGoalsForProfile(profile.id)
    }

    private val entriesFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else savingsGoalRepository.observeEntriesForProfile(profile.id)
    }

    private val accountsFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else accountDao.getAccountsByProfileFlow(profile.id).map { list -> list.map { it.toDomain() } }
    }

    private data class CoreData(
        val profileId: String,
        val profileName: String,
        val defaultCurrencyCode: String,
        val goals: List<SavingsGoal>,
        val entries: List<SavingsGoalEntry>,
        val accounts: List<Account>,
        val eligibleTransactions: List<Transaction>
    )

    private val coreFlow = combine(
        activeProfileFlow,
        goalsFlow,
        entriesFlow,
        accountsFlow,
        transactionRepository.getTransactions()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as? com.walletq.core.database.entity.ProfileEntity
        @Suppress("UNCHECKED_CAST")
        val goals = values[1] as List<SavingsGoal>
        @Suppress("UNCHECKED_CAST")
        val entries = values[2] as List<SavingsGoalEntry>
        @Suppress("UNCHECKED_CAST")
        val accounts = values[3] as List<Account>
        @Suppress("UNCHECKED_CAST")
        val allTxs = values[4] as List<Transaction>
        val profileId = profile?.id.orEmpty()
        val linkedTxIds = entries.mapNotNullTo(mutableSetOf()) { it.linkedTransactionId }
        val eligible = allTxs.filter {
            it.ownerProfileId == profileId &&
                it.status == TransactionStatus.POSTED &&
                it.id !in linkedTxIds
        }
        CoreData(
            profileId = profileId,
            profileName = profile?.name.orEmpty(),
            defaultCurrencyCode = profile?.defaultCurrencyCode ?: "INR",
            goals = goals,
            entries = entries,
            accounts = accounts,
            eligibleTransactions = eligible
        )
    }

    val uiState: StateFlow<SavingsGoalsUiState> = combine(
        coreFlow,
        showArchived,
        isGoalFormOpen,
        goalFormState,
        entryFormState,
        selectedHistoryGoalId,
        snackbarMessage
    ) { values ->
        val data = values[0] as CoreData
        val showArch = values[1] as Boolean
        val formOpen = values[2] as Boolean
        val gForm = values[3] as GoalFormState
        val eForm = values[4] as? GoalEntryFormState
        val historyGoalId = values[5] as? String
        val snackbar = values[6] as? String

        val entriesByGoal = data.entries.groupBy { it.goalId }
        val progressList = data.goals
            .filter { showArch || it.status != SavingsGoalStatus.ARCHIVED }
            .map { goal ->
                SavingsGoalEngine.calculateProgress(goal, entriesByGoal[goal.id].orEmpty())
            }

        SavingsGoalsUiState(
            isLoading = false,
            profileId = data.profileId,
            profileName = data.profileName,
            goalProgressList = progressList,
            entriesByGoalId = entriesByGoal,
            accounts = data.accounts.filter { !it.isArchived },
            accountsById = data.accounts.associateBy { it.id },
            eligibleTransactions = data.eligibleTransactions,
            showArchived = showArch,
            isGoalFormOpen = formOpen,
            goalForm = gForm,
            entryForm = eForm,
            selectedHistoryGoalId = historyGoalId,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SavingsGoalsUiState()
    )

    fun toggleShowArchived() {
        showArchived.update { !it }
    }

    fun openCreateGoal() {
        val state = uiState.value
        val defaultCode = state.accounts.firstOrNull()?.currency?.code ?: "INR"
        goalFormState.value = GoalFormState(currencyCode = defaultCode)
        isGoalFormOpen.value = true
    }

    fun openEditGoal(goal: SavingsGoal) {
        goalFormState.value = GoalFormState(
            editingGoalId = goal.id,
            name = goal.name,
            targetAmountInput = goal.targetAmount.toBigDecimal().toPlainString(),
            currencyCode = goal.targetAmount.currency.code,
            targetLocalDate = goal.targetLocalDate?.let { LocalDate.parse(it) },
            description = goal.description.orEmpty(),
            linkedAccountId = goal.linkedAccountId
        )
        isGoalFormOpen.value = true
    }

    fun dismissGoalForm() {
        isGoalFormOpen.value = false
        goalFormState.value = GoalFormState()
    }

    fun updateGoalForm(transform: (GoalFormState) -> GoalFormState) {
        goalFormState.update { transform(it).copy(validationError = null) }
    }

    fun submitGoalForm() {
        val form = goalFormState.value
        val state = uiState.value
        if (state.profileId.isBlank()) return
        val currency = Currency.findByCode(form.currencyCode)
        val targetMinor = when (val parsed = MoneyInputParser.parseAmount(form.targetAmountInput, currency)) {
            is MoneyInputParser.ParseResult.Error -> {
                goalFormState.update { it.copy(validationError = parsed.message) }
                return
            }
            is MoneyInputParser.ParseResult.Success -> parsed.value.minorUnits
        }

        viewModelScope.launch {
            goalFormState.update { it.copy(isSubmitting = true, validationError = null) }
            val result = if (form.editingGoalId == null) {
                savingsGoalRepository.createGoal(
                    profileId = state.profileId,
                    name = form.name,
                    targetAmountMinorUnits = targetMinor,
                    currencyCode = currency.code,
                    targetLocalDate = form.targetLocalDate,
                    description = form.description,
                    linkedAccountId = form.linkedAccountId
                )
            } else {
                savingsGoalRepository.updateGoal(
                    goalId = form.editingGoalId,
                    profileId = state.profileId,
                    name = form.name,
                    targetAmountMinorUnits = targetMinor,
                    targetLocalDate = form.targetLocalDate,
                    description = form.description,
                    linkedAccountId = form.linkedAccountId
                )
            }
            result.onSuccess {
                isGoalFormOpen.value = false
                goalFormState.value = GoalFormState()
                snackbarMessage.value = if (form.isEditing) "Savings goal updated." else "Savings goal created."
            }.onFailure { error ->
                goalFormState.update { it.copy(isSubmitting = false, validationError = error.message ?: "Unable to save goal.") }
            }
        }
    }

    fun openEntryForm(goal: SavingsGoal, type: SavingsGoalEntryType) {
        val matchingAccounts = uiState.value.accounts.filter { it.currency.code == goal.targetAmount.currency.code }
        entryFormState.value = GoalEntryFormState(
            goal = goal,
            entryType = type,
            fromAccountId = matchingAccounts.firstOrNull()?.id,
            toAccountId = goal.linkedAccountId ?: matchingAccounts.drop(1).firstOrNull()?.id
        )
    }

    fun dismissEntryForm() {
        entryFormState.value = null
    }

    fun updateEntryForm(transform: (GoalEntryFormState) -> GoalEntryFormState) {
        entryFormState.update { it?.let(transform)?.copy(validationError = null) }
    }

    fun submitEntryForm() {
        val form = entryFormState.value ?: return
        val state = uiState.value
        val goalCurrency = form.goal.targetAmount.currency

        val amountMinor: Long
        var rateBd: BigDecimal? = null
        var linkedTxId: String? = null
        var fromAccId: String? = null
        var toAccId: String? = null

        when (form.fundingMode) {
            GoalEntryFundingMode.EARMARK_ONLY -> {
                amountMinor = when (val parsed = MoneyInputParser.parseAmount(form.amountInput, goalCurrency)) {
                    is MoneyInputParser.ParseResult.Error -> {
                        entryFormState.update { it?.copy(validationError = parsed.message) }
                        return
                    }
                    is MoneyInputParser.ParseResult.Success -> parsed.value.minorUnits
                }
            }
            GoalEntryFundingMode.CREATE_TRANSFER -> {
                amountMinor = when (val parsed = MoneyInputParser.parseAmount(form.amountInput, goalCurrency)) {
                    is MoneyInputParser.ParseResult.Error -> {
                        entryFormState.update { it?.copy(validationError = parsed.message) }
                        return
                    }
                    is MoneyInputParser.ParseResult.Success -> parsed.value.minorUnits
                }
                fromAccId = form.fromAccountId
                toAccId = form.toAccountId
            }
            GoalEntryFundingMode.LINK_TRANSACTION -> {
                val tx = state.eligibleTransactions.find { it.id == form.selectedTransactionId }
                if (tx == null) {
                    entryFormState.update { it?.copy(validationError = "Select a transaction to link.") }
                    return
                }
                linkedTxId = tx.id
                if (tx.amount.currency.code == goalCurrency.code) {
                    amountMinor = tx.amount.minorUnits
                } else {
                    val parsedRate = runCatching { BigDecimal(form.exchangeRateInput.trim()) }.getOrNull()
                    if (parsedRate == null || parsedRate <= BigDecimal.ZERO) {
                        entryFormState.update { it?.copy(validationError = "Enter a valid positive exchange rate for ${tx.amount.currency.code} -> ${goalCurrency.code}.") }
                        return
                    }
                    rateBd = parsedRate
                    amountMinor = Money(tx.amount.minorUnits, tx.amount.currency).convertTo(goalCurrency, parsedRate).minorUnits
                }
            }
        }

        viewModelScope.launch {
            entryFormState.update { it?.copy(isSubmitting = true, validationError = null) }
            savingsGoalRepository.recordEntry(
                goalId = form.goal.id,
                profileId = state.profileId,
                entryType = form.entryType,
                amountMinorUnits = amountMinor,
                entryDateEpochMs = form.entryDateEpochMs,
                description = form.description,
                notes = form.notes,
                linkedTransactionId = linkedTxId,
                appliedExchangeRate = rateBd,
                createTransferFromAccountId = fromAccId,
                createTransferToAccountId = toAccId
            ).onSuccess {
                entryFormState.value = null
                snackbarMessage.value = "${form.entryType.displayName} recorded."
            }.onFailure { error ->
                entryFormState.update { it?.copy(isSubmitting = false, validationError = error.message ?: "Failed to record entry.") }
            }
        }
    }

    fun openHistory(goalId: String?) {
        selectedHistoryGoalId.value = if (selectedHistoryGoalId.value == goalId) null else goalId
    }

    fun reverseEntry(entry: SavingsGoalEntry) {
        viewModelScope.launch {
            savingsGoalRepository.reverseEntry(entry.id, entry.profileId).onSuccess {
                snackbarMessage.value = "Entry reversed."
            }.onFailure { error ->
                snackbarMessage.value = error.message ?: "Failed to reverse entry."
            }
        }
    }

    fun setPaused(goal: SavingsGoal, paused: Boolean) {
        viewModelScope.launch {
            val res = if (paused) {
                savingsGoalRepository.pauseGoal(goal.id, goal.profileId)
            } else {
                savingsGoalRepository.resumeGoal(goal.id, goal.profileId)
            }
            res.onFailure { snackbarMessage.value = it.message ?: "Failed to update goal." }
        }
    }

    fun setArchived(goal: SavingsGoal, archived: Boolean) {
        viewModelScope.launch {
            val res = if (archived) {
                savingsGoalRepository.archiveGoal(goal.id, goal.profileId)
            } else {
                savingsGoalRepository.unarchiveGoal(goal.id, goal.profileId)
            }
            res.onSuccess {
                snackbarMessage.value = if (archived) "Goal archived (history preserved)." else "Goal restored."
            }.onFailure {
                snackbarMessage.value = it.message ?: "Failed to update goal."
            }
        }
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }
}
