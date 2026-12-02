package com.walletq.core.database.repository

import com.walletq.core.database.TransactionRunner
import com.walletq.core.database.dao.CurrencyDao
import com.walletq.core.database.dao.ExchangeRateDao
import com.walletq.core.database.entity.ExchangeRateEntity
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExchangeRateRepositoryImpl @Inject constructor(
    private val transactionRunner: TransactionRunner,
    private val exchangeRateDao: ExchangeRateDao,
    private val currencyDao: CurrencyDao
) : ExchangeRateRepository {

    override fun observeAllRates(): Flow<List<ExchangeRate>> {
        return exchangeRateDao.getAllRatesFlow().map { list ->
            list.map { it.toDomain() }
        }
    }

    override fun observeRateHistory(baseCode: String, targetCode: String): Flow<List<ExchangeRate>> {
        return exchangeRateDao.getRateHistoryFlow(baseCode, targetCode).map { list ->
            list.map { it.toDomain() }
        }
    }

    override suspend fun getEffectiveRate(
        baseCode: String,
        targetCode: String,
        asOfEpochMs: Long
    ): ExchangeRate? {
        return exchangeRateDao.getEffectiveRate(baseCode, targetCode, asOfEpochMs)?.toDomain()
    }

    override suspend fun saveManualRate(
        id: String?,
        baseCode: String,
        targetCode: String,
        rateInput: String,
        effectiveDateEpochMs: Long
    ): Result<ExchangeRate> = runCatching {
        val normalizedBase = baseCode.trim().uppercase()
        val normalizedTarget = targetCode.trim().uppercase()
        require(normalizedBase != normalizedTarget) {
            "Base and target currencies must be different."
        }
        require(Currency.SUPPORTED_CURRENCIES.any { it.code == normalizedBase }) {
            "Unsupported base currency: $normalizedBase"
        }
        require(Currency.SUPPORTED_CURRENCIES.any { it.code == normalizedTarget }) {
            "Unsupported target currency: $normalizedTarget"
        }
        require(effectiveDateEpochMs > 0L) {
            "Effective date must be valid."
        }

        val parsedRate = ExchangeRate.parseRateInput(rateInput).getOrThrow()

        transactionRunner {
            currencyDao.getByCode(normalizedBase)
                ?: throw IllegalArgumentException("Base currency '$normalizedBase' is not configured.")
            currencyDao.getByCode(normalizedTarget)
                ?: throw IllegalArgumentException("Target currency '$normalizedTarget' is not configured.")

            val resolvedId = id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val domain = ExchangeRate(
                id = resolvedId,
                baseCurrencyCode = normalizedBase,
                targetCurrencyCode = normalizedTarget,
                rate = parsedRate,
                timestampEpochMs = effectiveDateEpochMs
            )
            exchangeRateDao.insert(domain.toEntity())
            domain
        }
    }

    override suspend fun deleteRate(id: String): Result<Unit> = runCatching {
        transactionRunner {
            val existing = exchangeRateDao.getById(id)
                ?: throw IllegalArgumentException("Exchange rate '$id' does not exist.")
            exchangeRateDao.deleteById(existing.id)
        }
    }

    private fun ExchangeRateEntity.toDomain(): ExchangeRate = ExchangeRate(
        id = id,
        baseCurrencyCode = baseCurrencyCode,
        targetCurrencyCode = targetCurrencyCode,
        rate = BigDecimal(rate),
        timestampEpochMs = timestampEpochMs
    )

    private fun ExchangeRate.toEntity(): ExchangeRateEntity = ExchangeRateEntity(
        id = id,
        baseCurrencyCode = baseCurrencyCode,
        targetCurrencyCode = targetCurrencyCode,
        rate = rate.toPlainString(),
        timestampEpochMs = timestampEpochMs
    )
}
