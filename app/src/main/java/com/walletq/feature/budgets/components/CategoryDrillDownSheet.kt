package com.walletq.feature.budgets.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.WalletQMonetaryTypography
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.model.CategoryDrillDownData
import com.walletq.core.model.Money
import com.walletq.feature.activity.categoryIconFor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDrillDownSheet(
    data: CategoryDrillDownData,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = WalletQThemeTokens.colors
    val currency = data.budget.currency
    val category = data.category
    val categoryTitle = when {
        category == null -> "Unavailable category"
        category.isArchived -> "${category.name} (Archived)"
        else -> category.name
    }
    val categoryIcon = remember(category?.iconIdentifier) {
        category?.iconIdentifier?.let { categoryIconFor(it) } ?: Icons.Outlined.Category
    }
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimensions.spaceMedium)
                .padding(bottom = Dimensions.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = categoryTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Text(
                        text = data.budget.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                }
                val tone = when {
                    data.summary.overBudgetMinorUnits > 0L -> WalletQStatusTone.ERROR
                    data.summary.percentageConsumed >= 75 -> WalletQStatusTone.WARNING
                    else -> WalletQStatusTone.SUCCESS
                }
                WalletQStatusBadge(text = "${data.summary.percentageConsumed}%", tone = tone)
            }

            LinearProgressIndicator(
                progress = { (data.summary.percentageConsumed / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp),
                color = if (data.summary.overBudgetMinorUnits > 0L) ExpenseRed else IncomeGreen
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricColumn("Allocated", Money(data.summary.allocatedMinorUnits, currency).format())
                MetricColumn("Spent", Money(data.summary.actualSpendingMinorUnits, currency).format())
                MetricColumn(
                    label = if (data.summary.overBudgetMinorUnits > 0L) "Over Budget" else "Remaining",
                    value = if (data.summary.overBudgetMinorUnits > 0L) {
                        Money(data.summary.overBudgetMinorUnits, currency).format()
                    } else {
                        Money(data.summary.remainingMinorUnits, currency).format()
                    }
                )
            }

            HorizontalDivider()

            Text(
                text = "Eligible Transactions (${data.transactions.size})",
                style = MaterialTheme.typography.titleSmall,
                color = tokens.primaryText
            )

            if (data.transactions.isEmpty()) {
                Text(
                    text = "No posted expense transactions in this category for this budget period.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    data.transactions.forEach { tx ->
                        val dateText = Instant.ofEpochMilli(tx.transactionDateEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .format(dateFormatter)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Dimensions.spaceSmall, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.description.ifBlank { categoryTitle },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = tokens.primaryText
                                    )
                                    Text(
                                        text = dateText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.secondaryText
                                    )
                                }
                                Text(
                                    text = tx.amount.format(),
                                    style = WalletQMonetaryTypography.medium,
                                    color = ExpenseRed
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = WalletQThemeTokens.colors.secondaryText
        )
        Text(
            text = value,
            style = WalletQMonetaryTypography.medium,
            fontWeight = FontWeight.SemiBold,
            color = WalletQThemeTokens.colors.primaryText
        )
    }
}
