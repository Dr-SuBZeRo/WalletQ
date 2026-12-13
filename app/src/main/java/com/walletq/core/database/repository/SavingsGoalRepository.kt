package com.walletq.core.database.repository

import com.walletq.core.model.SavingsGoal
import com.walletq.core.model.SavingsGoalEntry
import com.walletq.core.model.SavingsGoalEntryType
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.time.LocalDate

interface SavingsGoalRepository {
    fun observeGoalsForProfile(profileId: String): Flow<List<SavingsGoal>>
    fun observeEntriesForGoal(goalId: String): Flow<List<SavingsGoalEntry>>
    fun observeEntriesForProfile(profileId: String): Flow<List<SavingsGoalEntry>>

    suspend fun createGoal(
        profileId: String,
        name: String,
        targetAmountMinorUnits: Long,
        currencyCode: String,
        targetLocalDate: LocalDate? = null,
        description: String? = null,
        linkedAccountId: String? = null
    ): Result<SavingsGoal>

    suspend fun updateGoal(
        goalId: String,
        profileId: String,
        name: String,
        targetAmountMinorUnits: Long,
        targetLocalDate: LocalDate? = null,
        description: String? = null,
        linkedAccountId: String? = null
    ): Result<SavingsGoal>

    suspend fun pauseGoal(goalId: String, profileId: String): Result<Unit>
    suspend fun resumeGoal(goalId: String, profileId: String): Result<Unit>
    suspend fun archiveGoal(goalId: String, profileId: String): Result<Unit>
    suspend fun unarchiveGoal(goalId: String, profileId: String): Result<Unit>

    suspend fun recordEntry(
        goalId: String,
        profileId: String,
        entryType: SavingsGoalEntryType,
        amountMinorUnits: Long,
        entryDateEpochMs: Long,
        description: String? = null,
        notes: String? = null,
        linkedAccountId: String? = null,
        linkedTransactionId: String? = null,
        sourceAmountMinorUnits: Long? = null,
        sourceCurrencyCode: String? = null,
        appliedExchangeRate: BigDecimal? = null,
        createTransferFromAccountId: String? = null,
        createTransferToAccountId: String? = null
    ): Result<SavingsGoalEntry>

    suspend fun reverseEntry(entryId: String, profileId: String): Result<Unit>
}
