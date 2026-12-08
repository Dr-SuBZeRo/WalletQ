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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.walletq.core.backup.ProfileImportStrategy
import com.walletq.core.backup.RestoreStartupOutcome
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQConfirmDialog
import com.walletq.core.designsystem.component.WalletQTopBar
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
            viewModel.selectRestoreFile(uri, displayName)
        }
    }

    val createProfileDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.startProfileExport(uri)
        }
    }

    val openProfileDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = resolveDisplayName(context, uri)
            viewModel.selectProfileImportFile(uri, displayName)
        }
    }

    BackupScreenContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onPasswordChanged = viewModel::onPasswordChanged,
        onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
        onExportClick = {
            if (viewModel.validateBeforeLaunch()) {
                val dateSuffix = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                createDocumentLauncher.launch("WalletQ-backup-$dateSuffix.wqbak")
            }
        },
        onCancelExportClick = viewModel::cancelExport,
        onSelectRestoreFileClick = {
            openDocumentLauncher.launch(arrayOf("*/*"))
        },
        onRestorePasswordChanged = viewModel::onRestorePasswordChanged,
        onPrepareRestoreClick = viewModel::prepareRestore,
        onRequestInstallConfirmation = viewModel::requestInstallConfirmation,
        onDismissInstallConfirmation = viewModel::dismissInstallConfirmation,
        onConfirmInstallRestore = viewModel::confirmAndInstallRestore,
        onCancelRestoreClick = viewModel::cancelRestore,
        onSelectExportProfile = viewModel::selectExportProfile,
        onProfileExportPasswordChanged = viewModel::onProfileExportPasswordChanged,
        onProfileExportConfirmPasswordChanged = viewModel::onProfileExportConfirmPasswordChanged,
        onProfileExportClick = {
            if (viewModel.validateProfileExportBeforeLaunch()) {
                val profileName = uiState.availableProfiles
                    .firstOrNull { it.id == uiState.selectedExportProfileId }
                    ?.name
                    ?.replace(Regex("[^A-Za-z0-9_-]+"), "-")
                    ?.trim('-')
                    ?.ifBlank { "profile" }
                    ?: "profile"
                val dateSuffix = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                createProfileDocumentLauncher.launch("WalletQ-profile-$profileName-$dateSuffix.wqbak")
            }
        },
        onCancelProfileExportClick = viewModel::cancelProfileExport,
        onSelectProfileImportFileClick = {
            openProfileDocumentLauncher.launch(arrayOf("*/*"))
        },
        onProfileImportPasswordChanged = viewModel::onProfileImportPasswordChanged,
        onPrepareProfileImportClick = viewModel::prepareProfileImport,
        onSelectImportStrategy = viewModel::selectImportStrategy,
        onSelectTargetProfileForImport = viewModel::selectTargetProfileForImport,
        onRenameNewProfileNameChanged = viewModel::onRenameNewProfileNameChanged,
        onRequestProfileImportConfirmation = viewModel::requestProfileImportConfirmation,
        onDismissProfileImportConfirmation = viewModel::dismissProfileImportConfirmation,
        onConfirmProfileImport = viewModel::confirmAndExecuteProfileImport,
        onDiscardProfileImport = viewModel::discardPreparedProfileImport,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupScreenContent(
    uiState: BackupUiState,
    onBackClick: () -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onExportClick: () -> Unit,
    onCancelExportClick: () -> Unit,
    onSelectRestoreFileClick: () -> Unit,
    onRestorePasswordChanged: (String) -> Unit,
    onPrepareRestoreClick: () -> Unit,
    onRequestInstallConfirmation: () -> Unit,
    onDismissInstallConfirmation: () -> Unit,
    onConfirmInstallRestore: () -> Unit,
    onCancelRestoreClick: () -> Unit,
    onSelectExportProfile: (String) -> Unit,
    onProfileExportPasswordChanged: (String) -> Unit,
    onProfileExportConfirmPasswordChanged: (String) -> Unit,
    onProfileExportClick: () -> Unit,
    onCancelProfileExportClick: () -> Unit,
    onSelectProfileImportFileClick: () -> Unit,
    onProfileImportPasswordChanged: (String) -> Unit,
    onPrepareProfileImportClick: () -> Unit,
    onSelectImportStrategy: (ProfileImportStrategy) -> Unit,
    onSelectTargetProfileForImport: (String) -> Unit,
    onRenameNewProfileNameChanged: (String) -> Unit,
    onRequestProfileImportConfirmation: () -> Unit,
    onDismissProfileImportConfirmation: () -> Unit,
    onConfirmProfileImport: () -> Unit,
    onDiscardProfileImport: () -> Unit,
    onRestartAppClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    var showPassword by remember { mutableStateOf(false) }
    var showRestorePassword by remember { mutableStateOf(false) }
    var showProfileExportPassword by remember { mutableStateOf(false) }
    var showProfileImportPassword by remember { mutableStateOf(false) }

    if (uiState.showRestoreConfirmDialog && uiState.preparedRestoreSummary != null) {
        val summary = uiState.preparedRestoreSummary
        WalletQConfirmDialog(
            title = "Replace All WalletQ Data?",
            message = "This will permanently replace all existing profiles, accounts, transactions, budgets, exchange rates, and preferences on this device with the backup (${summary.profileCount} profiles, ${summary.transactionCount} transactions, default currency ${summary.defaultCurrencyCode}).",
            confirmLabel = "Restore Now",
            isDestructive = true,
            onConfirm = onConfirmInstallRestore,
            onDismiss = onDismissInstallConfirmation
        )
    }

    if (uiState.showProfileImportConfirmDialog && uiState.preparedProfileImport != null && uiState.selectedImportStrategy != null) {
        val strategy = uiState.selectedImportStrategy
        val targetName = uiState.availableProfiles.firstOrNull { it.id == uiState.selectedTargetProfileId }?.name ?: ""
        val plan = uiState.strategyPlanSummary
        val (title, message, confirmLabel, destructive) = when (strategy) {
            ProfileImportStrategy.MERGE -> Quad(
                "Merge Into '$targetName'?",
                "Missing records (${plan?.recordsToInsert ?: 0}) will be added to '$targetName'. Identical records (${plan?.recordsToSkip ?: 0}) will be skipped and existing profile metadata will be preserved.",
                "Merge Profile",
                false
            )
            ProfileImportStrategy.OVERRIDE -> Quad(
                "Replace Profile '$targetName'?",
                "This destructive action will permanently delete ${plan?.recordsToReplace ?: 0} existing records in '$targetName' and replace them with ${plan?.recordsToInsert ?: 0} imported records. Other profiles will not be modified.",
                "Replace Profile",
                true
            )
            ProfileImportStrategy.RENAME -> Quad(
                "Create New Profile '${uiState.renameNewProfileName.trim()}'?",
                "Imports ${plan?.recordsToInsert ?: 0} records into a brand-new independent profile with ${plan?.newIdsToGenerate ?: 0} newly generated IDs. Existing profiles remain untouched.",
                "Import Profile",
                false
            )
        }
        WalletQConfirmDialog(
            title = title,
            message = message,
            confirmLabel = confirmLabel,
            isDestructive = destructive,
            onConfirm = onConfirmProfileImport,
            onDismiss = onDismissProfileImportConfirmation
        )
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Encrypted Backup & Restore",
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
                .padding(horizontal = Dimensions.spaceMedium)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            StartupOutcomeBanner(outcome = uiState.startupOutcome)

            // --- Complete Application Backup ---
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
                        text = "Complete Application Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Creates an offline AES-256-GCM encrypted backup (.wqbak) of your entire WalletQ database (profiles, accounts, transactions, ledger, budgets, and exchange rates) plus your preferences.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Store your password safely. WalletQ cannot recover a lost backup password.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            WalletQCard {
                Text(
                    text = "Export Encryption Password",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.primaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.password,
                    onValueChange = onPasswordChanged,
                    label = { Text("Password (min 8 characters)") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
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
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.validationError != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isExporting) {
                    LinearProgressIndicator(
                        progress = { uiState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.statusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.statusMessage,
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

            if (uiState.exportSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.exportSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.exportErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.exportErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            // --- Complete Application Restore ---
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
                        text = "Restore Complete Application Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Restoring a .wqbak file verifies the backup first, then replaces all existing profiles, accounts, transactions, budgets, exchange rates, and preferences on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                OutlinedButton(
                    onClick = onSelectRestoreFileClick,
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (uiState.hasSelectedRestoreFile) "Change Backup File"
                        else "Select Backup File (.wqbak)"
                    )
                }

                if (uiState.selectedRestoreFileName != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    Text(
                        text = "Selected: ${uiState.selectedRestoreFileName}",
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
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart && uiState.preparedRestoreSummary == null,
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

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isPreparingRestore || uiState.isInstallingRestore) {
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
                    if (uiState.isPreparingRestore) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        OutlinedButton(
                            onClick = onCancelRestoreClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel Verification")
                        }
                    }
                } else if (uiState.preparedRestoreSummary != null && !uiState.requiresAppRestart) {
                    val summary = uiState.preparedRestoreSummary
                    val formattedDate = remember(summary.exportedAtEpochMs) {
                        Instant.ofEpochMilli(summary.exportedAtEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                            .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    }
                    Text(
                        text = "Backup verified ($formattedDate): ${summary.profileCount} profiles, ${summary.accountCount} accounts, ${summary.transactionCount} transactions, ${summary.budgetCount} budgets (${summary.defaultCurrencyCode}).",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Button(
                        onClick = onRequestInstallConfirmation,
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
                        onClick = onCancelRestoreClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Discard Staged Restore")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onPrepareRestoreClick,
                        enabled = uiState.canPrepareRestore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify & Prepare Restore")
                    }
                }
            }

            if (uiState.restoreSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.restoreSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.restoreErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.restoreErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            // --- Single-Profile Encrypted Export (Phase 5B.3) ---
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Export Single Profile Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Exports one selected profile with its accounts, custom categories, transactions, ledger entries, budgets, and relevant exchange rates into an encrypted .wqbak file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                Text(
                    text = "Select Profile",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.primaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
                    verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
                ) {
                    uiState.availableProfiles.forEach { profile ->
                        FilterChip(
                            selected = profile.id == uiState.selectedExportProfileId,
                            onClick = { onSelectExportProfile(profile.id) },
                            enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                            label = { Text(profile.name) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.profileExportPassword,
                    onValueChange = onProfileExportPasswordChanged,
                    label = { Text("Profile Export Password (min 8 characters)") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showProfileExportPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showProfileExportPassword = !showProfileExportPassword }) {
                            Icon(
                                imageVector = if (showProfileExportPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showProfileExportPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.profileExportConfirmPassword,
                    onValueChange = onProfileExportConfirmPasswordChanged,
                    label = { Text("Confirm Profile Export Password") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showProfileExportPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.profileExportValidationError != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.profileExportValidationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isExportingProfile) {
                    LinearProgressIndicator(
                        progress = { uiState.profileExportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.profileExportStatusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.profileExportStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    OutlinedButton(
                        onClick = onCancelProfileExportClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel Profile Export")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onProfileExportClick,
                        enabled = !uiState.isBusy && uiState.selectedExportProfileId != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Export Profile (.wqbak)")
                    }
                }
            }

            if (uiState.profileExportSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.profileExportSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.profileExportErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.profileExportErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            // --- Import Profile Backup (Phase 5B.3) ---
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Import Profile Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Decrypts and validates a single-profile .wqbak backup, previews its contents, and lets you choose Merge, Override, or Rename before changing live data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedButton(
                    onClick = onSelectProfileImportFileClick,
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (uiState.hasSelectedProfileImportFile) "Change Profile Backup File"
                        else "Select Profile Backup (.wqbak)"
                    )
                }

                if (uiState.selectedProfileImportFileName != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    Text(
                        text = "Selected: ${uiState.selectedProfileImportFileName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = tokens.primaryText
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.profileImportPassword,
                    onValueChange = onProfileImportPasswordChanged,
                    label = { Text("Profile Backup Password") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart && uiState.preparedProfileImport == null,
                    singleLine = true,
                    visualTransformation = if (showProfileImportPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showProfileImportPassword = !showProfileImportPassword }) {
                            Icon(
                                imageVector = if (showProfileImportPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showProfileImportPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isPreparingProfileImport || uiState.isExecutingProfileImport) {
                    LinearProgressIndicator(
                        progress = { uiState.profileImportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.profileImportStatusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.profileImportStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    if (uiState.isPreparingProfileImport) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        OutlinedButton(
                            onClick = onDiscardProfileImport,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel Verification")
                        }
                    }
                } else if (uiState.preparedProfileImport != null && !uiState.requiresAppRestart) {
                    val prepared = uiState.preparedProfileImport
                    val formattedDate = remember(prepared.exportedAtEpochMs) {
                        Instant.ofEpochMilli(prepared.exportedAtEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                            .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    }

                    Text(
                        text = "Verified Profile Preview",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = IncomeGreen
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Profile: ${prepared.sourceProfile.name} (${prepared.sourceProfile.type})\n" +
                            "Source ID: ${prepared.sourceProfile.id}\n" +
                            "Exported: $formattedDate\n" +
                            "Accounts: ${prepared.accountCount} • Transactions: ${prepared.transactionCount} • Ledger Entries: ${prepared.ledgerEntryCount}\n" +
                            "Budgets: ${prepared.budgetCount} • Custom Categories: ${prepared.customCategoryCount} • FX Rates: ${prepared.exchangeRateCount}\n" +
                            "Currencies: ${prepared.currencyCodes.joinToString()}",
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
                        text = "Choose Import Strategy",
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
                            selected = uiState.selectedImportStrategy == ProfileImportStrategy.MERGE,
                            onClick = { onSelectImportStrategy(ProfileImportStrategy.MERGE) },
                            label = { Text("Merge") }
                        )
                        FilterChip(
                            selected = uiState.selectedImportStrategy == ProfileImportStrategy.OVERRIDE,
                            onClick = { onSelectImportStrategy(ProfileImportStrategy.OVERRIDE) },
                            label = { Text("Override") }
                        )
                        FilterChip(
                            selected = uiState.selectedImportStrategy == ProfileImportStrategy.RENAME,
                            onClick = { onSelectImportStrategy(ProfileImportStrategy.RENAME) },
                            label = { Text("Rename") }
                        )
                    }

                    when (uiState.selectedImportStrategy) {
                        ProfileImportStrategy.MERGE -> {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            Text(
                                text = "Add missing records to an existing profile while preserving existing data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText
                            )
                            TargetProfileSelector(
                                profiles = uiState.availableProfiles,
                                selectedTargetId = uiState.selectedTargetProfileId,
                                onSelect = onSelectTargetProfileForImport
                            )
                        }
                        ProfileImportStrategy.OVERRIDE -> {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            Text(
                                text = "Replace one selected profile with the imported profile data.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            TargetProfileSelector(
                                profiles = uiState.availableProfiles,
                                selectedTargetId = uiState.selectedTargetProfileId,
                                onSelect = onSelectTargetProfileForImport
                            )
                        }
                        ProfileImportStrategy.RENAME -> {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            Text(
                                text = "Import as a new independent profile with a new name.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText
                            )
                            Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                            OutlinedTextField(
                                value = uiState.renameNewProfileName,
                                onValueChange = onRenameNewProfileNameChanged,
                                label = { Text("New Profile Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        null -> Unit
                    }

                    uiState.strategyPlanSummary?.let { plan ->
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        Text(
                            text = buildString {
                                append("Insert: ${plan.recordsToInsert}")
                                if (plan.recordsToSkip > 0) append(" • Skip identical: ${plan.recordsToSkip}")
                                if (plan.recordsToReplace > 0) append(" • Replace: ${plan.recordsToReplace}")
                                if (plan.newIdsToGenerate > 0) append(" • New IDs: ${plan.newIdsToGenerate}")
                                if (plan.conflicts.isNotEmpty()) append(" • Conflicts: ${plan.conflicts.size}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (plan.conflicts.isEmpty()) tokens.primaryText else MaterialTheme.colorScheme.error
                        )
                        plan.metadataDifferences.forEach { diff ->
                            Text(
                                text = "• $diff",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText
                            )
                        }
                        plan.conflicts.forEach { conflict ->
                            Text(
                                text = "• $conflict",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
                    val isOverride = uiState.selectedImportStrategy == ProfileImportStrategy.OVERRIDE
                    Button(
                        onClick = onRequestProfileImportConfirmation,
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
                            when (uiState.selectedImportStrategy) {
                                ProfileImportStrategy.MERGE -> "Confirm & Merge Profile"
                                ProfileImportStrategy.OVERRIDE -> "Confirm & Replace Profile"
                                ProfileImportStrategy.RENAME -> "Confirm & Create New Profile"
                                null -> "Select a Strategy Above"
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    OutlinedButton(
                        onClick = onDiscardProfileImport,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Discard Staged Profile")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onPrepareProfileImportClick,
                        enabled = uiState.canPrepareProfileImport,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify & Preview Profile")
                    }
                }
            }

            if (uiState.profileImportSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.profileImportSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.profileImportErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.profileImportErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TargetProfileSelector(
    profiles: List<com.walletq.core.model.Profile>,
    selectedTargetId: String?,
    onSelect: (String) -> Unit
) {
    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
    Text(
        text = "Target Profile",
        style = MaterialTheme.typography.labelMedium
    )
    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
    ) {
        profiles.forEach { profile ->
            FilterChip(
                selected = profile.id == selectedTargetId,
                onClick = { onSelect(profile.id) },
                label = { Text(profile.name) }
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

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
