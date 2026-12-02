package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.YearMonth
import java.time.ZoneOffset

class FinancialReportConversionTest {

    private val zone = ZoneOffset.UTC
    private val oct = YearMonth.of(2026, 10)
    private val octStart = oct.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private val octEnd = oct.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
    private val midOct = octStart + 86_400_000L

    @Test
    fun reportConsolidation_usesEffectiveDateRatePreservesOriginalsAndFlagsMissingRates() {
        val accounts = listOf(
            Account(id = "acc-inr", profileId = "alex-personal", name = "INR Bank", type = AccountType.BANK, currency = Currency.INR, initialBalanceMinorUnits = 0L, currentBalanceMinorUnits = 0L, isArchived = false, createdAtEpochMs = octStart),
            Account(id = "acc-usd", profileId = "alex-personal", name = "USD Card", type = AccountType.BANK, currency = Currency.USD, initialBalanceMinorUnits = 0L, currentBalanceMinorUnits = 0L, isArchived = false, createdAtEpochMs = octStart),
            Account(id = "acc-eur", profileId = "alex-personal", name = "EUR Wallet", type = AccountType.CASH, currency = Currency.EUR, initialBalanceMinorUnits = 0L, currentBalanceMinorUnits = 0L, isArchived = false, createdAtEpochMs = octStart)
        )
        val transactions = listOf(
            Transaction(id = "t-inr", type = TransactionType.INCOME, amount = Money(100_000L, Currency.INR), accountId = "acc-inr", categoryId = null, transactionDateEpochMs = midOct, description = "Salary", ownerProfileId = "alex-personal", status = TransactionStatus.POSTED, createdAtEpochMs = midOct, updatedAtEpochMs = midOct),
            Transaction(id = "t-usd", type = TransactionType.EXPENSE, amount = Money(10_000L, Currency.USD), accountId = "acc-usd", categoryId = null, transactionDateEpochMs = midOct, description = "Cloud", ownerProfileId = "alex-personal", status = TransactionStatus.POSTED, createdAtEpochMs = midOct, updatedAtEpochMs = midOct),
            Transaction(id = "t-eur", type = TransactionType.EXPENSE, amount = Money(5_000L, Currency.EUR), accountId = "acc-eur", categoryId = null, transactionDateEpochMs = midOct, description = "Book", ownerProfileId = "alex-personal", status = TransactionStatus.POSTED, createdAtEpochMs = midOct, updatedAtEpochMs = midOct)
        )

        val rates = listOf(
            // Effective in Oct
            ExchangeRate("r-usd-oct", "USD", "INR", BigDecimal("83.50"), octStart + 1000L),
            // Future rate in Nov (must NOT be applied to Oct report)
            ExchangeRate("r-usd-nov", "USD", "INR", BigDecimal("99.00"), octEnd + 100_000L)
            // EUR -> INR intentionally missing
        )

        val snapshot = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.CUSTOM,
            dateRange = ReportingDateRange.fromDates(oct.atDay(1), oct.atEndOfMonth(), zoneId = zone),
            accounts = accounts,
            transactions = transactions,
            categories = emptyList(),
            exchangeRates = rates,
            reportingCurrency = Currency.INR,
            zoneId = zone
        )

        // Original per-currency summaries remain untouched
        val usdSummary = snapshot.currencySummaries.find { it.currency.code == "USD" }!!
        assertEquals(10_000L, usdSummary.expenseMinorUnits)
        val eurSummary = snapshot.currencySummaries.find { it.currency.code == "EUR" }!!
        assertEquals(5_000L, eurSummary.expenseMinorUnits)

        val consolidated = snapshot.consolidatedSummary
        assertNotNull(consolidated)
        // Consolidated INR: 1000.00 INR income, $100 * 83.50 = 8350.00 INR expense -> Net = -7350.00 INR
        assertEquals(100_000L, consolidated!!.totalIncomeMinorUnits)
        assertEquals(835_000L, consolidated.totalExpenseMinorUnits)
        assertEquals(-735_000L, consolidated.netCashFlowMinorUnits)

        // Applied rate recorded (Oct 83.50, not Nov 99.00)
        assertEquals(1, consolidated.appliedRates.size)
        assertEquals(0, BigDecimal("83.50").compareTo(consolidated.appliedRates.first().rate))

        // EUR flagged as unavailable rather than invented
        assertEquals(listOf(Currency.EUR), consolidated.conversionUnavailableCurrencies)
        assertTrue(transactions[1].amount.minorUnits == 10_000L)
    }
}
