package com.walletq.core.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.walletq.MainActivity
import com.walletq.R
import com.walletq.core.database.dao.PlannedPaymentDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.repository.PlannedPaymentRepository
import com.walletq.core.model.PlannedOccurrenceStatus
import com.walletq.core.model.PlannedScheduleStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PlannedPaymentWorkerEntryPoint {
    fun plannedPaymentDao(): PlannedPaymentDao
    fun plannedPaymentRepository(): PlannedPaymentRepository
}

class PlannedPaymentReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val occurrenceId = inputData.getString(KEY_OCCURRENCE_ID) ?: return Result.success()
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            PlannedPaymentWorkerEntryPoint::class.java
        )
        val dao = entryPoint.plannedPaymentDao()
        val occurrenceEntity = dao.getOccurrenceById(occurrenceId) ?: return Result.success()
        val planEntity = dao.getPlannedPaymentById(occurrenceEntity.plannedPaymentId) ?: return Result.success()

        if (!planEntity.reminderEnabled ||
            planEntity.scheduleStatus != PlannedScheduleStatus.ACTIVE ||
            occurrenceEntity.status != PlannedOccurrenceStatus.PENDING
        ) {
            return Result.success()
        }

        if (!canPostNotifications(applicationContext)) {
            return Result.success()
        }

        ensureNotificationChannel(applicationContext)

        val occurrence = occurrenceEntity.toDomain()
        val today = LocalDate.now()
        val dueDate = LocalDate.parse(occurrence.dueLocalDate)
        val isOverdue = dueDate.isBefore(today)
        if (isOverdue && !planEntity.remindWhenOverdue) {
            return Result.success()
        }

        val title = if (isOverdue) {
            "Overdue Planned Payment: ${occurrence.description}"
        } else {
            "Upcoming Planned Payment: ${occurrence.description}"
        }
        val contentText = "${occurrence.amount.format()} • Due ${occurrence.dueLocalDate}"

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PLANNED_OCCURRENCE_ID, occurrence.id)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            occurrence.id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            try {
                NotificationManagerCompat.from(applicationContext)
                    .notify(occurrence.id.hashCode(), notification)
            } catch (_: SecurityException) {
                // Permission revoked concurrently; in-app due/overdue list remains available.
            }
        }

        return Result.success()
    }

    companion object {
        const val KEY_OCCURRENCE_ID = "occurrence_id"
        const val EXTRA_PLANNED_OCCURRENCE_ID = "extra_planned_occurrence_id"
        const val CHANNEL_ID = "walletq_planned_payments"

        fun canPostNotifications(context: Context): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            }
            return true
        }

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Planned Payment Reminders",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Local reminders for upcoming and overdue planned payments."
                    }
                    manager.createNotificationChannel(channel)
                }
            }
        }
    }
}

class PlannedPaymentDailySyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            PlannedPaymentWorkerEntryPoint::class.java
        )
        val repo = entryPoint.plannedPaymentRepository()
        repo.generatePendingOccurrences()
        repo.rescheduleAllActiveReminders()
        return Result.success()
    }
}
