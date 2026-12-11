package com.walletq.feature.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Person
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQBottomSheet
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQConfirmDialog
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQLoadingState
import com.walletq.core.designsystem.component.WalletQPrimaryButton
import com.walletq.core.designsystem.component.WalletQSecondaryButton
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.designsystem.component.WalletQTextField
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Currency
import com.walletq.core.model.Profile
import com.walletq.core.model.ProfileType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfilesScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfilesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val formState by viewModel.formState.collectAsStateWithLifecycle()
    val tokens = WalletQThemeTokens.colors
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            WalletQTopBar(
                title = "Manage Profiles",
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
                onClick = viewModel::openCreateSheet,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New Profile") }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                WalletQLoadingState(modifier = Modifier.padding(innerPadding))
            }

            uiState.profiles.isEmpty() -> {
                WalletQEmptyState(
                    icon = Icons.Outlined.Person,
                    title = "No Profiles",
                    message = "Create a profile to separate your finances.",
                    modifier = Modifier.padding(innerPadding)
                )
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(
                        start = Dimensions.screenHorizontalPadding,
                        end = Dimensions.screenHorizontalPadding,
                        top = Dimensions.spaceSmall,
                        bottom = 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                ) {
                    items(uiState.profiles, key = { it.id }) { profile ->
                        val isActive = profile.id == uiState.activeProfileId
                        WalletQCard(elevated = isActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = tokens.primaryText
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                                        WalletQStatusBadge(
                                            text = profile.typeDisplayLabel,
                                            tone = WalletQStatusTone.INFO
                                        )
                                        WalletQStatusBadge(
                                            text = profile.defaultCurrencyCode,
                                            tone = WalletQStatusTone.NEUTRAL
                                        )
                                    }
                                }
                                if (isActive) {
                                    WalletQStatusBadge(
                                        text = "Active",
                                        tone = WalletQStatusTone.SUCCESS
                                    )
                                }
                            }
                            if (!profile.description.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                Text(
                                    text = profile.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.secondaryText
                                )
                            }
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                if (!isActive) {
                                    TextButton(onClick = { viewModel.switchProfile(profile.id) }) {
                                        Text("Switch")
                                    }
                                }
                                TextButton(onClick = { viewModel.openEditSheet(profile) }) {
                                    Text("Edit")
                                }
                                if (uiState.profiles.size > 1) {
                                    TextButton(onClick = { viewModel.requestDeleteProfile(profile) }) {
                                        Text("Delete", color = tokens.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.isFormSheetOpen) {
        WalletQBottomSheet(
            title = if (formState.isEditing) "Edit Profile" else "Create Profile",
            onDismiss = viewModel::dismissSheet
        ) {
            WalletQTextField(
                value = formState.name,
                onValueChange = viewModel::onNameChanged,
                label = "Profile Name",
                placeholder = "e.g., Business, Savings, Travel"
            )

            if (!formState.isEditing) {
                Text(
                    text = "Profile Type",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.secondaryText
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                    ProfileType.entries.forEach { type ->
                        WalletQFilterChip(
                            selected = formState.profileType == type,
                            label = type.displayName,
                            onClick = { viewModel.onProfileTypeSelected(type) }
                        )
                    }
                }
            }

            if (formState.profileType == ProfileType.CUSTOM) {
                WalletQTextField(
                    value = formState.customTypeLabel,
                    onValueChange = viewModel::onCustomTypeLabelChanged,
                    label = "Custom Type Label",
                    placeholder = "e.g., Freelance, Studio"
                )
            }

            Text(
                text = "Default Currency",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.secondaryText
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                Currency.SUPPORTED_CURRENCIES.forEach { currency ->
                    WalletQFilterChip(
                        selected = formState.defaultCurrencyCode == currency.code,
                        label = "${currency.code} (${currency.symbol})",
                        onClick = { viewModel.onCurrencySelected(currency.code) }
                    )
                }
            }

            WalletQTextField(
                value = formState.description,
                onValueChange = viewModel::onDescriptionChanged,
                label = "Description (Optional)",
                singleLine = false
            )

            if (formState.validationError != null) {
                Text(
                    text = formState.validationError!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                WalletQSecondaryButton(
                    text = "Cancel",
                    onClick = viewModel::dismissSheet,
                    modifier = Modifier.weight(1f)
                )
                WalletQPrimaryButton(
                    text = if (formState.isEditing) "Save" else "Create",
                    onClick = viewModel::submitForm,
                    isLoading = formState.isSubmitting,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    uiState.deletionPreview?.let { preview ->
        val p = preview.profile
        val typeLabel = if (p.profileType == ProfileType.CUSTOM && !p.customTypeLabel.isNullOrBlank()) {
            "${p.profileType.displayName} (${p.customTypeLabel})"
        } else {
            p.profileType.displayName
        }
        WalletQConfirmDialog(
            title = "Permanently Delete '${p.name}'?",
            message = buildString {
                append("Type: $typeLabel • Currency: ${p.defaultCurrencyCode}\n\n")
                append("This will permanently delete:\n")
                append("• ${preview.accountCount} account(s)\n")
                append("• ${preview.transactionCount} transaction(s) & ledger entries\n")
                append("• ${preview.categoryCount} category/categories\n")
                append("• ${preview.budgetCount} budget(s) & allocations\n\n")
                append("Warning: This action cannot be undone. Other profiles and shared system templates will not be affected.")
            },
            confirmLabel = "Delete Profile & Data",
            isDestructive = true,
            onConfirm = { viewModel.deleteProfile(p.id) },
            onDismiss = viewModel::dismissDeleteProfile
        )
    }
}
