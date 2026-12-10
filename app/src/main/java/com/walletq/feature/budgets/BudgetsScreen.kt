package com.walletq.feature.budgets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Budget
import com.walletq.core.model.BudgetSpendingSummary
import com.walletq.core.model.Category
import com.walletq.core.model.Money
import com.walletq.feature.budgets.components.BudgetAlertsSection
import com.walletq.feature.budgets.components.BudgetThresholdSheet
import com.walletq.feature.budgets.components.CategoryDrillDownSheet
import com.walletq.feature.budgets.components.MultiMonthComparisonSection
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BudgetsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BudgetViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val formState by viewModel.formState.collectAsStateWithLifecycle()
    val thresholdFormState by viewModel.thresholdFormState.collectAsStateWithLifecycle()

    BudgetsScreenContent(
        uiState = uiState,
        formState = formState,
        thresholdFormState = thresholdFormState,
        onBackClick = onBackClick,
        onShowArchivedToggled = viewModel::onShowArchivedToggled,
        onCreateBudgetClick = viewModel::openCreateBudgetSheet,
        onEditBudgetClick = viewModel::openEditBudgetSheet,
        onArchiveBudgetClick = viewModel::archiveBudget,
        onUnarchiveBudgetClick = viewModel::unarchiveBudget,
        onDeleteBudgetClick = viewModel::deleteBudget,
        onNameChanged = viewModel::onNameChanged,
        onYearMonthChanged = viewModel::onYearMonthChanged,
        onCurrencyChanged = viewModel::onCurrencyChanged,
        onAllocatedAmountChanged = viewModel::onAllocatedAmountChanged,
        onAddCategoryAllocation = viewModel::addCategoryAllocation,
        onCategoryAmountChanged = viewModel::updateCategoryAllocationAmount,
        onRemoveCategoryAllocation = viewModel::removeCategoryAllocation,
        onSubmitForm = viewModel::submitBudgetForm,
        onDismissForm = viewModel::dismissFormSheet,
        onComparisonCurrencySelected = viewModel::onComparisonCurrencySelected,
        onCategoryDrillDownClick = viewModel::openCategoryDrillDown,
        onDismissCategoryDrillDown = viewModel::dismissCategoryDrillDown,
        onOpenThresholdSheet = viewModel::openThresholdSheet,
        onDismissThresholdSheet = viewModel::dismissThresholdSheet,
        onThresholdInputsChanged = viewModel::onThresholdInputsChanged,
        onSaveThresholdConfig = viewModel::saveThresholdConfig,
        onResetThresholdDefaults = viewModel::resetThresholdDefaults,
        onSnackbarConsumed = viewModel::consumeSnackbar,
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetsScreenContent(
    uiState: BudgetsUiState,
    formState: BudgetFormState,
    thresholdFormState: BudgetThresholdFormState = BudgetThresholdFormState(),
    onBackClick: () -> Unit,
    onShowArchivedToggled: (Boolean) -> Unit,
    onCreateBudgetClick: () -> Unit,
    onEditBudgetClick: (Budget) -> Unit,
    onArchiveBudgetClick: (String) -> Unit,
    onUnarchiveBudgetClick: (String) -> Unit,
    onDeleteBudgetClick: (String) -> Unit = {},
    onNameChanged: (String) -> Unit,
    onYearMonthChanged: (YearMonth) -> Unit,
    onCurrencyChanged: (String) -> Unit,
    onAllocatedAmountChanged: (String) -> Unit,
    onAddCategoryAllocation: (String) -> Unit,
    onCategoryAmountChanged: (String, String) -> Unit,
    onRemoveCategoryAllocation: (String) -> Unit,
    onSubmitForm: () -> Unit,
    onDismissForm: () -> Unit,
    onComparisonCurrencySelected: (String) -> Unit = {},
    onCategoryDrillDownClick: (String, String) -> Unit = { _, _ -> },
    onDismissCategoryDrillDown: () -> Unit = {},
    onOpenThresholdSheet: () -> Unit = {},
    onDismissThresholdSheet: () -> Unit = {},
    onThresholdInputsChanged: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onSaveThresholdConfig: () -> Unit = {},
    onResetThresholdDefaults: () -> Unit = {},
    onSnackbarConsumed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var deleteCandidate by remember { mutableStateOf<Budget?>(null) }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onSnackbarConsumed()
        }
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Budgets",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!uiState.isLoading) {
                ExtendedFloatingActionButton(
                    onClick = onCreateBudgetClick,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Create Budget") }
                )
            }
        },
        modifier = modifier
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }

            uiState.errorMessage != null -> {
                WalletQEmptyState(
                    icon = Icons.Outlined.ErrorOutline,
                    title = "Unable to Load Budgets",
                    message = uiState.errorMessage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Dimensions.spaceMedium, vertical = Dimensions.spaceSmall),
                        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                    ) {
                        FilterChip(
                            selected = uiState.filterState.showArchived,
                            onClick = { onShowArchivedToggled(!uiState.filterState.showArchived) },
                            label = { Text("Show Archived") }
                        )
                    }

                    if (uiState.budgetSummaries.isEmpty()) {
                        WalletQEmptyState(
                            icon = Icons.Outlined.Savings,
                            title = "No Budgets Found",
                            message = "Create a monthly budget to track spending limits by currency and category.",
                            actionButton = {
                                Button(onClick = onCreateBudgetClick) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(Dimensions.spaceSmall))
                                    Text("Create Budget")
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = Dimensions.spaceMedium,
                                end = Dimensions.spaceMedium,
                                top = Dimensions.spaceSmall,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                        ) {
                            item(key = "budget_alerts") {
                                BudgetAlertsSection(
                                    alerts = uiState.activeAlerts,
                                    alertConfig = uiState.alertConfig,
                                    onConfigureThresholds = onOpenThresholdSheet
                                )
                            }

                            uiState.multiMonthComparison?.let { comparison ->
                                item(key = "multi_month_comparison") {
                                    MultiMonthComparisonSection(
                                        comparison = comparison,
                                        availableCurrencies = uiState.availableComparisonCurrencies,
                                        selectedCurrency = uiState.selectedComparisonCurrency,
                                        onCurrencySelected = onComparisonCurrencySelected
                                    )
                                }
                            }

                            items(
                                items = uiState.budgetSummaries,
                                key = { it.budget.id }
                            ) { summary ->
                                BudgetCard(
                                    summary = summary,
                                    categoriesById = uiState.categoriesById,
                                    onEditClick = { onEditBudgetClick(summary.budget) },
                                    onArchiveClick = { onArchiveBudgetClick(summary.budget.id) },
                                    onUnarchiveClick = { onUnarchiveBudgetClick(summary.budget.id) },
                                    onDeleteClick = { deleteCandidate = summary.budget },
                                    onCategoryClick = { categoryId ->
                                        onCategoryDrillDownClick(summary.budget.id, categoryId)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.isFormSheetOpen) {
        AddEditBudgetSheet(
            formState = formState,
            expenseCategories = uiState.expenseCategories,
            categoriesById = uiState.categoriesById,
            onNameChanged = onNameChanged,
            onYearMonthChanged = onYearMonthChanged,
            onCurrencyChanged = onCurrencyChanged,
            onAllocatedAmountChanged = onAllocatedAmountChanged,
            onAddCategoryAllocation = onAddCategoryAllocation,
            onCategoryAmountChanged = onCategoryAmountChanged,
            onRemoveCategoryAllocation = onRemoveCategoryAllocation,
            onSubmit = onSubmitForm,
            onDismiss = onDismissForm
        )
    }

    uiState.categoryDrillDown?.let { drillDown ->
        CategoryDrillDownSheet(
            data = drillDown,
            onDismiss = onDismissCategoryDrillDown
        )
    }

    if (uiState.isThresholdSheetOpen) {
        BudgetThresholdSheet(
            formState = thresholdFormState,
            onInfoChanged = {
                onThresholdInputsChanged(
                    it,
                    thresholdFormState.warningInput,
                    thresholdFormState.highWarningInput,
                    thresholdFormState.exhaustedInput
                )
            },
            onWarningChanged = {
                onThresholdInputsChanged(
                    thresholdFormState.infoInput,
                    it,
                    thresholdFormState.highWarningInput,
                    thresholdFormState.exhaustedInput
                )
            },
            onHighWarningChanged = {
                onThresholdInputsChanged(
                    thresholdFormState.infoInput,
                    thresholdFormState.warningInput,
                    it,
                    thresholdFormState.exhaustedInput
                )
            },
            onExhaustedChanged = {
                onThresholdInputsChanged(
                    thresholdFormState.infoInput,
                    thresholdFormState.warningInput,
                    thresholdFormState.highWarningInput,
                    it
                )
            },
            onResetDefaults = onResetThresholdDefaults,
            onSave = onSaveThresholdConfig,
            onDismiss = onDismissThresholdSheet
        )
    }

    deleteCandidate?.let { budget ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete '${budget.name}'?") },
            text = { Text("This budget cannot be restored after deletion.") },
            confirmButton = {
                TextButton(onClick = { deleteCandidate = null; onDeleteBudgetClick(budget.id) }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun BudgetCard(
    summary: BudgetSpendingSummary,
    categoriesById: Map<String, Category>,
    onEditClick: () -> Unit,
    onArchiveClick: () -> Unit,
    onUnarchiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onCategoryClick: (String) -> Unit
) {
    val budget = summary.budget
    val monthLabel = remember(budget.startDateEpochMs) {
        Instant.ofEpochMilli(budget.startDateEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))
    }
    val allocatedMoney = Money(summary.allocatedMinorUnits, budget.currency)
    val spentMoney = Money(summary.actualSpendingMinorUnits, budget.currency)
    val remainingMoney = Money(summary.remainingMinorUnits, budget.currency)
    val overMoney = Money(summary.overBudgetMinorUnits, budget.currency)
    val isOver = summary.overBudgetMinorUnits > 0L

    WalletQCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = budget.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "$monthLabel • ${budget.currency.code}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = if (budget.isArchived) onUnarchiveClick else onArchiveClick) {
                Icon(
                    if (budget.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    contentDescription = if (budget.isArchived) "Restore budget" else "Archive budget"
                )
            }
            IconButton(onClick = onDeleteClick) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete budget", tint = MaterialTheme.colorScheme.error)
            }
            if (budget.isArchived) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        text = "Archived",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        val progress = (summary.percentageConsumed.coerceIn(0, 100)) / 100f
        LinearProgressIndicator(
            progress = { progress },
            color = if (isOver) ExpenseRed else MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Spent: ${spentMoney.format()}",
                style = MaterialTheme.typography.bodySmall,
                color = if (isOver) ExpenseRed else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Limit: ${allocatedMoney.format()}",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
        }

        Text(
            text = if (isOver) {
                "Over budget by ${overMoney.format()} (${summary.percentageConsumed}%)"
            } else {
                "Remaining: ${remainingMoney.format()} (${summary.percentageConsumed}%)"
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (isOver) ExpenseRed else IncomeGreen
        )

        if (summary.categorySummaries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            summary.categorySummaries.forEach { catSum ->
                val category = categoriesById[catSum.categoryId]
                val catName = when {
                    category == null -> "Unavailable category"
                    category.isArchived -> "${category.name} (Archived)"
                    else -> category.name
                }
                val catSpent = Money(catSum.actualSpendingMinorUnits, budget.currency).format()
                val catAlloc = Money(catSum.allocatedMinorUnits, budget.currency).format()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCategoryClick(catSum.categoryId) }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "• $catName: $catSpent / $catAlloc (${catSum.percentageConsumed}%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (catSum.overBudgetMinorUnits > 0L) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = "Inspect $catName",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onEditClick) {
                Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Edit")
            }
        }
    }
}
