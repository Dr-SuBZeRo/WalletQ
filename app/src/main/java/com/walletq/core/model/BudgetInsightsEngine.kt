package com.walletq.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Configurable percentage thresholds for in-app budget alerts.
 * Defaults: 50% (info), 75% (warning), 90% (high warning), 100% (exhausted), >100% (exceeded).
 */
data class BudgetAlertConfig(
    val infoThresholdPercent: Int = 50,
    val warningThresholdPercent: Int = 75,
    val highWarningThresholdPercent: Int = 90,
    val exhaustedThresholdPercent: Int = 100
) {
    fun isValid(): Boolean {
        return infoThresholdPercent in 1 until warningThresholdPercent &&
            warningThresholdPercent < highWarningThresholdPercent &&
            highWarningThresholdPercent < exhaustedThresholdPercent &&
            exhaustedThresholdPercent <= 100
    }
}

enum class BudgetAlertSeverity(val label: String) {
    INFO("Informational"),
    WARNING("Warning"),
    HIGH_WARNING("High Warning"),
    EXHAUSTED("Exhausted"),
    EXCEEDED("Exceeded")
}

data class BudgetAlert(
    val budgetId: String,
    val budgetName: String,
    val currency: Currency,
    val severity: BudgetAlertSeverity,
    val thresholdPercent: Int,
    val percentageConsumed: Int,
    val allocatedMinorUnits: Long,
    val actualSpendingMinorUnits: Long,
    val overBudgetMinorUnits: Long
)

enum class SpendingTrendDirection {
    UP,
    DOWN,
    FLAT
}

data class MonthlyBudgetComparisonPoint(
    val yearMonth: YearMonth,
    val isCurrentMonth: Boolean,
    val isCompletedMonth: Boolean,
    val hasBudget: Boolean,
    val budgetCount: Int,
    val allocatedMinorUnits: Long,
    val actualSpendingMinorUnits: Long,
    val remainingMinorUnits: Long,
    val overBudgetMinorUnits: Long,
    val percentageConsumed: Int
)

data class MultiMonthBudgetComparison(
    val currency: Currency,
    val points: List<MonthlyBudgetComparisonPoint>,
    val trendDeltaMinorUnits: Long,
    val trendDirection: SpendingTrendDirection
)

data class CategoryDrillDownData(
    val budget: Budget,
    val categoryId: String,
    val category: Category?,
    val summary: CategorySpendingSummary,
    val transactions: List<Transaction>
)

/**
 * Pure Kotlin domain engine for Phase 4B.2 Budget Insights:
 * - Multi-month budget comparisons (strictly single-currency, profile-scoped)
 * - Category-level drill-down & eligible transaction filtering
 * - Deterministic, deduplicated budget threshold alerts
 *
 * Uses checked integer minor-unit arithmetic and BigDecimal; never uses Float or Double.
 */
object BudgetInsightsEngine {

    fun buildMultiMonthComparison(
        budgets: List<Budget>,
        transactions: List<Transaction>,
        profileId: String,
        currency: Currency,
        currentMonth: YearMonth = YearMonth.now(),
        monthCount: Int = 6,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): MultiMonthBudgetComparison {
        val safeMonthCount = monthCount.coerceAtLeast(1)
        val scopedBudgets = budgets.filter {
            !it.isArchived &&
                it.profileId == profileId &&
                it.currency.code == currency.code
        }
        val scopedTransactions = transactions.filter {
            it.ownerProfileId == profileId &&
                it.amount.currency.code == currency.code
        }
        val reversalIds = scopedTransactions.mapNotNull { it.reversalTransactionId }.toSet()

        val months = ((safeMonthCount - 1) downTo 0).map { offset ->
            currentMonth.minusMonths(offset.toLong())
        }

        val points = months.map { ym ->
            val (monthStart, monthEnd) = BudgetCalculationEngine.monthBoundaries(ym, zoneId)
            val monthBudgets = scopedBudgets.filter { budget ->
                val budgetMonth = Instant.ofEpochMilli(budget.startDateEpochMs)
                    .atZone(zoneId)
                    .let { YearMonth.of(it.year, it.month) }
                budgetMonth == ym
            }

            if (monthBudgets.isNotEmpty()) {
                var totalAllocated = 0L
                var totalSpent = 0L
                monthBudgets.forEach { budget ->
                    val summary = BudgetCalculationEngine.calculateBudgetSpending(budget, scopedTransactions)
                    totalAllocated = Math.addExact(totalAllocated, summary.allocatedMinorUnits)
                    totalSpent = Math.addExact(totalSpent, summary.actualSpendingMinorUnits)
                }
                val remaining = if (totalAllocated > totalSpent) {
                    Math.subtractExact(totalAllocated, totalSpent)
                } else {
                    0L
                }
                val overBudget = if (totalSpent > totalAllocated) {
                    Math.subtractExact(totalSpent, totalAllocated)
                } else {
                    0L
                }
                MonthlyBudgetComparisonPoint(
                    yearMonth = ym,
                    isCurrentMonth = ym == currentMonth,
                    isCompletedMonth = ym < currentMonth,
                    hasBudget = true,
                    budgetCount = monthBudgets.size,
                    allocatedMinorUnits = totalAllocated,
                    actualSpendingMinorUnits = totalSpent,
                    remainingMinorUnits = remaining,
                    overBudgetMinorUnits = overBudget,
                    percentageConsumed = computePercentage(totalSpent, totalAllocated)
                )
            } else {
                val monthSpent = scopedTransactions
                    .asSequence()
                    .filter { tx ->
                        tx.status == TransactionStatus.POSTED &&
                            tx.type == TransactionType.EXPENSE &&
                            tx.id !in reversalIds &&
                            tx.transactionDateEpochMs in monthStart..monthEnd
                    }
                    .fold(0L) { acc, tx -> Math.addExact(acc, tx.amount.minorUnits) }

                MonthlyBudgetComparisonPoint(
                    yearMonth = ym,
                    isCurrentMonth = ym == currentMonth,
                    isCompletedMonth = ym < currentMonth,
                    hasBudget = false,
                    budgetCount = 0,
                    allocatedMinorUnits = 0L,
                    actualSpendingMinorUnits = monthSpent,
                    remainingMinorUnits = 0L,
                    overBudgetMinorUnits = 0L,
                    percentageConsumed = 0
                )
            }
        }

        val delta = if (points.size >= 2) {
            Math.subtractExact(
                points.last().actualSpendingMinorUnits,
                points[points.size - 2].actualSpendingMinorUnits
            )
        } else {
            0L
        }
        val direction = when {
            delta > 0L -> SpendingTrendDirection.UP
            delta < 0L -> SpendingTrendDirection.DOWN
            else -> SpendingTrendDirection.FLAT
        }

        return MultiMonthBudgetComparison(
            currency = currency,
            points = points,
            trendDeltaMinorUnits = delta,
            trendDirection = direction
        )
    }

    fun buildCategoryDrillDown(
        budget: Budget,
        categoryId: String,
        categoriesById: Map<String, Category>,
        transactions: List<Transaction>,
        activeProfileId: String
    ): CategoryDrillDownData? {
        if (budget.profileId != activeProfileId) return null
        val summary = BudgetCalculationEngine
            .calculateBudgetSpending(budget, transactions)
            .categorySummaries
            .find { it.categoryId == categoryId }
            ?: return null

        val rawCategory = categoriesById[categoryId]
        val safeCategory = rawCategory?.takeIf {
            it.isSystemCategory || it.profileId == activeProfileId
        }

        val reversalIds = transactions.mapNotNull { it.reversalTransactionId }.toSet()
        val eligibleTransactions = transactions
            .filter { tx ->
                tx.ownerProfileId == activeProfileId &&
                    tx.status == TransactionStatus.POSTED &&
                    tx.type == TransactionType.EXPENSE &&
                    tx.id !in reversalIds &&
                    tx.amount.currency.code == budget.currency.code &&
                    tx.categoryId == categoryId &&
                    tx.transactionDateEpochMs in budget.startDateEpochMs..budget.endDateEpochMs
            }
            .sortedByDescending { it.transactionDateEpochMs }

        return CategoryDrillDownData(
            budget = budget,
            categoryId = categoryId,
            category = safeCategory,
            summary = summary,
            transactions = eligibleTransactions
        )
    }

    /**
     * Evaluates active budgets for [activeProfileId] against [config], returning at most one
     * highest-severity alert per budget (preventing duplicate/repeated alerts).
     */
    fun evaluateAlerts(
        summaries: List<BudgetSpendingSummary>,
        activeProfileId: String,
        config: BudgetAlertConfig = BudgetAlertConfig()
    ): List<BudgetAlert> {
        return summaries
            .asSequence()
            .filter { !it.budget.isArchived && it.budget.profileId == activeProfileId }
            .mapNotNull { summary ->
                val pct = summary.percentageConsumed
                val over = summary.overBudgetMinorUnits
                val match: Pair<BudgetAlertSeverity, Int>? = when {
                    over > 0L || pct > config.exhaustedThresholdPercent ->
                        BudgetAlertSeverity.EXCEEDED to config.exhaustedThresholdPercent
                    pct >= config.exhaustedThresholdPercent ->
                        BudgetAlertSeverity.EXHAUSTED to config.exhaustedThresholdPercent
                    pct >= config.highWarningThresholdPercent ->
                        BudgetAlertSeverity.HIGH_WARNING to config.highWarningThresholdPercent
                    pct >= config.warningThresholdPercent ->
                        BudgetAlertSeverity.WARNING to config.warningThresholdPercent
                    pct >= config.infoThresholdPercent ->
                        BudgetAlertSeverity.INFO to config.infoThresholdPercent
                    else -> null
                }
                match?.let { (severity, threshold) ->
                    BudgetAlert(
                        budgetId = summary.budget.id,
                        budgetName = summary.budget.name,
                        currency = summary.budget.currency,
                        severity = severity,
                        thresholdPercent = threshold,
                        percentageConsumed = pct,
                        allocatedMinorUnits = summary.allocatedMinorUnits,
                        actualSpendingMinorUnits = summary.actualSpendingMinorUnits,
                        overBudgetMinorUnits = over
                    )
                }
            }
            .sortedWith(compareByDescending<BudgetAlert> { it.severity.ordinal }.thenByDescending { it.percentageConsumed })
            .toList()
    }

    private fun computePercentage(spentMinorUnits: Long, allocatedMinorUnits: Long): Int {
        if (allocatedMinorUnits <= 0L) return if (spentMinorUnits > 0L) 100 else 0
        return BigDecimal.valueOf(spentMinorUnits)
            .multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(allocatedMinorUnits), 0, RoundingMode.HALF_EVEN)
            .toInt()
    }
}
