package com.walletq.core.model

import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.math.RoundingMode

enum class SavingsGoalStatus(val displayName: String) {
    ACTIVE("Active"),
    COMPLETED("Completed"),
    PAUSED("Paused"),
    ARCHIVED("Archived")
}

enum class SavingsGoalEntryType(val displayName: String) {
    CONTRIBUTION("Contribution"),
    WITHDRAWAL("Withdrawal")
}

@Serializable
data class SavingsGoal(
    val id: String,
    val profileId: String,
    val name: String,
    val targetAmount: Money,
    val targetLocalDate: String? = null,
    val description: String? = null,
    val linkedAccountId: String? = null,
    val status: SavingsGoalStatus = SavingsGoalStatus.ACTIVE,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Serializable
data class SavingsGoalEntry(
    val id: String,
    val goalId: String,
    val profileId: String,
    val entryType: SavingsGoalEntryType,
    val amount: Money,
    val sourceAmount: Money? = null,
    @Serializable(with = BigDecimalSerializer::class)
    val appliedExchangeRate: BigDecimal? = null,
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

data class SavingsGoalProgress(
    val goal: SavingsGoal,
    val currentSavedMinorUnits: Long,
    val remainingMinorUnits: Long,
    val rawPercentage: BigDecimal,
    val clampedPercentage: Float,
    val totalContributionsMinorUnits: Long,
    val totalWithdrawalsMinorUnits: Long
) {
    val isTargetReached: Boolean
        get() = currentSavedMinorUnits >= goal.targetAmount.minorUnits
}

object SavingsGoalEngine {

    fun calculateProgress(
        goal: SavingsGoal,
        entries: List<SavingsGoalEntry>
    ): SavingsGoalProgress {
        var totalContrib = 0L
        var totalWithdraw = 0L

        for (entry in entries) {
            if (entry.isReversed) continue
            require(entry.amount.currency.code == goal.targetAmount.currency.code) {
                "Entry currency '${entry.amount.currency.code}' does not match goal currency '${goal.targetAmount.currency.code}'."
            }
            when (entry.entryType) {
                SavingsGoalEntryType.CONTRIBUTION -> {
                    totalContrib = Math.addExact(totalContrib, entry.amount.minorUnits)
                }
                SavingsGoalEntryType.WITHDRAWAL -> {
                    totalWithdraw = Math.addExact(totalWithdraw, entry.amount.minorUnits)
                }
            }
        }

        val currentSaved = Math.subtractExact(totalContrib, totalWithdraw).coerceAtLeast(0L)
        val target = goal.targetAmount.minorUnits
        val remaining = Math.subtractExact(target, currentSaved).coerceAtLeast(0L)

        val rawPercent = if (target <= 0L) {
            BigDecimal.ZERO
        } else {
            BigDecimal.valueOf(currentSaved)
                .multiply(BigDecimal(100))
                .divide(BigDecimal.valueOf(target), 2, RoundingMode.HALF_EVEN)
        }
        val clamped = (rawPercent.toDouble() / 100.0).toFloat().coerceIn(0f, 1f)

        return SavingsGoalProgress(
            goal = goal,
            currentSavedMinorUnits = currentSaved,
            remainingMinorUnits = remaining,
            rawPercentage = rawPercent,
            clampedPercentage = clamped,
            totalContributionsMinorUnits = totalContrib,
            totalWithdrawalsMinorUnits = totalWithdraw
        )
    }

    /**
     * Derives the non-paused, non-archived status automatically from saved vs target amount.
     */
    fun resolveStatusAfterBalanceChange(
        currentStatus: SavingsGoalStatus,
        currentSavedMinorUnits: Long,
        targetMinorUnits: Long
    ): SavingsGoalStatus {
        return when (currentStatus) {
            SavingsGoalStatus.PAUSED, SavingsGoalStatus.ARCHIVED -> currentStatus
            SavingsGoalStatus.ACTIVE, SavingsGoalStatus.COMPLETED -> {
                if (currentSavedMinorUnits >= targetMinorUnits && targetMinorUnits > 0L) {
                    SavingsGoalStatus.COMPLETED
                } else {
                    SavingsGoalStatus.ACTIVE
                }
            }
        }
    }
}
