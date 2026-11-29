package com.walletq.core.demo

import kotlinx.coroutines.flow.Flow

data class DemoDataStatus(
    val isAvailable: Boolean = false,
    val isLoaded: Boolean = false,
    val isDemoProfileActive: Boolean = false,
    val accountCount: Int = 0,
    val transactionCount: Int = 0,
    val budgetCount: Int = 0
)

data class DemoDataOperationResult(
    val message: String,
    val status: DemoDataStatus
)

interface DemoDataManager {
    val isDemoModeAvailable: Boolean
    val statusFlow: Flow<DemoDataStatus>

    suspend fun getStatus(): DemoDataStatus
    suspend fun loadDemoData(): Result<DemoDataOperationResult>
    suspend fun resetDemoData(): Result<DemoDataOperationResult>
    suspend fun removeDemoData(): Result<DemoDataOperationResult>
}
