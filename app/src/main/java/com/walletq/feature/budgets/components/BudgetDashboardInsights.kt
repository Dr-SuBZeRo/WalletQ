package com.walletq.feature.budgets.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.ExpenseRed
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantWarmYellow
import com.walletq.core.designsystem.WalletQMonetaryTypography
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.model.BudgetAlert
import com.walletq.core.model.BudgetAlertConfig
import com.walletq.core.model.BudgetAlertSeverity
import com.walletq.core.model.Currency
import com.walletq.core.model.Money
import com.walletq.core.model.MultiMonthBudgetComparison
import com.walletq.core.model.SpendingTrendDirection
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BudgetAlertsSection(
    alerts: List<BudgetAlert>,
    alertConfig: BudgetAlertConfig,
    onConfigureThresholds: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    WalletQCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                Icon(
                    imageVector = Icons.Outlined.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column {
                    Text(
                        text = "Budget Alerts",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                    Text(
                        text = "Thresholds: ${alertConfig.infoThresholdPercent}% / ${alertConfig.warningThresholdPercent}% / ${alertConfig.highWarningThresholdPercent}% / ${alertConfig.exhaustedThresholdPercent}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.secondaryText
                    )
                }
            }
            TextButton(onClick = onConfigureThresholds) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Thresholds")
            }
        }

        if (alerts.isEmpty()) {
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            Text(
                text = "All active budgets are currently below ${alertConfig.infoThresholdPercent}% usage.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.secondaryText
            )
        } else {
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                alerts.forEach { alert ->
                    val tone = when (alert.severity) {
                        BudgetAlertSeverity.INFO -> WalletQStatusTone.INFO
                        BudgetAlertSeverity.WARNING,
                        BudgetAlertSeverity.HIGH_WARNING -> WalletQStatusTone.WARNING
                        BudgetAlertSeverity.EXHAUSTED,
                        BudgetAlertSeverity.EXCEEDED -> WalletQStatusTone.ERROR
                    }
                    val spent = Money(alert.actualSpendingMinorUnits, alert.currency).format()
                    val limit = Money(alert.allocatedMinorUnits, alert.currency).format()
                    val detailText = when (alert.severity) {
                        BudgetAlertSeverity.EXCEEDED -> {
                            val over = Money(alert.overBudgetMinorUnits, alert.currency).format()
                            "Exceeded by $over ($spent / $limit)"
                        }
                        BudgetAlertSeverity.EXHAUSTED -> "Limit reached ($spent / $limit)"
                        else -> "${alert.percentageConsumed}% used ($spent / $limit)"
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Dimensions.spaceSmall, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alert.budgetName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = tokens.primaryText
                                )
                                Text(
                                    text = detailText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.secondaryText
                                )
                            }
                            Spacer(modifier = Modifier.width(Dimensions.spaceSmall))
                            WalletQStatusBadge(
                                text = alert.severity.label,
                                tone = tone
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiMonthComparisonSection(
    comparison: MultiMonthBudgetComparison,
    availableCurrencies: List<Currency>,
    selectedCurrency: Currency,
    onCurrencySelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    val monthShortFormatter = remember { DateTimeFormatter.ofPattern("MMM", Locale.getDefault()) }
    val monthFullFormatter = remember { DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()) }

    WalletQCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "6-Month Comparison",
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.primaryText
                )
                Text(
                    text = "Allocated vs. eligible spending (${selectedCurrency.code})",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }
            TrendBadge(
                direction = comparison.trendDirection,
                deltaMinorUnits = comparison.trendDeltaMinorUnits,
                currency = selectedCurrency
            )
        }

        if (availableCurrencies.size > 1) {
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                availableCurrencies.forEach { currency ->
                    FilterChip(
                        selected = currency.code == selectedCurrency.code,
                        onClick = { onCurrencySelected(currency.code) },
                        label = { Text("${currency.code} (${currency.symbol})") }
                    )
                }
            }
        }

        val maxMinor = remember(comparison) {
            comparison.points.maxOfOrNull {
                maxOf(it.allocatedMinorUnits, it.actualSpendingMinorUnits)
            } ?: 0L
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

        if (maxMinor <= 0L) {
            Text(
                text = "No budget allocations or eligible expenses recorded in ${selectedCurrency.code} across the last 6 months.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.secondaryText
            )
        } else {
            val allocatedColor = VibrantElectricBlue.copy(alpha = 0.45f)
            val normalSpendColor = IncomeGreen
            val warningSpendColor = VibrantWarmYellow
            val exceededSpendColor = ExpenseRed

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                val count = comparison.points.size.coerceAtLeast(1)
                val groupWidth = size.width / count
                val barWidth = (groupWidth * 0.28f).coerceAtLeast(8f)
                val gap = (groupWidth * 0.08f).coerceAtLeast(3f)

                comparison.points.forEachIndexed { index, point ->
                    val centerX = groupWidth * index + groupWidth / 2f
                    val allocRatio = ratioForBar(point.allocatedMinorUnits, maxMinor)
                    val spentRatio = ratioForBar(point.actualSpendingMinorUnits, maxMinor)

                    if (allocRatio > 0f) {
                        val barH = size.height * allocRatio
                        drawRoundRect(
                            color = allocatedColor,
                            topLeft = Offset(centerX - barWidth - gap / 2f, size.height - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                    if (spentRatio > 0f) {
                        val spendColor = when {
                            point.overBudgetMinorUnits > 0L -> exceededSpendColor
                            point.percentageConsumed >= 75 -> warningSpendColor
                            else -> normalSpendColor
                        }
                        val barH = size.height * spentRatio
                        drawRoundRect(
                            color = spendColor,
                            topLeft = Offset(centerX + gap / 2f, size.height - barH),
                            size = Size(barWidth, barH),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                comparison.points.forEach { point ->
                    Text(
                        text = point.yearMonth.format(monthShortFormatter),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (point.isCurrentMonth) MaterialTheme.colorScheme.primary else tokens.secondaryText,
                        modifier = Modifier.weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

            Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                comparison.points.reversed().forEach { point ->
                    val statusTag = when {
                        point.isCurrentMonth -> "Current"
                        !point.hasBudget -> "No budget"
                        else -> "Completed"
                    }
                    val allocText = if (point.hasBudget) {
                        Money(point.allocatedMinorUnits, selectedCurrency).format()
                    } else {
                        "—"
                    }
                    val spentText = Money(point.actualSpendingMinorUnits, selectedCurrency).format()
                    val remText = when {
                        !point.hasBudget -> "Unbudgeted"
                        point.overBudgetMinorUnits > 0L -> "Over ${Money(point.overBudgetMinorUnits, selectedCurrency).format()}"
                        else -> "${Money(point.remainingMinorUnits, selectedCurrency).format()} left"
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = point.yearMonth.format(monthFullFormatter),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (point.isCurrentMonth) FontWeight.SemiBold else FontWeight.Normal,
                                    color = tokens.primaryText
                                )
                                Text(
                                    text = statusTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (point.isCurrentMonth) MaterialTheme.colorScheme.primary else tokens.secondaryText
                                )
                            }
                            Text(
                                text = "Budget: $allocText • Spent: $spentText",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText
                            )
                        }
                        Text(
                            text = remText,
                            style = WalletQMonetaryTypography.small,
                            color = if (point.overBudgetMinorUnits > 0L) ExpenseRed else tokens.primaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrendBadge(
    direction: SpendingTrendDirection,
    deltaMinorUnits: Long,
    currency: Currency
) {
    val (icon, tone, label) = when (direction) {
        SpendingTrendDirection.UP -> Triple(
            Icons.AutoMirrored.Outlined.TrendingUp,
            WalletQStatusTone.WARNING,
            "+${Money(deltaMinorUnits, currency).format()}"
        )
        SpendingTrendDirection.DOWN -> Triple(
            Icons.AutoMirrored.Outlined.TrendingDown,
            WalletQStatusTone.SUCCESS,
            Money(deltaMinorUnits, currency).format()
        )
        SpendingTrendDirection.FLAT -> Triple(
            Icons.AutoMirrored.Outlined.TrendingFlat,
            WalletQStatusTone.NEUTRAL,
            "Flat"
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        WalletQStatusBadge(text = label, tone = tone)
    }
}

private fun ratioForBar(valueMinorUnits: Long, maxMinorUnits: Long): Float {
    if (valueMinorUnits <= 0L || maxMinorUnits <= 0L) return 0f
    return BigDecimal.valueOf(valueMinorUnits)
        .divide(BigDecimal.valueOf(maxMinorUnits), 4, RoundingMode.HALF_EVEN)
        .toFloat()
        .coerceIn(0f, 1f)
}
