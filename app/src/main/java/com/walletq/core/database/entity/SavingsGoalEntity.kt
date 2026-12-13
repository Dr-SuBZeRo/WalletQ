package com.walletq.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.walletq.core.model.SavingsGoalStatus

@Entity(
    tableName = "savings_goals",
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
            childColumns = ["linkedAccountId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["profileId"]),
        Index(value = ["currencyCode"]),
        Index(value = ["linkedAccountId"]),
        Index(value = ["status"])
    ]
)
data class SavingsGoalEntity(
    @PrimaryKey
    val id: String,
    val profileId: String,
    val name: String,
    val targetAmountMinorUnits: Long,
    val currencyCode: String,
    val targetLocalDate: String? = null,
    val description: String? = null,
    val linkedAccountId: String? = null,
    val status: SavingsGoalStatus = SavingsGoalStatus.ACTIVE,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)
