package com.walletq.feature.currency

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQMonetaryTypography
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQConfirmDialog
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.ExchangeRate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun ExchangeRatesScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExchangeRatesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val formState by viewModel.formState.collectAsStateWithLifecycle()

    ExchangeRatesScreenContent(
        uiState = uiState,
        formState = formState,
        onBackClick = onBackClick,
        onAddRateClick = viewModel::openAddRateSheet,
        onEditRateClick = viewModel::openEditRateSheet,
        onDeleteRateClick = viewModel::requestDeleteRate,
        onConfirmDeleteRate = viewModel::confirmDeleteRate,
        onDismissDeleteDialog = viewModel::dismissDeleteDialog,
        onBaseCurrencySelected = viewModel::onBaseCurrencySelected,
        onTargetCurrencySelected = viewModel::onTargetCurrencySelected,
        onRateInputChanged = viewModel::onRateInputChanged,
        onEffectiveDateSelected = viewModel::onEffectiveDateSelected,
        onSubmitForm = viewModel::submitRateForm,
        onDismissForm = viewModel::dismissFormSheet,
        onSnackbarConsumed = viewModel::consumeSnackbar,
        modifier = modifier
    )
}

@Composable
fun ExchangeRatesScreenContent(
    uiState: ExchangeRatesUiState,
    formState: ExchangeRateFormState,
    onBackClick: () -> Unit,
    onAddRateClick: () -> Unit,
    onEditRateClick: (ExchangeRate) -> Unit,
    onDeleteRateClick: (ExchangeRate) -> Unit,
    onConfirmDeleteRate: () -> Unit,
    onDismissDeleteDialog: () -> Unit,
    onBaseCurrencySelected: (String) -> Unit,
    onTargetCurrencySelected: (String) -> Unit,
    onRateInputChanged: (String) -> Unit,
    onEffectiveDateSelected: (Long) -> Unit,
    onSubmitForm: () -> Unit,
    onDismissForm: () -> Unit,
    onSnackbarConsumed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }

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
                title = "Exchange Rates",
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
                    onClick = onAddRateClick,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Add Rate") }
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
                    title = "Unable to Load Exchange Rates",
                    message = uiState.errorMessage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            uiState.rates.isEmpty() -> {
                WalletQEmptyState(
                    icon = Icons.Outlined.CurrencyExchange,
                    title = "No Manual Exchange Rates",
                    message = "Add offline exchange rates to consolidate multi-currency reports without internet access.",
                    actionButton = {
                        Button(onClick = onAddRateClick) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(Dimensions.spaceSmall))
                            Text("Add Exchange Rate")
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(
                        start = Dimensions.spaceMedium,
                        end = Dimensions.spaceMedium,
                        top = Dimensions.spaceSmall,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                ) {
                    item(key = "fx_info_banner") {
                        WalletQCard {
                            Text(
                                text = "Offline Manual Rates",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = WalletQThemeTokens.colors.primaryText
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Rates apply to consolidated reporting based on effective date without modifying historical transactions or account balances.",
                                style = MaterialTheme.typography.bodySmall,
                                color = WalletQThemeTokens.colors.secondaryText
                            )
                        }
                    }

                    items(
                        items = uiState.rates,
                        key = { it.rate.id }
                    ) { item ->
                        ExchangeRateCard(
                            item = item,
                            onEditClick = { onEditRateClick(item.rate) },
                            onDeleteClick = { onDeleteRateClick(item.rate) }
                        )
                    }
                }
            }
        }
    }

    if (uiState.isFormSheetOpen) {
        AddEditExchangeRateSheet(
            formState = formState,
            onBaseCurrencySelected = onBaseCurrencySelected,
            onTargetCurrencySelected = onTargetCurrencySelected,
            onRateInputChanged = onRateInputChanged,
            onEffectiveDateSelected = onEffectiveDateSelected,
            onSubmit = onSubmitForm,
            onDismiss = onDismissForm
        )
    }

    uiState.pendingDeleteRate?.let { target ->
        WalletQConfirmDialog(
            title = "Delete Exchange Rate?",
            message = "Remove 1 ${target.baseCurrencyCode} = ${target.rate.stripTrailingZeros().toPlainString()} ${target.targetCurrencyCode}? Historical transactions will not be altered.",
            confirmLabel = "Delete",
            onConfirm = onConfirmDeleteRate,
            onDismiss = onDismissDeleteDialog
        )
    }
}

@Composable
private fun ExchangeRateCard(
    item: ExchangeRateItemUi,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val rate = item.rate
    val formattedRate = remember(rate.rate) {
        rate.rate.stripTrailingZeros().toPlainString()
    }
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
    }
    val effectiveDateText = remember(rate.timestampEpochMs) {
        Instant.ofEpochMilli(rate.timestampEpochMs)
            .atZone(ZoneId.systemDefault())
            .format(dateFormatter)
    }
    val statusTone = when (item.status) {
        ExchangeRateTemporalStatus.CURRENT -> WalletQStatusTone.SUCCESS
        ExchangeRateTemporalStatus.HISTORICAL -> WalletQStatusTone.NEUTRAL
        ExchangeRateTemporalStatus.SCHEDULED -> WalletQStatusTone.INFO
    }

    WalletQCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "1 ${rate.baseCurrencyCode} = $formattedRate ${rate.targetCurrencyCode}",
                style = WalletQMonetaryTypography.medium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.primaryText,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WalletQStatusBadge(text = "Manual", tone = WalletQStatusTone.INFO)
                WalletQStatusBadge(text = item.status.label, tone = statusTone)
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Effective: $effectiveDateText • Updated: $effectiveDateText",
            style = MaterialTheme.typography.bodySmall,
            color = tokens.secondaryText
        )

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
            TextButton(onClick = onDeleteClick) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete")
            }
        }
    }
}
