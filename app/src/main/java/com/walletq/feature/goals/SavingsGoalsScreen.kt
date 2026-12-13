package com.walletq.feature.goals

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Account
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.SavingsGoalEntry
import com.walletq.core.model.SavingsGoalEntryType
import com.walletq.core.model.SavingsGoalProgress
import com.walletq.core.model.SavingsGoalStatus
import com.walletq.core.model.Transaction
import com.walletq.feature.activity.components.AccountSelectorDropdown
import com.walletq.feature.activity.components.CurrencyAmountTextField
import com.walletq.feature.activity.components.DateSelectorField
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SavingsGoalsScreen(
    onBackClick: () -> Unit,
    viewModel: SavingsGoalsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Savings Goals",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openCreateGoal() },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Goal") }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = Dimensions.screenHorizontalPadding,
                    end = Dimensions.screenHorizontalPadding,
                    top = Dimensions.spaceMedium,
                    bottom = 88.dp
                ),
                verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${uiState.profileName.ifBlank { "Active" }} • Earmarks do not alter account balances",
                            style = MaterialTheme.typography.bodySmall,
                            color = WalletQThemeTokens.colors.secondaryText,
                            modifier = Modifier.weight(1f)
                        )
                        WalletQFilterChip(
                            selected = uiState.showArchived,
                            label = "Archived",
                            onClick = viewModel::toggleShowArchived
                        )
                    }
                }

                if (uiState.goalProgressList.isEmpty()) {
                    item {
                        WalletQEmptyState(
                            icon = Icons.Outlined.Savings,
                            title = "No savings goals yet",
                            message = "Create targets for emergencies, travel, or purchases and track contributions and withdrawals."
                        )
                    }
                } else {
                    items(uiState.goalProgressList, key = { it.goal.id }) { progress ->
                        val entries = uiState.entriesByGoalId[progress.goal.id].orEmpty()
                        GoalCard(
                            progress = progress,
                            linkedAccount = progress.goal.linkedAccountId?.let { uiState.accountsById[it] },
                            entries = entries,
                            isHistoryExpanded = uiState.selectedHistoryGoalId == progress.goal.id,
                            onToggleHistory = { viewModel.openHistory(progress.goal.id) },
                            onContribute = { viewModel.openEntryForm(progress.goal, SavingsGoalEntryType.CONTRIBUTION) },
                            onWithdraw = { viewModel.openEntryForm(progress.goal, SavingsGoalEntryType.WITHDRAWAL) },
                            onEdit = { viewModel.openEditGoal(progress.goal) },
                            onTogglePause = { viewModel.setPaused(progress.goal, progress.goal.status != SavingsGoalStatus.PAUSED) },
                            onToggleArchive = { viewModel.setArchived(progress.goal, progress.goal.status != SavingsGoalStatus.ARCHIVED) },
                            onReverseEntry = viewModel::reverseEntry
                        )
                    }
                }
            }
        }
    }

    if (uiState.isGoalFormOpen) {
        GoalFormSheet(
            form = uiState.goalForm,
            accounts = uiState.accounts,
            onUpdate = viewModel::updateGoalForm,
            onDismiss = viewModel::dismissGoalForm,
            onSubmit = viewModel::submitGoalForm
        )
    }

    uiState.entryForm?.let { entryForm ->
        GoalEntrySheet(
            form = entryForm,
            accounts = uiState.accounts.filter { it.currency.code == entryForm.goal.targetAmount.currency.code },
            eligibleTransactions = uiState.eligibleTransactions,
            onUpdate = viewModel::updateEntryForm,
            onDismiss = viewModel::dismissEntryForm,
            onSubmit = viewModel::submitEntryForm
        )
    }
}

@Composable
private fun GoalCard(
    progress: SavingsGoalProgress,
    linkedAccount: Account?,
    entries: List<SavingsGoalEntry>,
    isHistoryExpanded: Boolean,
    onToggleHistory: () -> Unit,
    onContribute: () -> Unit,
    onWithdraw: () -> Unit,
    onEdit: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleArchive: () -> Unit,
    onReverseEntry: (SavingsGoalEntry) -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val goal = progress.goal
    val currency = goal.targetAmount.currency
    val savedMoney = Money(progress.currentSavedMinorUnits, currency)
    val remainingMoney = Money(progress.remainingMinorUnits, currency)
    val tone = when (goal.status) {
        SavingsGoalStatus.COMPLETED -> WalletQStatusTone.SUCCESS
        SavingsGoalStatus.PAUSED -> WalletQStatusTone.WARNING
        SavingsGoalStatus.ARCHIVED -> WalletQStatusTone.NEUTRAL
        SavingsGoalStatus.ACTIVE -> WalletQStatusTone.INFO
    }

    WalletQCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimensions.cardPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = goal.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.primaryText
                        )
                        WalletQStatusBadge(text = goal.status.displayName.uppercase(), tone = tone)
                    }
                    if (linkedAccount != null) {
                        Text(
                            text = "Linked account (info): ${linkedAccount.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    goal.targetLocalDate?.let {
                        Text(
                            text = "Target date: $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                }
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit goal")
                    }
                    if (goal.status != SavingsGoalStatus.ARCHIVED) {
                        IconButton(onClick = onTogglePause) {
                            Icon(
                                imageVector = if (goal.status == SavingsGoalStatus.PAUSED) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                                contentDescription = if (goal.status == SavingsGoalStatus.PAUSED) "Resume goal" else "Pause goal"
                            )
                        }
                    }
                    IconButton(onClick = onToggleArchive) {
                        Icon(
                            imageVector = if (goal.status == SavingsGoalStatus.ARCHIVED) Icons.Outlined.Restore else Icons.Outlined.Archive,
                            contentDescription = if (goal.status == SavingsGoalStatus.ARCHIVED) "Restore goal" else "Archive goal"
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { progress.clampedPercentage },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${savedMoney.format()} / ${goal.targetAmount.format()}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.primaryText
                )
                Text(
                    text = "${progress.rawPercentage.toPlainString()}% • Remaining ${remainingMoney.format()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }

            if (goal.status == SavingsGoalStatus.ACTIVE || goal.status == SavingsGoalStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onContribute, modifier = Modifier.weight(1f)) {
                        Text("Contribute")
                    }
                    OutlinedButton(
                        onClick = onWithdraw,
                        enabled = progress.currentSavedMinorUnits > 0L,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Withdraw")
                    }
                }
            }

            TextButton(onClick = onToggleHistory) {
                Icon(Icons.Outlined.History, contentDescription = null)
                Spacer(modifier = Modifier.padding(4.dp))
                Text(if (isHistoryExpanded) "Hide History (${entries.size})" else "View History (${entries.size})")
            }

            if (isHistoryExpanded) {
                HorizontalDivider()
                if (entries.isEmpty()) {
                    Text(
                        text = "No contributions or withdrawals recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                } else {
                    val dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
                    entries.forEach { entry ->
                        val dateText = Instant.ofEpochMilli(entry.entryDateEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .format(dateFmt)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${entry.entryType.displayName}: ${entry.amount.format()}" +
                                        if (entry.isReversed) " (Reversed)" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = if (entry.isReversed) tokens.secondaryText else tokens.primaryText
                                )
                                Text(
                                    text = buildString {
                                        append(dateText)
                                        if (entry.linkedTransactionId != null) append(" • Linked Tx")
                                        else append(" • Earmark")
                                        entry.description?.let { append(" • $it") }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.secondaryText
                                )
                            }
                            if (!entry.isReversed) {
                                IconButton(onClick = { onReverseEntry(entry) }) {
                                    Icon(Icons.Outlined.Undo, contentDescription = "Reverse entry")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalFormSheet(
    form: GoalFormState,
    accounts: List<Account>,
    onUpdate: ((GoalFormState) -> GoalFormState) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val matchingAccounts = accounts.filter { it.currency.code == form.currencyCode }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (form.isEditing) "Edit Savings Goal" else "New Savings Goal",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = form.name,
                onValueChange = { v -> onUpdate { it.copy(name = v) } },
                label = { Text("Goal Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (!form.isEditing) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Currency.SUPPORTED_CURRENCIES.forEach { curr ->
                        FilterChip(
                            selected = form.currencyCode == curr.code,
                            onClick = { onUpdate { it.copy(currencyCode = curr.code, linkedAccountId = null) } },
                            label = { Text(curr.code) }
                        )
                    }
                }
            }

            CurrencyAmountTextField(
                value = form.targetAmountInput,
                onValueChange = { v -> onUpdate { it.copy(targetAmountInput = v) } },
                currency = Currency.findByCode(form.currencyCode),
                label = "Target Amount"
            )

            if (matchingAccounts.isNotEmpty()) {
                AccountSelectorDropdown(
                    label = "Optional Linked Account (${form.currencyCode})",
                    accounts = matchingAccounts,
                    selectedAccountId = form.linkedAccountId,
                    onAccountSelected = { id -> onUpdate { it.copy(linkedAccountId = id) } }
                )
            }

            DateSelectorField(
                dateEpochMs = (form.targetLocalDate ?: java.time.LocalDate.now().plusMonths(6))
                    .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                onDateSelected = { ms ->
                    val localDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
                    onUpdate { it.copy(targetLocalDate = localDate) }
                },
                label = "Target Date (optional)"
            )

            OutlinedTextField(
                value = form.description,
                onValueChange = { v -> onUpdate { it.copy(description = v) } },
                label = { Text("Notes (optional)") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            form.validationError?.let { error ->
                Text(text = error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = onSubmit, enabled = !form.isSubmitting, modifier = Modifier.weight(1f)) {
                    Text(if (form.isEditing) "Save" else "Create")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun GoalEntrySheet(
    form: GoalEntryFormState,
    accounts: List<Account>,
    eligibleTransactions: List<Transaction>,
    onUpdate: ((GoalEntryFormState) -> GoalEntryFormState) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var txExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "${form.entryType.displayName} — ${form.goal.name}",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoalEntryFundingMode.entries.forEach { mode ->
                    if (mode == GoalEntryFundingMode.CREATE_TRANSFER && accounts.size < 2) return@forEach
                    FilterChip(
                        selected = form.fundingMode == mode,
                        onClick = { onUpdate { it.copy(fundingMode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }

            if (form.fundingMode == GoalEntryFundingMode.LINK_TRANSACTION) {
                val selectedTx = eligibleTransactions.find { it.id == form.selectedTransactionId }
                ExposedDropdownMenuBox(
                    expanded = txExpanded,
                    onExpandedChange = { txExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedTx?.let { "${it.description} (${it.amount.format()})" }
                            ?: if (eligibleTransactions.isEmpty()) "No eligible transactions" else "Select posted transaction",
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = txExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = txExpanded, onDismissRequest = { txExpanded = false }) {
                        eligibleTransactions.forEach { tx ->
                            DropdownMenuItem(
                                text = { Text("${tx.description} • ${tx.amount.format()}") },
                                onClick = {
                                    onUpdate { it.copy(selectedTransactionId = tx.id) }
                                    txExpanded = false
                                }
                            )
                        }
                    }
                }
                if (selectedTx != null && selectedTx.amount.currency.code != form.goal.targetAmount.currency.code) {
                    OutlinedTextField(
                        value = form.exchangeRateInput,
                        onValueChange = { v -> onUpdate { it.copy(exchangeRateInput = v) } },
                        label = { Text("Exchange Rate (${selectedTx.amount.currency.code} → ${form.goal.targetAmount.currency.code})") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                CurrencyAmountTextField(
                    value = form.amountInput,
                    onValueChange = { v -> onUpdate { it.copy(amountInput = v) } },
                    currency = form.goal.targetAmount.currency,
                    label = "Amount"
                )
                if (form.fundingMode == GoalEntryFundingMode.CREATE_TRANSFER) {
                    AccountSelectorDropdown(
                        label = "From Account",
                        accounts = accounts,
                        selectedAccountId = form.fromAccountId,
                        onAccountSelected = { id -> onUpdate { it.copy(fromAccountId = id) } }
                    )
                    AccountSelectorDropdown(
                        label = "To Account",
                        accounts = accounts.filter { it.id != form.fromAccountId },
                        selectedAccountId = form.toAccountId,
                        onAccountSelected = { id -> onUpdate { it.copy(toAccountId = id) } }
                    )
                }
            }

            DateSelectorField(
                dateEpochMs = form.entryDateEpochMs,
                onDateSelected = { ms -> onUpdate { it.copy(entryDateEpochMs = ms) } },
                label = "Date"
            )

            OutlinedTextField(
                value = form.description,
                onValueChange = { v -> onUpdate { it.copy(description = v) } },
                label = { Text("Description (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            form.validationError?.let { error ->
                Text(text = error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = onSubmit, enabled = !form.isSubmitting, modifier = Modifier.weight(1f)) {
                    Text("Save")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
