package com.walletq.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneOffset

class BudgetInsightsEngineTest {

    private val currentMonth = YearMonth.of(2026, 12)
    private val novMonth = YearMonth.of(2026, 11)
    private val octMonth = YearMonth.of(2026, 10)
    private val zone = ZoneOffset.UTC

    private fun budgetForMonth(
        id: String,
        ym: YearMonth,
        allocatedMinor: Long,
        currency: Currency = Currency.INR,
        profileId: String = "alex-personal",
        isArchived: Boolean = false,
        allocations: List<BudgetCategoryAllocation> = emptyList()
    ): Budget {
        val (start, end) = BudgetCalculationEngine.monthBoundaries(ym, zone)
        return Budget(
            id = id,
            name = "Budget $ym",
            period = BudgetPeriod.MONTHLY,
            startDateEpochMs = start,
            endDateEpochMs = end,
            currency = currency,
            allocatedAmountMinorUnits = allocatedMinor,
            profileId = profileId,
            isArchived = isArchived,
            createdAtEpochMs = start,
            updatedAtEpochMs = start,
            categoryAllocations = allocations
        )
    }

    private fun tx(
        id: String,
        ym: YearMonth,
        amountMinor: Long,
        type: TransactionType = TransactionType.EXPENSE,
        status: TransactionStatus = TransactionStatus.POSTED,
        currency: Currency = Currency.INR,
        categoryId: String? = "cat-food",
        profileId: String = "alex-personal",
        originalId: String? = null,
        reversalId: String? = null
    ): Transaction {
        val (start, _) = BudgetCalculationEngine.monthBoundaries(ym, zone)
        val ts = start + 86_400_000L
        return Transaction(
            id = id,
            type = type,
            amount = Money(amountMinor, currency),
            accountId = "acc-1",
            categoryId = categoryId,
            transactionDateEpochMs = ts,
            description = "Tx $id",
            ownerProfileId = profileId,
            status = status,
            originalTransactionId = originalId,
            reversalTransactionId = reversalId,
            transferDetails = if (type == TransactionType.TRANSFER) {
                TransferDetails("acc-2", Money(amountMinor, currency))
            } else {
                null
            },
            createdAtEpochMs = ts,
            updatedAtEpochMs = ts
        )
    }

    @Test
    fun multiMonthComparison_handlesEmptyMonthsCompletedVsCurrentAndCurrencySeparation() {
        val budgets = listOf(
            budgetForMonth("b-nov", novMonth, allocatedMinor = 100_000L),
            budgetForMonth("b-dec", currentMonth, allocatedMinor = 120_000L),
            budgetForMonth("b-dec-usd", currentMonth, allocatedMinor = 50_000L, currency = Currency.USD),
            budgetForMonth("b-dec-sarah", currentMonth, allocatedMinor = 90_000L, profileId = "sarah-personal")
        )
        val transactions = listOf(
            // Oct has no budget, only 1 posted expense
            tx("tx-oct-1", octMonth, 20_000L),
            // Nov has budget 100k, spent 80k
            tx("tx-nov-1", novMonth, 80_000L),
            // Dec has budget 120k, spent 60k (plus income, transfer, USD, and Sarah's tx excluded)
            tx("tx-dec-1", currentMonth, 60_000L),
            tx("tx-dec-inc", currentMonth, 500_000L, type = TransactionType.INCOME),
            tx("tx-dec-trf", currentMonth, 30_000L, type = TransactionType.TRANSFER),
            tx("tx-dec-usd", currentMonth, 10_000L, currency = Currency.USD),
            tx("tx-dec-sarah", currentMonth, 45_000L, profileId = "sarah-personal")
        )

        val comparison = BudgetInsightsEngine.buildMultiMonthComparison(
            budgets = budgets,
            transactions = transactions,
            profileId = "alex-personal",
            currency = Currency.INR,
            currentMonth = currentMonth,
            monthCount = 3,
            zoneId = zone
        )

        assertEquals(3, comparison.points.size)
        val oct = comparison.points[0]
        val nov = comparison.points[1]
        val dec = comparison.points[2]

        // Oct: completed, no budget, 20k unbudgeted expense
        assertFalse(oct.hasBudget)
        assertTrue(oct.isCompletedMonth)
        assertFalse(oct.isCurrentMonth)
        assertEquals(0L, oct.allocatedMinorUnits)
        assertEquals(20_000L, oct.actualSpendingMinorUnits)

        // Nov: completed, 100k budget, 80k spent, 20k remaining
        assertTrue(nov.hasBudget)
        assertTrue(nov.isCompletedMonth)
        assertEquals(100_000L, nov.allocatedMinorUnits)
        assertEquals(80_000L, nov.actualSpendingMinorUnits)
        assertEquals(20_000L, nov.remainingMinorUnits)

        // Dec: current, 120k budget, 60k spent, 60k remaining
        assertTrue(dec.hasBudget)
        assertTrue(dec.isCurrentMonth)
        assertFalse(dec.isCompletedMonth)
        assertEquals(120_000L, dec.allocatedMinorUnits)
        assertEquals(60_000L, dec.actualSpendingMinorUnits)
        assertEquals(60_000L, dec.remainingMinorUnits)

        // Trend Dec (60k) vs Nov (80k) = -20k DOWN
        assertEquals(-20_000L, comparison.trendDeltaMinorUnits)
        assertEquals(SpendingTrendDirection.DOWN, comparison.trendDirection)
    }

    @Test
    fun categoryDrillDown_filtersEligibleTransactionsAndRejectsCrossProfile() {
        val alloc = BudgetCategoryAllocation("a1", "b-dec", "cat-food", 50_000L)
        val budget = budgetForMonth("b-dec", currentMonth, 100_000L, allocations = listOf(alloc))

        val categories = mapOf(
            "cat-food" to Category("cat-food", "Food", TransactionType.EXPENSE, "restaurant", "#FF5722", isSystemCategory = true),
            "sarah-custom" to Category("sarah-custom", "Sarah Custom", TransactionType.EXPENSE, "spa", "#E91E63", profileId = "sarah-personal")
        )

        val transactions = listOf(
            tx("tx-ok", currentMonth, 15_000L, categoryId = "cat-food"),
            tx("tx-other-cat", currentMonth, 12_000L, categoryId = "cat-transport"),
            tx("tx-inc", currentMonth, 50_000L, type = TransactionType.INCOME, categoryId = "cat-food"),
            tx("tx-trf", currentMonth, 20_000L, type = TransactionType.TRANSFER, categoryId = "cat-food"),
            tx("tx-rev-orig", currentMonth, 10_000L, status = TransactionStatus.REVERSED, reversalId = "tx-rev-comp", categoryId = "cat-food"),
            tx("tx-rev-comp", currentMonth, 10_000L, status = TransactionStatus.POSTED, originalId = "tx-rev-orig", categoryId = "cat-food"),
            tx("tx-sarah", currentMonth, 25_000L, profileId = "sarah-personal", categoryId = "cat-food")
        )

        // Cross-profile drill-down returns null
        assertNull(
            BudgetInsightsEngine.buildCategoryDrillDown(
                budget = budget,
                categoryId = "cat-food",
                categoriesById = categories,
                transactions = transactions,
                activeProfileId = "sarah-personal"
            )
        )

        // Active profile drill-down returns only tx-ok
        val drillDown = BudgetInsightsEngine.buildCategoryDrillDown(
            budget = budget,
            categoryId = "cat-food",
            categoriesById = categories,
            transactions = transactions,
            activeProfileId = "alex-personal"
        )
        assertNotNull(drillDown)
        assertEquals(listOf("tx-ok"), drillDown!!.transactions.map { it.id })
        assertEquals(15_000L, drillDown.summary.actualSpendingMinorUnits)
        assertEquals(35_000L, drillDown.summary.remainingMinorUnits)
        assertEquals(30, drillDown.summary.percentageConsumed)

        // Unavailable / deleted category resolves safely with null category
        val allocDeleted = BudgetCategoryAllocation("a2", "b-del", "deleted-cat", 30_000L)
        val deletedCatBudget = budgetForMonth("b-del", currentMonth, 30_000L, allocations = listOf(allocDeleted))
        val deletedDrillDown = BudgetInsightsEngine.buildCategoryDrillDown(
            budget = deletedCatBudget,
            categoryId = "deleted-cat",
            categoriesById = categories,
            transactions = emptyList(),
            activeProfileId = "alex-personal"
        )
        assertNotNull(deletedDrillDown)
        assertNull(deletedDrillDown!!.category)
        assertTrue(deletedDrillDown.transactions.isEmpty())
    }

    @Test
    fun evaluateAlerts_respectsThresholdsDeduplicationAndProfileScope() {
        fun summary(id: String, allocated: Long, spent: Long, profileId: String = "alex-personal", archived: Boolean = false): BudgetSpendingSummary {
            val b = budgetForMonth(id, currentMonth, allocated, profileId = profileId, isArchived = archived)
            val pct = if (allocated == 0L) 0 else ((spent * 100) / allocated).toInt()
            return BudgetSpendingSummary(
                budget = b,
                allocatedMinorUnits = allocated,
                actualSpendingMinorUnits = spent,
                remainingMinorUnits = (allocated - spent).coerceAtLeast(0L),
                percentageConsumed = pct,
                overBudgetMinorUnits = (spent - allocated).coerceAtLeast(0L),
                categorySummaries = emptyList()
            )
        }

        val summaries = listOf(
            summary("b-below", 10_000L, 4_900L),    // 49% -> no alert
            summary("b-info", 10_000L, 5_000L),     // 50% -> INFO
            summary("b-warn", 10_000L, 7_500L),     // 75% -> WARNING
            summary("b-high", 10_000L, 9_000L),     // 90% -> HIGH_WARNING
            summary("b-exh", 10_000L, 10_000L),     // 100% -> EXHAUSTED
            summary("b-over", 10_000L, 12_500L),    // 125% -> EXCEEDED
            summary("b-arch", 10_000L, 12_500L, archived = true),
            summary("b-sarah", 10_000L, 12_500L, profileId = "sarah-personal")
        )

        val alerts = BudgetInsightsEngine.evaluateAlerts(
            summaries = summaries,
            activeProfileId = "alex-personal",
            config = BudgetAlertConfig()
        )

        // Exactly 1 alert per qualifying active budget (5 total)
        assertEquals(5, alerts.size)
        val byId = alerts.associateBy { it.budgetId }
        assertNull(byId["b-below"])
        assertNull(byId["b-arch"])
        assertNull(byId["b-sarah"])
        assertEquals(BudgetAlertSeverity.INFO, byId["b-info"]?.severity)
        assertEquals(BudgetAlertSeverity.WARNING, byId["b-warn"]?.severity)
        assertEquals(BudgetAlertSeverity.HIGH_WARNING, byId["b-high"]?.severity)
        assertEquals(BudgetAlertSeverity.EXHAUSTED, byId["b-exh"]?.severity)
        assertEquals(BudgetAlertSeverity.EXCEEDED, byId["b-over"]?.severity)
        assertEquals(2_500L, byId["b-over"]?.overBudgetMinorUnits)

        // Custom thresholds validation
        assertTrue(BudgetAlertConfig(40, 60, 80, 100).isValid())
        assertFalse(BudgetAlertConfig(80, 75, 90, 100).isValid())
    }
}
