package com.walletq.feature.reports

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.VibrantCoral
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantEmerald
import com.walletq.core.designsystem.WalletQMonetaryTypography
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQLoadingState
import com.walletq.core.designsystem.component.WalletQSectionHeader
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.BudgetSpendingSummary
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.TagMatchMode
import com.walletq.core.model.report.AccountBalanceDistributionItem
import com.walletq.core.model.report.CategoryBreakdownItem
import com.walletq.core.model.report.ConsolidatedReportSummary
import com.walletq.core.model.report.CurrencyCashFlowSummary
import com.walletq.core.model.report.CurrencyPeriodComparison
import com.walletq.core.model.report.MetricComparison
import com.walletq.core.model.report.ReportingPeriodPreset
import com.walletq.core.model.report.TrendDirection
import com.walletq.feature.accounts.components.AccountVisuals
import com.walletq.feature.activity.categoryIconFor
import com.walletq.feature.reports.components.CashFlowTrendChart
import com.walletq.feature.reports.components.ProportionProgressBar

@Composable
fun ReportsScreen(
    onOpenDrawer: () -> Unit = {},
    onNavigateToExchangeRates: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val csvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val csv = viewModel.buildCsvExportContent()
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(csv)
                } ?: error("Unable to open destination file.")
            }.onSuccess {
                viewModel.notifyExportStatus("Transactions exported to CSV.")
            }.onFailure { error ->
                viewModel.notifyExportStatus(error.message ?: "CSV export failed.")
            }
        }
    }

    ReportsScreenContent(
        uiState = uiState,
        onOpenDrawer = onOpenDrawer,
        onNavigateToExchangeRates = onNavigateToExchangeRates,
        onPresetSelected = viewModel::selectPreset,
        onCustomRangeSelected = viewModel::selectCustomRange,
        onCurrencySelected = viewModel::selectCurrency,
        onTagToggled = viewModel::toggleTagFilter,
        onTagMatchModeSelected = viewModel::selectTagMatchMode,
        onClearTags = viewModel::clearTagFilters,
        onExportCsvClick = {
            val safeProfile = uiState.activeProfileName.lowercase().replace(Regex("[^a-z0-9]+"), "-")
                .trim('-').ifEmpty { "walletq" }
            csvLauncher.launch("walletq-$safeProfile-transactions.csv")
        },
        onValidationDismissed = viewModel::clearValidationMessage,
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreenContent(
    uiState: ReportsUiState,
    onOpenDrawer: () -> Unit = {},
    onNavigateToExchangeRates: () -> Unit = {},
    onPresetSelected: (ReportingPeriodPreset) -> Unit = {},
    onCustomRangeSelected: (Long, Long) -> Unit = { _, _ -> },
    onCurrencySelected: (String) -> Unit = {},
    onTagToggled: (String) -> Unit = {},
    onTagMatchModeSelected: (TagMatchMode) -> Unit = {},
    onClearTags: () -> Unit = {},
    onExportCsvClick: () -> Unit = {},
    onValidationDismissed: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var showDateRangeDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.validationMessage) {
        val message = uiState.validationMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onValidationDismissed()
        }
    }

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            WalletQTopBar(
                title = "Financial Reports",
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Outlined.Menu,
                            contentDescription = "Open navigation menu"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onExportCsvClick) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Export transactions CSV",
                            tint = tokens.secondaryText
                        )
                    }
                    IconButton(onClick = { showDateRangeDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = "Select custom date range",
                            tint = if (uiState.selectedPreset == ReportingPeriodPreset.CUSTOM) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                tokens.secondaryText
                            }
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = modifier
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                WalletQLoadingState(
                    message = "Building financial reports...",
                    modifier = Modifier.padding(innerPadding)
                )
            }

            uiState.errorMessage != null -> {
                WalletQEmptyState(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "Unable to Load Reports",
                    message = uiState.errorMessage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            else -> {
                val report = uiState.report
                val selectedCurrencyCode = uiState.selectedCurrencyCode
                val activeCurrencySummary = report?.currencySummaries?.find {
                    it.currency.code == selectedCurrencyCode
                } ?: report?.currencySummaries?.firstOrNull()
                val activeCurrencyCode = activeCurrencySummary?.currency?.code ?: selectedCurrencyCode

                val availableCurrencies = report?.let {
                    (it.currencySummaries.map { c -> c.currency.code } +
                        it.accountDistributions.map { a -> a.account.currency.code }).distinct()
                }.orEmpty()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Profile & Period Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimensions.screenHorizontalPadding, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = tokens.elevatedSurface,
                            border = BorderStroke(1.dp, tokens.subtleBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = uiState.activeProfileName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.primaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (report != null) {
                            Text(
                                text = report.dateRange.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Period Selector Chips
                    LazyRow(
                        contentPadding = PaddingValues(
                            horizontal = Dimensions.screenHorizontalPadding,
                            vertical = Dimensions.spaceSmall
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                    ) {
                        items(ReportingPeriodPreset.entries, key = { it.name }) { preset ->
                            WalletQFilterChip(
                                selected = uiState.selectedPreset == preset,
                                label = preset.label,
                                onClick = {
                                    if (preset == ReportingPeriodPreset.CUSTOM) {
                                        showDateRangeDialog = true
                                    } else {
                                        onPresetSelected(preset)
                                    }
                                }
                            )
                        }
                    }

                    // Tag Filter Chips
                    if (uiState.availableTags.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(
                                horizontal = Dimensions.screenHorizontalPadding,
                                vertical = 2.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                        ) {
                            if (uiState.selectedTagIds.isNotEmpty()) {
                                item(key = "clear_tags") {
                                    WalletQFilterChip(
                                        selected = false,
                                        label = "All Tags",
                                        onClick = onClearTags
                                    )
                                }
                            }
                            if (uiState.selectedTagIds.size > 1) {
                                item(key = "tag_match_mode") {
                                    val nextMode = if (uiState.tagMatchMode == TagMatchMode.ANY) {
                                        TagMatchMode.ALL
                                    } else {
                                        TagMatchMode.ANY
                                    }
                                    WalletQFilterChip(
                                        selected = true,
                                        label = uiState.tagMatchMode.label,
                                        onClick = { onTagMatchModeSelected(nextMode) }
                                    )
                                }
                            }
                            items(uiState.availableTags, key = { it.id }) { tag ->
                                WalletQFilterChip(
                                    selected = tag.id in uiState.selectedTagIds,
                                    label = if (tag.isArchived) "${tag.name} (Archived)" else tag.name,
                                    onClick = { onTagToggled(tag.id) }
                                )
                            }
                        }
                    }

                    // Currency Selector when multiple currencies exist
                    if (availableCurrencies.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(
                                horizontal = Dimensions.screenHorizontalPadding,
                                vertical = 2.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                        ) {
                            items(availableCurrencies, key = { it }) { code ->
                                WalletQFilterChip(
                                    selected = code == activeCurrencyCode,
                                    label = code,
                                    onClick = { onCurrencySelected(code) }
                                )
                            }
                        }
                    }

                    val hasTransactions = report != null && report.currencySummaries.isNotEmpty()
                    val hasAccounts = report != null && report.accountDistributions.isNotEmpty()

                    if (!hasTransactions && !hasAccounts) {
                        WalletQEmptyState(
                            icon = Icons.Outlined.BarChart,
                            title = "No Report Data Yet",
                            message = "Record income, expenses, or add accounts to view cash flow, category breakdowns, and balance distribution for ${report?.dateRange?.label ?: "this period"}.",
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (report != null) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = Dimensions.screenHorizontalPadding,
                                end = Dimensions.screenHorizontalPadding,
                                top = Dimensions.spaceSmall,
                                bottom = Dimensions.spaceLarge
                            ),
                            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                        ) {
                            if (activeCurrencySummary != null) {
                                item(key = "cash_flow_summary") {
                                    CashFlowSummaryCard(summary = activeCurrencySummary)
                                }
                            } else {
                                item(key = "period_no_transactions") {
                                    WalletQCard {
                                        Text(
                                            text = "No Transactions in ${report.dateRange.label}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.primaryText
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Try selecting a wider reporting period or record transactions in Activity.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.secondaryText
                                        )
                                    }
                                }
                            }

                            if (report.consolidatedSummary != null) {
                                item(key = "consolidated_summary") {
                                    ConsolidatedCurrencyCard(
                                        consolidated = report.consolidatedSummary,
                                        onManageRatesClick = onNavigateToExchangeRates
                                    )
                                }
                            }

                            val comparison = report.periodComparisons.find {
                                it.currency.code == activeCurrencyCode
                            }
                            if (comparison != null) {
                                item(key = "period_comparison") {
                                    PeriodComparisonCard(
                                        comparison = comparison,
                                        previousPeriodLabel = report.precedingDateRange.label
                                    )
                                }
                            }

                            val currencyTrends = report.monthlyTrends.filter {
                                it.currency.code == activeCurrencyCode
                            }
                            if (currencyTrends.isNotEmpty()) {
                                item(key = "trend_chart") {
                                    WalletQCard {
                                        WalletQSectionHeader(
                                            title = "Cash Flow Trend",
                                            trailingText = activeCurrencyCode
                                        )
                                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                        CashFlowTrendChart(points = currencyTrends)
                                    }
                                }
                            }

                            val expensesForCurrency = report.expenseByCategory.filter {
                                it.currency.code == activeCurrencyCode
                            }
                            if (expensesForCurrency.isNotEmpty()) {
                                item(key = "expense_breakdown") {
                                    CategoryBreakdownCard(
                                        title = "Expenses by Category",
                                        items = expensesForCurrency,
                                        accentColor = VibrantCoral
                                    )
                                }
                            }

                            val incomeForCurrency = report.incomeByCategory.filter {
                                it.currency.code == activeCurrencyCode
                            }
                            if (incomeForCurrency.isNotEmpty()) {
                                item(key = "income_breakdown") {
                                    CategoryBreakdownCard(
                                        title = "Income by Category",
                                        items = incomeForCurrency,
                                        accentColor = VibrantEmerald
                                    )
                                }
                            }

                            if (report.accountDistributions.isNotEmpty()) {
                                item(key = "account_distribution") {
                                    AccountDistributionCard(items = report.accountDistributions)
                                }
                            }

                            if (report.budgetSummaries.isNotEmpty()) {
                                item(key = "budget_comparison") {
                                    BudgetComparisonCard(summaries = report.budgetSummaries)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDateRangeDialog) {
        val dateRangePickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = uiState.customStartEpochMs,
            initialSelectedEndDateMillis = uiState.customEndEpochMs
        )
        DatePickerDialog(
            onDismissRequest = { showDateRangeDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = dateRangePickerState.selectedStartDateMillis
                        val end = dateRangePickerState.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            onCustomRangeSelected(start, end)
                        }
                        showDateRangeDialog = false
                    },
                    enabled = dateRangePickerState.selectedStartDateMillis != null
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDateRangeDialog = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DateRangePicker(
                state = dateRangePickerState,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CashFlowSummaryCard(summary: CurrencyCashFlowSummary) {
    val tokens = WalletQThemeTokens.colors
    val incomeMoney = Money(summary.incomeMinorUnits, summary.currency)
    val expenseMoney = Money(summary.expenseMinorUnits, summary.currency)
    val netMoney = Money(summary.netCashFlowMinorUnits, summary.currency)

    WalletQCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Net Cash Flow",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.secondaryText
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = tokens.elevatedSurface
            ) {
                Text(
                    text = summary.currency.code,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.primaryText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = netMoney.format(),
            style = WalletQMonetaryTypography.large,
            color = if (summary.netCashFlowMinorUnits >= 0L) IncomeGreen else ExpenseRed
        )
        summary.expenseToIncomeRatioPercent?.let { ratio ->
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Expense-to-Income Ratio: ${ratio.toPlainString()}%",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.secondaryText
            )
        }
        Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "Total Income",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondaryText
                )
                Text(
                    text = incomeMoney.format(),
                    style = WalletQMonetaryTypography.medium,
                    color = IncomeGreen
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Total Expenses",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondaryText
                )
                Text(
                    text = expenseMoney.format(),
                    style = WalletQMonetaryTypography.medium,
                    color = ExpenseRed
                )
            }
        }
    }
}

@Composable
private fun ConsolidatedCurrencyCard(
    consolidated: ConsolidatedReportSummary,
    onManageRatesClick: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Consolidated (${consolidated.reportingCurrency.code})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = tokens.primaryText
            )
            TextButton(onClick = onManageRatesClick) {
                Text("Manage Rates")
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Net: ${Money(consolidated.netCashFlowMinorUnits, consolidated.reportingCurrency).format()}",
            style = WalletQMonetaryTypography.medium,
            color = if (consolidated.netCashFlowMinorUnits >= 0L) IncomeGreen else ExpenseRed
        )
        if (consolidated.appliedRates.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Rates used: ${
                    consolidated.appliedRates.joinToString(" • ") { info ->
                        "1 ${info.baseCurrencyCode} = ${info.rate.stripTrailingZeros().toPlainString()} ${info.targetCurrencyCode}"
                    }
                }",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.secondaryText
            )
        }
        if (consolidated.conversionUnavailableCurrencies.isNotEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Conversion unavailable (missing rate): ${
                    consolidated.conversionUnavailableCurrencies.joinToString { it.code }
                }",
                style = MaterialTheme.typography.labelSmall,
                color = ExpenseRed
            )
        }
    }
}

@Composable
private fun PeriodComparisonCard(
    comparison: CurrencyPeriodComparison,
    previousPeriodLabel: String
) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard {
        WalletQSectionHeader(
            title = "Period Comparison",
            trailingText = "vs $previousPeriodLabel"
        )
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        ComparisonMetricRow("Income", comparison.income, comparison.currency, higherIsBetter = true)
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        ComparisonMetricRow("Expenses", comparison.expense, comparison.currency, higherIsBetter = false)
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        ComparisonMetricRow("Net Cash Flow", comparison.netCashFlow, comparison.currency, higherIsBetter = true)
    }
}

@Composable
private fun ComparisonMetricRow(
    label: String,
    metric: MetricComparison,
    currency: Currency,
    higherIsBetter: Boolean
) {
    val tokens = WalletQThemeTokens.colors
    val statusColor = when (metric.direction) {
        TrendDirection.INCREASED -> if (higherIsBetter) IncomeGreen else ExpenseRed
        TrendDirection.DECREASED -> if (higherIsBetter) ExpenseRed else IncomeGreen
        TrendDirection.UNCHANGED, TrendDirection.NO_PREVIOUS_DATA -> tokens.secondaryText
    }
    val pctText = metric.percentageChange?.let { pct ->
        val sign = if (pct.signum() > 0) "+" else ""
        " ($sign${pct.toPlainString()}%)"
    }.orEmpty()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.primaryText
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${metric.direction.label}$pctText",
                style = MaterialTheme.typography.labelMedium,
                color = statusColor,
                fontWeight = FontWeight.SemiBold
            )
            if (metric.direction != TrendDirection.NO_PREVIOUS_DATA) {
                val sign = if (metric.deltaMinorUnits > 0L) "+" else ""
                Text(
                    text = "$sign${Money(metric.deltaMinorUnits, currency).format()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondaryText
                )
            }
        }
    }
}

@Composable
private fun CategoryBreakdownCard(
    title: String,
    items: List<CategoryBreakdownItem>,
    accentColor: Color
) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard {
        WalletQSectionHeader(
            title = title,
            trailingText = "${items.size} categories"
        )
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        items.forEachIndexed { index, item ->
            if (index > 0) Spacer(modifier = Modifier.height(Dimensions.spaceMediumSmall))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = categoryIconFor(item.iconIdentifier ?: ""),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column {
                            Text(
                                text = if (item.isArchived) "${item.categoryName} (Archived)" else item.categoryName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.transactionCount} tx • ${item.percentageOfTotal.toPlainString()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.secondaryText
                            )
                        }
                    }
                    Text(
                        text = Money(item.totalMinorUnits, item.currency).format(),
                        style = WalletQMonetaryTypography.small,
                        color = tokens.primaryText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ProportionProgressBar(
                    fraction = item.percentageOfTotal.toFloat() / 100f,
                    fillColor = accentColor,
                    trackColor = tokens.elevatedSurface
                )
            }
        }
    }
}

@Composable
private fun AccountDistributionCard(items: List<AccountBalanceDistributionItem>) {
    val tokens = WalletQThemeTokens.colors
    val groupedByCurrency = items.groupBy { it.account.currency.code }

    WalletQCard {
        WalletQSectionHeader(
            title = "Account Balance Distribution",
            trailingText = "${items.size} active"
        )
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        groupedByCurrency.forEach { (currencyCode, groupItems) ->
            if (groupedByCurrency.size > 1) {
                Text(
                    text = currencyCode,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            groupItems.forEach { dist ->
                val account = dist.account
                val money = Money(dist.balanceMinorUnits, account.currency)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AccountVisuals.resolveIcon(account.type, account.iconIdentifier),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = account.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = tokens.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                append(account.type.displayName)
                                if (dist.isLiability) {
                                    append(" • Liability")
                                } else if (dist.percentageOfCurrencyTotal != null) {
                                    append(" • ${dist.percentageOfCurrencyTotal.toPlainString()}%")
                                }
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dist.isLiability) ExpenseRed else tokens.secondaryText
                            )
                        }
                    }
                    Text(
                        text = if (dist.isLiability) "-${(-money).format()}" else money.format(),
                        style = WalletQMonetaryTypography.small,
                        color = if (dist.isLiability) ExpenseRed else tokens.primaryText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        }
    }
}

@Composable
private fun BudgetComparisonCard(summaries: List<BudgetSpendingSummary>) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard {
        WalletQSectionHeader(
            title = "Budget Comparison",
            trailingText = "${summaries.size} active"
        )
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        summaries.forEachIndexed { index, summary ->
            if (index > 0) Spacer(modifier = Modifier.height(Dimensions.spaceMediumSmall))
            val budget = summary.budget
            val currency = budget.currency
            val spentMoney = Money(summary.actualSpendingMinorUnits, currency)
            val allocatedMoney = Money(budget.allocatedAmountMinorUnits, currency)
            val remainingMoney = Money(summary.remainingMinorUnits, currency)
            val isOver = summary.overBudgetMinorUnits > 0L
            val barColor = if (isOver) ExpenseRed else VibrantElectricBlue

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = budget.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.primaryText,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "${spentMoney.format()} / ${allocatedMoney.format()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isOver) ExpenseRed else tokens.primaryText,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ProportionProgressBar(
                    fraction = summary.percentageConsumed.toFloat() / 100f,
                    fillColor = barColor,
                    trackColor = tokens.elevatedSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isOver) {
                            "Over budget by ${Money(summary.overBudgetMinorUnits, currency).format()}"
                        } else {
                            "Remaining: ${remainingMoney.format()}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOver) ExpenseRed else tokens.secondaryText
                    )
                    Text(
                        text = "${summary.percentageConsumed}% used",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOver) ExpenseRed else tokens.secondaryText
                    )
                }
            }
        }
    }
}
