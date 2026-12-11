package com.walletq.feature.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.backup.BackupType
import com.walletq.core.backup.CategoryMappingStatus
import com.walletq.core.backup.DetectedBackupType
import com.walletq.core.backup.ProfileImportPlanner
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreStartupOutcome
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQConfirmDialog
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Profile
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun BackupScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.startExport(uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = resolveDisplayName(context, uri)
            viewModel.selectBackupFile(uri, displayName)
        }
    }

    BackupScreenContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onSelectBackupType = viewModel::selectBackupType,
        onPasswordChanged = viewModel::onPasswordChanged,
        onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
        onExportClick = {
            if (viewModel.validateExportBeforeLaunch()) {
                val dateSuffix = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                val fileName = when (val type = uiState.selectedBackupType) {
                    BackupType.CompleteApplication -> "WalletQ-backup-$dateSuffix.wqbak"
                    is BackupType.SingleProfile -> {
                        val slug = type.profileName
                            .replace(Regex("[^A-Za-z0-9_-]+"), "-")
                            .trim('-')
                            .ifBlank { "profile" }
                        "WalletQ-profile-$slug-$dateSuffix.wqbak"
                    }
                }
                createDocumentLauncher.launch(fileName)
            }
        },
        onCancelExportClick = viewModel::cancelExport,
        onSelectBackupFileClick = {
            openDocumentLauncher.launch(arrayOf("*/*"))
        },
        onRestorePasswordChanged = viewModel::onRestorePasswordChanged,
        onVerifyAndContinueClick = viewModel::verifyAndPrepareBackup,
        onSelectProfileImportStrategy = viewModel::selectProfileImportStrategy,
        onSelectTargetProfile = viewModel::selectTargetProfile,
        onRenameNewProfileNameChanged = viewModel::onRenameNewProfileNameChanged,
        onSetExplicitCategoryMapping = viewModel::setExplicitCategoryMapping,
        onRequestRestoreConfirmation = viewModel::requestRestoreConfirmation,
        onDismissRestoreConfirmation = viewModel::dismissRestoreConfirmation,
        onConfirmRestore = viewModel::confirmAndExecuteRestore,
        onDiscardRestore = viewModel::discardStagedRestore,
        onRestartAppClick = {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launchIntent != null) {
                val restartIntent = Intent.makeRestartActivityTask(launchIntent.component)
                context.startActivity(restartIntent)
            }
            Runtime.getRuntime().exit(0)
        },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupScreenContent(
    uiState: BackupUiState,
    onBackClick: () -> Unit,
    onSelectBackupType: (BackupType) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onExportClick: () -> Unit,
    onCancelExportClick: () -> Unit,
    onSelectBackupFileClick: () -> Unit,
    onRestorePasswordChanged: (String) -> Unit,
    onVerifyAndContinueClick: () -> Unit,
    onSelectProfileImportStrategy: (ProfileImportStrategy) -> Unit,
    onSelectTargetProfile: (String) -> Unit,
    onRenameNewProfileNameChanged: (String) -> Unit,
    onSetExplicitCategoryMapping: (String, String?) -> Unit = { _, _ -> },
    onRequestRestoreConfirmation: () -> Unit,
    onDismissRestoreConfirmation: () -> Unit,
    onConfirmRestore: () -> Unit,
    onDiscardRestore: () -> Unit,
    onRestartAppClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    var showExportPassword by remember { mutableStateOf(false) }
    var showRestorePassword by remember { mutableStateOf(false) }
    var backupTypeMenuExpanded by remember { mutableStateOf(false) }

    if (uiState.showConfirmDialog) {
        when (uiState.detectedBackupType) {
            DetectedBackupType.COMPLETE_APPLICATION -> {
                val summary = uiState.completeRestorePreview
                if (summary != null) {
                    WalletQConfirmDialog(
                        title = "Replace All WalletQ Data?",
                        message = "This will permanently replace all existing profiles, accounts, transactions, budgets, exchange rates, and preferences on this device (${summary.profileCount} profiles, ${summary.transactionCount} transactions, default currency ${summary.defaultCurrencyCode}).",
                        confirmLabel = "Restore Now",
                        isDestructive = true,
                        onConfirm = onConfirmRestore,
                        onDismiss = onDismissRestoreConfirmation
                    )
                }
            }
            DetectedBackupType.SINGLE_PROFILE -> {
                val strategy = uiState.selectedProfileImportStrategy
                val plan = uiState.strategyPlanSummary
                val targetName = uiState.availableProfiles
                    .firstOrNull { it.id == uiState.selectedTargetProfileId }
                    ?.name
                    .orEmpty()
                if (strategy != null) {
                    val (title, message, confirmLabel, destructive) = when (strategy) {
                        ProfileImportStrategy.RENAME -> DialogCopy(
                            "Create New Profile '${uiState.renameNewProfileName.trim()}'?",
                            "Imports ${plan?.recordsToInsert ?: 0} records into a new independent profile with ${plan?.newIdsToGenerate ?: 0} newly generated IDs. Existing profiles stay untouched.",
                            "Create Profile",
                            false
                        )
                        ProfileImportStrategy.MERGE -> DialogCopy(
                            "Merge Into '$targetName'?",
                            "Adds ${plan?.recordsToInsert ?: 0} missing records to '$targetName' and skips ${plan?.recordsToSkip ?: 0} identical records while preserving existing profile metadata.",
                            "Merge Profile",
                            false
                        )
                        ProfileImportStrategy.OVERRIDE -> DialogCopy(
                            "Replace Profile '$targetName'?",
                            "This destructive action will permanently delete ${plan?.recordsToReplace ?: 0} existing records in '$targetName' and replace them with ${plan?.recordsToInsert ?: 0} imported records. Unrelated profiles will not be modified.",
                            "Replace Profile",
                            true
                        )
                    }
                    WalletQConfirmDialog(
                        title = title,
                        message = message,
                        confirmLabel = confirmLabel,
                        isDestructive = destructive,
                        onConfirm = onConfirmRestore,
                        onDismiss = onDismissRestoreConfirmation
                    )
                }
            }
            null -> Unit
        }
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Backup & Restore",
                navigationIcon = {
                    IconButton(onClick = onBackClick, enabled = !uiState.isBusy) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = Dimensions.spaceMedium)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            StartupOutcomeBanner(outcome = uiState.startupOutcome)

            // CARD 1: UNIFIED BACKUP
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                val selectedBackupLabel = when (val type = uiState.selectedBackupType) {
                    BackupType.CompleteApplication -> "Complete Application"
                    is BackupType.SingleProfile -> "Profile: ${type.profileName}"
                }

                ExposedDropdownMenuBox(
                    expanded = backupTypeMenuExpanded,
                    onExpandedChange = {
                        if (!uiState.isBusy && !uiState.requiresAppRestart) {
                            backupTypeMenuExpanded = !backupTypeMenuExpanded
                        }
                    }
                ) {
                    OutlinedTextField(
                        value = selectedBackupLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Backup Type") },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = backupTypeMenuExpanded)
                        },
                        enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = backupTypeMenuExpanded,
                        onDismissRequest = { backupTypeMenuExpanded = false },
                        modifier = Modifier.heightIn(max = 240.dp)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Complete Application") },
                            onClick = {
                                backupTypeMenuExpanded = false
                                onSelectBackupType(BackupType.CompleteApplication)
                            }
                        )
                        uiState.availableProfiles.forEach { profile ->
                            DropdownMenuItem(
                                text = { Text("Profile: ${profile.name}") },
                                onClick = {
                                    backupTypeMenuExpanded = false
                                    onSelectBackupType(BackupType.SingleProfile(profile.id, profile.name))
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = when (uiState.selectedBackupType) {
                        BackupType.CompleteApplication ->
                            "Exports your entire encrypted WalletQ database and preferences (.wqbak)."
                        is BackupType.SingleProfile ->
                            "Exports only the selected profile and its accounts, transactions, categories, budgets, and exchange rates (.wqbak)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.password,
                    onValueChange = onPasswordChanged,
                    label = { Text("Encryption Password (min 8 characters)") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showExportPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showExportPassword = !showExportPassword }) {
                            Icon(
                                imageVector = if (showExportPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showExportPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.confirmPassword,
                    onValueChange = onConfirmPasswordChanged,
                    label = { Text("Confirm Password") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showExportPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.exportValidationError != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.exportValidationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (uiState.exportErrorMessage != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.exportErrorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (uiState.exportSuccessMessage != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.exportSuccessMessage,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isExporting) {
                    LinearProgressIndicator(
                        progress = { uiState.exportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.exportStatusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.exportStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    OutlinedButton(
                        onClick = onCancelExportClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel Export")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onExportClick,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Choose Destination & Export")
                    }
                }
            }

            // CARD 2: UNIFIED RESTORE
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Restore",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Select any encrypted WalletQ backup (.wqbak). WalletQ verifies the password and authenticated format before showing restore options.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedButton(
                    onClick = onSelectBackupFileClick,
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (uiState.selectedBackupFile != null) "Change Backup File"
                        else "Select Backup File (.wqbak)"
                    )
                }

                if (uiState.selectedBackupFile != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    Text(
                        text = "Selected: ${uiState.selectedBackupFile.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = tokens.primaryText
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.restorePassword,
                    onValueChange = onRestorePasswordChanged,
                    label = { Text("Backup Password") },
                    enabled = !uiState.isBusy &&
                        !uiState.requiresAppRestart &&
                        uiState.verificationState != BackupVerificationState.VERIFIED,
                    singleLine = true,
                    visualTransformation = if (showRestorePassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showRestorePassword = !showRestorePassword }) {
                            Icon(
                                imageVector = if (showRestorePassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showRestorePassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.restoreError != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.restoreError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (uiState.restoreSuccess != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.restoreSuccess,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.verificationState == BackupVerificationState.VERIFYING || uiState.isRestoring) {
                    LinearProgressIndicator(
                        progress = { uiState.restoreProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.restoreStatusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.restoreStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    if (uiState.verificationState == BackupVerificationState.VERIFYING) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        OutlinedButton(
                            onClick = onDiscardRestore,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel Verification")
                        }
                    }
                } else if (uiState.verificationState == BackupVerificationState.VERIFIED && !uiState.requiresAppRestart) {
                    when (uiState.detectedBackupType) {
                        DetectedBackupType.COMPLETE_APPLICATION -> {
                            val summary = uiState.completeRestorePreview
                            if (summary != null) {
                                val formattedDate = formatEpochDate(summary.exportedAtEpochMs)
                                Text(
                                    text = "Complete Application Backup Verified ($formattedDate)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = IncomeGreen
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Profiles: ${summary.profileCount} • Accounts: ${summary.accountCount}\n" +
                                        "Transactions: ${summary.transactionCount} • Budgets: ${summary.budgetCount}\n" +
                                        "Default Currency: ${summary.defaultCurrencyCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.primaryText
                                )
                                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                Text(
                                    text = "Restoring replaces all existing profiles, financial records, and preferences on this device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
                                Button(
                                    onClick = onRequestRestoreConfirmation,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Replace All Data & Restore")
                                }
                                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                                OutlinedButton(
                                    onClick = onDiscardRestore,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Discard")
                                }
                            }
                        }

                        DetectedBackupType.SINGLE_PROFILE -> {
                            val prepared = uiState.profileRestorePreview
                            if (prepared != null) {
                                val formattedDate = formatEpochDate(prepared.exportedAtEpochMs)
                                Text(
                                    text = "Profile Backup Verified ($formattedDate)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = IncomeGreen
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Profile: ${prepared.sourceProfile.name} (${prepared.sourceProfile.type})\n" +
                                        "Currency: ${prepared.sourceProfile.defaultCurrencyCode} (${prepared.currencyCodes.joinToString()})\n" +
                                        "Accounts: ${prepared.accountCount} • Transactions: ${prepared.transactionCount} • Budgets: ${prepared.budgetCount}\n" +
                                        "Custom Categories: ${prepared.customCategoryCount} • Ledger Entries: ${prepared.ledgerEntryCount} • FX Rates: ${prepared.exchangeRateCount}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.primaryText
                                )

                                if (prepared.dependencyProblems.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                    prepared.dependencyProblems.forEach { problem ->
                                        Text(
                                            text = "• $problem",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
                                Text(
                                    text = "Choose Restore Action",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = tokens.primaryText
                                )
                                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
                                    verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
                                ) {
                                    FilterChip(
                                        selected = uiState.selectedProfileImportStrategy == ProfileImportStrategy.RENAME,
                                        onClick = { onSelectProfileImportStrategy(ProfileImportStrategy.RENAME) },
                                        label = { Text("Create New Profile") }
                                    )
                                    FilterChip(
                                        selected = uiState.selectedProfileImportStrategy == ProfileImportStrategy.MERGE,
                                        onClick = { onSelectProfileImportStrategy(ProfileImportStrategy.MERGE) },
                                        label = { Text("Merge with Existing Profile") }
                                    )
                                    FilterChip(
                                        selected = uiState.selectedProfileImportStrategy == ProfileImportStrategy.OVERRIDE,
                                        onClick = { onSelectProfileImportStrategy(ProfileImportStrategy.OVERRIDE) },
                                        label = { Text("Replace Existing Profile") }
                                    )
                                }

                                when (uiState.selectedProfileImportStrategy) {
                                    ProfileImportStrategy.RENAME -> {
                                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                        OutlinedTextField(
                                            value = uiState.renameNewProfileName,
                                            onValueChange = onRenameNewProfileNameChanged,
                                            label = { Text("New Profile Name") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    ProfileImportStrategy.MERGE -> {
                                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                        TargetProfileDropdown(
                                            profiles = uiState.availableProfiles,
                                            selectedTargetId = uiState.selectedTargetProfileId,
                                            onSelect = onSelectTargetProfile
                                        )
                                    }
                                    ProfileImportStrategy.OVERRIDE -> {
                                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                        Text(
                                            text = "Warning: All existing accounts, transactions, categories, and budgets in the selected profile will be replaced. Unrelated profiles stay untouched.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                                        TargetProfileDropdown(
                                            profiles = uiState.availableProfiles,
                                            selectedTargetId = uiState.selectedTargetProfileId,
                                            onSelect = onSelectTargetProfile
                                        )
                                    }
                                    null -> Unit
                                }

                                uiState.strategyPlanSummary?.let { plan ->
                                    var showTechnicalDetails by remember(plan) { mutableStateOf(false) }
                                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                    if (plan.sourceProfileName != null && plan.targetProfileName != null) {
                                        Text(
                                            text = "Source: ${plan.sourceProfileName} (${plan.sourceProfileType}) → Target: ${plan.targetProfileName} (${plan.targetProfileType})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = tokens.primaryText
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                    }
                                    Text(
                                        text = buildString {
                                            append("Insert: ${plan.recordsToInsert}")
                                            if (plan.matchedCount > 0) append(" • Matched: ${plan.matchedCount}")
                                            if (plan.remappedCount > 0) append(" • Remapped: ${plan.remappedCount}")
                                            if (plan.recordsToSkip > 0) append(" • Skip: ${plan.recordsToSkip}")
                                            if (plan.recordsToReplace > 0) append(" • Replace: ${plan.recordsToReplace}")
                                            if (plan.newIdsToGenerate > 0 && plan.remappedCount == 0) append(" • New IDs: ${plan.newIdsToGenerate}")
                                            if (plan.totalBlockingIssues > 0) append(" • Issues: ${plan.totalBlockingIssues}")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = if (plan.blockingCategories.isEmpty()) tokens.primaryText else MaterialTheme.colorScheme.error
                                    )
                                    plan.metadataDifferences.forEach { diff ->
                                        Text(
                                            text = "• $diff",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = tokens.secondaryText
                                        )
                                    }
                                    if (plan.blockingCategories.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        plan.blockingCategories.forEach { catSummary ->
                                            Text(
                                                text = "• ${catSummary.category.label}: ${catSummary.count}",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    val unresolvedOrOverridden = plan.categoryDecisions.filter { decision ->
                                        !decision.isSystemCategory && (
                                            decision.status == CategoryMappingStatus.CONFLICT ||
                                                decision.status == CategoryMappingStatus.EXPLICIT_OVERRIDE ||
                                                uiState.explicitCategoryMappings.containsKey(decision.sourceCategoryId)
                                            )
                                    }
                                    if (uiState.selectedProfileImportStrategy == ProfileImportStrategy.MERGE &&
                                        unresolvedOrOverridden.isNotEmpty()
                                    ) {
                                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                                        Text(
                                            text = "Category Mapping Resolution",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = tokens.primaryText
                                        )
                                        unresolvedOrOverridden.forEach { decision ->
                                            val compatibleOptions = uiState.targetCategoryOptions.filter {
                                                it.transactionType == decision.transactionType
                                            }
                                            var menuExpanded by remember(decision.sourceCategoryId) { mutableStateOf(false) }
                                            val selectedOptionId = uiState.explicitCategoryMappings[decision.sourceCategoryId]
                                            val currentLabel = when (selectedOptionId) {
                                                null -> "Unresolved (${decision.transactionType})"
                                                ProfileImportPlanner.CREATE_NEW_CATEGORY_SENTINEL -> "Create as new custom category"
                                                else -> compatibleOptions.firstOrNull { it.id == selectedOptionId }?.name
                                                    ?: decision.resolvedCategoryName
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            ExposedDropdownMenuBox(
                                                expanded = menuExpanded,
                                                onExpandedChange = { menuExpanded = !menuExpanded }
                                            ) {
                                                OutlinedTextField(
                                                    value = currentLabel,
                                                    onValueChange = {},
                                                    readOnly = true,
                                                    singleLine = true,
                                                    label = { Text("Map '${decision.sourceCategoryName}' (${decision.transactionType})") },
                                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuExpanded) },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                                )
                                                ExposedDropdownMenu(
                                                    expanded = menuExpanded,
                                                    onDismissRequest = { menuExpanded = false },
                                                    modifier = Modifier.heightIn(max = 240.dp)
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Create as new custom category") },
                                                        onClick = {
                                                            menuExpanded = false
                                                            onSetExplicitCategoryMapping(
                                                                decision.sourceCategoryId,
                                                                ProfileImportPlanner.CREATE_NEW_CATEGORY_SENTINEL
                                                            )
                                                        }
                                                    )
                                                    compatibleOptions.forEach { option ->
                                                        DropdownMenuItem(
                                                            text = { Text("${option.name} (${option.transactionType})") },
                                                            onClick = {
                                                                menuExpanded = false
                                                                onSetExplicitCategoryMapping(decision.sourceCategoryId, option.id)
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (plan.blockingCategories.isNotEmpty() || plan.categoryDecisions.isNotEmpty()) {
                                        TextButton(
                                            onClick = { showTechnicalDetails = !showTechnicalDetails }
                                        ) {
                                            Text(
                                                if (showTechnicalDetails) "Hide Technical Details"
                                                else "Show Technical Details"
                                            )
                                        }
                                        if (showTechnicalDetails) {
                                            if (plan.categoryDecisions.isNotEmpty()) {
                                                Text(
                                                    text = "Category Mapping Decisions (${plan.categoryDecisions.size}):",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = tokens.primaryText
                                                )
                                                plan.categoryDecisions.take(5).forEach { decision ->
                                                    Text(
                                                        text = "  - ${decision.sourceCategoryName} (${decision.transactionType}) → ${decision.resolvedCategoryName} [${decision.status.name}]",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = tokens.secondaryText
                                                    )
                                                }
                                                if (plan.categoryDecisions.size > 5) {
                                                    Text(
                                                        text = "  + ${plan.categoryDecisions.size - 5} more category mapping(s) not shown.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = tokens.secondaryText
                                                    )
                                                }
                                            }
                                            plan.blockingCategories.forEach { catSummary ->
                                                Text(
                                                    text = "${catSummary.category.label} (${catSummary.count}):",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                catSummary.sampleDetails.forEach { detail ->
                                                    Text(
                                                        text = "  - $detail",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = tokens.secondaryText
                                                    )
                                                }
                                                if (catSummary.omittedCount > 0) {
                                                    Text(
                                                        text = "  + ${catSummary.omittedCount} more ${catSummary.category.label.lowercase()} not shown.",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
                                val isOverride = uiState.selectedProfileImportStrategy == ProfileImportStrategy.OVERRIDE
                                Button(
                                    onClick = onRequestRestoreConfirmation,
                                    enabled = uiState.canConfirmProfileImport,
                                    colors = if (isOverride) {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError
                                        )
                                    } else {
                                        ButtonDefaults.buttonColors()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        when (uiState.selectedProfileImportStrategy) {
                                            ProfileImportStrategy.RENAME -> "Create New Profile"
                                            ProfileImportStrategy.MERGE -> "Merge with Existing Profile"
                                            ProfileImportStrategy.OVERRIDE -> "Replace Existing Profile"
                                            null -> "Select a Restore Action"
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                                OutlinedButton(
                                    onClick = onDiscardRestore,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Discard")
                                }
                            }
                        }

                        null -> Unit
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onVerifyAndContinueClick,
                        enabled = uiState.canVerifyBackup,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify & Continue")
                    }
                }
            }

            if (uiState.requiresAppRestart) {
                WalletQCard {
                    Text(
                        text = "Restart Required",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "The local database was updated or closed. Restart WalletQ to resume normal operations with the verified state.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Button(
                        onClick = onRestartAppClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Restart WalletQ")
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimensions.spaceLarge))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetProfileDropdown(
    profiles: List<Profile>,
    selectedTargetId: String?,
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = profiles.firstOrNull { it.id == selectedTargetId }?.name ?: "Select target profile"

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded }
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text("Target Profile") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 240.dp)
        ) {
            profiles.forEach { profile ->
                DropdownMenuItem(
                    text = { Text(profile.name) },
                    onClick = {
                        expanded = false
                        onSelect(profile.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun formatEpochDate(epochMs: Long): String {
    return remember(epochMs) {
        Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
}

private data class DialogCopy(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val isDestructive: Boolean
)

@Composable
private fun StartupOutcomeBanner(outcome: RestoreStartupOutcome) {
    when (outcome) {
        RestoreStartupOutcome.Normal -> Unit
        RestoreStartupOutcome.CommittedAfterRestart -> {
            WalletQCard {
                Text(
                    text = "Backup restore completed and verified on startup.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = IncomeGreen
                )
            }
        }
        RestoreStartupOutcome.RolledBack -> {
            WalletQCard {
                Text(
                    text = "An interrupted restore was safely rolled back to your previous data on startup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        is RestoreStartupOutcome.RollbackFailed -> {
            WalletQCard {
                Text(
                    text = "Startup recovery warning: ${outcome.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}
