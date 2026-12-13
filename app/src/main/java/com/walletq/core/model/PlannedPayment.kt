package com.walletq.core.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

enum class RecurrenceFrequency(val displayName: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly")
}

enum class PlannedScheduleStatus {
    ACTIVE,
    PAUSED,
    COMPLETED,
    CANCELLED
}

enum class PlannedOccurrenceStatus {
    PENDING,
    PAID,
    SKIPPED,
    CANCELLED
}

enum class PlannedOccurrenceDisplayState(val label: String) {
    UPCOMING("Upcoming"),
    DUE("Due Today"),
    OVERDUE("Overdue"),
    PAID("Paid"),
    SKIPPED("Skipped"),
    CANCELLED("Cancelled")
}

@Serializable
data class PlannedPayment(
    val id: String,
    val profileId: String,
    val transactionType: TransactionType,
    val amount: Money,
    val sourceAccountId: String,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val destinationAmount: Money? = null,
    val exchangeRate: String? = null,
    val description: String,
    val notes: String? = null,
    val isRecurring: Boolean,
    val startLocalDate: String,
    val endLocalDate: String? = null,
    val recurrenceFrequency: RecurrenceFrequency? = null,
    val recurrenceInterval: Int = 1,
    val anchorDayOfMonth: Int? = null,
    val nextDueLocalDate: String? = null,
    val reminderEnabled: Boolean = false,
    val reminderDaysBefore: Int = 1,
    val remindWhenOverdue: Boolean = false,
    val scheduleStatus: PlannedScheduleStatus = PlannedScheduleStatus.ACTIVE,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class PlannedPaymentOccurrence(
    val id: String,
    val plannedPaymentId: String,
    val profileId: String,
    val sequenceNumber: Int,
    val dueLocalDate: String,
    val amount: Money,
    val sourceAccountId: String,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val destinationAmount: Money? = null,
    val exchangeRate: String? = null,
    val description: String,
    val notes: String? = null,
    val status: PlannedOccurrenceStatus = PlannedOccurrenceStatus.PENDING,
    val linkedTransactionId: String? = null,
    val paidAtEpochMs: Long? = null,
    val skippedAtEpochMs: Long? = null,
    val cancelledAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
) {
    fun displayState(today: LocalDate = LocalDate.now()): PlannedOccurrenceDisplayState {
        return when (status) {
            PlannedOccurrenceStatus.PAID -> PlannedOccurrenceDisplayState.PAID
            PlannedOccurrenceStatus.SKIPPED -> PlannedOccurrenceDisplayState.SKIPPED
            PlannedOccurrenceStatus.CANCELLED -> PlannedOccurrenceDisplayState.CANCELLED
            PlannedOccurrenceStatus.PENDING -> {
                val due = LocalDate.parse(dueLocalDate)
                when {
                    due.isBefore(today) -> PlannedOccurrenceDisplayState.OVERDUE
                    due.isEqual(today) -> PlannedOccurrenceDisplayState.DUE
                    else -> PlannedOccurrenceDisplayState.UPCOMING
                }
            }
        }
    }
}

/**
 * Deterministic java.time local-calendar recurrence calculator.
 * Avoids cumulative drift by computing each sequence index from the original anchor date
 * and clamping monthly/yearly dates to the last valid day of the target month.
 */
object RecurrenceScheduleEngine {

    const val MAX_CATCHUP_OCCURRENCES = 24

    fun computeOccurrenceDate(
        startDate: LocalDate,
        frequency: RecurrenceFrequency,
        interval: Int,
        sequenceNumber: Int,
        anchorDayOfMonth: Int = startDate.dayOfMonth
    ): LocalDate {
        require(interval >= 1) { "Recurrence interval must be at least 1." }
        require(sequenceNumber >= 0) { "Sequence number must be non-negative." }
        if (sequenceNumber == 0) return startDate

        val steps = sequenceNumber.toLong() * interval.toLong()
        return when (frequency) {
            RecurrenceFrequency.DAILY -> startDate.plusDays(steps)
            RecurrenceFrequency.WEEKLY -> startDate.plusWeeks(steps)
            RecurrenceFrequency.MONTHLY -> {
                val targetMonth = YearMonth.from(startDate).plusMonths(steps)
                val clampedDay = anchorDayOfMonth.coerceIn(1, targetMonth.lengthOfMonth())
                targetMonth.atDay(clampedDay)
            }
            RecurrenceFrequency.YEARLY -> {
                val targetYearMonth = YearMonth.of(startDate.year, startDate.month).plusYears(steps)
                val clampedDay = anchorDayOfMonth.coerceIn(1, targetYearMonth.lengthOfMonth())
                targetYearMonth.atDay(clampedDay)
            }
        }
    }

    /**
     * Generates a bounded list of (sequenceNumber, dueDate) pairs starting from [nextSequence]
     * up to [horizonDate] (inclusive) and respecting [endDate] if present.
     */
    fun generateDueDates(
        startDate: LocalDate,
        endDate: LocalDate?,
        frequency: RecurrenceFrequency,
        interval: Int,
        nextSequence: Int,
        horizonDate: LocalDate,
        anchorDayOfMonth: Int = startDate.dayOfMonth,
        maxBatchSize: Int = MAX_CATCHUP_OCCURRENCES
    ): List<Pair<Int, LocalDate>> {
        val result = mutableListOf<Pair<Int, LocalDate>>()
        var seq = nextSequence
        while (result.size < maxBatchSize) {
            val candidate = computeOccurrenceDate(
                startDate = startDate,
                frequency = frequency,
                interval = interval,
                sequenceNumber = seq,
                anchorDayOfMonth = anchorDayOfMonth
            )
            if (endDate != null && candidate.isAfter(endDate)) break
            if (candidate.isAfter(horizonDate)) break
            result.add(seq to candidate)
            seq++
        }
        return result
    }
}
