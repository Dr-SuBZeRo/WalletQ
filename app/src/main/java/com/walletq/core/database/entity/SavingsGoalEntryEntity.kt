package com.walletq.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.walletq.core.model.SavingsGoalEntryType

@Entity(
    tableName = "savings_goal_entries",
    foreignKeys = [
        ForeignKey(
            entity = SavingsGoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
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
            entity = CurrencyEntity::class,
            parentColumns = ["code"],
            childColumns = ["sourceCurrencyCode"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedTransactionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["goalId"]),
        Index(value = ["profileId"]),
        Index(value = ["currencyCode"]),
        Index(value = ["sourceCurrencyCode"]),
        Index(value = ["linkedAccountId"]),
        Index(value = ["linkedTransactionId"]),
        Index(value = ["entryDateEpochMs"])
    ]
)
data class SavingsGoalEntryEntity(
    @PrimaryKey
    val id: String,
    val goalId: String,
    val profileId: String,
    val entryType: SavingsGoalEntryType,
    val amountMinorUnits: Long,
    val currencyCode: String,
    val sourceAmountMinorUnits: Long? = null,
    val sourceCurrencyCode: String? = null,
    val appliedExchangeRate: String? = null,
    val entryDateEpochMs: Long,
    val description: String? = null,
    val notes: String? = null,
    val linkedAccountId: String? = null,
    val linkedTransactionId: String? = null,
    val isReversed: Boolean = false,
    val reversalOfEntryId: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
