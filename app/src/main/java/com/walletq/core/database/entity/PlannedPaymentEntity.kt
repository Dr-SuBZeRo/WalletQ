package com.walletq.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.TransactionType

@Entity(
    tableName = "planned_payments",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["currencyCode"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAccountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["destinationAccountId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["destinationCurrencyCode"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["profileId"]),
        Index(value = ["currencyCode"]),
        Index(value = ["sourceAccountId"]),
        Index(value = ["destinationAccountId"]),
        Index(value = ["categoryId"]),
        Index(value = ["destinationCurrencyCode"]),
        Index(value = ["scheduleStatus"]),
        Index(value = ["nextDueLocalDate"])
    ]
)
data class PlannedPaymentEntity(
    @PrimaryKey
    val id: String,
    val profileId: String,
    val transactionType: TransactionType,
    val amountMinorUnits: Long,
    val currencyCode: String,
    val sourceAccountId: String,
    val destinationAccountId: String? = null,
    val categoryId: String? = null,
    val destinationAmountMinorUnits: Long? = null,
    val destinationCurrencyCode: String? = null,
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
