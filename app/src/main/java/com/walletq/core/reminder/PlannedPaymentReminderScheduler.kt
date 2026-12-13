package com.walletq.core.reminder

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.PlannedScheduleStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface PlannedPaymentReminderScheduler {
    fun scheduleReminderForOccurrence(
        plan: PlannedPayment,
        occurrence: PlannedPaymentOccurrence,
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    )

    fun cancelReminderForOccurrence(occurrenceId: String)
    fun ensureDailySyncScheduled()
}

object ReminderTriggerCalculator {
    private val DEFAULT_REMINDER_TIME: LocalTime = LocalTime.of(9, 0)

    fun computeTriggerEpochMs(
        plan: PlannedPayment,
        occurrence: PlannedPaymentOccurrence,
        nowEpochMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!plan.reminderEnabled) return null
        if (plan.scheduleStatus != PlannedScheduleStatus.ACTIVE) return null
        if (occurrence.status != PlannedOccurrenceStatus.PENDING) return null

        val dueDate = LocalDate.parse(occurrence.dueLocalDate)
        val today = java.time.Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        val preReminderDate = dueDate.minusDays(plan.reminderDaysBefore.coerceAtLeast(0).toLong())

        return when {
            !today.isAfter(preReminderDate) -> {
                val targetMs = preReminderDate.atTime(DEFAULT_REMINDER_TIME).atZone(zoneId).toInstant().toEpochMilli()
                maxOf(nowEpochMs, targetMs)
            }
            !today.isAfter(dueDate) -> {
                val dueMs = dueDate.atTime(DEFAULT_REMINDER_TIME).atZone(zoneId).toInstant().toEpochMilli()
                maxOf(nowEpochMs, dueMs)
            }
            plan.remindWhenOverdue -> nowEpochMs
            else -> null
        }
    }
}

@Singleton
class WorkManagerPlannedPaymentReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) : PlannedPaymentReminderScheduler {

    override fun scheduleReminderForOccurrence(
        plan: PlannedPayment,
        occurrence: PlannedPaymentOccurrence,
        nowEpochMs: Long,
        zoneId: ZoneId
    ) {
        val triggerMs = ReminderTriggerCalculator.computeTriggerEpochMs(
            plan = plan,
            occurrence = occurrence,
            nowEpochMs = nowEpochMs,
            zoneId = zoneId
        )
        if (triggerMs == null) {
            cancelReminderForOccurrence(occurrence.id)
            return
        }

        val delayMs = (triggerMs - nowEpochMs).coerceAtLeast(0L)
        val input = Data.Builder()
            .putString(PlannedPaymentReminderWorker.KEY_OCCURRENCE_ID, occurrence.id)
            .build()

        val request = OneTimeWorkRequestBuilder<PlannedPaymentReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(input)
            .addTag(TAG_REMINDER)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(occurrence.id),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    override fun cancelReminderForOccurrence(occurrenceId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(occurrenceId))
    }

    override fun ensureDailySyncScheduled() {
        val request = PeriodicWorkRequestBuilder<PlannedPaymentDailySyncWorker>(24, TimeUnit.HOURS)
            .addTag(TAG_DAILY_SYNC)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_DAILY_SYNC,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    companion object {
        private const val TAG_REMINDER = "walletq_planned_reminder"
        private const val TAG_DAILY_SYNC = "walletq_planned_daily_sync"
        private const val UNIQUE_DAILY_SYNC = "walletq_planned_payment_daily_sync"

        fun uniqueWorkName(occurrenceId: String): String = "planned_reminder_$occurrenceId"
    }
}
