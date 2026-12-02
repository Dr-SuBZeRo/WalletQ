package com.walletq.core.database.repository

import com.walletq.core.model.ExchangeRate
import kotlinx.coroutines.flow.Flow

interface ExchangeRateRepository {
    fun observeAllRates(): Flow<List<ExchangeRate>>
    fun observeRateHistory(baseCode: String, targetCode: String): Flow<List<ExchangeRate>>
    suspend fun getEffectiveRate(
        baseCode: String,
        targetCode: String,
        asOfEpochMs: Long = System.currentTimeMillis()
    ): ExchangeRate?
    suspend fun saveManualRate(
        id: String? = null,
        baseCode: String,
        targetCode: String,
        rateInput: String,
        effectiveDateEpochMs: Long
    ): Result<ExchangeRate>
    suspend fun deleteRate(id: String): Result<Unit>
}
