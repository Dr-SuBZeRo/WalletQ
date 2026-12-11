package com.walletq.feature.accounts.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.model.Account
import com.walletq.core.model.AccountReconciliationReport
import com.walletq.core.model.AccountType
import com.walletq.core.model.Money
import com.walletq.core.model.ReconciliationStatus
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionType
import com.walletq.feature.activity.MoneyInputParser
import com.walletq.feature.accounts.AccountMonthlySummary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountDetailsSheet(
    account: Account,
    monthlySummary: AccountMonthlySummary? = null,
    ledgerDerivedBalanceMinorUnits: Long?,
    reconciliationReport: AccountReconciliationReport?,
    transactions: List<Transaction>,
    onEditClick: () -> Unit,
    onAdjustBalanceClick: () -> Unit,
    onArchiveConfirm: () -> Unit,
    onUnarchiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onTransactionClick: (String) -> Unit,
    onReconcileBalance: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val accentColor = AccountVisuals.resolveColor(
        account.colorIdentifier,
        MaterialTheme.colorScheme.primary
    )
    val displayBalanceMinor = ledgerDerivedBalanceMinorUnits ?: account.currentBalanceMinorUnits
    val currentMoney = Money(displayBalanceMinor, account.currency)
    val openingMoney = Money(account.initialBalanceMinorUnits, account.currency)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        AccountDetailsContent(
            account = account,
            monthlySummary = monthlySummary,
            ledgerDerivedBalanceMinorUnits = ledgerDerivedBalanceMinorUnits,
            reconciliationReport = reconciliationReport,
            transactions = transactions,
            onEditClick = onEditClick,
            onAdjustBalanceClick = onAdjustBalanceClick,
            onArchiveConfirm = onArchiveConfirm,
            onUnarchiveClick = onUnarchiveClick,
            onDeleteClick = onDeleteClick,
            onTransactionClick = onTransactionClick,
            onReconcileBalance = onReconcileBalance,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .imePadding()
                .testTag("account_details_sheet")
        )
    }
}

@Composable
fun AccountDetailsContent(
    account: Account,
    monthlySummary: AccountMonthlySummary? = null,
    ledgerDerivedBalanceMinorUnits: Long?,
    reconciliationReport: AccountReconciliationReport?,
    transactions: List<Transaction>,
    onEditClick: () -> Unit,
    onAdjustBalanceClick: () -> Unit,
    onArchiveConfirm: () -> Unit,
    onUnarchiveClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onTransactionClick: (String) -> Unit,
    onReconcileBalance: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val accentColor = AccountVisuals.resolveColor(
        account.colorIdentifier,
        MaterialTheme.colorScheme.primary
    )
    val displayBalanceMinor = ledgerDerivedBalanceMinorUnits ?: account.currentBalanceMinorUnits
    val currentMoney = Money(displayBalanceMinor, account.currency)
    val openingMoney = Money(account.initialBalanceMinorUnits, account.currency)

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Dimensions.spaceMedium)
            .padding(bottom = Dimensions.spaceLarge),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
    ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AccountVisuals.resolveIcon(account.type, account.iconIdentifier),
                        contentDescription = null,
                        tint = accentColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = account.type.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (account.isArchived) {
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
                IconButton(onClick = {
                    if (account.isArchived) onUnarchiveClick() else showArchiveConfirm = true
                }) {
                    Icon(
                        if (account.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        contentDescription = if (account.isArchived) "Restore account" else "Archive account"
                    )
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete account", tint = MaterialTheme.colorScheme.error)
                }
            }

            // Balance & Opening Balance Card
            WalletQCard {
                Text(
                    text = "Current Ledger Balance",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = currentMoney.format(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (currentMoney.isNegative()) ExpenseRed else MaterialTheme.colorScheme.onSurface
                )
                if (account.type == AccountType.CREDIT_CARD) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val liabilityText = when {
                        currentMoney.isNegative() ->
                            "Outstanding Liability: ${(-currentMoney).format()}"
                        currentMoney.isPositive() ->
                            "Credit Surplus: ${currentMoney.format()}"
                        else -> "Outstanding Liability: ${Money.zero(account.currency).format()}"
                    }
                    Text(
                        text = liabilityText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (currentMoney.isNegative()) ExpenseRed else IncomeGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (monthlySummary != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "This Month Income",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "+${Money(monthlySummary.incomeMinorUnits, account.currency).format()}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = IncomeGreen
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "This Month Expenses",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "-${Money(monthlySummary.expenseMinorUnits, account.currency).format()}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = ExpenseRed
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "Opening Balance",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = openingMoney.format(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Opening Date",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = AccountVisuals.formatDate(account.openingBalanceDateEpochMs),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                if (!account.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = account.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (reconciliationReport != null) {
                AccountReconciliationCard(report = reconciliationReport, onReconcile = onReconcileBalance)
            }

            // Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                OutlinedButton(
                    onClick = onEditClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Text("Edit")
                }
                if (!account.isArchived) {
                    OutlinedButton(
                        onClick = onAdjustBalanceClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text("Adjust")
                    }
                }
            }

            // Account-specific Transaction History
            Text(
                text = "Transaction History (${transactions.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (transactions.isEmpty()) {
                Text(
                    text = "No transactions recorded for this account yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    transactions.forEach { tx ->
                        AccountTransactionRow(
                            transaction = tx,
                            accountId = account.id,
                            onClick = { onTransactionClick(tx.id) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        }

    if (showArchiveConfirm) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            title = { Text("Archive '${account.name}'?") },
            text = {
                Text(
                    "You can restore this account later. Its history stays saved."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showArchiveConfirm = false
                        onArchiveConfirm()
                    }
                ) {
                    Text("Archive", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete '${account.name}'?") },
            text = { Text("Delete cannot be undone. Accounts with transaction history must be archived instead.") },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; onDeleteClick() }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AccountTransactionRow(
    transaction: Transaction,
    accountId: String,
    onClick: () -> Unit
) {
    val isInflow = when (transaction.type) {
        TransactionType.INCOME -> true
        TransactionType.EXPENSE -> false
        TransactionType.TRANSFER -> transaction.transferDetails?.destinationAccountId == accountId
    }
    val displayAmount = if (transaction.type == TransactionType.TRANSFER &&
        transaction.transferDetails?.destinationAccountId == accountId
    ) {
        transaction.transferDetails.destinationAmount
    } else {
        transaction.amount
    }

    val isReversed = transaction.status == TransactionStatus.REVERSED
    val amountColor = when {
        isReversed -> MaterialTheme.colorScheme.onSurfaceVariant
        isInflow -> IncomeGreen
        else -> ExpenseRed
    }
    val prefix = if (isInflow) "+" else "-"

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimensions.spaceMedium, vertical = Dimensions.spaceSmall),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.description,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (isReversed) TextDecoration.LineThrough else TextDecoration.None
                )
                Text(
                    text = AccountVisuals.formatDate(transaction.transactionDateEpochMs) +
                        if (isReversed) " • Reversed" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "$prefix${displayAmount.format()}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor,
                textDecoration = if (isReversed) TextDecoration.LineThrough else TextDecoration.None
            )
        }
    }
}

@Composable
private fun AccountReconciliationCard(report: AccountReconciliationReport, onReconcile: (String) -> Unit) {
    var actualBalanceInput by remember(report.accountId, report.storedBalanceMinorUnits) {
        mutableStateOf(Money(report.storedBalanceMinorUnits, report.currency).toBigDecimal().toPlainString())
    }
    val expectedMoney = Money(report.expectedBalanceMinorUnits, report.currency)
    val parsedActual = (MoneyInputParser.parseSignedBalance(actualBalanceInput, report.currency) as? MoneyInputParser.ParseResult.Success)?.value
    val diffMinorUnits = parsedActual?.let { actual ->
        runCatching { Math.subtractExact(actual.minorUnits, report.expectedBalanceMinorUnits) }.getOrNull()
    } ?: runCatching { Math.subtractExact(report.storedBalanceMinorUnits, report.expectedBalanceMinorUnits) }.getOrNull()
    val diffMoney = diffMinorUnits?.let { Money(it, report.currency) }
    val isBalanced = diffMoney?.minorUnits == 0L && parsedActual != null

    WalletQCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ledger Reconciliation",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${report.accountName} • ${report.currency.code}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                color = if (isBalanced) IncomeGreen.copy(alpha = 0.15f) else ExpenseRed.copy(alpha = 0.15f),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = if (isBalanced) "Balanced" else "Discrepancy Found",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isBalanced) IncomeGreen else ExpenseRed,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Ledger Balance",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = expectedMoney.format(),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Actual Balance",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = actualBalanceInput,
                    onValueChange = { actualBalanceInput = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f).padding(start = Dimensions.spaceMedium),
                    placeholder = { Text("Amount you have") }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = "Difference",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = diffMoney?.format() ?: "Out of range",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (diffMoney?.minorUnits == 0L) IncomeGreen else ExpenseRed
                )
            }
        }

        OutlinedButton(
            onClick = { if (parsedActual != null && diffMoney != null && diffMoney.minorUnits != 0L) onReconcile(actualBalanceInput) },
            enabled = parsedActual != null && diffMoney != null && diffMoney.minorUnits != 0L,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply reconciliation") }

        if (report.discrepancies.isNotEmpty()) {
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            report.discrepancies.forEach { discrepancy ->
                Text(
                    text = "• ${discrepancy.message}",
                    style = MaterialTheme.typography.bodySmall,
                    color = ExpenseRed
                )
            }
        }
    }
}
