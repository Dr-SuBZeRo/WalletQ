package com.walletq.feature.budgets.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.feature.budgets.BudgetThresholdFormState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetThresholdSheet(
    formState: BudgetThresholdFormState,
    onInfoChanged: (String) -> Unit,
    onWarningChanged: (String) -> Unit,
    onHighWarningChanged: (String) -> Unit,
    onExhaustedChanged: (String) -> Unit,
    onResetDefaults: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tokens = WalletQThemeTokens.colors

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
                text = "Budget Alert Thresholds",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = tokens.primaryText
            )
            Text(
                text = "Configure in-app percentage thresholds for active budgets. Spending above the exhausted threshold is automatically marked Exceeded.",
                style = MaterialTheme.typography.bodySmall,
                color = tokens.secondaryText
            )

            OutlinedTextField(
                value = formState.infoInput,
                onValueChange = onInfoChanged,
                label = { Text("Informational (%)") },
                suffix = { Text("%") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = formState.warningInput,
                onValueChange = onWarningChanged,
                label = { Text("Warning (%)") },
                suffix = { Text("%") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = formState.highWarningInput,
                onValueChange = onHighWarningChanged,
                label = { Text("High Warning (%)") },
                suffix = { Text("%") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = formState.exhaustedInput,
                onValueChange = onExhaustedChanged,
                label = { Text("Budget Exhausted (%)") },
                suffix = { Text("%") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (formState.validationError != null) {
                Text(
                    text = formState.validationError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = onResetDefaults) {
                    Text("Reset Defaults")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    OutlinedButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Button(onClick = onSave) {
                        Text("Save")
                    }
                }
            }
        }
    }
}
