package com.walletq.feature.reports.components

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.VibrantCoral
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantEmerald
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.model.Money
import com.walletq.core.model.report.MonthlyCashFlowPoint
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs
import kotlin.math.max

/**
 * Lightweight native Compose Canvas chart displaying monthly Income & Expense bars
 * alongside a Net Cash Flow trend line (handling single points, zero values, and negative net flow).
 */
@Composable
fun CashFlowTrendChart(
    points: List<MonthlyCashFlowPoint>,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    if (points.isEmpty()) {
        Text(
            text = "No cash-flow data for the selected period.",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.secondaryText
        )
        return
    }

    val maxMagnitudeMinor = points.maxOf { p ->
        max(
            max(p.incomeMinorUnits, p.expenseMinorUnits),
            abs(p.netCashFlowMinorUnits)
        )
    }.coerceAtLeast(1L)

    val summaryDescription = buildString {
        append("Cash flow trend across ${points.size} month(s). ")
        points.forEach { p ->
            val inc = Money(p.incomeMinorUnits, p.currency).format()
            val exp = Money(p.expenseMinorUnits, p.currency).format()
            val net = Money(p.netCashFlowMinorUnits, p.currency).format()
            append("${p.label}: Income $inc, Expense $exp, Net $net. ")
        }
    }

    val incomeColor = VibrantEmerald
    val expenseColor = VibrantCoral
    val netLineColor = VibrantElectricBlue
    val gridColor = tokens.subtleBorder

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = summaryDescription },
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            ChartLegendItem(color = incomeColor, label = "Income")
            ChartLegendItem(color = expenseColor, label = "Expenses")
            ChartLegendItem(color = netLineColor, label = "Net Flow")
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .padding(top = 8.dp)
        ) {
            val hasNegativeNet = points.any { it.netCashFlowMinorUnits < 0L }
            val chartHeight = size.height
            val chartWidth = size.width
            val baselineY = if (hasNegativeNet) chartHeight * 0.68f else chartHeight - 8f
            val positiveHeight = baselineY - 8f
            val negativeHeight = chartHeight - baselineY - 8f

            // Baseline & mid-grid
            drawLine(
                color = gridColor,
                start = Offset(0f, baselineY),
                end = Offset(chartWidth, baselineY),
                strokeWidth = 1.5.dp.toPx()
            )
            drawLine(
                color = gridColor.copy(alpha = 0.5f),
                start = Offset(0f, baselineY - positiveHeight * 0.5f),
                end = Offset(chartWidth, baselineY - positiveHeight * 0.5f),
                strokeWidth = 1.dp.toPx()
            )

            val slotWidth = chartWidth / points.size.coerceAtLeast(1)
            val barWidth = (slotWidth * 0.24f).coerceIn(8.dp.toPx(), 24.dp.toPx())
            val barGap = (slotWidth * 0.06f).coerceAtLeast(2.dp.toPx())
            val netPoints = mutableListOf<Offset>()

            points.forEachIndexed { index, point ->
                val centerX = slotWidth * index + slotWidth / 2f

                val incRatio = ratioOf(point.incomeMinorUnits, maxMagnitudeMinor)
                val expRatio = ratioOf(point.expenseMinorUnits, maxMagnitudeMinor)
                val incHeight = (positiveHeight * incRatio).coerceAtLeast(if (point.incomeMinorUnits > 0L) 4f else 0f)
                val expHeight = (positiveHeight * expRatio).coerceAtLeast(if (point.expenseMinorUnits > 0L) 4f else 0f)

                if (incHeight > 0f) {
                    drawRoundRect(
                        color = incomeColor,
                        topLeft = Offset(centerX - barWidth - barGap / 2f, baselineY - incHeight),
                        size = Size(barWidth, incHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }

                if (expHeight > 0f) {
                    drawRoundRect(
                        color = expenseColor,
                        topLeft = Offset(centerX + barGap / 2f, baselineY - expHeight),
                        size = Size(barWidth, expHeight),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                }

                val netRatio = ratioOf(abs(point.netCashFlowMinorUnits), maxMagnitudeMinor)
                val netY = if (point.netCashFlowMinorUnits >= 0L) {
                    baselineY - positiveHeight * netRatio
                } else {
                    baselineY + negativeHeight * netRatio
                }
                netPoints.add(Offset(centerX, netY))
            }

            if (netPoints.size >= 2) {
                val path = Path().apply {
                    moveTo(netPoints.first().x, netPoints.first().y)
                    for (i in 1 until netPoints.size) {
                        lineTo(netPoints[i].x, netPoints[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = netLineColor,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            netPoints.forEach { pt ->
                drawCircle(
                    color = netLineColor,
                    radius = 4.dp.toPx(),
                    center = pt
                )
            }
        }

        // X-axis month labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            points.forEach { point ->
                Text(
                    text = point.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
    val tokens = WalletQThemeTokens.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tokens.secondaryText,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
fun ProportionProgressBar(
    fraction: Float,
    fillColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(fillColor)
        )
    }
}

/**
 * Computes a normalized [0f, 1f] layout ratio using BigDecimal before converting for Canvas pixel math.
 */
private fun ratioOf(numerator: Long, denominator: Long): Float {
    if (denominator <= 0L || numerator <= 0L) return 0f
    return BigDecimal(numerator)
        .divide(BigDecimal(denominator), 4, RoundingMode.HALF_EVEN)
        .toFloat()
        .coerceIn(0f, 1f)
}
