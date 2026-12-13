package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.TagMatchMode
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class TagSearchReportAndCsvTest {

    private val zone = ZoneId.of("UTC")

    private fun epochAt(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun reportEngine_doesNotDoubleCountTransactionsWithMultipleTags() {
        val date = epochAt(2026, 12, 5)
        val range = ReportingDateRange.forPreset(
            ReportingPeriodPreset.THIS_MONTH,
            today = LocalDate.of(2026, 12, 10),
            zoneId = zone
        )
        val account = Account(
            id = "acc-1",
            profileId = "p1",
            name = "Main Bank",
            type = AccountType.BANK,
            currency = Currency.INR,
            initialBalanceMinorUnits = 100_000L,
            currentBalanceMinorUnits = 85_000L,
            isArchived = false,
            createdAtEpochMs = date
        )
        val category = Category(
            id = "cat-med",
            name = "Medical",
            transactionType = TransactionType.EXPENSE,
            iconIdentifier = "local_hospital",
            colorIdentifier = "coral",
            profileId = "p1"
        )
        val tx = Transaction(
            id = "tx-1",
            type = TransactionType.EXPENSE,
            amount = Money(15_000L, Currency.INR),
            accountId = "acc-1",
            categoryId = "cat-med",
            transactionDateEpochMs = date,
            description = "Clinic Visit",
            ownerProfileId = "p1",
            status = TransactionStatus.POSTED,
            createdAtEpochMs = date,
            updatedAtEpochMs = date
        )

        val medical = TransactionTag("t1", "p1", "Medical", "medical", date, date)
        val tax = TransactionTag("t2", "p1", "Tax Deductible", "tax deductible", date, date)
        val tagsByTx = mapOf("tx-1" to listOf(medical, tax))

        val selected = setOf("t1", "t2")
        val filteredOr = listOf(tx).filter { t ->
            val ids = tagsByTx[t.id]?.map { it.id }?.toSet().orEmpty()
            selected.any { it in ids }
        }
        val filteredAnd = listOf(tx).filter { t ->
            val ids = tagsByTx[t.id]?.map { it.id }?.toSet().orEmpty()
            selected.all { it in ids }
        }

        assertEquals(1, filteredOr.size)
        assertEquals(1, filteredAnd.size)

        val report = FinancialReportEngine.buildReport(
            preset = ReportingPeriodPreset.THIS_MONTH,
            dateRange = range,
            transactions = filteredOr,
            accounts = listOf(account),
            categories = listOf(category),
            budgets = emptyList(),
            exchangeRates = emptyList(),
            reportingCurrency = Currency.INR
        )

        val summary = report.currencySummaries.single()
        assertEquals(15_000L, summary.expenseMinorUnits)
        assertEquals(0L, summary.incomeMinorUnits)
        assertEquals(-15_000L, summary.netCashFlowMinorUnits)
        assertEquals("Match Any (OR)", TagMatchMode.ANY.label)
    }

    @Test
    fun csvExporter_escapesFieldsAndEncodesSortedTagsDeterministically() {
        val date = epochAt(2026, 12, 6)
        val account = Account(
            id = "acc-1",
            profileId = "p1",
            name = "Checking, Main",
            type = AccountType.BANK,
            currency = Currency.USD,
            initialBalanceMinorUnits = 0L,
            currentBalanceMinorUnits = 0L,
            isArchived = false,
            createdAtEpochMs = date
        )
        val category = Category(
            id = "cat-travel",
            name = "Travel",
            transactionType = TransactionType.EXPENSE,
            iconIdentifier = "flight",
            colorIdentifier = "blue",
            profileId = "p1"
        )
        val tx = Transaction(
            id = "tx-1",
            type = TransactionType.EXPENSE,
            amount = Money(12345L, Currency.USD),
            accountId = "acc-1",
            categoryId = "cat-travel",
            transactionDateEpochMs = date,
            description = "Flight \"NYC\"",
            notes = "Reimbursable, client trip",
            ownerProfileId = "p1",
            status = TransactionStatus.POSTED,
            createdAtEpochMs = date,
            updatedAtEpochMs = date
        )
        val tagsByTx = mapOf(
            "tx-1" to listOf(
                TransactionTag("t2", "p1", "Travel", "travel", date, date),
                TransactionTag("t1", "p1", "Business Expense", "business expense", date, date)
            )
        )

        val csv = TransactionCsvExporter.exportToCsv(
            transactions = listOf(tx),
            accountsById = mapOf(account.id to account),
            categoriesById = mapOf(category.id to category),
            tagsByTransactionId = tagsByTx,
            zoneId = zone
        ).trim().lines()

        assertEquals(2, csv.size)
        assertTrue(csv[0].endsWith(",Tags"))
        assertEquals(
            "tx-1,2026-12-06 12:00:00,EXPENSE,POSTED,\"Checking, Main\",,Travel,123.45,USD,,,\"Flight \"\"NYC\"\"\",\"Reimbursable, client trip\",Business Expense; Travel",
            csv[1]
        )
    }
}
