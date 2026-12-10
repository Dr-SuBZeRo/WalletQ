package com.walletq.feature.currency

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.model.Currency
import com.walletq.core.model.ExchangeRate
import com.walletq.core.model.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditExchangeRateSheet(
    formState: ExchangeRateFormState,
    onBaseCurrencySelected: (String) -> Unit,
    onTargetCurrencySelected: (String) -> Unit,
    onRateInputChanged: (String) -> Unit,
    onEffectiveDateSelected: (Long) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = WalletQThemeTokens.colors
    var showDatePicker by remember { mutableStateOf(false) }

    val baseCurrency = remember(formState.baseCurrencyCode) {
        Currency.findByCode(formState.baseCurrencyCode)
    }
    val targetCurrency = remember(formState.targetCurrencyCode) {
        Currency.findByCode(formState.targetCurrencyCode)
    }
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
    }
    val effectiveDateLabel = remember(formState.effectiveDateEpochMs) {
        Instant.ofEpochMilli(formState.effectiveDateEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(dateFormatter)
    }

    val previewText = remember(formState.rateInput, baseCurrency, targetCurrency) {
        if (baseCurrency.code == targetCurrency.code) return@remember null
        val parsed = ExchangeRate.parseRateInput(formState.rateInput).getOrNull() ?: return@remember null
        runCatching {
            val sample = Money.fromMajorUnits(100L, baseCurrency)
            val converted = sample.convertTo(targetCurrency, parsed)
            "Preview: ${sample.format()} = ${converted.format()}"
        }.getOrNull()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimensions.spaceMedium)
                .padding(bottom = Dimensions.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Text(
                text = if (formState.isEditing) "Edit Exchange Rate" else "Add Manual Exchange Rate",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = tokens.primaryText
            )

            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(Dimensions.spaceSmall)) {
                    val rateDisplay = formState.rateInput.trim().ifEmpty { "?" }
                    Text(
                        text = "Direction: 1 ${baseCurrency.code} = $rateDisplay ${targetCurrency.code}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Text(
                        text = "Rates are directional and never silently inverted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)) {
                Text(
                    text = "Base Currency (1 unit of)",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.secondaryText
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    Currency.SUPPORTED_CURRENCIES.forEach { currency ->
                        FilterChip(
                            selected = formState.baseCurrencyCode == currency.code,
                            onClick = { onBaseCurrencySelected(currency.code) },
                            label = { Text("${currency.code} (${currency.symbol})") }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)) {
                Text(
                    text = "Target Currency (equals)",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.secondaryText
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    Currency.SUPPORTED_CURRENCIES.forEach { currency ->
                        FilterChip(
                            selected = formState.targetCurrencyCode == currency.code,
                            onClick = { onTargetCurrencySelected(currency.code) },
                            label = { Text("${currency.code} (${currency.symbol})") }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = formState.rateInput,
                onValueChange = onRateInputChanged,
                label = { Text("Exchange Rate (1 ${baseCurrency.code} in ${targetCurrency.code})") },
                placeholder = { Text("e.g., 83.50") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (previewText != null) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Effective Date",
                        style = MaterialTheme.typography.labelLarge,
                        color = tokens.secondaryText
                    )
                    Text(
                        text = effectiveDateLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.primaryText
                    )
                }
                OutlinedButton(onClick = { showDatePicker = true }) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarToday,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = " Change",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (formState.validationError != null) {
                Text(
                    text = formState.validationError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onSubmit,
                    enabled = !formState.isSubmitting,
                    modifier = Modifier.weight(1f)
                ) {
                    if (formState.isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(if (formState.isEditing) "Save Rate" else "Add Rate")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = formState.effectiveDateEpochMs
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selectedMillis = pickerState.selectedDateMillis
                        if (selectedMillis != null) {
                            val localDate = Instant.ofEpochMilli(selectedMillis)
                                .atZone(ZoneId.of("UTC"))
                                .toLocalDate()
                            val endOfDayLocal = localDate
                                .atTime(23, 59, 59)
                                .atZone(ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli()
                            onEffectiveDateSelected(endOfDayLocal)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}
