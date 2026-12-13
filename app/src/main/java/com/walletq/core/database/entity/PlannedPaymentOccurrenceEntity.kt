package com.walletq.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.walletq.core.model.PlannedOccurrenceStatus

@Entity(
    tableName = "planned_payment_occurrences",
    foreignKeys = [
        ForeignKey(
            entity = PlannedPaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["plannedPaymentId"],
            onDelete = ForeignKey.CASCADE
        ),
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
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedTransactionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["plannedPaymentId", "sequenceNumber"], unique = true),
        Index(value = ["profileId"]),
        Index(value = ["currencyCode"]),
        Index(value = ["sourceAccountId"]),
        Index(value = ["destinationAccountId"]),
        Index(value = ["categoryId"]),
        Index(value = ["destinationCurrencyCode"]),
        Index(value = ["linkedTransactionId"], unique = true),
        Index(value = ["status"]),
        Index(value = ["dueLocalDate"])
    ]
)
data class PlannedPaymentOccurrenceEntity(
    @PrimaryKey
    val id: String,
    val plannedPaymentId: String,
    val profileId: String,
    val sequenceNumber: Int,
    val dueLocalDate: String,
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
    val status: PlannedOccurrenceStatus = PlannedOccurrenceStatus.PENDING,
    val linkedTransactionId: String? = null,
    val paidAtEpochMs: Long? = null,
    val skippedAtEpochMs: Long? = null,
    val cancelledAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
