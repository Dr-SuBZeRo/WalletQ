package com.walletq.feature.currency

import com.walletq.core.database.repository.ExchangeRateRepository
import com.walletq.core.model.ExchangeRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
class ExchangeRatesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class FakeExchangeRateRepository : ExchangeRateRepository {
        val ratesFlow = MutableStateFlow<List<ExchangeRate>>(emptyList())

        override fun observeAllRates(): Flow<List<ExchangeRate>> = ratesFlow
        override fun observeRateHistory(baseCode: String, targetCode: String): Flow<List<ExchangeRate>> =
            ratesFlow.map { it.filter { r -> r.baseCurrencyCode == baseCode && r.targetCurrencyCode == targetCode } }

        override suspend fun getEffectiveRate(baseCode: String, targetCode: String, asOfEpochMs: Long): ExchangeRate? =
            ExchangeRate.selectEffectiveRate(ratesFlow.value, baseCode, targetCode, asOfEpochMs)

        override suspend fun saveManualRate(
            id: String?,
            baseCode: String,
            targetCode: String,
            rateInput: String,
            effectiveDateEpochMs: Long
        ): Result<ExchangeRate> = runCatching {
            val rate = ExchangeRate.parseRateInput(rateInput).getOrThrow()
            val resolvedId = id ?: "rate-${ratesFlow.value.size + 1}"
            val saved = ExchangeRate(resolvedId, baseCode, targetCode, rate, effectiveDateEpochMs)
            ratesFlow.value = (ratesFlow.value.filterNot { it.id == resolvedId } + saved)
                .sortedByDescending { it.timestampEpochMs }
            saved
        }

        override suspend fun deleteRate(id: String): Result<Unit> {
            ratesFlow.value = ratesFlow.value.filterNot { it.id == id }
            return Result.success(Unit)
        }
    }

    private lateinit var repository: FakeExchangeRateRepository
    private lateinit var viewModel: ExchangeRatesViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeExchangeRateRepository()
        viewModel = ExchangeRatesViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun temporalStatusBadges_distinguishCurrentHistoricalAndScheduled() = runTest {
        val now = System.currentTimeMillis()
        repository.ratesFlow.value = listOf(
            ExchangeRate("r-future", "USD", "INR", BigDecimal("86.00"), now + 86_400_000L),
            ExchangeRate("r-current", "USD", "INR", BigDecimal("84.00"), now - 10_000L),
            ExchangeRate("r-old", "USD", "INR", BigDecimal("82.00"), now - 86_400_000L)
        )

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        val byId = viewModel.uiState.value.rates.associateBy { it.rate.id }
        assertEquals(ExchangeRateTemporalStatus.SCHEDULED, byId["r-future"]?.status)
        assertEquals(ExchangeRateTemporalStatus.CURRENT, byId["r-current"]?.status)
        assertEquals(ExchangeRateTemporalStatus.HISTORICAL, byId["r-old"]?.status)

        job.cancel()
    }

    @Test
    fun formValidationAndCrud_addEditAndDeleteWorkSafely() = runTest {
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect()
        }

        viewModel.openAddRateSheet()
        assertTrue(viewModel.uiState.value.isFormSheetOpen)

        // Reject same currency
        viewModel.onBaseCurrencySelected("INR")
        viewModel.onTargetCurrencySelected("INR")
        viewModel.onRateInputChanged("1.0")
        viewModel.submitRateForm()
        assertNotNull(viewModel.formState.value.validationError)

        // Valid USD -> INR
        viewModel.onBaseCurrencySelected("USD")
        viewModel.onTargetCurrencySelected("INR")
        viewModel.onRateInputChanged("83.50")
        viewModel.submitRateForm()
        assertNull(viewModel.formState.value.validationError)
        assertFalse(viewModel.uiState.value.isFormSheetOpen)
        assertEquals(1, viewModel.uiState.value.rates.size)

        // Delete with confirmation
        val saved = viewModel.uiState.value.rates.first().rate
        viewModel.requestDeleteRate(saved)
        assertNotNull(viewModel.uiState.value.pendingDeleteRate)
        viewModel.confirmDeleteRate()
        assertNull(viewModel.uiState.value.pendingDeleteRate)
        assertTrue(viewModel.uiState.value.rates.isEmpty())

        job.cancel()
    }
}
