package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.AccountType
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetCalculationEngine
import com.walletq.core.model.BudgetSpendingSummary
import com.walletq.core.model.Category
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure Kotlin financial reporting and analytics engine.
 *
 * Financial & Accounting Rules:
 * 1. Only POSTED INCOME and EXPENSE transactions (excluding reversed transactions and
 *    compensating reversal records) count toward income/expense/category totals.
 * 2. TRANSFER transactions never count as income or expense.
 * 3. Monetary arithmetic uses checked integer minor units (Math.addExact / Math.subtractExact)
 *    and BigDecimal with RoundingMode.HALF_EVEN. Float and Double are never used.
 * 4. Currencies are strictly separated unless an explicit persisted ExchangeRate is available.
 *    Missing exchange rates are never invented or silently defaulted to 1.0.
 * 5. Historical rate selection policy: for consolidated reporting, selects the latest persisted
 *    ExchangeRate for (source -> reportingCurrency) with timestampEpochMs <= dateRange.endEpochMs.
 */
object FinancialReportEngine {

    private val shortMonthFormatter = DateTimeFormatter.ofPattern("MMM yy", Locale.getDefault())
    private val HUNDRED = BigDecimal("100")

    fun buildReport(
        preset: ReportingPeriodPreset,
        dateRange: ReportingDateRange,
        transactions: List<Transaction>,
        accounts: List<Account>,
        categories: List<Category>,
        budgets: List<Budget> = emptyList(),
        exchangeRates: List<ExchangeRate> = emptyList(),
        reportingCurrency: Currency? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): FinancialReportSnapshot {
        val precedingRange = ReportingDateRange.precedingRange(preset, dateRange, zoneId)
        val reversalIds = transactions.mapNotNull { it.reversalTransactionId }.toSet()

        val eligibleCurrent = filterEligibleTransactions(transactions, dateRange, reversalIds)
        val eligiblePrevious = filterEligibleTransactions(transactions, precedingRange, reversalIds)

        val currencySummaries = computeCurrencySummaries(eligibleCurrent)
        val monthlyTrends = computeMonthlyTrends(dateRange, eligibleCurrent, zoneId)
        val categoriesById = categories.associateBy { it.id }

        val expenseByCategory = computeCategoryBreakdown(
            transactions = eligibleCurrent,
            type = TransactionType.EXPENSE,
            categoriesById = categoriesById
        )
        val incomeByCategory = computeCategoryBreakdown(
            transactions = eligibleCurrent,
            type = TransactionType.INCOME,
            categoriesById = categoriesById
        )

        val activeAccounts = accounts.filter { !it.isArchived }
        val accountDistributions = computeAccountDistributions(activeAccounts)

        val periodComparisons = computePeriodComparisons(
            currentTransactions = eligibleCurrent,
            previousTransactions = eligiblePrevious
        )

        val activeBudgets = budgets.filter { !it.isArchived }
        val budgetSummaries: List<BudgetSpendingSummary> = activeBudgets.map { budget ->
            BudgetCalculationEngine.calculateBudgetSpending(budget, transactions)
        }

        val consolidated = if (reportingCurrency != null && currencySummaries.size > 1) {
            computeConsolidatedSummary(
                currencySummaries = currencySummaries,
                reportingCurrency = reportingCurrency,
                exchangeRates = exchangeRates,
                asOfEpochMs = dateRange.endEpochMs
            )
        } else {
            null
        }

        return FinancialReportSnapshot(
            dateRange = dateRange,
            precedingDateRange = precedingRange,
            currencySummaries = currencySummaries,
            monthlyTrends = monthlyTrends,
            expenseByCategory = expenseByCategory,
            incomeByCategory = incomeByCategory,
            accountDistributions = accountDistributions,
            periodComparisons = periodComparisons,
            budgetSummaries = budgetSummaries,
            consolidatedSummary = consolidated
        )
    }

    private fun filterEligibleTransactions(
        transactions: List<Transaction>,
        range: ReportingDateRange,
        reversalIds: Set<String>
    ): List<Transaction> {
        return transactions.filter { tx ->
            tx.status == TransactionStatus.POSTED &&
                tx.id !in reversalIds &&
                tx.type != TransactionType.TRANSFER &&
                tx.transactionDateEpochMs >= range.startEpochMs &&
                tx.transactionDateEpochMs <= range.endEpochMs
        }
    }

    private fun computeCurrencySummaries(
        transactions: List<Transaction>
    ): List<CurrencyCashFlowSummary> {
        return transactions
            .groupBy { it.amount.currency.code }
            .values
            .mapNotNull { group ->
                val currency = group.firstOrNull()?.amount?.currency ?: return@mapNotNull null
                var income = 0L
                var expense = 0L
                for (tx in group) {
                    when (tx.type) {
                        TransactionType.INCOME -> income = Math.addExact(income, tx.amount.minorUnits)
                        TransactionType.EXPENSE -> expense = Math.addExact(expense, tx.amount.minorUnits)
                        TransactionType.TRANSFER -> Unit
                    }
                }
                val net = Math.subtractExact(income, expense)
                val ratio = if (income > 0L) {
                    BigDecimal(expense)
                        .multiply(HUNDRED)
                        .divide(BigDecimal(income), 1, RoundingMode.HALF_EVEN)
                } else {
                    null
                }
                CurrencyCashFlowSummary(
                    currency = currency,
                    incomeMinorUnits = income,
                    expenseMinorUnits = expense,
                    netCashFlowMinorUnits = net,
                    expenseToIncomeRatioPercent = ratio
                )
            }
            .sortedBy { it.currency.code }
    }

    private fun computeMonthlyTrends(
        dateRange: ReportingDateRange,
        transactions: List<Transaction>,
        zoneId: ZoneId
    ): List<MonthlyCashFlowPoint> {
        if (transactions.isEmpty()) return emptyList()

        val monthSlots = dateRange.monthSlots()
        val currencies = transactions.map { it.amount.currency }.distinctBy { it.code }.sortedBy { it.code }

        val grouped = transactions.groupBy { tx ->
            val ym = YearMonth.from(Instant.ofEpochMilli(tx.transactionDateEpochMs).atZone(zoneId).toLocalDate())
            ym to tx.amount.currency.code
        }

        val points = mutableListOf<MonthlyCashFlowPoint>()
        for (currency in currencies) {
            for (ym in monthSlots) {
                val monthTxs = grouped[ym to currency.code].orEmpty()
                var income = 0L
                var expense = 0L
                for (tx in monthTxs) {
                    when (tx.type) {
                        TransactionType.INCOME -> income = Math.addExact(income, tx.amount.minorUnits)
                        TransactionType.EXPENSE -> expense = Math.addExact(expense, tx.amount.minorUnits)
                        TransactionType.TRANSFER -> Unit
                    }
                }
                points.add(
                    MonthlyCashFlowPoint(
                        yearMonth = ym,
                        label = ym.format(shortMonthFormatter),
                        currency = currency,
                        incomeMinorUnits = income,
                        expenseMinorUnits = expense,
                        netCashFlowMinorUnits = Math.subtractExact(income, expense)
                    )
                )
            }
        }
        return points
    }

    private fun computeCategoryBreakdown(
        transactions: List<Transaction>,
        type: TransactionType,
        categoriesById: Map<String, Category>
    ): List<CategoryBreakdownItem> {
        val typed = transactions.filter { it.type == type }
        if (typed.isEmpty()) return emptyList()

        val result = mutableListOf<CategoryBreakdownItem>()
        val byCurrency = typed.groupBy { it.amount.currency.code }

        for (currencyGroup in byCurrency.values) {
            val currency = currencyGroup.first().amount.currency
            val currencyTotal = currencyGroup.fold(0L) { acc, tx ->
                Math.addExact(acc, tx.amount.minorUnits)
            }

            val byCategory = currencyGroup.groupBy { it.categoryId }
            for ((catId, txs) in byCategory) {
                val category = catId?.let { categoriesById[it] }
                val catTotal = txs.fold(0L) { acc, tx -> Math.addExact(acc, tx.amount.minorUnits) }
                val pct = if (currencyTotal > 0L) {
                    BigDecimal(catTotal)
                        .multiply(HUNDRED)
                        .divide(BigDecimal(currencyTotal), 1, RoundingMode.HALF_EVEN)
                } else {
                    BigDecimal.ZERO
                }

                result.add(
                    CategoryBreakdownItem(
                        categoryId = catId,
                        categoryName = category?.name ?: "Uncategorized",
                        iconIdentifier = category?.iconIdentifier,
                        colorIdentifier = category?.colorIdentifier,
                        isArchived = category?.isArchived ?: false,
                        currency = currency,
                        totalMinorUnits = catTotal,
                        percentageOfTotal = pct,
                        transactionCount = txs.size
                    )
                )
            }
        }

        return result.sortedWith(
            compareBy<CategoryBreakdownItem> { it.currency.code }
                .thenByDescending { it.totalMinorUnits }
                .thenBy { it.categoryName }
        )
    }

    private fun computeAccountDistributions(
        activeAccounts: List<Account>
    ): List<AccountBalanceDistributionItem> {
        if (activeAccounts.isEmpty()) return emptyList()

        val positiveAssetTotalsByCurrency = activeAccounts
            .groupBy { it.currency.code }
            .mapValues { (_, list) ->
                list.filter { it.currentBalanceMinorUnits > 0L }
                    .fold(0L) { acc, accItem -> Math.addExact(acc, accItem.currentBalanceMinorUnits) }
            }

        return activeAccounts
            .sortedWith(
                compareBy<Account> { it.currency.code }
                    .thenByDescending { it.currentBalanceMinorUnits }
                    .thenBy { it.name }
            )
            .map { account ->
                val isLiability = account.type == AccountType.CREDIT_CARD && account.currentBalanceMinorUnits < 0L
                val currencyAssetTotal = positiveAssetTotalsByCurrency[account.currency.code] ?: 0L
                val pct = if (!isLiability && account.currentBalanceMinorUnits > 0L && currencyAssetTotal > 0L) {
                    BigDecimal(account.currentBalanceMinorUnits)
                        .multiply(HUNDRED)
                        .divide(BigDecimal(currencyAssetTotal), 1, RoundingMode.HALF_EVEN)
                } else {
                    null
                }
                AccountBalanceDistributionItem(
                    account = account,
                    balanceMinorUnits = account.currentBalanceMinorUnits,
                    isLiability = isLiability,
                    percentageOfCurrencyTotal = pct
                )
            }
    }

    private fun computePeriodComparisons(
        currentTransactions: List<Transaction>,
        previousTransactions: List<Transaction>
    ): List<CurrencyPeriodComparison> {
        val currentByCurrency = computeCurrencySummaries(currentTransactions).associateBy { it.currency.code }
        val previousByCurrency = computeCurrencySummaries(previousTransactions).associateBy { it.currency.code }
        val allCurrencies = (currentByCurrency.keys + previousByCurrency.keys).sorted()

        return allCurrencies.mapNotNull { code ->
            val curr = currentByCurrency[code]
            val prev = previousByCurrency[code]
            val currency = curr?.currency ?: prev?.currency ?: return@mapNotNull null
            val hasPrev = prev != null

            val currInc = curr?.incomeMinorUnits ?: 0L
            val prevInc = prev?.incomeMinorUnits ?: 0L
            val currExp = curr?.expenseMinorUnits ?: 0L
            val prevExp = prev?.expenseMinorUnits ?: 0L
            val currNet = curr?.netCashFlowMinorUnits ?: 0L
            val prevNet = prev?.netCashFlowMinorUnits ?: 0L

            CurrencyPeriodComparison(
                currency = currency,
                income = buildMetricComparison(currInc, prevInc, hasPrev),
                expense = buildMetricComparison(currExp, prevExp, hasPrev),
                netCashFlow = buildMetricComparison(currNet, prevNet, hasPrev)
            )
        }
    }

    internal fun buildMetricComparison(
        current: Long,
        previous: Long,
        hasPreviousData: Boolean
    ): MetricComparison {
        val delta = Math.subtractExact(current, previous)
        if (!hasPreviousData) {
            return MetricComparison(
                currentMinorUnits = current,
                previousMinorUnits = 0L,
                deltaMinorUnits = current,
                percentageChange = null,
                direction = TrendDirection.NO_PREVIOUS_DATA
            )
        }

        val direction = when {
            delta > 0L -> TrendDirection.INCREASED
            delta < 0L -> TrendDirection.DECREASED
            else -> TrendDirection.UNCHANGED
        }

        val pct = if (previous != 0L) {
            BigDecimal(delta)
                .multiply(HUNDRED)
                .divide(BigDecimal(kotlin.math.abs(previous)), 1, RoundingMode.HALF_EVEN)
        } else {
            null
        }

        return MetricComparison(
            currentMinorUnits = current,
            previousMinorUnits = previous,
            deltaMinorUnits = delta,
            percentageChange = pct,
            direction = direction
        )
    }

    private fun computeConsolidatedSummary(
        currencySummaries: List<CurrencyCashFlowSummary>,
        reportingCurrency: Currency,
        exchangeRates: List<ExchangeRate>,
        asOfEpochMs: Long
    ): ConsolidatedReportSummary {
        var totalIncome = 0L
        var totalExpense = 0L
        val unavailable = mutableListOf<Currency>()
        val appliedRates = mutableListOf<AppliedExchangeRateInfo>()

        for (summary in currencySummaries) {
            if (summary.currency.code == reportingCurrency.code) {
                totalIncome = Math.addExact(totalIncome, summary.incomeMinorUnits)
                totalExpense = Math.addExact(totalExpense, summary.expenseMinorUnits)
            } else {
                val rate = ExchangeRate.selectEffectiveRate(
                    rates = exchangeRates,
                    baseCode = summary.currency.code,
                    targetCode = reportingCurrency.code,
                    asOfEpochMs = asOfEpochMs
                )

                if (rate == null) {
                    unavailable.add(summary.currency)
                } else {
                    val convertedInc = rate.convert(Money(summary.incomeMinorUnits, summary.currency), reportingCurrency)
                    val convertedExp = rate.convert(Money(summary.expenseMinorUnits, summary.currency), reportingCurrency)
                    if (convertedInc.isSuccess && convertedExp.isSuccess) {
                        val nextIncome = runCatching {
                            Math.addExact(totalIncome, convertedInc.getOrThrow().minorUnits)
                        }
                        val nextExpense = runCatching {
                            Math.addExact(totalExpense, convertedExp.getOrThrow().minorUnits)
                        }
                        if (nextIncome.isSuccess && nextExpense.isSuccess) {
                            totalIncome = nextIncome.getOrThrow()
                            totalExpense = nextExpense.getOrThrow()
                            appliedRates.add(
                                AppliedExchangeRateInfo(
                                    baseCurrencyCode = rate.baseCurrencyCode,
                                    targetCurrencyCode = rate.targetCurrencyCode,
                                    rate = rate.rate,
                                    effectiveTimestampEpochMs = rate.timestampEpochMs
                                )
                            )
                        } else {
                            unavailable.add(summary.currency)
                        }
                    } else {
                        unavailable.add(summary.currency)
                    }
                }
            }
        }

        return ConsolidatedReportSummary(
            reportingCurrency = reportingCurrency,
            totalIncomeMinorUnits = totalIncome,
            totalExpenseMinorUnits = totalExpense,
            netCashFlowMinorUnits = Math.subtractExact(totalIncome, totalExpense),
            conversionUnavailableCurrencies = unavailable.sortedBy { it.code },
            appliedRates = appliedRates.sortedBy { it.baseCurrencyCode }
        )
    }
}
