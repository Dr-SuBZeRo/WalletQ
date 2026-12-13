package com.walletq.feature.planned

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQSectionHeader
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Account
import com.walletq.core.model.Category
import com.walletq.core.model.PlannedOccurrenceDisplayState
import com.walletq.core.model.PlannedPayment
import com.walletq.core.model.PlannedPaymentOccurrence
import com.walletq.core.model.PlannedScheduleStatus
import com.walletq.core.model.RecurrenceFrequency
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionType
import com.walletq.core.reminder.PlannedPaymentReminderWorker
import com.walletq.feature.activity.components.AccountSelectorDropdown
import com.walletq.feature.activity.components.CategorySelectorSection
import com.walletq.feature.activity.components.CurrencyAmountTextField
import com.walletq.feature.activity.components.DateSelectorField
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun PlannedPaymentsScreen(
    onBackClick: () -> Unit,
    onOpenTransactionDetails: (String) -> Unit,
    viewModel: PlannedPaymentsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var permissionPrompted by rememberSaveable { mutableStateOf(false) }
    var notificationDenied by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationDenied = !granted
    }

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
                title = "Planned Payments",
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
                onClick = { viewModel.openCreate() },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Plan") }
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
                if (notificationDenied) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Notification permission is off. Due and overdue items remain visible here in-app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                if (uiState.plans.isEmpty() && uiState.occurrences.isEmpty()) {
                    item {
                        WalletQEmptyState(
                            icon = Icons.Outlined.CalendarMonth,
                            title = "No planned payments",
                            message = "Schedule upcoming or recurring income, expenses, and transfers. Account balances only change when you explicitly record payment."
                        )
                    }
                } else {
                    if (uiState.overdueOccurrences.isNotEmpty()) {
                        item {
                            WalletQSectionHeader(title = "Overdue (${uiState.overdueOccurrences.size})")
                        }
                        items(uiState.overdueOccurrences, key = { it.id }) { occ ->
                            OccurrenceCard(
                                occurrence = occ,
                                accountsById = uiState.accountsById,
                                categoriesById = uiState.categoriesById,
                                onPay = { viewModel.openPayDialog(occ) },
                                onSkip = { viewModel.skipOccurrence(occ) },
                                onOpenLinkedTransaction = onOpenTransactionDetails
                            )
                        }
                    }

                    if (uiState.dueAndUpcomingOccurrences.isNotEmpty()) {
                        item {
                            WalletQSectionHeader(title = "Due & Upcoming (${uiState.dueAndUpcomingOccurrences.size})")
                        }
                        items(uiState.dueAndUpcomingOccurrences, key = { it.id }) { occ ->
                            OccurrenceCard(
                                occurrence = occ,
                                accountsById = uiState.accountsById,
                                categoriesById = uiState.categoriesById,
                                onPay = { viewModel.openPayDialog(occ) },
                                onSkip = { viewModel.skipOccurrence(occ) },
                                onOpenLinkedTransaction = onOpenTransactionDetails
                            )
                        }
                    }

                    if (uiState.plans.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            WalletQSectionHeader(title = "Schedules (${uiState.plans.size})")
                        }
                        items(uiState.plans, key = { it.id }) { plan ->
                            ScheduleCard(
                                plan = plan,
                                onEdit = { viewModel.openEdit(plan) },
                                onTogglePause = { viewModel.togglePausePlan(plan) },
                                onCancel = { viewModel.requestCancelPlan(plan) }
                            )
                        }
                    }

                    if (uiState.settledOccurrences.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            WalletQSectionHeader(title = "History (${uiState.settledOccurrences.size})")
                        }
                        items(uiState.settledOccurrences.take(25), key = { it.id }) { occ ->
                            OccurrenceCard(
                                occurrence = occ,
                                accountsById = uiState.accountsById,
                                categoriesById = uiState.categoriesById,
                                onPay = {},
                                onSkip = {},
                                onOpenLinkedTransaction = onOpenTransactionDetails
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.isFormOpen) {
        PlannedPaymentFormSheet(
            form = uiState.form,
            accounts = uiState.accounts,
            accountsById = uiState.accountsById,
            categories = uiState.categories,
            onUpdate = { transform ->
                val updated = transform(uiState.form)
                if (updated.reminderEnabled &&
                    !uiState.form.reminderEnabled &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !PlannedPaymentReminderWorker.canPostNotifications(context) &&
                    !permissionPrompted
                ) {
                    permissionPrompted = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.updateForm(transform)
            },
            onDismiss = viewModel::dismissForm,
            onSubmit = viewModel::submitForm
        )
    }

    uiState.payDialog?.let { dialog ->
        PayOccurrenceDialog(
            state = dialog,
            accounts = uiState.accounts,
            accountsById = uiState.accountsById,
            eligibleTransactions = uiState.eligibleTransactions.filter { it.type == dialog.plan.transactionType },
            onUpdate = viewModel::updatePayDialog,
            onDismiss = viewModel::dismissPayDialog,
            onConfirm = viewModel::confirmPayOccurrence
        )
    }

    uiState.pendingCancelPlan?.let { plan ->
        AlertDialog(
            onDismissRequest = viewModel::dismissCancelPlan,
            title = { Text("Cancel '${plan.description}'?") },
            text = {
                Text("Cancelling stops future occurrences and removes pending reminders. Previously paid or skipped occurrences remain in history.")
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmCancelPlan,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Cancel Schedule")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissCancelPlan) { Text("Keep") }
            }
        )
    }
}

@Composable
private fun OccurrenceCard(
    occurrence: PlannedPaymentOccurrence,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
    onPay: () -> Unit,
    onSkip: () -> Unit,
    onOpenLinkedTransaction: (String) -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val displayState = occurrence.displayState()
    val tone = when (displayState) {
        PlannedOccurrenceDisplayState.OVERDUE -> WalletQStatusTone.ERROR
        PlannedOccurrenceDisplayState.DUE -> WalletQStatusTone.WARNING
        PlannedOccurrenceDisplayState.PAID -> WalletQStatusTone.SUCCESS
        else -> WalletQStatusTone.NEUTRAL
    }
    val accountName = accountsById[occurrence.sourceAccountId]?.name ?: occurrence.sourceAccountId
    val destName = occurrence.destinationAccountId?.let { accountsById[it]?.name ?: it }
    val catName = occurrence.categoryId?.let { categoriesById[it]?.name }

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
                    Text(
                        text = occurrence.description,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Text(
                        text = buildString {
                            append(if (destName != null) "$accountName → $destName" else accountName)
                            if (catName != null) append(" • $catName")
                            append(" • Due ${occurrence.dueLocalDate}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = occurrence.amount.format(),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.primaryText
                    )
                    WalletQStatusBadge(text = displayState.label.uppercase(), tone = tone)
                }
            }

            if (displayState == PlannedOccurrenceDisplayState.OVERDUE ||
                displayState == PlannedOccurrenceDisplayState.DUE ||
                displayState == PlannedOccurrenceDisplayState.UPCOMING
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(onClick = onPay, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null)
                        Spacer(modifier = Modifier.padding(4.dp))
                        Text("Record Payment")
                    }
                    OutlinedButton(onClick = onSkip) {
                        Icon(Icons.Outlined.SkipNext, contentDescription = null)
                        Spacer(modifier = Modifier.padding(2.dp))
                        Text("Skip")
                    }
                }
            } else if (occurrence.linkedTransactionId != null) {
                TextButton(onClick = { onOpenLinkedTransaction(occurrence.linkedTransactionId) }) {
                    Text("View Linked Transaction")
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(
    plan: PlannedPayment,
    onEdit: () -> Unit,
    onTogglePause: () -> Unit,
    onCancel: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val subtitle = buildString {
        append(plan.transactionType.name)
        append(" • ")
        if (plan.isRecurring) {
            append("Every ${plan.recurrenceInterval} ${plan.recurrenceFrequency?.displayName?.lowercase()}")
        } else {
            append("One-time")
        }
        plan.nextDueLocalDate?.let { append(" • Next: $it") }
    }

    WalletQCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimensions.cardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = plan.description,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    WalletQStatusBadge(text = plan.scheduleStatus.name)
                }
                Text(
                    text = "${plan.amount.format()} • $subtitle",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }
            if (plan.scheduleStatus != PlannedScheduleStatus.CANCELLED) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "Edit schedule")
                }
                if (plan.isRecurring && (plan.scheduleStatus == PlannedScheduleStatus.ACTIVE || plan.scheduleStatus == PlannedScheduleStatus.PAUSED)) {
                    IconButton(onClick = onTogglePause) {
                        Icon(
                            imageVector = if (plan.scheduleStatus == PlannedScheduleStatus.PAUSED) Icons.Outlined.PlayCircle else Icons.Outlined.PauseCircle,
                            contentDescription = if (plan.scheduleStatus == PlannedScheduleStatus.PAUSED) "Resume schedule" else "Pause schedule"
                        )
                    }
                }
                IconButton(onClick = onCancel) {
                    Icon(Icons.Outlined.Cancel, contentDescription = "Cancel schedule", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlannedPaymentFormSheet(
    form: PlannedPaymentFormState,
    accounts: List<Account>,
    accountsById: Map<String, Account>,
    categories: List<Category>,
    onUpdate: ((PlannedPaymentFormState) -> PlannedPaymentFormState) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sourceAcc = form.sourceAccountId?.let { accountsById[it] }
    val destAcc = form.destinationAccountId?.let { accountsById[it] }
    val isCrossCurrency = form.transactionType == TransactionType.TRANSFER &&
        sourceAcc != null && destAcc != null && sourceAcc.currency.code != destAcc.currency.code
    val filteredCats = categories.filter { it.transactionType == form.transactionType }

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
                text = if (form.isEditing) "Edit Planned Payment" else "New Planned Payment",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (!form.isEditing) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    TransactionType.entries.forEachIndexed { idx, type ->
                        SegmentedButton(
                            selected = form.transactionType == type,
                            onClick = {
                                val nextCat = if (type == TransactionType.TRANSFER) null else categories.firstOrNull { it.transactionType == type }?.id
                                val nextDest = if (type == TransactionType.TRANSFER) accounts.firstOrNull { it.id != form.sourceAccountId }?.id else null
                                onUpdate { it.copy(transactionType = type, categoryId = nextCat, destinationAccountId = nextDest) }
                            },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = TransactionType.entries.size)
                        ) {
                            Text(type.name)
                        }
                    }
                }
            }

            AccountSelectorDropdown(
                label = if (form.transactionType == TransactionType.TRANSFER) "From Account" else "Account",
                accounts = accounts,
                selectedAccountId = form.sourceAccountId,
                onAccountSelected = { id -> onUpdate { it.copy(sourceAccountId = id) } }
            )

            if (form.transactionType == TransactionType.TRANSFER) {
                AccountSelectorDropdown(
                    label = "To Account",
                    accounts = accounts.filter { it.id != form.sourceAccountId },
                    selectedAccountId = form.destinationAccountId,
                    onAccountSelected = { id -> onUpdate { it.copy(destinationAccountId = id) } }
                )
            }

            CurrencyAmountTextField(
                value = form.amountInput,
                onValueChange = { input -> onUpdate { it.copy(amountInput = input) } },
                currency = sourceAcc?.currency ?: com.walletq.core.model.Currency.INR,
                label = "Amount"
            )

            if (isCrossCurrency) {
                OutlinedTextField(
                    value = form.exchangeRateInput,
                    onValueChange = { rate -> onUpdate { it.copy(exchangeRateInput = rate) } },
                    label = { Text("Exchange Rate (${sourceAcc?.currency?.code} → ${destAcc?.currency?.code})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            OutlinedTextField(
                value = form.description,
                onValueChange = { desc -> onUpdate { it.copy(description = desc) } },
                label = { Text("Description") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (form.transactionType != TransactionType.TRANSFER && filteredCats.isNotEmpty()) {
                CategorySelectorSection(
                    categories = filteredCats,
                    selectedCategoryId = form.categoryId,
                    onCategorySelected = { id -> onUpdate { it.copy(categoryId = id) } }
                )
            }

            DateSelectorField(
                dateEpochMs = form.startLocalDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                onDateSelected = { ms ->
                    val localDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
                    onUpdate { it.copy(startLocalDate = localDate) }
                },
                label = if (form.isRecurring) "Start Date" else "Due Date"
            )

            if (!form.isEditing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recurring Schedule", style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = form.isRecurring,
                        onCheckedChange = { rec -> onUpdate { it.copy(isRecurring = rec) } }
                    )
                }
            }

            if (form.isRecurring) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecurrenceFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = form.recurrenceFrequency == freq,
                            onClick = { onUpdate { it.copy(recurrenceFrequency = freq) } },
                            label = { Text(freq.displayName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = form.recurrenceIntervalInput,
                    onValueChange = { v -> onUpdate { it.copy(recurrenceIntervalInput = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text("Repeat every N ${form.recurrenceFrequency.displayName.lowercase()}(s)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Local Due-Date Reminder", style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = form.reminderEnabled,
                    onCheckedChange = { enabled -> onUpdate { it.copy(reminderEnabled = enabled) } }
                )
            }

            if (form.reminderEnabled) {
                OutlinedTextField(
                    value = form.reminderDaysBeforeInput,
                    onValueChange = { v -> onUpdate { it.copy(reminderDaysBeforeInput = v.filter { ch -> ch.isDigit() }) } },
                    label = { Text("Remind days before due date") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Remind when overdue", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = form.remindWhenOverdue,
                        onCheckedChange = { overdue -> onUpdate { it.copy(remindWhenOverdue = overdue) } }
                    )
                }
            }

            OutlinedTextField(
                value = form.notes,
                onValueChange = { n -> onUpdate { it.copy(notes = n) } },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayOccurrenceDialog(
    state: PayOccurrenceDialogState,
    accounts: List<Account>,
    accountsById: Map<String, Account>,
    eligibleTransactions: List<Transaction>,
    onUpdate: ((PayOccurrenceDialogState) -> PayOccurrenceDialogState) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val sourceAcc = accountsById[state.sourceAccountId]
    var txDropdownExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record Planned Payment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Confirm details before posting to your ledger or linking an existing transaction.",
                    style = MaterialTheme.typography.bodySmall
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !state.linkExistingMode,
                        onClick = { onUpdate { it.copy(linkExistingMode = false) } },
                        shape = SegmentedButtonDefaults.itemShape(0, 2)
                    ) { Text("Create New") }
                    SegmentedButton(
                        selected = state.linkExistingMode,
                        onClick = { onUpdate { it.copy(linkExistingMode = true) } },
                        shape = SegmentedButtonDefaults.itemShape(1, 2)
                    ) { Text("Link Existing") }
                }

                if (state.linkExistingMode) {
                    val selectedTx = eligibleTransactions.find { it.id == state.selectedExistingTransactionId }
                    ExposedDropdownMenuBox(
                        expanded = txDropdownExpanded,
                        onExpandedChange = { txDropdownExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = selectedTx?.let { "${it.description} (${it.amount.format()})" }
                                ?: if (eligibleTransactions.isEmpty()) "No eligible posted transactions" else "Select transaction",
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = txDropdownExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = txDropdownExpanded,
                            onDismissRequest = { txDropdownExpanded = false }
                        ) {
                            eligibleTransactions.forEach { tx ->
                                DropdownMenuItem(
                                    text = { Text("${tx.description} • ${tx.amount.format()}") },
                                    onClick = {
                                        onUpdate { it.copy(selectedExistingTransactionId = tx.id) }
                                        txDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    AccountSelectorDropdown(
                        label = "Account",
                        accounts = accounts,
                        selectedAccountId = state.sourceAccountId,
                        onAccountSelected = { id -> onUpdate { it.copy(sourceAccountId = id) } }
                    )
                    CurrencyAmountTextField(
                        value = state.amountInput,
                        onValueChange = { v -> onUpdate { it.copy(amountInput = v) } },
                        currency = sourceAcc?.currency ?: state.occurrence.amount.currency,
                        label = "Amount"
                    )
                    OutlinedTextField(
                        value = state.description,
                        onValueChange = { v -> onUpdate { it.copy(description = v) } },
                        label = { Text("Description") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    DateSelectorField(
                        dateEpochMs = state.transactionDateEpochMs,
                        onDateSelected = { ms -> onUpdate { it.copy(transactionDateEpochMs = ms) } },
                        label = "Transaction Date"
                    )
                }

                state.validationError?.let { error ->
                    Text(text = error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = !state.isSubmitting) {
                Text(if (state.linkExistingMode) "Link" else "Post Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
