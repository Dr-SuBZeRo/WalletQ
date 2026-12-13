package com.walletq.feature.activity.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.model.Account
import com.walletq.core.model.Category
import com.walletq.core.model.LedgerEntry
import com.walletq.core.model.LedgerEntryType
import com.walletq.core.model.Money
import com.walletq.core.model.Transaction
import com.walletq.core.model.TransactionStatus
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsSheet(
    transaction: Transaction,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
    ledgerEntries: List<LedgerEntry>,
    isCompensatingReversal: Boolean,
    isReversing: Boolean,
    onDismiss: () -> Unit,
    onConfirmReversal: (String) -> Unit,
    onConfirmDelete: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    assignedTags: List<TransactionTag> = emptyList(),
    availableTags: List<TransactionTag> = emptyList(),
    onSaveTags: ((List<String>) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        TransactionDetailsContent(
            transaction = transaction,
            accountsById = accountsById,
            categoriesById = categoriesById,
            ledgerEntries = ledgerEntries,
            isCompensatingReversal = isCompensatingReversal,
            isReversing = isReversing,
            onConfirmReversal = onConfirmReversal,
            onConfirmDelete = onConfirmDelete,
            onEditClick = onEditClick,
            assignedTags = assignedTags,
            availableTags = availableTags,
            onSaveTags = onSaveTags,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionDetailsContent(
    transaction: Transaction,
    accountsById: Map<String, Account>,
    categoriesById: Map<String, Category>,
    ledgerEntries: List<LedgerEntry>,
    isCompensatingReversal: Boolean,
    isReversing: Boolean,
    onConfirmReversal: (String) -> Unit,
    onConfirmDelete: () -> Unit,
    onEditClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    assignedTags: List<TransactionTag> = emptyList(),
    availableTags: List<TransactionTag> = emptyList(),
    onSaveTags: ((List<String>) -> Unit)? = null
) {
    var showConfirmDialog by remember { mutableStateOf(false) }
    var showEditTagsDialog by remember { mutableStateOf(false) }
    var draftTagIds by remember(transaction.id, assignedTags) {
        mutableStateOf(assignedTags.map { it.id })
    }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var reversalReason by remember { mutableStateOf("") }

    val sourceAccount = accountsById[transaction.accountId]
    val destAccount = transaction.transferDetails?.destinationAccountId?.let { accountsById[it] }
    val category = transaction.categoryId?.let { categoriesById[it] }

    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm", Locale.getDefault())
    }
    val formattedDate = remember(transaction.transactionDateEpochMs) {
        Instant.ofEpochMilli(transaction.transactionDateEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(dateFormatter)
    }

    val amountColor = when {
        transaction.status == TransactionStatus.REVERSED -> MaterialTheme.colorScheme.onSurfaceVariant
        transaction.type == TransactionType.INCOME -> IncomeGreen
        transaction.type == TransactionType.EXPENSE -> ExpenseRed
        else -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = modifier
            .padding(horizontal = Dimensions.spaceMedium)
            .padding(bottom = Dimensions.spaceLarge)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
    ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(
                    text = transaction.type.name,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (onEditClick != null && transaction.status == TransactionStatus.POSTED && !isCompensatingReversal) {
                        IconButton(onClick = onEditClick) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit transaction")
                        }
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete transaction permanently", tint = ExpenseRed)
                    }
                }
            }

            Column {
                Text(
                    text = transaction.amount.format(),
                    style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                    color = amountColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = transaction.description,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider()

            // Core Details
            DetailRow(
                label = if (transaction.type == TransactionType.TRANSFER) "From Account" else "Account",
                value = sourceAccount?.let { "${it.name} (${it.currency.code})" } ?: transaction.accountId
            )

            if (transaction.type == TransactionType.TRANSFER && transaction.transferDetails != null) {
                val details = transaction.transferDetails
                DetailRow(
                    label = "To Account",
                    value = destAccount?.let { "${it.name} (${it.currency.code})" } ?: details.destinationAccountId
                )
                DetailRow(
                    label = "Destination Amount",
                    value = details.destinationAmount.format()
                )
                if (details.appliedExchangeRate != null &&
                    details.destinationAmount.currency.code != transaction.amount.currency.code
                ) {
                    DetailRow(
                        label = "Applied Exchange Rate",
                        value = "1 ${transaction.amount.currency.code} = ${details.appliedExchangeRate.toPlainString()} ${details.destinationAmount.currency.code}"
                    )
                }
            }

            if (category != null) {
                DetailRow(label = "Category", value = category.name)
            }

            DetailRow(label = "Date", value = formattedDate)

            if (!transaction.notes.isNullOrBlank()) {
                DetailRow(label = "Notes", value = transaction.notes)
            }

            // Tags Section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tags",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onSaveTags != null) {
                    TextButton(
                        onClick = {
                            draftTagIds = assignedTags.map { it.id }
                            showEditTagsDialog = true
                        }
                    ) {
                        Text(if (assignedTags.isEmpty()) "Add Tags" else "Edit Tags")
                    }
                }
            }
            if (assignedTags.isEmpty()) {
                Text(
                    text = "None",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    assignedTags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (tag.isArchived) "${tag.name} (Archived)" else tag.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Audit & Reversal References
            if (transaction.originalTransactionId != null || transaction.reversalTransactionId != null) {
                HorizontalDivider()
                Text(
                    text = "Audit Trail",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (transaction.originalTransactionId != null) {
                    DetailRow(label = "Original Transaction ID", value = transaction.originalTransactionId)
                }
                if (transaction.reversalTransactionId != null) {
                    DetailRow(label = "Reversal Transaction ID", value = transaction.reversalTransactionId)
                }
            }

            // Double-Entry Ledger Entries
            if (ledgerEntries.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "Account Impact",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                ledgerEntries.forEach { entry ->
                    val entryAccount = accountsById[entry.accountId]?.name ?: entry.accountId
                    val signedFormatted = Money(entry.signedMinorUnits, entry.currency).format()
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entryAccount,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = entry.entryType.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = signedFormatted,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (entry.entryType == LedgerEntryType.CREDIT) IncomeGreen else ExpenseRed
                            )
                        }
                    }
                }
            }

            // Reversal preserves an audit record; permanent deletion removes the entry graph.
            if (transaction.status == TransactionStatus.POSTED && !isCompensatingReversal) {
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                OutlinedButton(
                    onClick = { showConfirmDialog = true },
                    enabled = !isReversing,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(Dimensions.minTouchTarget)
                ) {
                    if (isReversing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Undo,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Reverse")
                    }
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (transaction.status == TransactionStatus.REVERSED) {
                            "This transaction has been reversed. Financial history is preserved in the immutable ledger."
                        } else if (!isCompensatingReversal) {
                            "Only posted transactions can be reversed."
                        } else {
                            "This reversal is linked to its original transaction."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

        }

    if (showConfirmDialog) {
        AlertDialog(
            modifier = Modifier.imePadding(),
            onDismissRequest = { showConfirmDialog = false },
            title = { Text("Reverse transaction?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    Text("Posts an equal opposite entry to restore the account balance. Both entries stay in history for auditing.")
                    OutlinedTextField(
                        value = reversalReason,
                        onValueChange = { reversalReason = it },
                        label = { Text("Reason (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDialog = false
                        onConfirmReversal(reversalReason)
                    }
                ) {
                    Text("Reverse", color = ExpenseRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showDeleteDialog) {
        val affectedAccountsText = buildList {
            add(sourceAccount?.name ?: transaction.accountId)
            destAccount?.let { add(it.name) }
        }.joinToString(" → ")
        AlertDialog(
            modifier = Modifier.imePadding(),
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete transaction permanently?") },
            text = {
                Text(
                    buildString {
                        append("Type: ${transaction.type.name}\n")
                        append("Description: ${transaction.description}\n")
                        append("Amount: ${transaction.amount.format()}\n")
                        append("Date: $formattedDate\n")
                        append("Affected account(s): $affectedAccountsText\n\n")
                        append("This permanently deletes this transaction, any linked reversal/replacement history, and its ledger entries, and recalculates affected account balances. To preserve an audit trail instead, use Reverse.")
                    }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isReversing,
                    onClick = {
                        showDeleteDialog = false
                        onConfirmDelete()
                    }
                ) { Text("Delete Permanently", color = ExpenseRed) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showEditTagsDialog && onSaveTags != null) {
        val editableTags = (availableTags + assignedTags).distinctBy { it.id }
        AlertDialog(
            onDismissRequest = { showEditTagsDialog = false },
            title = { Text("Assign Tags") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TagSelectorSection(
                        availableTags = editableTags,
                        selectedTagIds = draftTagIds,
                        onToggleTag = { tagId ->
                            draftTagIds = if (tagId in draftTagIds) draftTagIds - tagId else draftTagIds + tagId
                        },
                        title = "Select tags for this transaction"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEditTagsDialog = false
                        onSaveTags(draftTagIds)
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditTagsDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.58f)
        )
    }
}
