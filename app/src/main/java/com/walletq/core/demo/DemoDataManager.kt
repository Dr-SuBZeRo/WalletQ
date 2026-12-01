package com.walletq.core.demo

import kotlinx.coroutines.flow.Flow

data class DemoProfileStatus(
    val profileId: String,
    val name: String,
    val profileTypeLabel: String,
    val isLoaded: Boolean = false,
    val isActive: Boolean = false,
    val accountCount: Int = 0,
    val transactionCount: Int = 0,
    val budgetCount: Int = 0
)

data class DemoDataStatus(
    val isAvailable: Boolean = false,
    val isLoaded: Boolean = false,
    val allLoaded: Boolean = false,
    val isDemoProfileActive: Boolean = false,
    val loadedProfileCount: Int = 0,
    val totalProfileCount: Int = 0,
    val accountCount: Int = 0,
    val transactionCount: Int = 0,
    val budgetCount: Int = 0,
    val profiles: List<DemoProfileStatus> = emptyList()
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
    suspend fun loadDemoProfile(profileId: String): Result<DemoDataOperationResult>
    suspend fun resetDemoProfile(profileId: String): Result<DemoDataOperationResult>
    suspend fun switchToDemoProfile(profileId: String): Result<Unit>
}
