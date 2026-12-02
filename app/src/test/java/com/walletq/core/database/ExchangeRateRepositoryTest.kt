package com.walletq.core.database

import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.entity.CurrencyEntity
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.database.repository.ExchangeRateRepositoryImpl
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class ExchangeRateRepositoryTest {

    private class FakeExchangeRateDao : ExchangeRateDao {
        val rates = MutableStateFlow<Map<String, ExchangeRateEntity>>(emptyMap())

        override suspend fun insert(rate: ExchangeRateEntity) {
            rates.value = rates.value + (rate.id to rate)
        }

        override suspend fun insertAll(rates: List<ExchangeRateEntity>) {
            this.rates.value = this.rates.value + rates.associateBy { it.id }
        }

        override suspend fun getLatestRate(baseCode: String, targetCode: String): ExchangeRateEntity? =
            rates.value.values
                .filter { it.baseCurrencyCode == baseCode && it.targetCurrencyCode == targetCode }
                .maxByOrNull { it.timestampEpochMs }

        override suspend fun getById(id: String): ExchangeRateEntity? = rates.value[id]

        override suspend fun getEffectiveRate(baseCode: String, targetCode: String, asOfEpochMs: Long): ExchangeRateEntity? =
            rates.value.values
                .filter {
                    it.baseCurrencyCode == baseCode &&
                        it.targetCurrencyCode == targetCode &&
                        it.timestampEpochMs <= asOfEpochMs
                }
                .maxByOrNull { it.timestampEpochMs }

        override suspend fun deleteById(id: String) {
            rates.value = rates.value - id
        }

        override fun getRateHistoryFlow(baseCode: String, targetCode: String): Flow<List<ExchangeRateEntity>> =
            rates.map { map ->
                map.values
                    .filter { it.baseCurrencyCode == baseCode && it.targetCurrencyCode == targetCode }
                    .sortedByDescending { it.timestampEpochMs }
            }

        override fun getAllRatesFlow(): Flow<List<ExchangeRateEntity>> =
            rates.map { map -> map.values.sortedByDescending { it.timestampEpochMs } }
    }

    private class FakeCurrencyDao : CurrencyDao {
        override suspend fun insertAll(currencies: List<CurrencyEntity>) {}
        override suspend fun insert(currency: CurrencyEntity) {}
        override fun getAllCurrenciesFlow(): Flow<List<CurrencyEntity>> = flowOf(emptyList())
        override suspend fun getByCode(code: String): CurrencyEntity? =
            Currency.SUPPORTED_CURRENCIES.find { it.code == code }?.let {
                CurrencyEntity(it.code, it.displayName, it.symbol, it.decimalPlaces, it.code == "INR")
            }
        override fun getDefaultReportingCurrencyFlow(): Flow<CurrencyEntity?> = flowOf(null)
    }

    private lateinit var repository: ExchangeRateRepositoryImpl

    @Before
    fun setup() {
        val runner = object : TransactionRunner {
            override suspend fun <T> invoke(block: suspend () -> T): T = block()
        }
        repository = ExchangeRateRepositoryImpl(
            transactionRunner = runner,
            exchangeRateDao = FakeExchangeRateDao(),
            currencyDao = FakeCurrencyDao()
        )
    }

    @Test
    fun saveEditAndDeleteManualRate_preservesDirectionAndLifecycle() = runTest {
        val created = repository.saveManualRate(
            baseCode = "USD",
            targetCode = "INR",
            rateInput = "83.50",
            effectiveDateEpochMs = 1_000_000L
        ).getOrThrow()

        assertEquals("USD", created.baseCurrencyCode)
        assertEquals("INR", created.targetCurrencyCode)
        assertEquals(0, BigDecimal("83.50").compareTo(created.rate))
        // Direction is never auto-inverted (INR -> USD remains unavailable)
        assertNull(repository.getEffectiveRate("INR", "USD", 2_000_000L))
        assertNotNull(repository.getEffectiveRate("USD", "INR", 2_000_000L))

        // Edit existing rate by ID
        val updated = repository.saveManualRate(
            id = created.id,
            baseCode = "USD",
            targetCode = "INR",
            rateInput = "84.25",
            effectiveDateEpochMs = 1_500_000L
        ).getOrThrow()
        assertEquals(created.id, updated.id)
        assertEquals(1, repository.observeAllRates().first().size)
        assertEquals(0, BigDecimal("84.25").compareTo(updated.rate))

        // Delete rate
        assertTrue(repository.deleteRate(created.id).isSuccess)
        assertTrue(repository.observeAllRates().first().isEmpty())
    }

    @Test
    fun saveManualRate_rejectsInvalidPairsAndRates() = runTest {
        assertTrue(repository.saveManualRate(null, "USD", "USD", "1.0", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "USD", "INR", "0", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "USD", "INR", "-83.5", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "USD", "INR", "", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "USD", "INR", "83,50", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "USD", "INR", "1.123456789", 1000L).isFailure)
        assertTrue(repository.saveManualRate(null, "XYZ", "INR", "10.0", 1000L).isFailure)
    }

    @Test
    fun historicalEffectiveDateSelection_neverAppliesFutureRates() = runTest {
        repository.saveManualRate(null, "USD", "INR", "80.00", 1_000L).getOrThrow()
        repository.saveManualRate(null, "USD", "INR", "85.00", 5_000L).getOrThrow()

        assertNull(repository.getEffectiveRate("USD", "INR", 500L))
        assertEquals(0, BigDecimal("80.00").compareTo(repository.getEffectiveRate("USD", "INR", 3_000L)!!.rate))
        assertEquals(0, BigDecimal("85.00").compareTo(repository.getEffectiveRate("USD", "INR", 5_000L)!!.rate))
    }

    @Test
    fun conversion_respectsHalfEvenRoundingPrecisionAndOverflow() {
        val usdToInr = ExchangeRate("r1", "USD", "INR", BigDecimal("1.005"), 1000L)
        // 10.00 USD * 1.005 = 10.050 -> 10.05 INR; test 1.00 USD * 2.005 -> 2.00 (HALF_EVEN rounds .005 to even .00)
        val halfEvenRate = ExchangeRate("r2", "USD", "INR", BigDecimal("2.005"), 1000L)
        val evenRounded = halfEvenRate.convert(Money(100L, Currency.USD), Currency.INR).getOrThrow()
        assertEquals(200L, evenRounded.minorUnits) // 2.00 INR

        // 3.00 USD * 2.005 = 6.015 -> rounds to even 6.02 INR
        val oddToEvenRounded = halfEvenRate.convert(Money(300L, Currency.USD), Currency.INR).getOrThrow()
        assertEquals(602L, oddToEvenRounded.minorUnits) // 6.02 INR

        // JPY 0 decimal precision: 1.00 USD * 150.5 = 150.5 JPY -> HALF_EVEN rounds to 150 JPY
        val usdToJpy = ExchangeRate("r3", "USD", "JPY", BigDecimal("150.5"), 1000L)
        val jpyConverted = usdToJpy.convert(Money(100L, Currency.USD), Currency.JPY).getOrThrow()
        assertEquals(150L, jpyConverted.minorUnits)

        // Overflow protection returns failure rather than crashing
        val hugeRate = ExchangeRate("r4", "USD", "INR", BigDecimal("1000000000000"), 1000L)
        assertTrue(hugeRate.convert(Money.fromMajorUnits(10_000_000L, Currency.USD), Currency.INR).isFailure)
    }
}
