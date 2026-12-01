package com.walletq.core.demo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NoOpDemoDataManager @Inject constructor() : DemoDataManager {

    override val isDemoModeAvailable: Boolean = false

    override val statusFlow: Flow<DemoDataStatus> = flowOf(DemoDataStatus(isAvailable = false))

    override suspend fun getStatus(): DemoDataStatus = DemoDataStatus(isAvailable = false)

    override suspend fun loadDemoData(): Result<DemoDataOperationResult> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))

    override suspend fun resetDemoData(): Result<DemoDataOperationResult> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))

    override suspend fun removeDemoData(): Result<DemoDataOperationResult> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))

    override suspend fun loadDemoProfile(profileId: String): Result<DemoDataOperationResult> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))

    override suspend fun resetDemoProfile(profileId: String): Result<DemoDataOperationResult> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))

    override suspend fun switchToDemoProfile(profileId: String): Result<Unit> =
        Result.failure(UnsupportedOperationException("Demo data is not available in release builds."))
}
