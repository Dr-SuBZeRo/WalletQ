package com.walletq.core.database.repository

import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface PlannedPaymentRepository {
    fun observePlannedPaymentsForProfile(profileId: String): Flow<List<PlannedPayment>>
    fun observeOccurrencesForProfile(profileId: String): Flow<List<PlannedPaymentOccurrence>>

    suspend fun createPlannedPayment(
        profileId: String,
        transactionType: TransactionType,
        amountMinorUnits: Long,
        currencyCode: String,
        sourceAccountId: String,
        destinationAccountId: String? = null,
        categoryId: String? = null,
        destinationAmountMinorUnits: Long? = null,
        exchangeRate: String? = null,
        description: String,
        notes: String? = null,
        isRecurring: Boolean,
        startLocalDate: LocalDate,
        endLocalDate: LocalDate? = null,
        recurrenceFrequency: RecurrenceFrequency? = null,
        recurrenceInterval: Int = 1,
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 1,
        remindWhenOverdue: Boolean = false
    ): Result<PlannedPayment>

    suspend fun updatePlannedPayment(
        plannedPaymentId: String,
        profileId: String,
        amountMinorUnits: Long,
        sourceAccountId: String,
        destinationAccountId: String? = null,
        categoryId: String? = null,
        destinationAmountMinorUnits: Long? = null,
        exchangeRate: String? = null,
        description: String,
        notes: String? = null,
        startLocalDate: LocalDate,
        endLocalDate: LocalDate? = null,
        recurrenceFrequency: RecurrenceFrequency? = null,
        recurrenceInterval: Int = 1,
        reminderEnabled: Boolean = false,
        reminderDaysBefore: Int = 1,
        remindWhenOverdue: Boolean = false
    ): Result<PlannedPayment>

    suspend fun pauseSchedule(plannedPaymentId: String, profileId: String): Result<Unit>
    suspend fun resumeSchedule(plannedPaymentId: String, profileId: String): Result<Unit>
    suspend fun cancelSchedule(plannedPaymentId: String, profileId: String): Result<Unit>

    suspend fun generatePendingOccurrences(
        today: LocalDate = LocalDate.now(),
        horizonDays: Long = 30
    ): Result<Int>

    suspend fun skipOccurrence(occurrenceId: String, profileId: String): Result<Unit>

    suspend fun markOccurrencePaidByCreatingTransaction(
        occurrenceId: String,
        profileId: String,
        amountMinorUnits: Long,
        sourceAccountId: String,
        destinationAccountId: String? = null,
        categoryId: String? = null,
        destinationAmountMinorUnits: Long? = null,
        exchangeRate: String? = null,
        description: String,
        notes: String? = null,
        transactionDateEpochMs: Long
    ): Result<Transaction>

    suspend fun markOccurrencePaidByLinkingTransaction(
        occurrenceId: String,
        profileId: String,
        transactionId: String
    ): Result<Unit>

    suspend fun rescheduleAllActiveReminders()
}
