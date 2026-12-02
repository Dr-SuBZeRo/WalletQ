package com.walletq.feature.currency

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.repository.ExchangeRateRepository
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ExchangeRatesViewModel @Inject constructor(
    private val exchangeRateRepository: ExchangeRateRepository
) : ViewModel() {

    private val _isFormSheetOpen = MutableStateFlow(false)
    private val _pendingDeleteRate = MutableStateFlow<ExchangeRate?>(null)
    private val _snackbarMessage = MutableStateFlow<String?>(null)
    private val _streamError = MutableStateFlow<String?>(null)

    private val _formState = MutableStateFlow(ExchangeRateFormState())
    val formState: StateFlow<ExchangeRateFormState> = _formState.asStateFlow()

    val uiState: StateFlow<ExchangeRatesUiState> = combine(
        exchangeRateRepository.observeAllRates(),
        _isFormSheetOpen,
        _pendingDeleteRate,
        _snackbarMessage,
        _streamError
    ) { rates, isSheetOpen, pendingDelete, snackbar, streamError ->
        val now = System.currentTimeMillis()
        val currentIdsByPair = rates
            .groupBy { it.baseCurrencyCode to it.targetCurrencyCode }
            .mapValues { (_, pairRates) ->
                pairRates
                    .filter { it.timestampEpochMs <= now }
                    .maxByOrNull { it.timestampEpochMs }
                    ?.id
            }

        val items = rates.map { rate ->
            val pairKey = rate.baseCurrencyCode to rate.targetCurrencyCode
            val status = when {
                rate.timestampEpochMs > now -> ExchangeRateTemporalStatus.SCHEDULED
                currentIdsByPair[pairKey] == rate.id -> ExchangeRateTemporalStatus.CURRENT
                else -> ExchangeRateTemporalStatus.HISTORICAL
            }
            ExchangeRateItemUi(rate = rate, status = status)
        }

        ExchangeRatesUiState(
            isLoading = false,
            errorMessage = streamError,
            rates = items,
            isFormSheetOpen = isSheetOpen,
            pendingDeleteRate = pendingDelete,
            snackbarMessage = snackbar
        )
    }
        .catch { throwable ->
            _streamError.value = throwable.message ?: "Failed to load exchange rates."
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ExchangeRatesUiState(isLoading = true)
        )

    fun openAddRateSheet() {
        _formState.value = ExchangeRateFormState(
            editingRateId = null,
            baseCurrencyCode = Currency.USD.code,
            targetCurrencyCode = Currency.INR.code,
            rateInput = "",
            effectiveDateEpochMs = System.currentTimeMillis()
        )
        _isFormSheetOpen.value = true
    }

    fun openEditRateSheet(rate: ExchangeRate) {
        _formState.value = ExchangeRateFormState(
            editingRateId = rate.id,
            baseCurrencyCode = rate.baseCurrencyCode,
            targetCurrencyCode = rate.targetCurrencyCode,
            rateInput = rate.rate.stripTrailingZeros().toPlainString(),
            effectiveDateEpochMs = rate.timestampEpochMs
        )
        _isFormSheetOpen.value = true
    }

    fun dismissFormSheet() {
        _isFormSheetOpen.value = false
    }

    fun onBaseCurrencySelected(code: String) {
        _formState.update { it.copy(baseCurrencyCode = code, validationError = null) }
    }

    fun onTargetCurrencySelected(code: String) {
        _formState.update { it.copy(targetCurrencyCode = code, validationError = null) }
    }

    fun onRateInputChanged(input: String) {
        _formState.update { it.copy(rateInput = input, validationError = null) }
    }

    fun onEffectiveDateSelected(epochMs: Long) {
        _formState.update { it.copy(effectiveDateEpochMs = epochMs, validationError = null) }
    }

    fun submitRateForm() {
        val form = _formState.value
        if (form.isSubmitting) return

        if (form.baseCurrencyCode == form.targetCurrencyCode) {
            _formState.update { it.copy(validationError = "Base and target currencies must be different.") }
            return
        }

        val parsedRateResult = ExchangeRate.parseRateInput(form.rateInput)
        val parsedRate = parsedRateResult.getOrElse { error ->
            _formState.update { it.copy(validationError = error.message ?: "Invalid exchange rate.") }
            return
        }

        // Verify conversion does not overflow for a representative amount
        val baseCurrency = Currency.findByCode(form.baseCurrencyCode)
        val targetCurrency = Currency.findByCode(form.targetCurrencyCode)
        val overflowCheck = runCatching {
            Money.fromMajorUnits(1_000_000L, baseCurrency).convertTo(targetCurrency, parsedRate)
        }
        if (overflowCheck.isFailure) {
            _formState.update { it.copy(validationError = "Exchange rate is too large and causes arithmetic overflow.") }
            return
        }

        _formState.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            val result = exchangeRateRepository.saveManualRate(
                id = form.editingRateId,
                baseCode = form.baseCurrencyCode,
                targetCode = form.targetCurrencyCode,
                rateInput = form.rateInput,
                effectiveDateEpochMs = form.effectiveDateEpochMs
            )
            result.onSuccess {
                _formState.update { it.copy(isSubmitting = false) }
                _isFormSheetOpen.value = false
                _snackbarMessage.value = if (form.isEditing) {
                    "Exchange rate updated."
                } else {
                    "Exchange rate saved."
                }
            }.onFailure { error ->
                _formState.update {
                    it.copy(
                        isSubmitting = false,
                        validationError = error.message ?: "Failed to save exchange rate."
                    )
                }
            }
        }
    }

    fun requestDeleteRate(rate: ExchangeRate) {
        _pendingDeleteRate.value = rate
    }

    fun dismissDeleteDialog() {
        _pendingDeleteRate.value = null
    }

    fun confirmDeleteRate() {
        val target = _pendingDeleteRate.value ?: return
        _pendingDeleteRate.value = null
        viewModelScope.launch {
            exchangeRateRepository.deleteRate(target.id)
                .onSuccess { _snackbarMessage.value = "Exchange rate deleted." }
                .onFailure { _snackbarMessage.value = it.message ?: "Failed to delete exchange rate." }
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }
}
