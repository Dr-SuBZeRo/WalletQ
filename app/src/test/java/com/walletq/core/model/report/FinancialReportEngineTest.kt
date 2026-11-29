package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import com.walletq.core.model.OwnershipType
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.core.model.TransferDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId

class FinancialReportEngineTest {

    private val zone = ZoneId.of("UTC")

    private fun epochAt(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long {
        return LocalDate.of(year, month, day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    }

    private fun tx(
        id: String,
        type: TransactionType,
        minorUnits: Long,
        currency: Currency = Currency.INR,
        accountId: String = "acc-1",
        categoryId: String? = "cat-1",
        dateMs: Long,
        status: TransactionStatus = TransactionStatus.POSTED,
        reversalId: String? = null,
        transferDetails: TransferDetails? = null
    ) = Transaction(
        id = id,
        type = type,
        amount = Money(minorUnits, currency),
        accountId = accountId,
        categoryId = categoryId,
        transactionDateEpochMs = dateMs,
        description = id,
        ownershipType = OwnershipType.PERSONAL,
        ownerProfileId = "profile-1",
        transferDetails = transferDetails,
        status = status,
        reversalTransactionId = reversalId,
        createdAtEpochMs = dateMs,
        updatedAtEpochMs = dateMs
    )

    @Test
    fun buildReport_aggregatesIncomeExpenseNetAndExcludesTransfersAndReversals() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val transactions = listOf(
            tx("inc-1", TransactionType.INCOME, 100_000L, dateMs = epochAt(2026, 6, 5), categoryId = "cat-sal"),
            tx("exp-1", TransactionType.EXPENSE, 35_000L, dateMs = epochAt(2026, 6, 10), categoryId = "cat-food"),
            // Transfer must NOT count as income or expense
            tx(
                "tr-1",
                TransactionType.TRANSFER,
                50_000L,
                dateMs = epochAt(2026, 6, 12),
                categoryId = null,
                transferDetails = TransferDetails("acc-2", Money(50_000L, Currency.INR), BigDecimal.ONE)
            ),
            // Reversed + compensating reversal must both be excluded
            tx(
                "exp-rev",
                TransactionType.EXPENSE,
                20_000L,
                dateMs = epochAt(2026, 6, 13),
                status = TransactionStatus.REVERSED,
                reversalId = "exp-comp"
            ),
            tx("exp-comp", TransactionType.INCOME, 20_000L, dateMs = epochAt(2026, 6, 13))
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = transactions,
            accounts = emptyList(),
            categories = listOf(
                Category("cat-sal", "Salary", TransactionType.INCOME, "work", "#00D39A", isSystemCategory = true),
                Category("cat-food", "Food", TransactionType.EXPENSE, "restaurant", "#FF786D", isSystemCategory = true)
            ),
            zoneId = zone
        )

        assertEquals(1, report.currencySummaries.size)
        val summary = report.currencySummaries.first()
        assertEquals(100_000L, summary.incomeMinorUnits)
        assertEquals(35_000L, summary.expenseMinorUnits)
        assertEquals(65_000L, summary.netCashFlowMinorUnits)
        assertEquals(BigDecimal("35.0"), summary.expenseToIncomeRatioPercent)
    }

    @Test
    fun buildReport_handlesNegativeCashFlowAndZeroIncomeSafely() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val transactions = listOf(
            tx("exp-1", TransactionType.EXPENSE, 40_000L, dateMs = epochAt(2026, 6, 5), categoryId = "cat-food")
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = transactions,
            accounts = emptyList(),
            categories = emptyList(),
            zoneId = zone
        )

        val summary = report.currencySummaries.single()
        assertEquals(0L, summary.incomeMinorUnits)
        assertEquals(40_000L, summary.expenseMinorUnits)
        assertEquals(-40_000L, summary.netCashFlowMinorUnits)
        assertNull(summary.expenseToIncomeRatioPercent)
        // Missing category still appears as Uncategorized
        assertEquals("Uncategorized", report.expenseByCategory.single().categoryName)
        assertEquals(BigDecimal("100.0"), report.expenseByCategory.single().percentageOfTotal)
    }

    @Test
    fun buildReport_preservesArchivedCategoriesAndMonthlyGrouping() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.LAST_3_MONTHS,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val archivedCat = Category(
            id = "cat-old",
            name = "Legacy Hobby",
            transactionType = TransactionType.EXPENSE,
            iconIdentifier = "star",
            colorIdentifier = "#7950F2",
            isSystemCategory = false,
            isArchived = true
        )
        val transactions = listOf(
            tx("e1", TransactionType.EXPENSE, 10_000L, dateMs = epochAt(2026, 4, 1), categoryId = "cat-old"),
            tx("e2", TransactionType.EXPENSE, 30_000L, dateMs = epochAt(2026, 6, 30, 23, 59), categoryId = "cat-old")
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.LAST_3_MONTHS,
            dateRange = range,
            transactions = transactions,
            accounts = emptyList(),
            categories = listOf(archivedCat),
            zoneId = zone
        )

        val catItem = report.expenseByCategory.single()
        assertTrue(catItem.isArchived)
        assertEquals("Legacy Hobby", catItem.categoryName)
        assertEquals(40_000L, catItem.totalMinorUnits)
        assertEquals(2, catItem.transactionCount)

        // 3 month slots: Apr, May, Jun
        assertEquals(3, report.monthlyTrends.size)
        assertEquals(10_000L, report.monthlyTrends[0].expenseMinorUnits)
        assertEquals(0L, report.monthlyTrends[1].expenseMinorUnits)
        assertEquals(30_000L, report.monthlyTrends[2].expenseMinorUnits)
    }

    @Test(expected = IllegalArgumentException::class)
    fun customDateRange_rejectsStartAfterEnd() {
        ReportingDateRange.fromDates(
            startDate = LocalDate.of(2026, 6, 10),
            endDate = LocalDate.of(2026, 6, 1),
            zoneId = zone
        )
    }

    @Test
    fun buildReport_computesPreviousPeriodComparisonsAndHandlesNoPreviousData() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val transactions = listOf(
            // May (preceding)
            tx("m-inc", TransactionType.INCOME, 100_000L, dateMs = epochAt(2026, 5, 10)),
            tx("m-exp", TransactionType.EXPENSE, 50_000L, dateMs = epochAt(2026, 5, 15)),
            // June (current)
            tx("j-inc", TransactionType.INCOME, 125_000L, dateMs = epochAt(2026, 6, 10)),
            tx("j-exp", TransactionType.EXPENSE, 40_000L, dateMs = epochAt(2026, 6, 15))
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = transactions,
            accounts = emptyList(),
            categories = emptyList(),
            zoneId = zone
        )

        val comp = report.periodComparisons.single()
        assertEquals(TrendDirection.INCREASED, comp.income.direction)
        assertEquals(BigDecimal("25.0"), comp.income.percentageChange)
        assertEquals(TrendDirection.DECREASED, comp.expense.direction)
        assertEquals(BigDecimal("-20.0"), comp.expense.percentageChange)
        assertEquals(TrendDirection.INCREASED, comp.netCashFlow.direction)

        val noPrev = FinancialReportEngine.buildMetricComparison(10_000L, 0L, hasPreviousData = false)
        assertEquals(TrendDirection.NO_PREVIOUS_DATA, noPrev.direction)
        assertNull(noPrev.percentageChange)
    }

    @Test
    fun buildReport_separatesCurrenciesAndFlagsMissingExchangeRates() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val transactions = listOf(
            tx("inr-1", TransactionType.INCOME, 100_000L, Currency.INR, dateMs = epochAt(2026, 6, 5)),
            tx("usd-1", TransactionType.INCOME, 10_000L, Currency.USD, dateMs = epochAt(2026, 6, 6)),
            tx("eur-1", TransactionType.EXPENSE, 5_000L, Currency.EUR, dateMs = epochAt(2026, 6, 7))
        )
        val usdToInr = ExchangeRate(
            id = "rate-1",
            baseCurrencyCode = Currency.USD.code,
            targetCurrencyCode = Currency.INR.code,
            rate = BigDecimal("83.50"),
            timestampEpochMs = epochAt(2026, 6, 1)
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = transactions,
            accounts = emptyList(),
            categories = emptyList(),
            exchangeRates = listOf(usdToInr),
            reportingCurrency = Currency.INR,
            zoneId = zone
        )

        assertEquals(3, report.currencySummaries.size)
        val consolidated = report.consolidatedSummary
        assertNotNull(consolidated)
        // 1000.00 INR + 100.00 USD * 83.50 = 9350.00 INR -> 935000 minor units
        assertEquals(935_000L, consolidated?.totalIncomeMinorUnits)
        assertEquals(listOf(Currency.EUR), consolidated?.conversionUnavailableCurrencies)
    }

    @Test
    fun buildReport_handlesLargeMonetaryValuesAndCreditCardLiabilities() {
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 6, 15),
            zoneId = zone
        )
        val largeAmount = 500_000_000_000L // 5 billion INR in paise
        val accounts = listOf(
            Account("a1", "p1", null, OwnershipType.PERSONAL, "Vault", AccountType.BANK, Currency.INR, largeAmount, largeAmount, false, 1000L),
            Account("a2", "p1", null, OwnershipType.PERSONAL, "Card", AccountType.CREDIT_CARD, Currency.INR, 0L, -25_000L, false, 1000L)
        )
        val transactions = listOf(
            tx("big-inc", TransactionType.INCOME, largeAmount, dateMs = epochAt(2026, 6, 1))
        )

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = transactions,
            accounts = accounts,
            categories = emptyList(),
            zoneId = zone
        )

        assertEquals(largeAmount, report.currencySummaries.single().incomeMinorUnits)
        val cardDist = report.accountDistributions.find { it.account.id == "a2" }
        assertTrue(cardDist?.isLiability == true)
        assertNull(cardDist?.percentageOfCurrencyTotal)
    }
}
