package com.walletq.feature.currency

import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate

enum class ExchangeRateTemporalStatus(val label: String) {
    CURRENT("Current"),
    HISTORICAL("Historical"),
    SCHEDULED("Scheduled")
}

data class ExchangeRateItemUi(
    val rate: ExchangeRate,
    val status: ExchangeRateTemporalStatus
)

data class ExchangeRateFormState(
    val editingRateId: String? = null,
    val baseCurrencyCode: String = Currency.USD.code,
    val targetCurrencyCode: String = Currency.INR.code,
    val rateInput: String = "",
    val effectiveDateEpochMs: Long = System.currentTimeMillis(),
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingRateId != null
}

data class ExchangeRatesUiState(
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val rates: List<ExchangeRateItemUi> = emptyList(),
    val isFormSheetOpen: Boolean = false,
    val pendingDeleteRate: ExchangeRate? = null,
    val snackbarMessage: String? = null
)
