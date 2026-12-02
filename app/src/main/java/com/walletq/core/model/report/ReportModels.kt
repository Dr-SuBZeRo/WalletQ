package com.walletq.core.model.report

import com.walletq.core.model.Account
import com.walletq.core.model.BudgetSpendingSummary
import com.walletq.core.model.Currency
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class ReportingPeriodPreset(val label: String) {
    THIS_MONTH("This Month"),
    PREVIOUS_MONTH("Previous Month"),
    LAST_3_MONTHS("Last 3 Months"),
    LAST_6_MONTHS("Last 6 Months"),
    THIS_YEAR("This Year"),
    PREVIOUS_YEAR("Previous Year"),
    CUSTOM("Custom")
}

data class ReportingDateRange(
    val startEpochMs: Long,
    val endEpochMs: Long,
    val label: String,
    val startDate: LocalDate,
    val endDate: LocalDate
) {
    init {
        require(startEpochMs <= endEpochMs) { "Start date must not be after end date." }
        require(!startDate.isAfter(endDate)) { "Start date must not be after end date." }
    }

    fun monthSlots(): List<YearMonth> {
        val result = mutableListOf<YearMonth>()
        var cursor = YearMonth.from(startDate)
        val endMonth = YearMonth.from(endDate)
        while (!cursor.isAfter(endMonth)) {
            result.add(cursor)
            cursor = cursor.plusMonths(1)
        }
        return result
    }

    companion object {
        private val dateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
        private val monthFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())

        fun fromDates(
            startDate: LocalDate,
            endDate: LocalDate,
            label: String? = null,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ReportingDateRange {
            require(!startDate.isAfter(endDate)) { "Start date cannot be after end date." }
            val startMs = startDate.atStartOfDay(zoneId).toInstant().toEpochMilli()
            val endMs = endDate.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
            val resolvedLabel = label ?: "${startDate.format(dateFormatter)} – ${endDate.format(dateFormatter)}"
            return ReportingDateRange(
                startEpochMs = startMs,
                endEpochMs = endMs,
                label = resolvedLabel,
                startDate = startDate,
                endDate = endDate
            )
        }

        fun forPreset(
            preset: ReportingPeriodPreset,
            today: LocalDate = LocalDate.now(),
            customStartEpochMs: Long? = null,
            customEndEpochMs: Long? = null,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ReportingDateRange {
            val currentMonth = YearMonth.from(today)
            return when (preset) {
                ReportingPeriodPreset.THIS_MONTH -> {
                    val start = currentMonth.atDay(1)
                    val end = currentMonth.atEndOfMonth()
                    fromDates(start, end, currentMonth.format(monthFormatter), zoneId)
                }

                ReportingPeriodPreset.PREVIOUS_MONTH -> {
                    val prev = currentMonth.minusMonths(1)
                    fromDates(prev.atDay(1), prev.atEndOfMonth(), prev.format(monthFormatter), zoneId)
                }

                ReportingPeriodPreset.LAST_3_MONTHS -> {
                    val startMonth = currentMonth.minusMonths(2)
                    fromDates(
                        startMonth.atDay(1),
                        currentMonth.atEndOfMonth(),
                        "${startMonth.format(monthFormatter)} – ${currentMonth.format(monthFormatter)}",
                        zoneId
                    )
                }

                ReportingPeriodPreset.LAST_6_MONTHS -> {
                    val startMonth = currentMonth.minusMonths(5)
                    fromDates(
                        startMonth.atDay(1),
                        currentMonth.atEndOfMonth(),
                        "${startMonth.format(monthFormatter)} – ${currentMonth.format(monthFormatter)}",
                        zoneId
                    )
                }

                ReportingPeriodPreset.THIS_YEAR -> {
                    val start = LocalDate.of(today.year, 1, 1)
                    val end = LocalDate.of(today.year, 12, 31)
                    fromDates(start, end, today.year.toString(), zoneId)
                }

                ReportingPeriodPreset.PREVIOUS_YEAR -> {
                    val prevYear = today.year - 1
                    val start = LocalDate.of(prevYear, 1, 1)
                    val end = LocalDate.of(prevYear, 12, 31)
                    fromDates(start, end, prevYear.toString(), zoneId)
                }

                ReportingPeriodPreset.CUSTOM -> {
                    val start = customStartEpochMs?.let {
                        Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
                    } ?: currentMonth.atDay(1)
                    val end = customEndEpochMs?.let {
                        Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate()
                    } ?: today
                    val safeEnd = if (end.isBefore(start)) start else end
                    fromDates(start, safeEnd, null, zoneId)
                }
            }
        }

        fun precedingRange(
            preset: ReportingPeriodPreset,
            current: ReportingDateRange,
            zoneId: ZoneId = ZoneId.systemDefault()
        ): ReportingDateRange {
            return when (preset) {
                ReportingPeriodPreset.THIS_MONTH,
                ReportingPeriodPreset.PREVIOUS_MONTH -> {
                    val prevMonth = YearMonth.from(current.startDate).minusMonths(1)
                    fromDates(prevMonth.atDay(1), prevMonth.atEndOfMonth(), prevMonth.format(monthFormatter), zoneId)
                }

                ReportingPeriodPreset.LAST_3_MONTHS -> {
                    val endMonth = YearMonth.from(current.startDate).minusMonths(1)
                    val startMonth = endMonth.minusMonths(2)
                    fromDates(
                        startMonth.atDay(1),
                        endMonth.atEndOfMonth(),
                        "${startMonth.format(monthFormatter)} – ${endMonth.format(monthFormatter)}",
                        zoneId
                    )
                }

                ReportingPeriodPreset.LAST_6_MONTHS -> {
                    val endMonth = YearMonth.from(current.startDate).minusMonths(1)
                    val startMonth = endMonth.minusMonths(5)
                    fromDates(
                        startMonth.atDay(1),
                        endMonth.atEndOfMonth(),
                        "${startMonth.format(monthFormatter)} – ${endMonth.format(monthFormatter)}",
                        zoneId
                    )
                }

                ReportingPeriodPreset.THIS_YEAR,
                ReportingPeriodPreset.PREVIOUS_YEAR -> {
                    val prevYear = current.startDate.year - 1
                    fromDates(
                        LocalDate.of(prevYear, 1, 1),
                        LocalDate.of(prevYear, 12, 31),
                        prevYear.toString(),
                        zoneId
                    )
                }

                ReportingPeriodPreset.CUSTOM -> {
                    val days = ChronoUnit.DAYS.between(current.startDate, current.endDate) + 1L
                    val prevEnd = current.startDate.minusDays(1)
                    val prevStart = prevEnd.minusDays(days - 1L)
                    fromDates(prevStart, prevEnd, null, zoneId)
                }
            }
        }
    }
}

data class CurrencyCashFlowSummary(
    val currency: Currency,
    val incomeMinorUnits: Long,
    val expenseMinorUnits: Long,
    val netCashFlowMinorUnits: Long,
    val expenseToIncomeRatioPercent: BigDecimal?
)

data class MonthlyCashFlowPoint(
    val yearMonth: YearMonth,
    val label: String,
    val currency: Currency,
    val incomeMinorUnits: Long,
    val expenseMinorUnits: Long,
    val netCashFlowMinorUnits: Long
)

data class CategoryBreakdownItem(
    val categoryId: String?,
    val categoryName: String,
    val iconIdentifier: String?,
    val colorIdentifier: String?,
    val isArchived: Boolean,
    val currency: Currency,
    val totalMinorUnits: Long,
    val percentageOfTotal: BigDecimal,
    val transactionCount: Int
)

data class AccountBalanceDistributionItem(
    val account: Account,
    val balanceMinorUnits: Long,
    val isLiability: Boolean,
    val percentageOfCurrencyTotal: BigDecimal?
)

enum class TrendDirection(val label: String) {
    INCREASED("Increased"),
    DECREASED("Decreased"),
    UNCHANGED("Unchanged"),
    NO_PREVIOUS_DATA("No previous-period data")
}

data class MetricComparison(
    val currentMinorUnits: Long,
    val previousMinorUnits: Long,
    val deltaMinorUnits: Long,
    val percentageChange: BigDecimal?,
    val direction: TrendDirection
)

data class CurrencyPeriodComparison(
    val currency: Currency,
    val income: MetricComparison,
    val expense: MetricComparison,
    val netCashFlow: MetricComparison
)

data class AppliedExchangeRateInfo(
    val baseCurrencyCode: String,
    val targetCurrencyCode: String,
    val rate: java.math.BigDecimal,
    val effectiveTimestampEpochMs: Long
)

data class ConsolidatedReportSummary(
    val reportingCurrency: Currency,
    val totalIncomeMinorUnits: Long,
    val totalExpenseMinorUnits: Long,
    val netCashFlowMinorUnits: Long,
    val conversionUnavailableCurrencies: List<Currency>,
    val appliedRates: List<AppliedExchangeRateInfo> = emptyList()
)

data class FinancialReportSnapshot(
    val dateRange: ReportingDateRange,
    val precedingDateRange: ReportingDateRange,
    val currencySummaries: List<CurrencyCashFlowSummary>,
    val monthlyTrends: List<MonthlyCashFlowPoint>,
    val expenseByCategory: List<CategoryBreakdownItem>,
    val incomeByCategory: List<CategoryBreakdownItem>,
    val accountDistributions: List<AccountBalanceDistributionItem>,
    val periodComparisons: List<CurrencyPeriodComparison>,
    val budgetSummaries: List<BudgetSpendingSummary>,
    val consolidatedSummary: ConsolidatedReportSummary?
)
