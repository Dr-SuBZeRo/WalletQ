package com.walletq.feature.planned

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.AccountDao
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.PlannedPaymentRepository
import com.walletq.core.database.repository.TransactionRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.Account
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.PlannedOccurrenceDisplayState
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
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

data class PlannedPaymentFormState(
    val editingPlanId: String? = null,
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val amountInput: String = "",
    val sourceAccountId: String? = null,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val exchangeRateInput: String = "",
    val description: String = "",
    val notes: String = "",
    val isRecurring: Boolean = false,
    val startLocalDate: LocalDate = LocalDate.now(),
    val endLocalDate: LocalDate? = null,
    val recurrenceFrequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val recurrenceIntervalInput: String = "1",
    val reminderEnabled: Boolean = false,
    val reminderDaysBeforeInput: String = "1",
    val remindWhenOverdue: Boolean = false,
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingPlanId != null
}

data class PayOccurrenceDialogState(
    val occurrence: PlannedPaymentOccurrence,
    val plan: PlannedPayment,
    val linkExistingMode: Boolean = false,
    val selectedExistingTransactionId: String? = null,
    val amountInput: String = "",
    val sourceAccountId: String = "",
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val exchangeRateInput: String = "",
    val description: String = "",
    val notes: String = "",
    val transactionDateEpochMs: Long = System.currentTimeMillis(),
    val validationError: String? = null,
    val isSubmitting: Boolean = false
)

data class PlannedPaymentsUiState(
    val isLoading: Boolean = true,
    val profileId: String = "",
    val profileName: String = "",
    val plans: List<PlannedPayment> = emptyList(),
    val occurrences: List<PlannedPaymentOccurrence> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val accountsById: Map<String, Account> = emptyMap(),
    val categories: List<Category> = emptyList(),
    val categoriesById: Map<String, Category> = emptyMap(),
    val eligibleTransactions: List<Transaction> = emptyList(),
    val isFormOpen: Boolean = false,
    val form: PlannedPaymentFormState = PlannedPaymentFormState(),
    val payDialog: PayOccurrenceDialogState? = null,
    val pendingCancelPlan: PlannedPayment? = null,
    val snackbarMessage: String? = null
) {
    val overdueOccurrences: List<PlannedPaymentOccurrence>
        get() = occurrences.filter { it.displayState() == PlannedOccurrenceDisplayState.OVERDUE }

    val dueAndUpcomingOccurrences: List<PlannedPaymentOccurrence>
        get() = occurrences.filter {
            val state = it.displayState()
            state == PlannedOccurrenceDisplayState.DUE || state == PlannedOccurrenceDisplayState.UPCOMING
        }

    val settledOccurrences: List<PlannedPaymentOccurrence>
        get() = occurrences.filter { it.status != PlannedOccurrenceStatus.PENDING }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlannedPaymentsViewModel @Inject constructor(
    private val plannedPaymentRepository: PlannedPaymentRepository,
    private val transactionRepository: TransactionRepository,
    private val categoryRepository: CategoryRepository,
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

    private val isFormOpen = MutableStateFlow(false)
    private val formState = MutableStateFlow(PlannedPaymentFormState())
    private val payDialogState = MutableStateFlow<PayOccurrenceDialogState?>(null)
    private val pendingCancelPlan = MutableStateFlow<PlannedPayment?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val plansFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else plannedPaymentRepository.observePlannedPaymentsForProfile(profile.id)
    }

    private val occurrencesFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else plannedPaymentRepository.observeOccurrencesForProfile(profile.id)
    }

    private val profileAccountsFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else accountDao.getAccountsByProfileFlow(profile.id).map { list -> list.map { it.toDomain() } }
    }

    private val profileCategoriesFlow = combine(
        activeProfileFlow,
        categoryRepository.getActiveCategories()
    ) { profile, categories ->
        if (profile == null) emptyList()
        else categories.filter { !it.isSystemCategory && it.profileId == profile.id }
    }

    private val coreFlow = combine(
        activeProfileFlow,
        plansFlow,
        occurrencesFlow,
        profileAccountsFlow,
        profileCategoriesFlow,
        transactionRepository.getTransactions()
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val profile = values[0] as? com.walletq.core.database.entity.ProfileEntity
        @Suppress("UNCHECKED_CAST")
        val plans = values[1] as List<PlannedPayment>
        @Suppress("UNCHECKED_CAST")
        val occurrences = values[2] as List<PlannedPaymentOccurrence>
        @Suppress("UNCHECKED_CAST")
        val accounts = values[3] as List<Account>
        @Suppress("UNCHECKED_CAST")
        val categories = values[4] as List<Category>
        @Suppress("UNCHECKED_CAST")
        val allTxs = values[5] as List<Transaction>
        val profileId = profile?.id.orEmpty()
        val linkedIds = occurrences.mapNotNullTo(mutableSetOf()) { it.linkedTransactionId }
        val eligible = allTxs.filter {
            it.ownerProfileId == profileId &&
                it.status == TransactionStatus.POSTED &&
                it.id !in linkedIds
        }
        CoreData(
            profileId = profileId,
            profileName = profile?.name.orEmpty(),
            plans = plans,
            occurrences = occurrences,
            accounts = accounts.filter { !it.isArchived },
            accountsById = accounts.associateBy { it.id },
            categories = categories,
            categoriesById = categories.associateBy { it.id },
            eligibleTxs = eligible
        )
    }

    private data class CoreData(
        val profileId: String,
        val profileName: String,
        val plans: List<PlannedPayment>,
        val occurrences: List<PlannedPaymentOccurrence>,
        val accounts: List<Account>,
        val accountsById: Map<String, Account>,
        val categories: List<Category>,
        val categoriesById: Map<String, Category>,
        val eligibleTxs: List<Transaction>
    )

    val uiState: StateFlow<PlannedPaymentsUiState> = combine(
        coreFlow,
        isFormOpen,
        formState,
        payDialogState,
        pendingCancelPlan,
        snackbarMessage
    ) { values ->
        val data = values[0] as CoreData
        val formOpen = values[1] as Boolean
        val form = values[2] as PlannedPaymentFormState
        val payDialog = values[3] as? PayOccurrenceDialogState
        val cancelTarget = values[4] as? PlannedPayment
        val snackbar = values[5] as? String
        PlannedPaymentsUiState(
            isLoading = false,
            profileId = data.profileId,
            profileName = data.profileName,
            plans = data.plans,
            occurrences = data.occurrences,
            accounts = data.accounts,
            accountsById = data.accountsById,
            categories = data.categories,
            categoriesById = data.categoriesById,
            eligibleTransactions = data.eligibleTxs,
            isFormOpen = formOpen,
            form = form,
            payDialog = payDialog,
            pendingCancelPlan = cancelTarget,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlannedPaymentsUiState()
    )

    init {
        viewModelScope.launch {
            plannedPaymentRepository.generatePendingOccurrences()
        }
    }

    fun openCreate(type: TransactionType = TransactionType.EXPENSE) {
        val state = uiState.value
        val source = state.accounts.firstOrNull()
        val dest = if (type == TransactionType.TRANSFER) state.accounts.firstOrNull { it.id != source?.id } else null
        val cat = if (type == TransactionType.TRANSFER) null else state.categories.firstOrNull { it.transactionType == type }
        formState.value = PlannedPaymentFormState(
            transactionType = type,
            sourceAccountId = source?.id,
            destinationAccountId = dest?.id,
            categoryId = cat?.id
        )
        isFormOpen.value = true
    }

    fun openEdit(plan: PlannedPayment) {
        formState.value = PlannedPaymentFormState(
            editingPlanId = plan.id,
            transactionType = plan.transactionType,
            amountInput = plan.amount.toBigDecimal().toPlainString(),
            sourceAccountId = plan.sourceAccountId,
            destinationAccountId = plan.destinationAccountId,
            categoryId = plan.categoryId,
            exchangeRateInput = plan.exchangeRate.orEmpty(),
            description = plan.description,
            notes = plan.notes.orEmpty(),
            isRecurring = plan.isRecurring,
            startLocalDate = LocalDate.parse(plan.startLocalDate),
            endLocalDate = plan.endLocalDate?.let { LocalDate.parse(it) },
            recurrenceFrequency = plan.recurrenceFrequency ?: RecurrenceFrequency.MONTHLY,
            recurrenceIntervalInput = plan.recurrenceInterval.toString(),
            reminderEnabled = plan.reminderEnabled,
            reminderDaysBeforeInput = plan.reminderDaysBefore.toString(),
            remindWhenOverdue = plan.remindWhenOverdue
        )
        isFormOpen.value = true
    }

    fun dismissForm() {
        isFormOpen.value = false
        formState.value = PlannedPaymentFormState()
    }

    fun updateForm(transform: (PlannedPaymentFormState) -> PlannedPaymentFormState) {
        formState.update { transform(it).copy(validationError = null) }
    }

    fun submitForm() {
        val current = formState.value
        val state = uiState.value
        if (state.profileId.isBlank()) return

        val sourceAccount = current.sourceAccountId?.let { state.accountsById[it] }
        if (sourceAccount == null) {
            formState.update { it.copy(validationError = "Select a source account.") }
            return
        }
        val amountMinor = when (val parsedAmount = MoneyInputParser.parseAmount(current.amountInput, sourceAccount.currency)) {
            is MoneyInputParser.ParseResult.Error -> {
                formState.update { it.copy(validationError = parsedAmount.message) }
                return
            }
            is MoneyInputParser.ParseResult.Success -> parsedAmount.value.minorUnits
        }

        var destMinor: Long? = null
        var rateStr: String? = null
        if (current.transactionType == TransactionType.TRANSFER) {
            val destAccount = current.destinationAccountId?.let { state.accountsById[it] }
            if (destAccount == null || destAccount.id == sourceAccount.id) {
                formState.update { it.copy(validationError = "Select a different destination account.") }
                return
            }
            if (destAccount.currency.code != sourceAccount.currency.code) {
                val preview = MoneyInputParser.computeDestinationPreview(
                    sourceAmountInput = current.amountInput,
                    sourceCurrency = sourceAccount.currency,
                    destinationCurrency = destAccount.currency,
                    exchangeRateInput = current.exchangeRateInput
                )
                if (preview == null) {
                    formState.update { it.copy(validationError = "Enter a valid positive exchange rate.") }
                    return
                }
                destMinor = preview.minorUnits
                rateStr = current.exchangeRateInput.trim()
            } else {
                destMinor = amountMinor
                rateStr = "1"
            }
        }

        val interval = current.recurrenceIntervalInput.toIntOrNull() ?: 0
        if (current.isRecurring && interval < 1) {
            formState.update { it.copy(validationError = "Recurrence interval must be at least 1.") }
            return
        }
        val daysBefore = current.reminderDaysBeforeInput.toIntOrNull() ?: 0

        viewModelScope.launch {
            formState.update { it.copy(isSubmitting = true, validationError = null) }
            val result = if (current.editingPlanId == null) {
                plannedPaymentRepository.createPlannedPayment(
                    profileId = state.profileId,
                    transactionType = current.transactionType,
                    amountMinorUnits = amountMinor,
                    currencyCode = sourceAccount.currency.code,
                    sourceAccountId = sourceAccount.id,
                    destinationAccountId = current.destinationAccountId,
                    categoryId = current.categoryId,
                    destinationAmountMinorUnits = destMinor,
                    exchangeRate = rateStr,
                    description = current.description,
                    notes = current.notes,
                    isRecurring = current.isRecurring,
                    startLocalDate = current.startLocalDate,
                    endLocalDate = current.endLocalDate,
                    recurrenceFrequency = if (current.isRecurring) current.recurrenceFrequency else null,
                    recurrenceInterval = if (current.isRecurring) interval else 1,
                    reminderEnabled = current.reminderEnabled,
                    reminderDaysBefore = daysBefore,
                    remindWhenOverdue = current.remindWhenOverdue
                )
            } else {
                plannedPaymentRepository.updatePlannedPayment(
                    plannedPaymentId = current.editingPlanId,
                    profileId = state.profileId,
                    amountMinorUnits = amountMinor,
                    sourceAccountId = sourceAccount.id,
                    destinationAccountId = current.destinationAccountId,
                    categoryId = current.categoryId,
                    destinationAmountMinorUnits = destMinor,
                    exchangeRate = rateStr,
                    description = current.description,
                    notes = current.notes,
                    startLocalDate = current.startLocalDate,
                    endLocalDate = current.endLocalDate,
                    recurrenceFrequency = if (current.isRecurring) current.recurrenceFrequency else null,
                    recurrenceInterval = if (current.isRecurring) interval else 1,
                    reminderEnabled = current.reminderEnabled,
                    reminderDaysBefore = daysBefore,
                    remindWhenOverdue = current.remindWhenOverdue
                )
            }

            result.onSuccess {
                isFormOpen.value = false
                formState.value = PlannedPaymentFormState()
                snackbarMessage.value = if (current.isEditing) "Planned payment updated." else "Planned payment created."
            }.onFailure { error ->
                formState.update {
                    it.copy(isSubmitting = false, validationError = error.message ?: "Failed to save planned payment.")
                }
            }
        }
    }

    fun openPayDialog(occurrence: PlannedPaymentOccurrence) {
        val plan = uiState.value.plans.find { it.id == occurrence.plannedPaymentId } ?: return
        payDialogState.value = PayOccurrenceDialogState(
            occurrence = occurrence,
            plan = plan,
            amountInput = occurrence.amount.toBigDecimal().toPlainString(),
            sourceAccountId = occurrence.sourceAccountId,
            destinationAccountId = occurrence.destinationAccountId,
            categoryId = occurrence.categoryId,
            exchangeRateInput = occurrence.exchangeRate.orEmpty(),
            description = occurrence.description,
            notes = occurrence.notes.orEmpty()
        )
    }

    fun dismissPayDialog() {
        payDialogState.value = null
    }

    fun updatePayDialog(transform: (PayOccurrenceDialogState) -> PayOccurrenceDialogState) {
        payDialogState.update { it?.let(transform)?.copy(validationError = null) }
    }

    fun confirmPayOccurrence() {
        val dialog = payDialogState.value ?: return
        val state = uiState.value

        viewModelScope.launch {
            payDialogState.update { it?.copy(isSubmitting = true, validationError = null) }
            if (dialog.linkExistingMode) {
                val txId = dialog.selectedExistingTransactionId
                if (txId.isNullOrBlank()) {
                    payDialogState.update { it?.copy(isSubmitting = false, validationError = "Select an existing transaction to link.") }
                    return@launch
                }
                plannedPaymentRepository.markOccurrencePaidByLinkingTransaction(
                    occurrenceId = dialog.occurrence.id,
                    profileId = state.profileId,
                    transactionId = txId
                ).onSuccess {
                    payDialogState.value = null
                    snackbarMessage.value = "Occurrence linked to transaction."
                }.onFailure { error ->
                    payDialogState.update { it?.copy(isSubmitting = false, validationError = error.message ?: "Unable to link transaction.") }
                }
            } else {
                val sourceAcc = state.accountsById[dialog.sourceAccountId]
                if (sourceAcc == null) {
                    payDialogState.update { it?.copy(isSubmitting = false, validationError = "Select a source account.") }
                    return@launch
                }
                val amountMinor = when (val parsedAmount = MoneyInputParser.parseAmount(dialog.amountInput, sourceAcc.currency)) {
                    is MoneyInputParser.ParseResult.Error -> {
                        payDialogState.update { it?.copy(isSubmitting = false, validationError = parsedAmount.message) }
                        return@launch
                    }
                    is MoneyInputParser.ParseResult.Success -> parsedAmount.value.minorUnits
                }
                var destMinor: Long? = null
                var rateStr: String? = null
                if (dialog.plan.transactionType == TransactionType.TRANSFER) {
                    val destAcc = dialog.destinationAccountId?.let { state.accountsById[it] }
                    if (destAcc == null || destAcc.id == sourceAcc.id) {
                        payDialogState.update { it?.copy(isSubmitting = false, validationError = "Select a valid destination account.") }
                        return@launch
                    }
                    if (destAcc.currency.code != sourceAcc.currency.code) {
                        val preview = MoneyInputParser.computeDestinationPreview(
                            sourceAmountInput = dialog.amountInput,
                            sourceCurrency = sourceAcc.currency,
                            destinationCurrency = destAcc.currency,
                            exchangeRateInput = dialog.exchangeRateInput
                        )
                        if (preview == null) {
                            payDialogState.update { it?.copy(isSubmitting = false, validationError = "Enter a valid positive exchange rate.") }
                            return@launch
                        }
                        destMinor = preview.minorUnits
                        rateStr = dialog.exchangeRateInput.trim()
                    } else {
                        destMinor = amountMinor
                        rateStr = "1"
                    }
                }

                plannedPaymentRepository.markOccurrencePaidByCreatingTransaction(
                    occurrenceId = dialog.occurrence.id,
                    profileId = state.profileId,
                    amountMinorUnits = amountMinor,
                    sourceAccountId = sourceAcc.id,
                    destinationAccountId = dialog.destinationAccountId,
                    categoryId = dialog.categoryId,
                    destinationAmountMinorUnits = destMinor,
                    exchangeRate = rateStr,
                    description = dialog.description,
                    notes = dialog.notes,
                    transactionDateEpochMs = dialog.transactionDateEpochMs
                ).onSuccess {
                    payDialogState.value = null
                    snackbarMessage.value = "Payment recorded and linked."
                }.onFailure { error ->
                    payDialogState.update { it?.copy(isSubmitting = false, validationError = error.message ?: "Unable to record payment.") }
                }
            }
        }
    }

    fun skipOccurrence(occurrence: PlannedPaymentOccurrence) {
        viewModelScope.launch {
            plannedPaymentRepository.skipOccurrence(occurrence.id, occurrence.profileId).onSuccess {
                snackbarMessage.value = "Occurrence skipped."
            }.onFailure { error ->
                snackbarMessage.value = error.message ?: "Failed to skip occurrence."
            }
        }
    }

    fun togglePausePlan(plan: PlannedPayment) {
        viewModelScope.launch {
            val result = if (plan.scheduleStatus.name == "PAUSED") {
                plannedPaymentRepository.resumeSchedule(plan.id, plan.profileId)
            } else {
                plannedPaymentRepository.pauseSchedule(plan.id, plan.profileId)
            }
            result.onFailure { snackbarMessage.value = it.message ?: "Failed to update schedule." }
        }
    }

    fun requestCancelPlan(plan: PlannedPayment) {
        pendingCancelPlan.value = plan
    }

    fun dismissCancelPlan() {
        pendingCancelPlan.value = null
    }

    fun confirmCancelPlan() {
        val target = pendingCancelPlan.value ?: return
        pendingCancelPlan.value = null
        viewModelScope.launch {
            plannedPaymentRepository.cancelSchedule(target.id, target.profileId).onSuccess {
                snackbarMessage.value = "Planned payment cancelled."
            }.onFailure { error ->
                snackbarMessage.value = error.message ?: "Failed to cancel schedule."
            }
        }
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }
}
